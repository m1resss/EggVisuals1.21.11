package egg.client.module.render;

import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ColorSetting;
import egg.client.module.setting.ModeSetting;
import egg.client.module.setting.SliderSetting;
import egg.client.render.world.FireflyHitParticles;
import egg.client.render.world.MetalShavingHitParticles;
import egg.client.ui.theme.Theme;
import egg.client.util.EntityUtil;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.Random;

public class HitParticles extends Module {

    private static HitParticles instance;
    private static final String GLASS = "Стекло";
    private static final String FIREFLIES = "Светлячки";
    private static final String SHAVINGS = "Стружка";
    private static final String DRIFT = "Парение";
    private static final String BURST = "Разлёт";
    private static final String FALL = "Падение";

    private final ModeSetting style = new ModeSetting("Стиль", GLASS, "Вид частиц при ударе", GLASS, FIREFLIES, SHAVINGS);
    private final ModeSetting physics = new ModeSetting("Физика", DRIFT, "Движение светлячков", DRIFT, BURST, FALL);
    private final BooleanSetting normalHits = new BooleanSetting("Обычные удары", true, "Создавать частицы и при обычных ударах");
    private final SliderSetting amount = new SliderSetting("Количество", 1.0, 0.2, 3.0, 0.1, "Множитель количества частиц");
    private final SliderSetting size = new SliderSetting("Размер", 0.18, 0.05, 0.50, 0.01, "Размер частиц");
    private final SliderSetting speed = new SliderSetting("Скорость", 4.5, 1.0, 10.0, 0.1, "Скорость движения частиц");
    private final SliderSetting lifetime = new SliderSetting("Время жизни", 1.2, 0.3, 3.0, 0.1, "Время жизни частиц");
    private final BooleanSetting bounce = new BooleanSetting("Отскок", true, "Отскок осколков стекла от блоков");
    private final BooleanSetting syncColor = new BooleanSetting("Синхр. цвета", true, "Использовать цвет темы клиента");
    private final ColorSetting color = new ColorSetting("Цвет стекла", 0xFF88DDFF, "Цвет осколков стекла");
    private final ColorSetting fireflyColor = new ColorSetting("Цвет светлячков", 0xFFF4DC78, "Цвет свечения светлячков");
    private final BooleanSetting sparkle = new BooleanSetting("Блики", true, "Блики и отблески на гранях");

    private final List<GlassShard> particles = new ArrayList<>();
    private final FireflyHitParticles fireflies = new FireflyHitParticles();
    private final MetalShavingHitParticles shavings = new MetalShavingHitParticles();
    private final Random random = new Random();
    private long lastFrameNanos = 0L;

    public HitParticles() {
        super("HitParticles", "Создаёт частицы при ударе по существу", Category.ESP);
        instance = this;
        physics.setVisible(() -> style.is(FIREFLIES));
        bounce.setVisible(() -> style.is(GLASS));
        sparkle.setVisible(() -> style.is(GLASS));
        color.setVisible(() -> style.is(GLASS) && !syncColor.get());
        fireflyColor.setVisible(() -> style.is(FIREFLIES) && !syncColor.get());
        addSettings(style, physics, normalHits, amount, size, speed, lifetime, bounce, syncColor, color, fireflyColor, sparkle);
    }

    public static HitParticles getInstance() {
        return instance;
    }

    public void onAttack(PlayerEntity player, Entity target) {
        if (!isEnabled() || target == null || !(target instanceof LivingEntity) || EntityUtil.isNakedInvisible(target)) return;

        boolean isCrit = isCriticalHit(player, target);
        if (!isCrit && !normalHits.isEnabled()) {
            return;
        }

        spawnBurst(player, target, isCrit);
    }

    public static boolean isCriticalHit(PlayerEntity player, Entity target) {
        return target instanceof LivingEntity
                && player.getAttackCooldownProgress(0.5f) > 0.9f
                && player.fallDistance > 0.0
                && !player.isOnGround()
                && !player.isClimbing()
                && !player.isTouchingWater()
                && !player.hasStatusEffect(StatusEffects.BLINDNESS)
                && !player.hasVehicle()
                && !player.isSprinting();
    }

    public static Vec3d getHitPosition(PlayerEntity player, Entity target) {
        Vec3d eyePos = player.getEyePos();
        Vec3d look = player.getRotationVec(1.0f);
        Vec3d reachEnd = eyePos.add(look.multiply(8.0));
        Box box = target.getBoundingBox().expand(0.08);
        Optional<Vec3d> hitOpt = box.raycast(eyePos, reachEnd);
        return hitOpt.orElseGet(() -> new Vec3d(target.getX(), target.getY() + target.getHeight() * 0.6, target.getZ()));
    }

    public void spawnBurst(PlayerEntity player, Entity target, boolean isCrit) {
        Vec3d origin = getHitPosition(player, target);
        Vec3d look = player.getRotationVec(1.0f).normalize();

        if (style.is(SHAVINGS)) {
            int count = Math.clamp(Math.round((isCrit ? 9 : 6) * amount.getValueFloat()), 2, 27);
            int tint = syncColor.get() ? Theme.getAccent() : 0xFFBBC4D0;
            shavings.spawn(MinecraftClient.getInstance().world, origin, look, isCrit, count,
                    speed.getValueFloat(), size.getValueFloat(), lifetime.getValueFloat(), tint, random);
            return;
        }

        if (style.is(FIREFLIES)) {
            FireflyHitParticles.Motion motion = switch (physics.get()) {
                case BURST -> FireflyHitParticles.Motion.BURST;
                case FALL -> FireflyHitParticles.Motion.FALL;
                default -> FireflyHitParticles.Motion.DRIFT;
            };
            int count = Math.clamp(Math.round((isCrit ? 21 : 13) * amount.getValueFloat()), 3, 72);
            int tint = syncColor.get() ? Theme.getAccent() : fireflyColor.get();
            fireflies.spawn(MinecraftClient.getInstance().world, origin.subtract(look.multiply(0.10)), motion, count,
                    speed.getValueFloat(), size.getValueFloat(), lifetime.getValueFloat(), tint, random);
            return;
        }

        Vec3d knockbackDir = new Vec3d(target.getX() - player.getX(), 0.0, target.getZ() - player.getZ());
        Vec3d kbHoriz = new Vec3d(knockbackDir.x, 0.0, knockbackDir.z);
        if (kbHoriz.lengthSquared() > 0.0001) {
            kbHoriz = kbHoriz.normalize();
        } else {
            kbHoriz = new Vec3d(look.x, 0.0, look.z);
            if (kbHoriz.lengthSquared() > 0.0001) {
                kbHoriz = kbHoriz.normalize();
            } else {
                kbHoriz = new Vec3d(0.0, 0.0, 1.0);
            }
        }

        Vec3d up = new Vec3d(0.0, 1.0, 0.0);
        Vec3d right = kbHoriz.crossProduct(up).normalize();

        double tw = target.getWidth() * 0.45;
        double th = target.getHeight() * 0.35;

        int baseCount = isCrit ? 36 : 20;
        int count = Math.clamp(Math.round(baseCount * (float) amount.get()), 4, 128);
        float baseSpeed = (float) speed.get() * (isCrit ? 1.30f : 1.0f);
        float baseSize = (float) size.get() * (isCrit ? 1.15f : 1.0f);
        float baseLife = (float) lifetime.get();

        int tint = syncColor.isEnabled() ? Theme.getAccent() : color.get();

        for (int i = 0; i < count; i++) {
            double px = origin.x + (random.nextDouble() - 0.5) * tw * 2.0;
            double py = origin.y + (random.nextDouble() - 0.5) * th * 2.0;
            double pz = origin.z + (random.nextDouble() - 0.5) * tw * 2.0;

            boolean isRight = (i % 2 == 0);
            float sideSign = isRight ? 1.0f : -1.0f;

            float fwdMul = 0.50f + 1.20f * random.nextFloat();
            float sideMul = (0.35f + 1.40f * random.nextFloat()) * sideSign;
            float upMul = -0.10f + 0.90f * random.nextFloat();

            float speedMul = baseSpeed * (0.50f + 0.85f * random.nextFloat());

            double vx = (kbHoriz.x * fwdMul + right.x * sideMul) * speedMul;
            double vy = upMul * speedMul + 0.8;
            double vz = (kbHoriz.z * fwdMul + right.z * sideMul) * speedMul;

            int shapeType = random.nextInt(4);
            float shardSize = baseSize * (0.65f + 0.65f * random.nextFloat());
            float shardLife = baseLife * (0.70f + 0.60f * random.nextFloat());

            float pitch = random.nextFloat() * 360.0f;
            float yaw = random.nextFloat() * 360.0f;
            float roll = random.nextFloat() * 360.0f;

            float rotPitch = (random.nextFloat() - 0.5f) * 750.0f;
            float rotYaw = (random.nextFloat() - 0.5f) * 750.0f;
            float rotRoll = (random.nextFloat() - 0.5f) * 750.0f;

            particles.add(new GlassShard(
                    px, py, pz,
                    vx, vy, vz,
                    pitch, yaw, roll,
                    rotPitch, rotYaw, rotRoll,
                    shardSize, shardLife, shapeType, tint
            ));
        }

        while (particles.size() > 300) {
            particles.remove(0);
        }
    }

    public void render(VertexConsumerProvider immediate, Vec3d camPos) {
        if (!isEnabled()) {
            if (!particles.isEmpty()) particles.clear();
            return;
        }

        long now = System.nanoTime();
        if (lastFrameNanos == 0L) {
            lastFrameNanos = now;
            return;
        }
        float dt = (float) ((now - lastFrameNanos) / 1_000_000_000.0);
        lastFrameNanos = now;
        if (dt > 0.05f) dt = 0.05f;

        MinecraftClient mc = MinecraftClient.getInstance();
        fireflies.render(mc.world, mc.gameRenderer.getCamera(), camPos, dt);
        shavings.render(mc.world, immediate, camPos, dt);
        boolean doBounce = bounce.isEnabled() && mc.world != null;

        Iterator<GlassShard> it = particles.iterator();
        while (it.hasNext()) {
            GlassShard p = it.next();
            p.age += dt;
            if (p.age >= p.life) {
                it.remove();
                continue;
            }

            p.vy -= 9.8f * dt;
            float drag = (float) Math.exp(-1.4f * dt);
            p.vx *= drag;
            p.vy *= drag;
            p.vz *= drag;

            p.pitch += p.rotPitch * dt;
            p.yaw += p.rotYaw * dt;
            p.roll += p.rotRoll * dt;

            double nextX = p.x + p.vx * dt;
            double nextY = p.y + p.vy * dt;
            double nextZ = p.z + p.vz * dt;

            if (doBounce) {
                BlockPos bp = BlockPos.ofFloored(nextX, nextY, nextZ);
                BlockState bs = mc.world.getBlockState(bp);
                if (!bs.isAir() && bs.isSolidBlock(mc.world, bp)) {
                    p.vy = -p.vy * 0.42;
                    p.vx *= 0.65;
                    p.vz *= 0.65;
                    p.rotPitch *= 0.6f;
                    p.rotYaw *= 0.6f;
                    p.rotRoll *= 0.6f;
                    nextY = p.y;
                }
            }

            p.x = nextX;
            p.y = nextY;
            p.z = nextZ;
        }

        if (particles.isEmpty()) return;

        VertexConsumer quadBuffer = immediate.getBuffer(RenderLayers.debugQuads());
        Vector3f lightDir = new Vector3f(0.35f, 0.90f, 0.25f).normalize();

        for (GlassShard p : particles) {
            float fadeProgress = 1.0f - (p.age / p.life);
            float alpha = MathHelper.clamp(fadeProgress * 1.5f, 0.0f, 1.0f);
            if (alpha <= 0.01f) continue;

            Quaternionf rot = new Quaternionf()
                    .rotationYXZ((float) Math.toRadians(p.yaw),
                                 (float) Math.toRadians(p.pitch),
                                 (float) Math.toRadians(p.roll));

            renderShard3D(quadBuffer, p, rot, camPos, lightDir, alpha);
        }

        if (sparkle.isEnabled()) {
            VertexConsumer glintBuffer = immediate.getBuffer(RenderLayers.lightning());
            for (GlassShard p : particles) {
                float fadeProgress = 1.0f - (p.age / p.life);
                float alpha = MathHelper.clamp(fadeProgress * 1.5f, 0.0f, 1.0f);
                if (alpha <= 0.05f) continue;

                Vector3f toCam = new Vector3f((float) (camPos.x - p.x), (float) (camPos.y - p.y), (float) (camPos.z - p.z)).normalize();
                Quaternionf rot = new Quaternionf()
                        .rotationYXZ((float) Math.toRadians(p.yaw),
                                     (float) Math.toRadians(p.pitch),
                                     (float) Math.toRadians(p.roll));
                Vector3f frontNormal = new Vector3f(0.0f, 0.0f, 1.0f).rotate(rot);

                float alignment = Math.abs(frontNormal.dot(toCam));
                if (alignment > 0.88f) {
                    float glintPower = (alignment - 0.88f) / 0.12f;
                    int glintAlpha = (int) (220.0f * alpha * glintPower);
                    renderGlintSparkle(glintBuffer, p, camPos, glintAlpha);
                }
            }
        }
    }

    private void renderShard3D(VertexConsumer buf, GlassShard p, Quaternionf rot, Vec3d camPos, Vector3f lightDir, float alphaFactor) {
        float s = p.size;
        float t = s * 0.26f;
        Vector3f toCam = new Vector3f((float) (camPos.x - p.x), (float) (camPos.y - p.y), (float) (camPos.z - p.z)).normalize();

        if (p.shapeType == 0) {
            float x0 = -0.45f * s, y0 = -0.40f * s;
            float x1 =  0.55f * s, y1 = -0.25f * s;
            float x2 = -0.15f * s, y2 =  0.65f * s;

            Vector3f fn = new Vector3f(0.0f, 0.0f, 1.0f).rotate(rot);
            int[] fCol = calculateFaceColor(p.tintColor, fn, lightDir, toCam, alphaFactor, false);
            emitQuad3D(buf, p, rot, camPos, x0, y0, t, x1, y1, t, x2, y2, t, x2, y2, t, fCol[0], fCol[1], fCol[2], fCol[3]);

            Vector3f bn = new Vector3f(0.0f, 0.0f, -1.0f).rotate(rot);
            int[] bCol = calculateFaceColor(p.tintColor, bn, lightDir, toCam, alphaFactor, false);
            emitQuad3D(buf, p, rot, camPos, x2, y2, -t, x1, y1, -t, x0, y0, -t, x0, y0, -t, bCol[0], bCol[1], bCol[2], bCol[3]);

            emitSideQuad(buf, p, rot, camPos, lightDir, toCam, alphaFactor, x0, y0, x1, y1, t);
            emitSideQuad(buf, p, rot, camPos, lightDir, toCam, alphaFactor, x1, y1, x2, y2, t);
            emitSideQuad(buf, p, rot, camPos, lightDir, toCam, alphaFactor, x2, y2, x0, y0, t);
        } else if (p.shapeType == 1) {
            float x0 =  0.00f * s, y0 = -0.60f * s;
            float x1 =  0.45f * s, y1 = -0.05f * s;
            float x2 = -0.05f * s, y2 =  0.60f * s;
            float x3 = -0.50f * s, y3 =  0.05f * s;

            Vector3f fn = new Vector3f(0.0f, 0.0f, 1.0f).rotate(rot);
            int[] fCol = calculateFaceColor(p.tintColor, fn, lightDir, toCam, alphaFactor, false);
            emitQuad3D(buf, p, rot, camPos, x0, y0, t, x1, y1, t, x2, y2, t, x3, y3, t, fCol[0], fCol[1], fCol[2], fCol[3]);

            Vector3f bn = new Vector3f(0.0f, 0.0f, -1.0f).rotate(rot);
            int[] bCol = calculateFaceColor(p.tintColor, bn, lightDir, toCam, alphaFactor, false);
            emitQuad3D(buf, p, rot, camPos, x3, y3, -t, x2, y2, -t, x1, y1, -t, x0, y0, -t, bCol[0], bCol[1], bCol[2], bCol[3]);

            emitSideQuad(buf, p, rot, camPos, lightDir, toCam, alphaFactor, x0, y0, x1, y1, t);
            emitSideQuad(buf, p, rot, camPos, lightDir, toCam, alphaFactor, x1, y1, x2, y2, t);
            emitSideQuad(buf, p, rot, camPos, lightDir, toCam, alphaFactor, x2, y2, x3, y3, t);
            emitSideQuad(buf, p, rot, camPos, lightDir, toCam, alphaFactor, x3, y3, x0, y0, t);
        } else if (p.shapeType == 2) {
            float x0 = -0.50f * s, y0 = -0.35f * s;
            float x1 =  0.40f * s, y1 = -0.50f * s;
            float x2 =  0.55f * s, y2 =  0.30f * s;
            float x3 = -0.25f * s, y3 =  0.55f * s;

            Vector3f fn = new Vector3f(0.0f, 0.0f, 1.0f).rotate(rot);
            int[] fCol = calculateFaceColor(p.tintColor, fn, lightDir, toCam, alphaFactor, false);
            emitQuad3D(buf, p, rot, camPos, x0, y0, t, x1, y1, t, x2, y2, t, x3, y3, t, fCol[0], fCol[1], fCol[2], fCol[3]);

            Vector3f bn = new Vector3f(0.0f, 0.0f, -1.0f).rotate(rot);
            int[] bCol = calculateFaceColor(p.tintColor, bn, lightDir, toCam, alphaFactor, false);
            emitQuad3D(buf, p, rot, camPos, x3, y3, -t, x2, y2, -t, x1, y1, -t, x0, y0, -t, bCol[0], bCol[1], bCol[2], bCol[3]);

            emitSideQuad(buf, p, rot, camPos, lightDir, toCam, alphaFactor, x0, y0, x1, y1, t);
            emitSideQuad(buf, p, rot, camPos, lightDir, toCam, alphaFactor, x1, y1, x2, y2, t);
            emitSideQuad(buf, p, rot, camPos, lightDir, toCam, alphaFactor, x2, y2, x3, y3, t);
            emitSideQuad(buf, p, rot, camPos, lightDir, toCam, alphaFactor, x3, y3, x0, y0, t);
        } else {
            float x0 = -0.12f * s, y0 = -0.75f * s;
            float x1 =  0.14f * s, y1 = -0.60f * s;
            float x2 =  0.05f * s, y2 =  0.80f * s;

            Vector3f fn = new Vector3f(0.0f, 0.0f, 1.0f).rotate(rot);
            int[] fCol = calculateFaceColor(p.tintColor, fn, lightDir, toCam, alphaFactor, false);
            emitQuad3D(buf, p, rot, camPos, x0, y0, t, x1, y1, t, x2, y2, t, x2, y2, t, fCol[0], fCol[1], fCol[2], fCol[3]);

            Vector3f bn = new Vector3f(0.0f, 0.0f, -1.0f).rotate(rot);
            int[] bCol = calculateFaceColor(p.tintColor, bn, lightDir, toCam, alphaFactor, false);
            emitQuad3D(buf, p, rot, camPos, x2, y2, -t, x1, y1, -t, x0, y0, -t, x0, y0, -t, bCol[0], bCol[1], bCol[2], bCol[3]);

            emitSideQuad(buf, p, rot, camPos, lightDir, toCam, alphaFactor, x0, y0, x1, y1, t);
            emitSideQuad(buf, p, rot, camPos, lightDir, toCam, alphaFactor, x1, y1, x2, y2, t);
            emitSideQuad(buf, p, rot, camPos, lightDir, toCam, alphaFactor, x2, y2, x0, y0, t);
        }
    }

    private void emitSideQuad(VertexConsumer buf, GlassShard p, Quaternionf rot, Vec3d camPos, Vector3f lightDir, Vector3f toCam, float alphaFactor,
                              float ax, float ay, float bx, float by, float t) {
        float dx = bx - ax;
        float dy = by - ay;
        Vector3f sideNorm = new Vector3f(dy, -dx, 0.0f).normalize().rotate(rot);

        int[] col = calculateFaceColor(p.tintColor, sideNorm, lightDir, toCam, alphaFactor, true);
        emitQuad3D(buf, p, rot, camPos,
                ax, ay,  t,
                bx, by,  t,
                bx, by, -t,
                ax, ay, -t,
                col[0], col[1], col[2], col[3]);
    }

    private int[] calculateFaceColor(int baseColor, Vector3f normal, Vector3f lightDir, Vector3f toCam, float alphaFactor, boolean isSide) {
        float dotLight = Math.abs(normal.dot(lightDir));
        float diff = 0.55f + 0.45f * dotLight;

        float dotCam = Math.abs(normal.dot(toCam));
        float fresnel = (float) Math.pow(1.0f - dotCam, 2.0);

        int br = (baseColor >> 16) & 0xFF;
        int bg = (baseColor >> 8) & 0xFF;
        int bb = baseColor & 0xFF;

        float faceMultiplier = isSide ? 1.25f : 1.0f;
        int r = MathHelper.clamp(Math.round(br * diff * faceMultiplier + 100.0f * fresnel), 0, 255);
        int g = MathHelper.clamp(Math.round(bg * diff * faceMultiplier + 100.0f * fresnel), 0, 255);
        int b = MathHelper.clamp(Math.round(bb * diff * faceMultiplier + 100.0f * fresnel), 0, 255);

        float baseAlpha = isSide ? 220.0f : 160.0f;
        int a = MathHelper.clamp(Math.round(baseAlpha * alphaFactor), 0, 255);

        return new int[]{r, g, b, a};
    }

    private void emitQuad3D(VertexConsumer buf, GlassShard p, Quaternionf rot, Vec3d camPos,
                            float x0, float y0, float z0,
                            float x1, float y1, float z1,
                            float x2, float y2, float z2,
                            float x3, float y3, float z3,
                            int r, int g, int b, int a) {
        Vector3f v0 = new Vector3f(x0, y0, z0).rotate(rot);
        Vector3f v1 = new Vector3f(x1, y1, z1).rotate(rot);
        Vector3f v2 = new Vector3f(x2, y2, z2).rotate(rot);
        Vector3f v3 = new Vector3f(x3, y3, z3).rotate(rot);

        buf.vertex((float) (p.x + v0.x - camPos.x), (float) (p.y + v0.y - camPos.y), (float) (p.z + v0.z - camPos.z)).color(r, g, b, a);
        buf.vertex((float) (p.x + v1.x - camPos.x), (float) (p.y + v1.y - camPos.y), (float) (p.z + v1.z - camPos.z)).color(r, g, b, a);
        buf.vertex((float) (p.x + v2.x - camPos.x), (float) (p.y + v2.y - camPos.y), (float) (p.z + v2.z - camPos.z)).color(r, g, b, a);
        buf.vertex((float) (p.x + v3.x - camPos.x), (float) (p.y + v3.y - camPos.y), (float) (p.z + v3.z - camPos.z)).color(r, g, b, a);
    }

    private void renderGlintSparkle(VertexConsumer buf, GlassShard p, Vec3d camPos, int alpha) {
        float gs = p.size * 0.75f;
        float gw = gs * 0.18f;

        float px = (float) (p.x - camPos.x);
        float py = (float) (p.y - camPos.y);
        float pz = (float) (p.z - camPos.z);

        buf.vertex(px - gw, py - gs, pz).color(255, 255, 255, 0);
        buf.vertex(px + gw, py - gs, pz).color(255, 255, 255, 0);
        buf.vertex(px + gw, py + gs, pz).color(255, 255, 255, alpha);
        buf.vertex(px - gw, py + gs, pz).color(255, 255, 255, alpha);

        buf.vertex(px - gs, py - gw, pz).color(255, 255, 255, 0);
        buf.vertex(px - gs, py + gw, pz).color(255, 255, 255, 0);
        buf.vertex(px + gs, py + gw, pz).color(255, 255, 255, alpha);
        buf.vertex(px + gs, py - gw, pz).color(255, 255, 255, alpha);
    }

    @Override
    public void onDisable() {
        particles.clear();
        fireflies.close();
        shavings.clear();
        lastFrameNanos = 0L;
    }

    private static class GlassShard {
        double x, y, z;
        double vx, vy, vz;
        float pitch, yaw, roll;
        float rotPitch, rotYaw, rotRoll;
        final float size;
        final float life;
        final int shapeType;
        final int tintColor;
        float age = 0.0f;

        GlassShard(double x, double y, double z,
                   double vx, double vy, double vz,
                   float pitch, float yaw, float roll,
                   float rotPitch, float rotYaw, float rotRoll,
                   float size, float life, int shapeType, int tintColor) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.pitch = pitch;
            this.yaw = yaw;
            this.roll = roll;
            this.rotPitch = rotPitch;
            this.rotYaw = rotYaw;
            this.rotRoll = rotRoll;
            this.size = size;
            this.life = life;
            this.shapeType = shapeType;
            this.tintColor = tintColor;
        }
    }
}
