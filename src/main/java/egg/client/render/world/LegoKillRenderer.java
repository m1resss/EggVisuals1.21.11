package egg.client.render.world;

import com.mojang.blaze3d.vertex.VertexFormat.DrawMode;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.Pipelines;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.Model;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.state.BipedEntityRenderState;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.component.type.DyedColorComponent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.EndermanEntity;
import net.minecraft.entity.mob.SkeletonEntity;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

public final class LegoKillRenderer {
    private static final float MORPH_END_SEC = 0.84f;
    private static final float BREAK_AT_SEC = 2.20f;
    private static final float FADE_START_SEC = 3.65f;
    private static final float TOTAL_SEC = 4.15f;
    private static final int MAX_EFFECTS = 6;
    private static final int MAX_DEBRIS = 220;

    private static final int[] LEGO_TORSO_PALETTE = {
            0xFFD42424,
            0xFF1F6EE0,
            0xFF28A446,
            0xFFE8781C,
            0xFF2B2D36,
            0xFF009FC8,
            0xFF7D34B8
    };

    private static final int[] LEGO_LEG_PALETTE = {
            0xFF1B4596,
            0xFF242730,
            0xFF563922,
            0xFF3E444D,
            0xFF1D625C
    };

    private final KillModelPass modelPass;
    private final List<LegoEffect> effects = new ArrayList<>();
    private final List<SquareCubePiece> debris = new ArrayList<>();
    private final Random random = new Random();
    private BufferAllocator allocator;
    private ClientWorld lastWorld;
    private long lastFrameNanos;

    public LegoKillRenderer(KillModelPass modelPass) {
        this.modelPass = modelPass;
    }

    public boolean spawn(MinecraftClient client, Entity entity, Vec3d position, double height, double width,
                         EntityRenderState model, boolean playSound) {
        if (client == null || client.world == null || client.player == null) return false;
        ClientWorld world = client.world;
        if (lastWorld != world) {
            clear();
            lastWorld = world;
        }

        Vec3d origin = snapToFloor(client, world, position);
        float h = (float) MathHelper.clamp(height, 0.75, 2.8);
        float w = (float) MathHelper.clamp(width, 0.45, 1.5);
        float yaw = model instanceof LivingEntityRenderState living ? living.bodyYaw : (entity != null ? entity.getYaw() : 0.0f);
        LegoPalette palette = extractPalette(client, entity, model, origin);
        float cubeSize = MathHelper.clamp(h / 14.4f, 0.06f, 0.22f);
        List<TopStud> studs = captureTopStuds(client, entity, model, h, w, yaw, cubeSize, palette);

        if (effects.size() >= MAX_EFFECTS) {
            effects.removeFirst();
        }
        effects.add(new LegoEffect(world, origin, h, w, yaw, cubeSize, model, palette, studs, System.nanoTime()));

        if (playSound) {
            world.playSoundClient(origin.x, origin.y + h * 0.4, origin.z,
                    SoundEvents.BLOCK_BAMBOO_WOOD_PLACE, SoundCategory.PLAYERS, 0.55f, 1.55f, false);
        }
        return true;
    }

    public void render(MatrixStack matrices, Camera camera, float tickDelta, Vec3d camPos, boolean playSound) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.world == null) {
            clear();
            return;
        }
        if (lastWorld != client.world) {
            clear();
            lastWorld = client.world;
        }

        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f : Math.min((now - lastFrameNanos) / 1_000_000_000.0f, 0.05f);
        lastFrameNanos = now;

        Iterator<LegoEffect> it = effects.iterator();
        while (it.hasNext()) {
            LegoEffect effect = it.next();
            if (effect.world != client.world) {
                it.remove();
                continue;
            }
            float age = (now - effect.startedNanos) / 1_000_000_000.0f;
            if (!effect.torsoClicked && age >= 0.46f) {
                effect.torsoClicked = true;
                if (playSound) {
                    client.world.playSoundClient(effect.position.x, effect.position.y + effect.height * 0.55f, effect.position.z,
                            SoundEvents.BLOCK_BONE_BLOCK_PLACE, SoundCategory.PLAYERS, 0.45f, 1.65f, false);
                }
            }
            if (!effect.headClicked && age >= 0.78f) {
                effect.headClicked = true;
                if (playSound) {
                    client.world.playSoundClient(effect.position.x, effect.position.y + effect.height * 0.85f, effect.position.z,
                            SoundEvents.BLOCK_BAMBOO_WOOD_PLACE, SoundCategory.PLAYERS, 0.55f, 1.82f, false);
                }
            }
            if (!effect.shattered && age >= BREAK_AT_SEC) {
                effect.shattered = true;
                shatterIntoCubes(client, effect, playSound);
                it.remove();
            }
        }

        if (effects.isEmpty() && debris.isEmpty()) {
            return;
        }

        for (LegoEffect effect : effects) {
            float age = (now - effect.startedNanos) / 1_000_000_000.0f;
            if (effect.model != null) {
                float t = MathHelper.clamp(age / MORPH_END_SEC, 0.0f, 1.0f);
                float front = MathHelper.lerp(smooth(t), -0.08f, 1.28f);
                float opacity = smooth(MathHelper.clamp(age / 0.04f, 0.0f, 1.0f));
                float yawRad = (float) Math.toRadians(effect.yaw);
                modelPass.render(client, effect.model, effect.position, effect.height, matrices, camera, camPos,
                        Pipelines.LEGO_MORPH, front, t, age, opacity, effect.palette.torsoColor, yawRad);
            }
        }

        updateDebris(client, dt, playSound);

        if (allocator == null) {
            allocator = new BufferAllocator(131072);
        }
        try {
            BufferBuilder mesh = new BufferBuilder(allocator, DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR_NORMAL);
            for (LegoEffect effect : effects) {
                float age = (now - effect.startedNanos) / 1_000_000_000.0f;
                emitTopStuds(mesh, effect, age, camPos);
            }
            for (SquareCubePiece piece : debris) {
                float fade = 1.0f - smooth(MathHelper.clamp((piece.age - (FADE_START_SEC - BREAK_AT_SEC))
                        / (TOTAL_SEC - FADE_START_SEC), 0.0f, 1.0f));
                if (fade <= 0.01f) continue;
                emitSquareCubePiece(mesh, piece, fade, camPos);
            }
            var built = mesh.endNullable();
            if (built != null) {
                MeshDrawUtil.drawLabeled(Pipelines.LEGO_FIGURE, built, "Egg lego cubic bricks");
            }
        } finally {
            allocator.reset();
        }
    }

    private void emitTopStuds(BufferBuilder mesh, LegoEffect effect, float age, Vec3d camPos) {
        if (effect.studs.isEmpty()) return;
        float tMorph = MathHelper.clamp(age / MORPH_END_SEC, 0.0f, 1.0f);
        float front = MathHelper.lerp(smooth(tMorph), -0.08f, 1.28f);

        Vector3f basePos = new Vector3f(
                (float) (effect.position.x - camPos.x),
                (float) (effect.position.y - camPos.y),
                (float) (effect.position.z - camPos.z)
        );
        Quaternionf rot = new Quaternionf().rotationY((float) Math.toRadians(-effect.yaw));

        for (TopStud stud : effect.studs) {
            float hNorm = stud.y / Math.max(effect.height, 0.4f);
            float appear = smooth(MathHelper.clamp((front - (hNorm - 0.06f)) / 0.14f, 0.0f, 1.0f));
            if (appear <= 0.02f) continue;
            float pop = popScale(appear);
            emitStud(mesh, basePos, rot, stud.lx, stud.y - 0.004f, stud.lz,
                    stud.radius * pop, stud.height * pop, stud.color, appear);
        }
    }

    private void emitSquareCubePiece(BufferBuilder mesh, SquareCubePiece piece, float fade, Vec3d camPos) {
        Vector3f pos = new Vector3f(
                (float) (piece.x - camPos.x),
                (float) (piece.y - camPos.y),
                (float) (piece.z - camPos.z)
        );
        Quaternionf rot = new Quaternionf().rotationXYZ(piece.pitch, piece.yaw, piece.roll);
        float s = piece.size * MathHelper.clamp(fade * 1.45f, 0.0f, 1.0f);
        if (piece.twoByTwo) {
            float hw = s * 0.50f;
            float hh = s * 0.44f;
            emitChamferedBox(mesh, pos, rot, 0.0f, 0.0f, 0.0f, hw, hh, hw, s * 0.055f, piece.color, fade, 0.96f);
            float offset = hw * 0.50f;
            float studR = s * 0.165f;
            float studH = s * 0.115f;
            emitStud(mesh, pos, rot, -offset, hh, -offset, studR, studH, piece.color, fade);
            emitStud(mesh, pos, rot, offset, hh, -offset, studR, studH, piece.color, fade);
            emitStud(mesh, pos, rot, -offset, hh, offset, studR, studH, piece.color, fade);
            emitStud(mesh, pos, rot, offset, hh, offset, studR, studH, piece.color, fade);
        } else {
            float h = s * 0.50f;
            emitChamferedBox(mesh, pos, rot, 0.0f, 0.0f, 0.0f, h, h, h, s * 0.065f, piece.color, fade, 0.96f);
            emitStud(mesh, pos, rot, 0.0f, h, 0.0f, s * 0.31f, s * 0.18f, piece.color, fade);
        }
    }

    private void shatterIntoCubes(MinecraftClient client, LegoEffect effect, boolean playSound) {
        float h = effect.height;
        float w = effect.width;
        float yawRad = (float) Math.toRadians(-effect.yaw);
        Quaternionf rot = new Quaternionf().rotationY(yawRad);

        int count = 30;
        for (int i = 0; i < count; i++) {
            if (debris.size() >= MAX_DEBRIS) {
                debris.removeFirst();
            }
            float yFrac = 0.08f + random.nextFloat() * 0.88f;
            float lx;
            float lz;
            int col;
            if (yFrac > 0.74f) {
                lx = (random.nextFloat() - 0.5f) * w * 0.72f;
                lz = (random.nextFloat() - 0.5f) * w * 0.72f;
                col = effect.palette.headTopColor;
            } else if (yFrac > 0.40f) {
                lx = (random.nextFloat() - 0.5f) * w * 1.15f;
                lz = (random.nextFloat() - 0.5f) * w * 0.50f;
                col = Math.abs(lx) > w * 0.36f ? effect.palette.sleeveColor : effect.palette.torsoColor;
            } else {
                lx = (random.nextBoolean() ? 1.0f : -1.0f) * (0.04f + random.nextFloat() * w * 0.36f);
                lz = (random.nextFloat() - 0.5f) * w * 0.45f;
                col = effect.palette.legColor;
            }

            Vector3f worldOff = new Vector3f(lx, yFrac * h, lz).rotate(rot);
            double px = effect.position.x + worldOff.x;
            double py = effect.position.y + worldOff.y;
            double pz = effect.position.z + worldOff.z;

            double outAngle = Math.atan2(worldOff.z, worldOff.x) + (random.nextDouble() - 0.5) * 0.9;
            if (Math.abs(worldOff.x) + Math.abs(worldOff.z) < 0.04) {
                outAngle = random.nextDouble() * MathHelper.TAU;
            }
            float hSpeed = 1.25f + random.nextFloat() * 2.25f;
            float vx = (float) (Math.cos(outAngle) * hSpeed);
            float vz = (float) (Math.sin(outAngle) * hSpeed);
            float vy = 1.6f + yFrac * 2.6f + random.nextFloat() * 1.4f;

            boolean twoByTwo = (i % 4 == 0);
            float cubeSize = twoByTwo
                    ? effect.cubeSize * (1.55f + random.nextFloat() * 0.45f)
                    : effect.cubeSize * (1.00f + random.nextFloat() * 0.35f);

            debris.add(new SquareCubePiece(
                    effect.world, twoByTwo, px, py, pz,
                    vx, vy, vz,
                    random.nextFloat() * MathHelper.TAU,
                    random.nextFloat() * MathHelper.TAU,
                    random.nextFloat() * MathHelper.TAU,
                    (random.nextFloat() - 0.5f) * 10.5f,
                    (random.nextFloat() - 0.5f) * 10.5f,
                    (random.nextFloat() - 0.5f) * 10.5f,
                    cubeSize, col
            ));
        }

        if (playSound && client.world != null) {
            client.world.playSoundClient(effect.position.x, effect.position.y + h * 0.5, effect.position.z,
                    SoundEvents.BLOCK_BAMBOO_WOOD_BREAK, SoundCategory.PLAYERS, 0.72f, 1.42f, false);
            client.world.playSoundClient(effect.position.x, effect.position.y + h * 0.5, effect.position.z,
                    SoundEvents.BLOCK_DEEPSLATE_TILES_PLACE, SoundCategory.PLAYERS, 0.48f, 1.75f, false);
        }
    }

    private void updateDebris(MinecraftClient client, float dt, boolean playSound) {
        Iterator<SquareCubePiece> it = debris.iterator();
        while (it.hasNext()) {
            SquareCubePiece p = it.next();
            if (p.world != client.world) {
                it.remove();
                continue;
            }
            p.age += dt;
            if (p.age >= TOTAL_SEC - BREAK_AT_SEC) {
                it.remove();
                continue;
            }
            p.vy -= 14.8f * dt;
            double nextX = p.x + p.vx * dt;
            double nextY = p.y + p.vy * dt;
            double nextZ = p.z + p.vz * dt;

            double halfH = p.size * 0.48;
            var hit = client.world.raycast(new RaycastContext(
                    new Vec3d(p.x, p.y + 0.14, p.z),
                    new Vec3d(nextX, nextY - halfH, nextZ),
                    RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, client.player));
            if (hit.getType() == HitResult.Type.BLOCK && p.vy < 0.0f) {
                nextY = hit.getPos().y + halfH;
                if (Math.abs(p.vy) > 1.3f && playSound && !p.bouncedSound) {
                    p.bouncedSound = true;
                    client.world.playSoundClient(nextX, nextY, nextZ,
                            SoundEvents.BLOCK_BAMBOO_WOOD_STEP, SoundCategory.PLAYERS,
                            0.28f, 1.70f + random.nextFloat() * 0.25f, false);
                }
                p.vy = -p.vy * 0.38f;
                p.vx *= 0.68f;
                p.vz *= 0.68f;
                p.vPitch *= 0.55f;
                p.vYaw *= 0.55f;
                p.vRoll *= 0.55f;
                if (Math.abs(p.vy) < 0.42f) {
                    p.vy = 0.0f;
                    p.vx *= 0.80f;
                    p.vz *= 0.80f;
                }
            } else {
                p.vx *= 1.0f - 0.35f * dt;
                p.vz *= 1.0f - 0.35f * dt;
            }

            p.x = nextX;
            p.y = nextY;
            p.z = nextZ;
            p.pitch += p.vPitch * dt;
            p.yaw += p.vYaw * dt;
            p.roll += p.vRoll * dt;
        }
    }

    private List<TopStud> captureTopStuds(MinecraftClient client, Entity entity, EntityRenderState model,
                                          float height, float width, float yaw, float cubeSize, LegoPalette palette) {
        List<TopStud> out = new ArrayList<>();
        if (entity instanceof LivingEntity living) {
            List<CapturedQuad> quads = captureModelQuads(client, client.getEntityRenderDispatcher().getRenderer(living), living);
            if (!quads.isEmpty()) {
                float yawRad = (float) Math.toRadians(yaw);
                float cosYaw = MathHelper.cos(yawRad);
                float sinYaw = MathHelper.sin(yawRad);

                List<LocalFace> allBoxes = new ArrayList<>(quads.size());
                List<LocalFace> topFaces = new ArrayList<>();
                for (CapturedQuad q : quads) {
                    float minX = Float.POSITIVE_INFINITY, maxX = Float.NEGATIVE_INFINITY;
                    float minY = Float.POSITIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
                    float minZ = Float.POSITIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;
                    for (Vector3f v : q.v) {
                        float lx = v.x * cosYaw + v.z * sinYaw;
                        float lz = -v.x * sinYaw + v.z * cosYaw;
                        minX = Math.min(minX, lx);
                        maxX = Math.max(maxX, lx);
                        minY = Math.min(minY, v.y);
                        maxY = Math.max(maxY, v.y);
                        minZ = Math.min(minZ, lz);
                        maxZ = Math.max(maxZ, lz);
                    }
                    LocalFace lf = new LocalFace(minX, maxX, minY, maxY, minZ, maxZ);
                    allBoxes.add(lf);

                    Vector3f e1 = new Vector3f(q.v[1]).sub(q.v[0]);
                    Vector3f e2 = new Vector3f(q.v[2]).sub(q.v[0]);
                    Vector3f n = e1.cross(e2);
                    if (n.lengthSquared() > 1.0e-8f) {
                        n.normalize();
                        if (Math.abs(n.y) > 0.90f && (maxX - minX) > 0.08f && (maxZ - minZ) > 0.08f && (maxY - minY) < 0.05f) {
                            topFaces.add(lf);
                        }
                    }
                }

                float studR = cubeSize * 0.34f;
                float studH = cubeSize * 0.24f;
                float eps = cubeSize * 0.18f;
                for (LocalFace top : topFaces) {
                    float fy = (top.minY + top.maxY) * 0.5f;
                    if (fy < height * 0.45f) continue;

                    int ix0 = (int) Math.ceil((top.minX + cubeSize * 0.32f) / cubeSize - 0.5f);
                    int ix1 = (int) Math.floor((top.maxX - cubeSize * 0.32f) / cubeSize - 0.5f);
                    int iz0 = (int) Math.ceil((top.minZ + cubeSize * 0.32f) / cubeSize - 0.5f);
                    int iz1 = (int) Math.floor((top.maxZ - cubeSize * 0.32f) / cubeSize - 0.5f);

                    for (int ix = ix0; ix <= ix1; ix++) {
                        for (int iz = iz0; iz <= iz1; iz++) {
                            float cx = (ix + 0.5f) * cubeSize;
                            float cz = (iz + 0.5f) * cubeSize;
                            if (cx < top.minX + eps || cx > top.maxX - eps || cz < top.minZ + eps || cz > top.maxZ - eps) continue;

                            boolean occludedAbove = false;
                            for (LocalFace other : allBoxes) {
                                if (other.minY > fy + 0.05f
                                        && cx >= other.minX + 0.01f && cx <= other.maxX - 0.01f
                                        && cz >= other.minZ + 0.01f && cz <= other.maxZ - 0.01f) {
                                    occludedAbove = true;
                                    break;
                                }
                            }
                            if (occludedAbove) continue;

                            boolean duplicate = false;
                            for (TopStud existing : out) {
                                if (Math.abs(existing.lx - cx) < cubeSize * 0.4f
                                        && Math.abs(existing.lz - cz) < cubeSize * 0.4f
                                        && Math.abs(existing.y - fy) < 0.05f) {
                                    duplicate = true;
                                    break;
                                }
                            }
                            if (duplicate) continue;

                            int col = fy > height * 0.78f ? palette.headTopColor
                                    : (Math.abs(cx) > width * 0.35f ? palette.sleeveColor : palette.torsoColor);
                            out.add(new TopStud(cx, fy, cz, studR, studH, col));
                        }
                    }
                }
            }
        }

        if (out.isEmpty()) {
            float studR = cubeSize * 0.34f;
            float studH = cubeSize * 0.24f;
            float headY = model instanceof PlayerEntityRenderState ? height * 1.042f : height;
            float shoulderY = height * 0.78f;
            float hw = cubeSize * 1.5f;
            for (int ix = -2; ix <= 1; ix++) {
                for (int iz = -2; iz <= 1; iz++) {
                    float cx = (ix + 0.5f) * cubeSize;
                    float cz = (iz + 0.5f) * cubeSize;
                    if (Math.abs(cx) <= hw && Math.abs(cz) <= hw) {
                        out.add(new TopStud(cx, headY, cz, studR, studH, palette.headTopColor));
                    }
                }
            }
            for (float side : new float[]{-1.0f, 1.0f}) {
                float sx = side * (cubeSize * 2.5f);
                out.add(new TopStud(sx, shoulderY, -cubeSize * 0.5f, studR, studH, palette.sleeveColor));
                out.add(new TopStud(sx, shoulderY, cubeSize * 0.5f, studR, studH, palette.sleeveColor));
            }
        }
        return out;
    }

    private static <T extends Entity, S extends EntityRenderState> List<CapturedQuad> captureModelQuads(
            MinecraftClient client, EntityRenderer<? super T, S> renderer, T entity) {
        if (!(renderer instanceof LivingEntityRenderer<?, ?, ?> livingRenderer)) return List.of();
        S snapshot = renderer.createRenderState();
        renderer.updateRenderState(entity, snapshot, client.getRenderTickCounter().getTickProgress(false));
        if (!(snapshot instanceof LivingEntityRenderState state)) return List.of();

        state.deathTime = 0;
        state.hurt = false;
        state.flipUpsideDown = false;
        state.pitch = 0;
        state.limbSwingAmplitude = 0;
        if (state instanceof BipedEntityRenderState biped) {
            biped.leaningPitch = 0;
            biped.isGliding = false;
            biped.isSwimming = false;
            biped.isInSneakingPose = false;
            biped.hasVehicle = false;
        }
        if (state instanceof PlayerEntityRenderState player) {
            player.hatVisible = false;
            player.jacketVisible = false;
            player.leftPantsLegVisible = false;
            player.rightPantsLegVisible = false;
            player.leftSleeveVisible = false;
            player.rightSleeveVisible = false;
        }

        MatrixStack matrices = new MatrixStack();
        matrices.scale(state.baseScale, state.baseScale, state.baseScale);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180.0f - state.bodyYaw));
        matrices.scale(-1.0f, -1.0f, 1.0f);
        if (state instanceof PlayerEntityRenderState) {
            matrices.scale(0.9375f, 0.9375f, 0.9375f);
        }
        matrices.translate(0.0f, -1.501f, 0.0f);

        @SuppressWarnings("unchecked")
        Model<S> model = (Model<S>) livingRenderer.getModel();
        QuadCapture capture = new QuadCapture();
        model.setAngles(snapshot);
        model.render(matrices, capture, snapshot.light, OverlayTexture.DEFAULT_UV);
        return capture.quads;
    }

    private LegoPalette extractPalette(MinecraftClient client, Entity entity, EntityRenderState model, Vec3d origin) {
        int headTop = 0xFFD9AE7E;
        int seed = Math.abs((int) (Double.doubleToLongBits(origin.x) * 31 + Double.doubleToLongBits(origin.z) * 17));
        if (entity != null) {
            seed = entity.getUuid().hashCode();
        }
        int torso = LEGO_TORSO_PALETTE[Math.floorMod(seed, LEGO_TORSO_PALETTE.length)];
        int legs = LEGO_LEG_PALETTE[Math.floorMod(seed >>> 4, LEGO_LEG_PALETTE.length)];
        int sleeve = torso;

        if (entity instanceof ZombieEntity) {
            headTop = 0xFF288E36;
            torso = 0xFF009CE0;
            sleeve = 0xFF009CE0;
            legs = 0xFF4D299B;
        } else if (entity instanceof SkeletonEntity) {
            headTop = 0xFFEDE8D8;
            torso = 0xFFDAD5C8;
            sleeve = 0xFFDAD5C8;
            legs = 0xFFC7C2B6;
        } else if (entity instanceof CreeperEntity) {
            headTop = 0xFF2FA842;
            torso = 0xFF268E36;
            sleeve = 0xFF268E36;
            legs = 0xFF1F742B;
        } else if (entity instanceof EndermanEntity) {
            headTop = 0xFF1A1A20;
            torso = 0xFF14141A;
            sleeve = 0xFF14141A;
            legs = 0xFF101016;
        } else if (model instanceof PlayerEntityRenderState playerState && playerState.skinTextures != null && playerState.skinTextures.body() != null) {
            NativeImage skinImg = tryLoadImage(client, playerState.skinTextures.body().texturePath());
            if (skinImg != null) {
                try {
                    int sampledHeadTop = sampleAverageColor(skinImg, 40, 0, 47, 7);
                    if (sampledHeadTop == 0) sampledHeadTop = sampleAverageColor(skinImg, 8, 0, 15, 7);
                    int sampledTorso = sampleAverageColor(skinImg, 20, 20, 27, 31);
                    int sampledSleeve = sampleAverageColor(skinImg, 44, 20, 47, 31);
                    int sampledLegs = sampleAverageColor(skinImg, 4, 20, 7, 31);
                    if (sampledHeadTop != 0) headTop = toLegoPlasticColor(sampledHeadTop);
                    if (sampledTorso != 0) torso = toLegoPlasticColor(sampledTorso);
                    if (sampledSleeve != 0) sleeve = toLegoPlasticColor(sampledSleeve);
                    if (sampledLegs != 0) legs = toLegoPlasticColor(sampledLegs);
                } finally {
                    skinImg.close();
                }
            }
        }

        if (model instanceof BipedEntityRenderState biped) {
            int chestArmor = resolveArmorColor(biped.equippedChestStack);
            int legArmor = resolveArmorColor(biped.equippedLegsStack);
            int headArmor = resolveArmorColor(biped.equippedHeadStack);
            if (chestArmor != 0) {
                torso = chestArmor;
                sleeve = chestArmor;
            }
            if (legArmor != 0) {
                legs = legArmor;
            }
            if (headArmor != 0) {
                headTop = headArmor;
            }
        }

        return new LegoPalette(headTop, torso, sleeve, legs);
    }

    private static NativeImage tryLoadImage(MinecraftClient client, Identifier textureId) {
        if (textureId == null) return null;
        try {
            AbstractTexture tex = client.getTextureManager().getTexture(textureId);
            if (tex instanceof NativeImageBackedTexture backed && backed.getImage() != null) {
                NativeImage src = backed.getImage();
                NativeImage copy = new NativeImage(src.getWidth(), src.getHeight(), false);
                copy.copyFrom(src);
                return copy;
            }
        } catch (Throwable ignored) {}

        try {
            var res = client.getResourceManager().getResource(textureId);
            if (res.isPresent()) {
                try (InputStream is = res.get().getInputStream()) {
                    return NativeImage.read(is);
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static int sampleAverageColor(NativeImage img, int x0, int y0, int x1, int y1) {
        int w = img.getWidth();
        int h = img.getHeight();
        if (w < 64 || h < 32) return 0;
        long rSum = 0, gSum = 0, bSum = 0, count = 0;
        for (int y = y0; y <= Math.min(y1, h - 1); y++) {
            for (int x = x0; x <= Math.min(x1, w - 1); x++) {
                int argb = img.getColorArgb(x, y);
                int a = (argb >>> 24) & 0xFF;
                if (a < 128) continue;
                rSum += (argb >>> 16) & 0xFF;
                gSum += (argb >>> 8) & 0xFF;
                bSum += argb & 0xFF;
                count++;
            }
        }
        if (count == 0) return 0;
        int r = (int) (rSum / count);
        int g = (int) (gSum / count);
        int b = (int) (bSum / count);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static int resolveArmorColor(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 0;
        int dyed = DyedColorComponent.getColor(stack, -1);
        if (dyed != -1) {
            return toLegoPlasticColor(0xFF000000 | dyed);
        }
        String path = Registries.ITEM.getId(stack.getItem()).getPath();
        if (path.contains("diamond")) return 0xFF1AA7E8;
        if (path.contains("netherite")) return 0xFF2B2933;
        if (path.contains("golden")) return 0xFFF4B624;
        if (path.contains("iron")) return 0xFFCDD3DA;
        if (path.contains("chainmail")) return 0xFF8C949E;
        if (path.contains("copper")) return 0xFFD96D36;
        if (path.contains("turtle")) return 0xFF2FA346;
        if (path.contains("leather")) return 0xFF8C532A;
        return 0;
    }

    private static int toLegoPlasticColor(int argb) {
        float r = ((argb >>> 16) & 0xFF) / 255.0f;
        float g = ((argb >>> 8) & 0xFF) / 255.0f;
        float b = (argb & 0xFF) / 255.0f;
        float luma = r * 0.299f + g * 0.587f + b * 0.114f;
        r = MathHelper.clamp(luma + (r - luma) * 1.24f, 0.06f, 0.96f);
        g = MathHelper.clamp(luma + (g - luma) * 1.24f, 0.06f, 0.96f);
        b = MathHelper.clamp(luma + (b - luma) * 1.24f, 0.06f, 0.96f);
        return 0xFF000000 | ((int) (r * 255.0f) << 16) | ((int) (g * 255.0f) << 8) | (int) (b * 255.0f);
    }

    private void emitStud(BufferBuilder mesh, Vector3f origin, Quaternionf rot, float cx, float baseY, float cz,
                          float radius, float height, int color, float alpha) {
        int segs = 16;
        float bevel = Math.min(height * 0.24f, radius * 0.14f);
        emitCylinderY(mesh, origin, rot, cx, baseY, baseY + height - bevel, cz, radius, radius, segs, color, alpha);
        emitCylinderY(mesh, origin, rot, cx, baseY + height - bevel, baseY + height, cz, radius, radius - bevel * 0.85f, segs, color, alpha);

        float topY = baseY + height;
        float rTop = radius - bevel * 0.85f;
        Vector3f upN = rotateVec(rot, 0.0f, 1.0f, 0.0f);
        for (int i = 0; i < segs; i++) {
            float a0 = (float) (i * Math.PI * 2.0 / segs);
            float a1 = (float) ((i + 1) * Math.PI * 2.0 / segs);
            float c0 = MathHelper.cos(a0);
            float s0 = MathHelper.sin(a0);
            float c1 = MathHelper.cos(a1);
            float s1 = MathHelper.sin(a1);

            Vector3f p0 = rotateVec(rot, cx, topY, cz).add(origin);
            Vector3f p1 = rotateVec(rot, cx + c0 * rTop, topY, cz + s0 * rTop).add(origin);
            Vector3f p2 = rotateVec(rot, cx + c1 * rTop, topY, cz + s1 * rTop).add(origin);

            addQuad(mesh, p0, p1, p2, p0,
                    2.5f, 2.5f,
                    2.5f + c0 * 0.49f, 2.5f + s0 * 0.49f,
                    2.5f + c1 * 0.49f, 2.5f + s1 * 0.49f,
                    2.5f, 2.5f,
                    upN, upN, upN, upN, color, alpha);
        }
    }

    private void emitCylinderY(BufferBuilder mesh, Vector3f origin, Quaternionf rot,
                               float cx, float y0, float y1, float cz, float r0, float r1, int segs,
                               int color, float alpha) {
        float slopeY = (r0 - r1) / Math.max(0.001f, y1 - y0);
        for (int i = 0; i < segs; i++) {
            float a0 = (float) (i * Math.PI * 2.0 / segs);
            float a1 = (float) ((i + 1) * Math.PI * 2.0 / segs);
            float sx0 = MathHelper.sin(a0);
            float sz0 = MathHelper.cos(a0);
            float sx1 = MathHelper.sin(a1);
            float sz1 = MathHelper.cos(a1);

            Vector3f n0 = rotateVec(rot, sx0, slopeY, sz0).normalize();
            Vector3f n1 = rotateVec(rot, sx1, slopeY, sz1).normalize();

            Vector3f p00 = rotateVec(rot, cx + sx0 * r0, y0, cz + sz0 * r0).add(origin);
            Vector3f p01 = rotateVec(rot, cx + sx1 * r0, y0, cz + sz1 * r0).add(origin);
            Vector3f p11 = rotateVec(rot, cx + sx1 * r1, y1, cz + sz1 * r1).add(origin);
            Vector3f p10 = rotateVec(rot, cx + sx0 * r1, y1, cz + sz0 * r1).add(origin);

            addQuad(mesh, p00, p01, p11, p10,
                    -1.0f, 0.96f, -1.0f, 0.96f, -1.0f, 0.98f, -1.0f, 0.98f,
                    n0, n1, n1, n0, color, alpha);
        }
    }

    private void emitChamferedBox(BufferBuilder mesh, Vector3f origin, Quaternionf rot,
                                  float cx, float cy, float cz, float hw, float hh, float hd, float b,
                                  int color, float alpha, float ao) {
        float x0 = cx - hw, x1 = cx + hw;
        float y0 = cy - hh, y1 = cy + hh;
        float z0 = cz - hd, z1 = cz + hd;
        float ix0 = x0 + b, ix1 = x1 - b;
        float iy0 = y0 + b, iy1 = y1 - b;
        float iz0 = z0 + b, iz1 = z1 - b;

        emitBoxFace(mesh, origin, rot, ix0, iy0, z1, ix1, iy0, z1, ix1, iy1, z1, ix0, iy1, z1, 0, 0, 1, color, alpha, ao);
        emitBoxFace(mesh, origin, rot, ix1, iy0, z0, ix0, iy0, z0, ix0, iy1, z0, ix1, iy1, z0, 0, 0, -1, color, alpha, ao);
        emitBoxFace(mesh, origin, rot, x1, iy0, iz1, x1, iy0, iz0, x1, iy1, iz0, x1, iy1, iz1, 1, 0, 0, color, alpha, ao);
        emitBoxFace(mesh, origin, rot, x0, iy0, iz0, x0, iy0, iz1, x0, iy1, iz1, x0, iy1, iz0, -1, 0, 0, color, alpha, ao);
        emitBoxFace(mesh, origin, rot, ix0, y1, iz1, ix1, y1, iz1, ix1, y1, iz0, ix0, y1, iz0, 0, 1, 0, color, alpha, Math.min(1.0f, ao + 0.05f));
        emitBoxFace(mesh, origin, rot, ix0, y0, iz0, ix1, y0, iz0, ix1, y0, iz1, ix0, y0, iz1, 0, -1, 0, color, alpha, ao * 0.80f);

        float sq = 0.70710677f;
        emitBoxFace(mesh, origin, rot, ix0, y1, iz1, ix0, iy1, z1, ix1, iy1, z1, ix1, y1, iz1, 0, sq, sq, color, alpha, ao);
        emitBoxFace(mesh, origin, rot, ix1, y1, iz0, ix1, iy1, z0, ix0, iy1, z0, ix0, y1, iz0, 0, sq, -sq, color, alpha, ao);
        emitBoxFace(mesh, origin, rot, ix1, y1, iz1, x1, iy1, iz1, x1, iy1, iz0, ix1, y1, iz0, sq, sq, 0, color, alpha, ao);
        emitBoxFace(mesh, origin, rot, ix0, y1, iz0, x0, iy1, iz0, x0, iy1, iz1, ix0, y1, iz1, -sq, sq, 0, color, alpha, ao);

        emitBoxFace(mesh, origin, rot, ix0, iy0, z1, ix0, y0, iz1, ix1, y0, iz1, ix1, iy0, z1, 0, -sq, sq, color, alpha, ao * 0.85f);
        emitBoxFace(mesh, origin, rot, ix1, iy0, z0, ix1, y0, iz0, ix0, y0, iz0, ix0, iy0, z0, 0, -sq, -sq, color, alpha, ao * 0.85f);
        emitBoxFace(mesh, origin, rot, x1, iy0, iz1, ix1, y0, iz1, ix1, y0, iz0, x1, iy0, iz0, sq, -sq, 0, color, alpha, ao * 0.85f);
        emitBoxFace(mesh, origin, rot, x0, iy0, iz0, ix0, y0, iz0, ix0, y0, iz1, x0, iy0, iz1, -sq, -sq, 0, color, alpha, ao * 0.85f);

        emitBoxFace(mesh, origin, rot, ix1, iy0, z1, x1, iy0, iz1, x1, iy1, iz1, ix1, iy1, z1, sq, 0, sq, color, alpha, ao);
        emitBoxFace(mesh, origin, rot, x0, iy0, iz1, ix0, iy0, z1, ix0, iy1, z1, x0, iy1, iz1, -sq, 0, sq, color, alpha, ao);
        emitBoxFace(mesh, origin, rot, x1, iy0, iz0, ix1, iy0, z0, ix1, iy1, z0, x1, iy1, iz0, sq, 0, -sq, color, alpha, ao);
        emitBoxFace(mesh, origin, rot, ix0, iy0, z0, x0, iy0, iz0, x0, iy1, iz0, ix0, iy1, z0, -sq, 0, -sq, color, alpha, ao);
    }

    private void emitBoxFace(BufferBuilder mesh, Vector3f origin, Quaternionf rot,
                             float x0, float y0, float z0, float x1, float y1, float z1,
                             float x2, float y2, float z2, float x3, float y3, float z3,
                             float nx, float ny, float nz, int color, float alpha, float ao) {
        Vector3f p0 = rotateVec(rot, x0, y0, z0).add(origin);
        Vector3f p1 = rotateVec(rot, x1, y1, z1).add(origin);
        Vector3f p2 = rotateVec(rot, x2, y2, z2).add(origin);
        Vector3f p3 = rotateVec(rot, x3, y3, z3).add(origin);
        Vector3f n = rotateVec(rot, nx, ny, nz).normalize();
        addQuad(mesh, p0, p1, p2, p3, -1.0f, ao, -1.0f, ao, -1.0f, ao, -1.0f, ao, n, n, n, n, color, alpha);
    }

    private static float popScale(float t) {
        if (t <= 0.0f) return 0.0f;
        if (t >= 1.0f) return 1.0f;
        float inv = 1.0f - t;
        return 0.40f + 0.60f * (1.0f - inv * inv * inv) + (float) Math.sin(t * Math.PI) * 0.08f;
    }

    private static float smooth(float t) {
        t = MathHelper.clamp(t, 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }

    private Vec3d snapToFloor(MinecraftClient client, ClientWorld world, Vec3d position) {
        Vec3d start = position.add(0.0, 0.32, 0.0);
        var hit = world.raycast(new RaycastContext(start, position.add(0.0, -0.75, 0.0),
                RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, client.player));
        if (hit.getType() == HitResult.Type.BLOCK) {
            return new Vec3d(position.x, hit.getPos().y, position.z);
        }
        return position;
    }

    private static Vector3f rotateVec(Quaternionf rot, float x, float y, float z) {
        return new Vector3f(x, y, z).rotate(rot);
    }

    private static void addQuad(BufferBuilder mesh,
                                Vector3f p0, Vector3f p1, Vector3f p2, Vector3f p3,
                                float u0, float v0, float u1, float v1,
                                float u2, float v2, float u3, float v3,
                                Vector3f n0, Vector3f n1, Vector3f n2, Vector3f n3,
                                int argb, float alpha) {
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        int a = MathHelper.clamp((int) (((argb >>> 24) & 0xFF) * alpha), 0, 255);
        if (a <= 1) return;

        Vector3f e1 = new Vector3f(p1).sub(p0);
        Vector3f e2 = new Vector3f(p2).sub(p0);
        Vector3f cross = e1.cross(e2);
        Vector3f avgN = new Vector3f(n0).add(n1).add(n2).add(n3);
        if (cross.dot(avgN) < 0.0f) {
            emitVertex(mesh, p0, u0, v0, r, g, b, a, n0);
            emitVertex(mesh, p3, u3, v3, r, g, b, a, n3);
            emitVertex(mesh, p2, u2, v2, r, g, b, a, n2);
            emitVertex(mesh, p1, u1, v1, r, g, b, a, n1);
        } else {
            emitVertex(mesh, p0, u0, v0, r, g, b, a, n0);
            emitVertex(mesh, p1, u1, v1, r, g, b, a, n1);
            emitVertex(mesh, p2, u2, v2, r, g, b, a, n2);
            emitVertex(mesh, p3, u3, v3, r, g, b, a, n3);
        }
    }

    private static void emitVertex(BufferBuilder mesh, Vector3f p, float u, float v,
                                   int r, int g, int b, int a, Vector3f n) {
        mesh.vertex(p.x, p.y, p.z).texture(u, v).color(r, g, b, a).normal(n.x, n.y, n.z);
    }

    public void clear() {
        effects.clear();
        debris.clear();
        if (allocator != null) {
            allocator.close();
            allocator = null;
        }
        lastFrameNanos = 0L;
    }

    private record CapturedQuad(Vector3f[] v) {}
    private record LocalFace(float minX, float maxX, float minY, float maxY, float minZ, float maxZ) {}
    private record TopStud(float lx, float y, float lz, float radius, float height, int color) {}
    private record LegoPalette(int headTopColor, int torsoColor, int sleeveColor, int legColor) {}

    private static final class QuadCapture implements VertexConsumer {
        private final List<CapturedQuad> quads = new ArrayList<>();
        private Vector3f[] cur = new Vector3f[4];
        private int count;

        @Override
        public VertexConsumer vertex(float x, float y, float z) {
            cur[count++] = new Vector3f(x, y, z);
            if (count == 4) {
                quads.add(new CapturedQuad(cur));
                cur = new Vector3f[4];
                count = 0;
            }
            return this;
        }

        @Override public VertexConsumer color(int red, int green, int blue, int alpha) { return this; }
        @Override public VertexConsumer color(int argb) { return this; }
        @Override public VertexConsumer texture(float u, float v) { return this; }
        @Override public VertexConsumer overlay(int u, int v) { return this; }
        @Override public VertexConsumer light(int u, int v) { return this; }
        @Override public VertexConsumer normal(float x, float y, float z) { return this; }
        @Override public VertexConsumer lineWidth(float width) { return this; }
    }

    private static final class LegoEffect {
        final ClientWorld world;
        final Vec3d position;
        final float height;
        final float width;
        final float yaw;
        final float cubeSize;
        final EntityRenderState model;
        final LegoPalette palette;
        final List<TopStud> studs;
        final long startedNanos;
        boolean torsoClicked;
        boolean headClicked;
        boolean shattered;

        LegoEffect(ClientWorld world, Vec3d position, float height, float width, float yaw, float cubeSize,
                   EntityRenderState model, LegoPalette palette, List<TopStud> studs, long startedNanos) {
            this.world = world;
            this.position = position;
            this.height = height;
            this.width = width;
            this.yaw = yaw;
            this.cubeSize = cubeSize;
            this.model = model;
            this.palette = palette;
            this.studs = studs;
            this.startedNanos = startedNanos;
        }
    }

    private static final class SquareCubePiece {
        final ClientWorld world;
        final boolean twoByTwo;
        double x, y, z;
        float vx, vy, vz;
        float pitch, yaw, roll;
        float vPitch, vYaw, vRoll;
        final float size;
        final int color;
        float age;
        boolean bouncedSound;

        SquareCubePiece(ClientWorld world, boolean twoByTwo, double x, double y, double z,
                        float vx, float vy, float vz, float pitch, float yaw, float roll,
                        float vPitch, float vYaw, float vRoll, float size, int color) {
            this.world = world;
            this.twoByTwo = twoByTwo;
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.pitch = pitch;
            this.yaw = yaw;
            this.roll = roll;
            this.vPitch = vPitch;
            this.vYaw = vYaw;
            this.vRoll = vRoll;
            this.size = size;
            this.color = color;
        }
    }
}
