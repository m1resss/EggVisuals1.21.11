package egg.client.cosmetic;

import egg.client.cosmetic.CosmeticsManager.AnimationPose;
import egg.client.module.cosmetic.CosmeticsModule;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class SnowLeopardCompanion {
    public static final String ID = "083_snow_leopard";

    private static final SnowLeopardCompanion INSTANCE = new SnowLeopardCompanion();
    private static final int REST_DELAY = 88;
    private static final int LUNGE_DURATION = 11;
    private static final Box COLLISION_BOX = new Box(-0.23, 0, -0.23, 0.23, 0.80, 0.23);

    private ClientWorld world;
    private ClientPlayerEntity owner;
    private Vec3d position;
    private Vec3d previousPosition;
    private Vec3d previousOwnerPosition;
    private Vec3d heading;
    private Vec3d lungeDirection = Vec3d.ZERO;
    private double lungeRemaining;
    private LivingEntity pendingTarget;
    private float yaw;
    private float previousYaw;
    private float stride;
    private float swing;
    private float previousSwing;
    private float rest;
    private float previousRest;
    private int stillTicks;
    private int cooldown;
    private int lungeTick = -1;

    private SnowLeopardCompanion() {}

    public static SnowLeopardCompanion getInstance() {
        return INSTANCE;
    }

    private static boolean isSelected() {
        CosmeticsModule cosmetics = CosmeticsModule.getInstance();
        return cosmetics != null && cosmetics.isEnabled() && ID.equals(cosmetics.getSelectedPetId());
    }

    public void onAttack(PlayerEntity attacker, Entity victim) {
        if (attacker != owner || position == null || cooldown > 0 || !isSelected()) return;
        if (!(victim instanceof LivingEntity target) || target == owner || target.isSpectator() || !target.isAlive()) return;
        if (position.squaredDistanceTo(target.getEntityPos()) <= 28.0) pendingTarget = target;
    }

    public void tick(MinecraftClient client) {
        if (client.world == null || client.player == null || !client.player.isAlive() || client.player.isSpectator() || !isSelected()) {
            reset(null, null);
            return;
        }
        if (world != client.world || owner != client.player) reset(client.world, client.player);

        Vec3d ownerPosition = owner.getEntityPos();
        Vec3d ownerMotion = ownerPosition.subtract(previousOwnerPosition);
        previousOwnerPosition = ownerPosition;
        if (ownerMotion.horizontalLengthSquared() > 0.0025) heading = horizontal(ownerMotion).normalize();
        Vec3d flank = new Vec3d(heading.z, 0, -heading.x);
        Vec3d followSpot = ownerPosition.subtract(heading.multiply(1.62)).add(flank.multiply(0.92));
        if (position == null || position.squaredDistanceTo(ownerPosition) > 100.0) {
            placeNear(ownerPosition, followSpot, flank);
            return;
        }

        previousPosition = position;
        previousYaw = yaw;
        previousRest = rest;
        previousSwing = swing;
        if (cooldown > 0) cooldown--;
        if (pendingTarget != null) {
            startLunge(pendingTarget);
            pendingTarget = null;
        }
        if (lungeTick >= 0) {
            tickLunge();
            stillTicks = 0;
        } else {
            Vec3d delta = horizontal(followSpot.subtract(position));
            double distance = delta.horizontalLength();
            if (distance > 0.33) {
                double speed = Math.min(0.48, 0.065 + distance * 0.19);
                Vec3d step = delta.multiply(Math.min(speed, distance - 0.24) / distance);
                position = steer(step);
            }
            Vec3d step = horizontal(position.subtract(previousPosition));
            if (step.horizontalLengthSquared() > 0.0002) {
                face(step, 0.38f);
            } else if (stillTicks < REST_DELAY) {
                face(horizontal(ownerPosition.subtract(position)), 0.14f);
            }
            stillTicks = step.horizontalLengthSquared() < 0.0006 && ownerMotion.lengthSquared() < 0.0006
                    ? Math.min(REST_DELAY, stillTicks + 1) : 0;
        }

        double speed = position.subtract(previousPosition).horizontalLength();
        stride += (float) speed * 12.7f;
        swing = MathHelper.lerp(0.46f, swing, Math.min(1f, (float) speed * 4.8f));
        rest = MathHelper.stepTowards(rest, stillTicks >= REST_DELAY ? 1f : 0f, stillTicks >= REST_DELAY ? 0.075f : 0.19f);
    }

    private void reset(ClientWorld world, ClientPlayerEntity owner) {
        this.world = world;
        this.owner = owner;
        position = null;
        previousPosition = null;
        previousOwnerPosition = owner == null ? Vec3d.ZERO : owner.getEntityPos();
        heading = owner == null ? Vec3d.ZERO : Vec3d.fromPolar(0, owner.getYaw());
        pendingTarget = null;
        stillTicks = 0;
        cooldown = 0;
        lungeTick = -1;
        stride = 0f;
        swing = previousSwing = 0f;
        rest = 0f;
        previousRest = 0f;
    }

    private void placeNear(Vec3d ownerPosition, Vec3d followSpot, Vec3d flank) {
        position = null;
        previousPosition = null;
        pendingTarget = null;
        lungeTick = -1;
        stillTicks = 0;
        rest = previousRest = swing = previousSwing = 0f;
        if (owner.isTouchingWater() || owner.getAbilities().flying) return;
        for (Vec3d spot : List.of(followSpot, followSpot.subtract(flank.multiply(1.84)),
                ownerPosition.add(flank.multiply(1.25)), ownerPosition.subtract(flank.multiply(1.25)))) {
            Vec3d start = spot.add(0, 0.85, 0);
            if (!world.isSpaceEmpty(COLLISION_BOX.offset(start))) continue;
            Vec3d ground = groundBelow(start, 2.35);
            if (ground != null && ground.squaredDistanceTo(ownerPosition) > 0.75) {
                position = previousPosition = ground;
                face(heading, 1f);
                previousYaw = yaw;
                return;
            }
        }
    }

    private void startLunge(LivingEntity target) {
        if (target.getEntityWorld() != world || !target.isAlive()) return;
        Vec3d delta = horizontal(target.getEntityPos().subtract(position));
        if (delta.horizontalLengthSquared() < 0.45 || Math.abs(target.getY() - position.y) > 1.25) return;
        double reach = delta.horizontalLength() - (target.getWidth() * 0.5 + 0.56);
        if (reach > 4.15) return;
        lungeDirection = delta.normalize();
        lungeRemaining = Math.max(0, reach);
        lungeTick = 0;
        cooldown = 48;
    }

    private void tickLunge() {
        int frame = ++lungeTick;
        face(lungeDirection, 0.48f);
        if (frame > 1 && frame <= 8 && lungeRemaining > 0.01) {
            double speed = frame == 2 || frame == 8 ? 0.48 : 0.66;
            Vec3d proposed = walk(position, lungeDirection.multiply(Math.min(speed, lungeRemaining)));
            if (proposed != null) {
                lungeRemaining -= Math.max(0, proposed.subtract(position).dotProduct(lungeDirection));
                position = proposed;
            }
        }
        if (frame >= LUNGE_DURATION) lungeTick = -1;
    }

    private Vec3d steer(Vec3d step) {
        Vec3d direct = walk(position, step);
        if (direct != null && direct.subtract(position).horizontalLengthSquared() > step.horizontalLengthSquared() * 0.42) {
            return direct;
        }
        Vec3d left = walk(position, step.rotateY(0.85f));
        Vec3d right = walk(position, step.rotateY(-0.85f));
        Vec3d preferred = left != null && (right == null || left.subtract(position).dotProduct(step) >= right.subtract(position).dotProduct(step))
                ? left : right;
        return preferred != null ? preferred : direct != null ? direct : position;
    }

    private Vec3d walk(Vec3d origin, Vec3d step) {
        Vec3d movement = collide(origin, step);
        Vec3d flat = groundBelow(origin.add(movement), 1.15);
        if (movement.horizontalLengthSquared() >= step.horizontalLengthSquared() * 0.85 && flat != null) return flat;

        Vec3d raised = origin.add(collide(origin, new Vec3d(0, 1.02, 0)));
        Vec3d upperMovement = collide(raised, step);
        if (upperMovement.horizontalLengthSquared() > movement.horizontalLengthSquared() + 0.001) {
            Vec3d upper = groundBelow(raised.add(upperMovement), raised.y - origin.y + 1.15);
            if (upper != null) return upper;
        }
        return flat;
    }

    private Vec3d groundBelow(Vec3d origin, double range) {
        Vec3d drop = collide(origin, new Vec3d(0, -range, 0));
        if (drop.y <= -range + 0.001) return null;
        Vec3d grounded = origin.add(drop);
        return world.getFluidState(BlockPos.ofFloored(grounded.add(0, 0.06, 0))).isEmpty() ? grounded : null;
    }

    private Vec3d collide(Vec3d origin, Vec3d movement) {
        return Entity.adjustMovementForCollisions(null, movement, COLLISION_BOX.offset(origin), world, List.of());
    }

    private static Vec3d horizontal(Vec3d vector) {
        return new Vec3d(vector.x, 0, vector.z);
    }

    private void face(Vec3d direction, float amount) {
        if (direction.horizontalLengthSquared() < 0.0001) return;
        float desired = (float) Math.toDegrees(Math.atan2(-direction.x, -direction.z));
        yaw += MathHelper.wrapDegrees(desired - yaw) * amount;
    }

    public void render(MatrixStack matrices, VertexConsumerProvider consumers, Vec3d camera, float tickDelta) {
        if (position == null || previousPosition == null || !isSelected()) return;
        Vec3d rendered = previousPosition.lerp(position, tickDelta);
        float resting = MathHelper.lerp(tickDelta, previousRest, rest);
        float attack = lungeTick < 0 ? -1f : (lungeTick + tickDelta) / LUNGE_DURATION;
        float phase = stride - (1f - tickDelta) * (float) position.subtract(previousPosition).horizontalLength() * 12.7f;
        float time = (world.getTime() % 24000 + tickDelta) * 0.05f;
        float gait = MathHelper.lerp(tickDelta, previousSwing, swing);
        int light = WorldRenderer.getLightmapCoordinates(world, BlockPos.ofFloored(rendered.add(0, 0.55, 0)));
        matrices.push();
        try {
            matrices.translate(rendered.x - camera.x, rendered.y - camera.y + 0.016, rendered.z - camera.z);
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(MathHelper.lerp(tickDelta, previousYaw, yaw)));
            CosmeticsManager.getInstance().renderGroundPet(matrices, consumers, light, pose(phase, gait, resting, attack, time));
        } finally {
            matrices.pop();
        }
    }

    private Map<String, AnimationPose> pose(float phase, float gait, float resting, float attack, float time) {
        Map<String, AnimationPose> poses = new HashMap<>();
        float moving = gait * (1f - resting);
        float gallop = MathHelper.clamp((moving - 0.68f) / 0.32f, 0f, 1f);
        float frontOffset = MathHelper.lerp(gallop, MathHelper.PI, 0.34f);
        float backOffset = MathHelper.lerp(gallop, 0.32f, MathHelper.PI - 0.28f);
        float leap = attack < 0f ? 0f : MathHelper.sin(attack * MathHelper.PI);
        float swipe = attack < 0f ? 0f : Math.max(0, 1f - Math.abs(attack - 0.56f) * 2.8f);
        float breath = MathHelper.sin(time * 2.8f);
        poses.put("body", new AnimationPose(
                new Vector3f(moving * MathHelper.sin(phase * 2) * 2.4f + gallop * MathHelper.sin(phase) * 5f - leap * 8f, 0, 0),
                new Vector3f(0, -3.45f * resting + breath * (0.10f + resting * 0.13f)
                        + moving * Math.abs(MathHelper.cos(phase)) * 0.40f + leap * 1.8f, 0),
                new Vector3f(1f, 1f, 1f)));
        putRotation(poses, "head", resting * 10f + leap * 12f + breath * 2.2f, MathHelper.sin(time * 1.5f) * (1 - moving) * 5f, 0);
        putRotation(poses, "tail", resting * -14f - leap * 11f, MathHelper.sin(time * 3.3f) * (9f + moving * 7f), 0);
        putRotation(poses, "tail_middle", 0, MathHelper.sin(time * 3.3f - 0.65f) * 17f, 0);
        putRotation(poses, "tail_tip", 0, MathHelper.sin(time * 3.3f - 1.25f) * 19f, 0);

        leg(poses, "front_left", phase, moving, resting, -80f, leap * -12f, 0f);
        leg(poses, "front_right", phase + frontOffset, moving, resting, -87f, -swipe * 52f, swipe * 13f);
        leg(poses, "back_left", phase + MathHelper.PI + 0.32f, moving, resting, -66f, leap * 30f, 0f);
        leg(poses, "back_right", phase + backOffset, moving, resting, -72f, leap * 25f, 0f);
        return poses;
    }

    private static void leg(Map<String, AnimationPose> poses, String bone, float phase, float gait, float rest,
                            float restPitch, float lunge, float roll) {
        float stride = MathHelper.sin(phase);
        putRotation(poses, bone, stride * gait * 35f + restPitch * rest + lunge, 0, roll);
        putRotation(poses, bone + "_paw", Math.max(0f, -stride) * gait * 29f - rest * 14f, 0, 0);
    }

    private static void putRotation(Map<String, AnimationPose> poses, String part, float pitch, float yaw, float roll) {
        poses.put(part, new AnimationPose(new Vector3f(pitch, yaw, roll), new Vector3f(), new Vector3f(1f, 1f, 1f)));
    }
}
