package egg.client.render.world;

import com.mojang.blaze3d.vertex.VertexFormat.DrawMode;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.Pipelines;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.resource.Resource;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.Random;

public final class TotemVoxelRenderer {
    private static final Identifier TOTEM_TEXTURE = Identifier.ofVanilla("textures/item/totem_of_undying.png");
    private static final int MAX_INSTANCES = 6;
    private static final int MAX_VOXELS = 1400;

    // Fallback 16x16 vanilla Totem of Undying silhouette & palette if resource read fails
    private static final String[] FALLBACK_MAP = {
            "................",
            ".....GGGGGG.....",
            "....GYYYYYYG....",
            "...GYGGGGGGYG...",
            "..GYGEEGGEEGYG..",
            ".GGGGGGGGGGGGGG.",
            "GYYGGGGGGGGGGYYG",
            ".GYYGGGGGGGGYYG.",
            "..GGGGYYYYGGGG..",
            "....GGYYYYGG....",
            "....GYYYYYYG....",
            ".....GYYYYG.....",
            ".....GYYYYG.....",
            "......GYYG......",
            "......GGGG......",
            "................"
    };

    private final List<TotemInstance> activeTotems = new ArrayList<>();
    private final List<VoxelDebris> debris = new ArrayList<>();
    private final Random random = new Random();
    private BufferAllocator meshAllocator;
    private TotemTemplate cachedTemplate;
    private ClientWorld lastWorld;

    public void clear() {
        activeTotems.clear();
        debris.clear();
        cachedTemplate = null;
        if (meshAllocator != null) {
            meshAllocator.close();
            meshAllocator = null;
        }
    }

    public void spawn(Entity entity, float scale, float baseOpacity, float spinSpeed, float debrisLifetimeSec,
                      int tintRgb, boolean useTint, boolean glowEnabled) {
        if (entity == null) return;
        spawnAt(
                entity,
                new Vec3d(entity.getX(), entity.getY(), entity.getZ()),
                entity.getHeight(),
                entity.getYaw(),
                scale,
                baseOpacity,
                spinSpeed,
                debrisLifetimeSec,
                tintRgb,
                useTint,
                glowEnabled
        );
    }

    public void spawnAt(Vec3d entityPos, double entityHeight, float entityYaw,
                        float scale, float baseOpacity, float spinSpeed, float debrisLifetimeSec,
                        int tintRgb, boolean useTint, boolean glowEnabled) {
        spawnAt(null, entityPos, entityHeight, entityYaw, scale, baseOpacity, spinSpeed, debrisLifetimeSec, tintRgb, useTint, glowEnabled);
    }

    public void spawnAt(Entity followEntity, Vec3d entityPos, double entityHeight, float entityYaw,
                        float scale, float baseOpacity, float spinSpeed, float debrisLifetimeSec,
                        int tintRgb, boolean useTint, boolean glowEnabled) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.world == null || entityPos == null) return;
        if (lastWorld != mc.world) {
            clear();
            lastWorld = mc.world;
        }

        TotemTemplate template = getOrLoadTemplate(mc);
        if (template == null || template.pixels.isEmpty()) return;

        double height = Math.max(1.2, entityHeight);
        double yOffset = height + 1.05 * scale;
        Vec3d origin = new Vec3d(entityPos.x, entityPos.y + yOffset, entityPos.z);

        if (activeTotems.size() >= MAX_INSTANCES) {
            activeTotems.removeFirst();
        }
        float spinDuration = MathHelper.clamp(1.10f / Math.max(0.4f, spinSpeed), 0.45f, 1.95f);
        float startYaw = entityYaw + 180.0f;
        float lifeSec = MathHelper.clamp(debrisLifetimeSec, 1.0f, 15.0f);
        activeTotems.add(new TotemInstance(followEntity, yOffset, origin, startYaw, scale, baseOpacity, spinSpeed, spinDuration, lifeSec, tintRgb, useTint, glowEnabled, template));
    }

    public void render(VertexConsumerProvider consumers, Vec3d camPos, float dt, MinecraftClient mc) {
        if (mc == null || mc.world == null) {
            clear();
            return;
        }
        if (lastWorld != mc.world) {
            clear();
            lastWorld = mc.world;
        }
        if (activeTotems.isEmpty() && debris.isEmpty()) return;

        if (meshAllocator == null) {
            meshAllocator = new BufferAllocator(1 << 19);
        }
        BufferBuilder voxelBuilder = new BufferBuilder(meshAllocator, DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        VertexConsumer glowBuf = null;
        boolean hasQuads = false;

        // 1. Update & draw hovering spinning 3D voxel totems
        float tickDelta = mc.getRenderTickCounter().getTickProgress(false);
        Iterator<TotemInstance> totemIt = activeTotems.iterator();
        while (totemIt.hasNext()) {
            TotemInstance t = totemIt.next();
            if (t.followEntity != null) {
                if (!t.followEntity.isRemoved() && t.followEntity.getEntityWorld() == mc.world) {
                    double ex = MathHelper.lerp(tickDelta, t.followEntity.lastX, t.followEntity.getX());
                    double ey = MathHelper.lerp(tickDelta, t.followEntity.lastY, t.followEntity.getY());
                    double ez = MathHelper.lerp(tickDelta, t.followEntity.lastZ, t.followEntity.getZ());
                    t.origin = new Vec3d(ex, ey + t.yOffset, ez);
                } else {
                    t.followEntity = null;
                }
            }
            t.age += dt;
            if (t.age >= t.spinDuration) {
                shatterIntoDebris(t);
                totemIt.remove();
                continue;
            }

            float p = MathHelper.clamp(t.age / t.spinDuration, 0.0f, 1.0f);
            float popScale = easeOutBack(MathHelper.clamp(p / 0.34f, 0.0f, 1.0f));
            float preBreakPulse = p > 0.78f ? 1.0f + 0.14f * MathHelper.sin(((p - 0.78f) / 0.22f) * MathHelper.PI * 0.5f) : 1.0f;
            float currentScale = t.scale * popScale * preBreakPulse;

            float spinEase = 1.0f - (float) Math.pow(1.0f - p, 2.8);
            float totalSpinDeg = 720.0f * (0.75f + 0.35f * t.spinSpeed);
            float yawDeg = t.startYaw + totalSpinDeg * spinEase;
            float pitchDeg = MathHelper.sin(p * MathHelper.PI * 2.0f) * 11.0f;
            float rollDeg = MathHelper.cos(p * MathHelper.PI * 1.5f) * 8.0f;

            Quaternionf rot = new Quaternionf().rotationYXZ(
                    yawDeg * MathHelper.RADIANS_PER_DEGREE,
                    pitchDeg * MathHelper.RADIANS_PER_DEGREE,
                    rollDeg * MathHelper.RADIANS_PER_DEGREE
            );

            float hoverY = 0.24f * spinEase;
            double cx = t.origin.x;
            double cy = t.origin.y + hoverY;
            double cz = t.origin.z;

            float fadeIn = MathHelper.clamp(p / 0.12f, 0.0f, 1.0f);
            float alpha = t.baseOpacity * fadeIn;
            float flashBoost = (float) Math.exp(-p * 6.5f) * 0.35f + (p > 0.78f ? ((p - 0.78f) / 0.22f) * 0.40f : 0.0f);

            float voxelStep = (0.068f * 16.0f / t.template.gridSize) * currentScale;
            float halfSize = voxelStep * 0.50f;
            float halfDepth = 0.068f * 0.50f * 1.25f * currentScale;

            for (TemplatePixel px : t.template.pixels) {
                Vector3f local = new Vector3f(px.nx * voxelStep, px.ny * voxelStep, 0.0f).rotate(rot);
                float wx = (float) (cx + local.x - camPos.x);
                float wy = (float) (cy + local.y - camPos.y);
                float wz = (float) (cz + local.z - camPos.z);

                int rgb = t.useTint ? blendColor(px.rgb, t.tintRgb, px.isEye ? 0.28f : 0.68f) : px.rgb;
                if (flashBoost > 0.01f) {
                    rgb = blendColor(rgb, 0xFFFFFF, MathHelper.clamp(flashBoost, 0.0f, 0.65f));
                }
                if (t.glowEnabled && px.isEye) {
                    rgb = blendColor(rgb, t.useTint ? t.tintRgb : 0x6EFFA0, 0.35f);
                }

                int a = MathHelper.clamp(Math.round(alpha * 255.0f), 0, 255);
                emitStatueVoxel(voxelBuilder, wx, wy, wz, halfSize, halfSize, halfDepth, rot, rgb, a,
                        !px.hasUp, !px.hasDown, !px.hasLeft, !px.hasRight);
                hasQuads = true;

                if (t.glowEnabled && px.isEye) {
                    if (glowBuf == null) glowBuf = consumers.getBuffer(RenderLayers.lightning());
                    int ga = MathHelper.clamp(Math.round(alpha * 72.0f), 0, 255);
                    if (ga > 4) {
                        int gCol = t.useTint ? t.tintRgb : 0x2DFF7A;
                        emitOrientedBox(glowBuf, wx, wy, wz, halfSize * 1.10f, halfSize * 1.10f, halfDepth * 1.10f, rot, gCol, ga);
                    }
                }
            }
        }

        // 2. Update & draw shattered falling pixel voxel cubes with gravity & bounce
        Iterator<VoxelDebris> debIt = debris.iterator();
        while (debIt.hasNext()) {
            VoxelDebris v = debIt.next();
            v.age += dt;
            if (v.age >= v.maxAge) {
                debIt.remove();
                continue;
            }

            if (!v.settled) {
                float drag = (float) Math.pow(0.95, dt * 20.0);
                v.vx *= drag;
                v.vz *= drag;
                v.vy -= 11.5 * dt;

                double nx = v.x + v.vx * dt;
                double ny = v.y + v.vy * dt;
                double nz = v.z + v.vz * dt;

                BlockPos bpos = BlockPos.ofFloored(nx, ny - v.halfSize, nz);
                if (mc.world.isChunkLoaded(bpos.getX() >> 4, bpos.getZ() >> 4)) {
                    BlockState bs = mc.world.getBlockState(bpos);
                    if (bs.blocksMovement() || !bs.getFluidState().isEmpty()) {
                        if (Math.abs(v.vy) > 1.25 && v.bounces < 2) {
                            v.vy = -v.vy * 0.36;
                            v.vx *= 0.65;
                            v.vz *= 0.65;
                            v.bounces++;
                            v.y = bpos.getY() + 1.0 + v.halfSize + 0.004;
                        } else {
                            v.settled = true;
                            v.vx = 0;
                            v.vy = 0;
                            v.vz = 0;
                            v.y = bpos.getY() + 1.0 + v.halfSize + 0.002;
                        }
                    } else {
                        v.x = nx;
                        v.y = ny;
                        v.z = nz;
                    }
                } else {
                    v.x = nx;
                    v.y = ny;
                    v.z = nz;
                }

                v.pitch += v.rotPitch * dt;
                v.yaw += v.rotYaw * dt;
                v.roll += v.rotRoll * dt;
            } else {
                v.pitch = MathHelper.lerp(Math.min(1.0f, dt * 10.0f), v.pitch, 0.0f);
                v.roll = MathHelper.lerp(Math.min(1.0f, dt * 10.0f), v.roll, 0.0f);
            }

            float lifeRem = (v.maxAge - v.age) / 0.90f;
            float fade = MathHelper.clamp(lifeRem, 0.0f, 1.0f);
            int a = MathHelper.clamp(Math.round(v.baseOpacity * fade * 255.0f), 0, 255);
            if (a <= 3) continue;

            Quaternionf rot = new Quaternionf().rotationYXZ(v.yaw, v.pitch, v.roll);
            float sx = (float) (v.x - camPos.x);
            float sy = (float) (v.y - camPos.y);
            float sz = (float) (v.z - camPos.z);

            emitOrientedBox(voxelBuilder, sx, sy, sz, v.halfSize, v.halfSize, v.halfSize, rot, v.rgb, a);
            hasQuads = true;

            if (v.glow && v.age < 0.45f) {
                if (glowBuf == null) glowBuf = consumers.getBuffer(RenderLayers.lightning());
                float gFade = 1.0f - (v.age / 0.45f);
                int ga = MathHelper.clamp(Math.round(a * 0.40f * gFade), 0, 255);
                if (ga > 3) {
                    emitOrientedBox(glowBuf, sx, sy, sz, v.halfSize * 1.35f, v.halfSize * 1.35f, v.halfSize * 1.35f, rot, v.rgb, ga);
                }
            }
        }

        if (hasQuads) {
            BuiltBuffer built = voxelBuilder.endNullable();
            if (built != null) {
                MeshDrawUtil.draw(Pipelines.TOTEM_VOXEL, built);
            }
        } else {
            meshAllocator.reset();
        }
    }

    private void shatterIntoDebris(TotemInstance t) {
        float totalSpinDeg = 720.0f * (0.75f + 0.35f * t.spinSpeed);
        float yawDeg = t.startYaw + totalSpinDeg;
        Quaternionf finalRot = new Quaternionf().rotationYXZ(yawDeg * MathHelper.RADIANS_PER_DEGREE, 0.0f, 0.0f);

        int gridSize = t.template.gridSize;
        float voxelStep = (0.068f * 16.0f / gridSize) * t.scale;
        float halfSize = voxelStep * (gridSize > 16 ? 0.65f : 0.50f);
        double cx = t.origin.x;
        double cy = t.origin.y + 0.24f;
        double cz = t.origin.z;

        int stride = t.template.pixels.size() > 260 ? 2 : 1;
        int idx = 0;
        for (TemplatePixel px : t.template.pixels) {
            if ((idx++ % stride) != 0 && !px.isEye) continue;
            if (debris.size() >= MAX_VOXELS) {
                debris.removeFirst();
            }
            Vector3f local = new Vector3f(px.nx * voxelStep, px.ny * voxelStep, 0.0f).rotate(finalRot);
            Vector3f outward = new Vector3f(local.x, local.y * 0.65f, local.z);
            if (outward.lengthSquared() > 1.0e-5f) {
                outward.normalize();
            } else {
                outward.set(0.0f, 1.0f, 0.0f);
            }

            double burst = 1.35 + random.nextDouble() * 2.25;
            double vx = outward.x * burst + (random.nextDouble() - 0.5) * 1.25;
            double vy = Math.max(0.6, outward.y * burst * 0.9 + 1.15 + random.nextDouble() * 1.65);
            double vz = outward.z * burst + (random.nextDouble() - 0.5) * 1.25;

            int rgb = t.useTint ? blendColor(px.rgb, t.tintRgb, px.isEye ? 0.28f : 0.68f) : px.rgb;
            float maxAge = t.debrisLifetimeSec * (0.82f + random.nextFloat() * 0.36f);

            VoxelDebris piece = new VoxelDebris();
            piece.x = cx + local.x;
            piece.y = cy + local.y;
            piece.z = cz + local.z;
            piece.vx = vx;
            piece.vy = vy;
            piece.vz = vz;
            piece.halfSize = halfSize;
            piece.rgb = rgb;
            piece.baseOpacity = Math.max(0.55f, t.baseOpacity);
            piece.glow = t.glowEnabled && (px.isEye || random.nextFloat() < 0.24f);
            piece.maxAge = maxAge;
            piece.pitch = (random.nextFloat() - 0.5f) * 3.14f;
            piece.yaw = yawDeg * MathHelper.RADIANS_PER_DEGREE;
            piece.roll = (random.nextFloat() - 0.5f) * 3.14f;
            piece.rotPitch = (random.nextFloat() - 0.5f) * 10.0f;
            piece.rotYaw = (random.nextFloat() - 0.5f) * 10.0f;
            piece.rotRoll = (random.nextFloat() - 0.5f) * 10.0f;
            debris.add(piece);
        }
    }

    private TotemTemplate getOrLoadTemplate(MinecraftClient mc) {
        if (cachedTemplate != null && !cachedTemplate.pixels.isEmpty()) {
            return cachedTemplate;
        }
        TotemTemplate loaded = tryLoadFromResource(mc);
        if (loaded != null && !loaded.pixels.isEmpty()) {
            cachedTemplate = loaded;
            return cachedTemplate;
        }
        cachedTemplate = buildFallbackTemplate();
        return cachedTemplate;
    }

    private static TotemTemplate tryLoadFromResource(MinecraftClient mc) {
        try {
            Optional<Resource> res = mc.getResourceManager().getResource(TOTEM_TEXTURE);
            if (res.isEmpty()) return null;
            try (InputStream in = res.get().getInputStream(); NativeImage img = NativeImage.read(in)) {
                int w = img.getWidth();
                int h = img.getHeight();
                if (w <= 0 || h <= 0) return null;

                // Preserve native pixel resolution up to 32x32 so 1px borders on custom packs are never skipped
                int gridSize = Math.min(32, Math.max(16, Math.max(w, h)));
                if (w == 16 && h == 16) gridSize = 16;

                boolean[][] solid = new boolean[gridSize][gridSize];
                int[][] colors = new int[gridSize][gridSize];
                boolean[][] eyes = new boolean[gridSize][gridSize];

                for (int gy = 0; gy < gridSize; gy++) {
                    int y0 = gy * h / gridSize;
                    int y1 = Math.max(y0 + 1, (gy + 1) * h / gridSize);
                    for (int gx = 0; gx < gridSize; gx++) {
                        int x0 = gx * w / gridSize;
                        int x1 = Math.max(x0 + 1, (gx + 1) * w / gridSize);

                        int opaqueCount = 0;
                        int totalCount = 0;
                        int rSum = 0, gSum = 0, bSum = 0;
                        for (int sy = y0; sy < y1; sy++) {
                            for (int sx = x0; sx < x1; sx++) {
                                totalCount++;
                                int argb = img.getColorArgb(sx, sy);
                                int a = (argb >>> 24) & 0xFF;
                                if (a >= 40) {
                                    opaqueCount++;
                                    rSum += (argb >>> 16) & 0xFF;
                                    gSum += (argb >>> 8) & 0xFF;
                                    bSum += argb & 0xFF;
                                }
                            }
                        }
                        if (opaqueCount == 0 || opaqueCount * 4 < totalCount) continue;

                        int r = rSum / opaqueCount;
                        int g = gSum / opaqueCount;
                        int b = bSum / opaqueCount;
                        solid[gy][gx] = true;
                        colors[gy][gx] = (r << 16) | (g << 8) | b;
                        eyes[gy][gx] = g > r + 28 && g > b + 20;
                    }
                }
                return buildPixelsFromGrid(gridSize, solid, colors, eyes);
            }
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static TotemTemplate buildFallbackTemplate() {
        int gridSize = 16;
        boolean[][] solid = new boolean[gridSize][gridSize];
        int[][] colors = new int[gridSize][gridSize];
        boolean[][] eyes = new boolean[gridSize][gridSize];
        for (int gy = 0; gy < gridSize; gy++) {
            String row = FALLBACK_MAP[gy];
            for (int gx = 0; gx < gridSize; gx++) {
                char ch = row.charAt(gx);
                if (ch == '.') continue;
                solid[gy][gx] = true;
                eyes[gy][gx] = ch == 'E';
                colors[gy][gx] = switch (ch) {
                    case 'E' -> 0x2CE65A;
                    case 'Y' -> 0xFFF275;
                    default -> 0xE5AA2B;
                };
            }
        }
        return buildPixelsFromGrid(gridSize, solid, colors, eyes);
    }

    private static TotemTemplate buildPixelsFromGrid(int gridSize, boolean[][] solid, int[][] colors, boolean[][] eyes) {
        List<TemplatePixel> pixels = new ArrayList<>();
        float center = (gridSize - 1) * 0.5f;
        for (int gy = 0; gy < gridSize; gy++) {
            for (int gx = 0; gx < gridSize; gx++) {
                if (!solid[gy][gx]) continue;
                boolean hasUp = gy > 0 && solid[gy - 1][gx];
                boolean hasDown = gy < gridSize - 1 && solid[gy + 1][gx];
                boolean hasLeft = gx > 0 && solid[gy][gx - 1];
                boolean hasRight = gx < gridSize - 1 && solid[gy][gx + 1];
                pixels.add(new TemplatePixel(
                        gx - center,
                        center - gy,
                        colors[gy][gx],
                        eyes[gy][gx],
                        hasUp, hasDown, hasLeft, hasRight
                ));
            }
        }
        return new TotemTemplate(gridSize, pixels);
    }

    private static void emitStatueVoxel(VertexConsumer buf, float cx, float cy, float cz,
                                        float hx, float hy, float hz, Quaternionf rot, int rgb, int alpha,
                                        boolean drawTop, boolean drawBottom, boolean drawLeft, boolean drawRight) {
        int baseR = (rgb >>> 16) & 0xFF;
        int baseG = (rgb >>> 8) & 0xFF;
        int baseB = rgb & 0xFF;

        Vector3f p000 = new Vector3f(-hx, -hy, -hz).rotate(rot).add(cx, cy, cz);
        Vector3f p100 = new Vector3f( hx, -hy, -hz).rotate(rot).add(cx, cy, cz);
        Vector3f p110 = new Vector3f( hx,  hy, -hz).rotate(rot).add(cx, cy, cz);
        Vector3f p010 = new Vector3f(-hx,  hy, -hz).rotate(rot).add(cx, cy, cz);
        Vector3f p001 = new Vector3f(-hx, -hy,  hz).rotate(rot).add(cx, cy, cz);
        Vector3f p101 = new Vector3f( hx, -hy,  hz).rotate(rot).add(cx, cy, cz);
        Vector3f p111 = new Vector3f( hx,  hy,  hz).rotate(rot).add(cx, cy, cz);
        Vector3f p011 = new Vector3f(-hx,  hy,  hz).rotate(rot).add(cx, cy, cz);

        if (drawTop)    emitShadedQuad(buf, p011, p111, p110, p010, baseR, baseG, baseB, alpha, 1.04f);
        if (drawBottom) emitShadedQuad(buf, p000, p100, p101, p001, baseR, baseG, baseB, alpha, 0.72f);
        emitShadedQuad(buf, p001, p101, p111, p011, baseR, baseG, baseB, alpha, 0.98f);
        emitShadedQuad(buf, p100, p000, p010, p110, baseR, baseG, baseB, alpha, 0.94f);
        if (drawRight)  emitShadedQuad(buf, p101, p100, p110, p111, baseR, baseG, baseB, alpha, 0.84f);
        if (drawLeft)   emitShadedQuad(buf, p000, p001, p011, p010, baseR, baseG, baseB, alpha, 0.84f);
    }

    private static void emitOrientedBox(VertexConsumer buf, float cx, float cy, float cz,
                                        float hx, float hy, float hz, Quaternionf rot, int rgb, int alpha) {
        emitStatueVoxel(buf, cx, cy, cz, hx, hy, hz, rot, rgb, alpha, true, true, true, true);
    }

    private static void emitShadedQuad(VertexConsumer buf, Vector3f a, Vector3f b, Vector3f c, Vector3f d,
                                       int br, int bg, int bb, int alpha, float shade) {
        int r = MathHelper.clamp(Math.round(br * shade), 0, 255);
        int g = MathHelper.clamp(Math.round(bg * shade), 0, 255);
        int bl = MathHelper.clamp(Math.round(bb * shade), 0, 255);
        buf.vertex(a.x, a.y, a.z).color(r, g, bl, alpha);
        buf.vertex(b.x, b.y, b.z).color(r, g, bl, alpha);
        buf.vertex(c.x, c.y, c.z).color(r, g, bl, alpha);
        buf.vertex(d.x, d.y, d.z).color(r, g, bl, alpha);
    }

    private static int blendColor(int rgbA, int rgbB, float t) {
        int ar = (rgbA >>> 16) & 0xFF;
        int ag = (rgbA >>> 8) & 0xFF;
        int ab = rgbA & 0xFF;
        int br = (rgbB >>> 16) & 0xFF;
        int bg = (rgbB >>> 8) & 0xFF;
        int bb = rgbB & 0xFF;
        int r = MathHelper.clamp(Math.round(MathHelper.lerp(t, ar, br)), 0, 255);
        int g = MathHelper.clamp(Math.round(MathHelper.lerp(t, ag, bg)), 0, 255);
        int b = MathHelper.clamp(Math.round(MathHelper.lerp(t, ab, bb)), 0, 255);
        return (r << 16) | (g << 8) | b;
    }

    private static float easeOutBack(float t) {
        float c1 = 1.70158f;
        float c3 = c1 + 1.0f;
        float tm1 = t - 1.0f;
        return Math.max(0.0f, 1.0f + c3 * tm1 * tm1 * tm1 + c1 * tm1 * tm1);
    }

    private record TotemTemplate(int gridSize, List<TemplatePixel> pixels) {
    }

    private record TemplatePixel(float nx, float ny, int rgb, boolean isEye,
                                 boolean hasUp, boolean hasDown, boolean hasLeft, boolean hasRight) {
    }

    private static final class TotemInstance {
        Entity followEntity;
        final double yOffset;
        Vec3d origin;
        final float startYaw;
        final float scale;
        final float baseOpacity;
        final float spinSpeed;
        final float spinDuration;
        final float debrisLifetimeSec;
        final int tintRgb;
        final boolean useTint;
        final boolean glowEnabled;
        final TotemTemplate template;
        float age;

        TotemInstance(Entity followEntity, double yOffset, Vec3d origin, float startYaw, float scale, float baseOpacity, float spinSpeed, float spinDuration,
                      float debrisLifetimeSec, int tintRgb, boolean useTint, boolean glowEnabled, TotemTemplate template) {
            this.followEntity = followEntity;
            this.yOffset = yOffset;
            this.origin = origin;
            this.startYaw = startYaw;
            this.scale = scale;
            this.baseOpacity = baseOpacity;
            this.spinSpeed = spinSpeed;
            this.spinDuration = spinDuration;
            this.debrisLifetimeSec = debrisLifetimeSec;
            this.tintRgb = tintRgb;
            this.useTint = useTint;
            this.glowEnabled = glowEnabled;
            this.template = template;
        }
    }

    private static final class VoxelDebris {
        double x, y, z;
        double vx, vy, vz;
        float halfSize;
        int rgb;
        float baseOpacity;
        boolean glow;
        float age;
        float maxAge;
        int bounces;
        boolean settled;
        float pitch, yaw, roll;
        float rotPitch, rotYaw, rotRoll;
    }
}
