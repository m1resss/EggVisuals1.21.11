package egg.client.module.render;

import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.ModuleManager;
import egg.client.module.combat.NoFriendDamage;
import egg.client.module.setting.BooleanSetting;
import egg.client.util.ColorUtil;
import egg.client.util.EntityUtil;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

public final class BeastHelper extends Module {
    private static final double CUBE_YAW = Math.toRadians(25.0);
    private static final Vec3d CUBE_RIGHT = new Vec3d(Math.cos(CUBE_YAW), 0, Math.sin(CUBE_YAW));
    private static final Vec3d CUBE_FORWARD = new Vec3d(-Math.sin(CUBE_YAW), 0, Math.cos(CUBE_YAW));

    private final BooleanSetting onlyPlayers = new BooleanSetting("Только игроки", true, "Показывать метку только на игроках");

    public BeastHelper() {
        super("BeastHelper", "Отмечает ближайшую точку удара по цели для кита Бисты", Category.ESP);
        addSettings(onlyPlayers);
    }

    public void render(MinecraftClient client, Camera camera, float tickDelta, VertexConsumerProvider consumers, Vec3d camPos) {
        if (!camera.isReady() || client.options.hudHidden || client.currentScreen != null || client.player.isSpectator()) return;

        var player = client.player;
        Vec3d eye = player.getLerpedPos(tickDelta).add(0, player.getEyeY() - player.getY(), 0);
        double reach = player.getEntityInteractionRange();
        Vec3d point = findPoint(client, eye, player.getRotationVec(tickDelta), tickDelta, reach + 3.0);
        if (point == null) return;

        Vec3d towardCamera = camPos.subtract(point);
        double cameraDistance = towardCamera.length();
        if (cameraDistance < 0.1) return;
        Vec3d center = point.subtract(camPos).add(towardCamera.multiply(0.018 / cameraDistance));
        double halfSize = Math.clamp(cameraDistance * 0.022, 0.04, 0.13);
        int color = eye.squaredDistanceTo(point) <= reach * reach ? 0xFF77E79C : 0xFFFFBC61;
        cube(consumers.getBuffer(RenderLayers.debugQuads()), center, halfSize, color);
    }

    private Vec3d findPoint(MinecraftClient client, Vec3d eye, Vec3d look, float tickDelta, double range) {
        NoFriendDamage friends = ModuleManager.getInstance().getModule(NoFriendDamage.class);
        Entity aimedAt = client.crosshairTarget instanceof EntityHitResult hit ? hit.getEntity() : null;
        Vec3d closest = null;
        double maxDistanceSq = range * range;
        double closestDistanceSq = maxDistanceSq;
        Box search = new Box(eye, eye).expand(range + 1);

        for (Entity entity : client.world.getOtherEntities(client.player, search)) {
            if (!(entity instanceof LivingEntity target) || target instanceof ArmorStandEntity || !target.isAlive()
                    || target.isSpectator() || !target.canHit() || EntityUtil.isNakedInvisible(target)) continue;
            if (onlyPlayers.get() && !(target instanceof PlayerEntity)) continue;
            if (friends != null && friends.shouldCancelAttack(target)) continue;

            Box hitbox = target.getBoundingBox().offset(target.getLerpedPos(tickDelta).subtract(target.getEntityPos()));
            Vec3d point = closestPoint(hitbox, eye);
            Vec3d offset = point.subtract(eye);
            double distanceSq = offset.lengthSquared();
            boolean aimed = target == aimedAt;
            if (distanceSq < 1e-6 || distanceSq > (aimed ? maxDistanceSq : closestDistanceSq)) continue;
            if (!aimed && look.dotProduct(offset) < Math.sqrt(distanceSq) * 0.8) continue;
            if (client.world.raycast(new RaycastContext(eye, point, RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE, client.player)).getType() != HitResult.Type.MISS) continue;
            if (aimed) return point;
            closest = point;
            closestDistanceSq = distanceSq;
        }
        return closest;
    }

    private static Vec3d closestPoint(Box box, Vec3d eye) {
        return new Vec3d(Math.clamp(eye.x, box.minX, box.maxX), Math.clamp(eye.y, box.minY, box.maxY),
                Math.clamp(eye.z, box.minZ, box.maxZ));
    }

    private static void cube(VertexConsumer vertices, Vec3d center, double halfSize, int color) {
        Vec3d right = CUBE_RIGHT.multiply(halfSize);
        Vec3d forward = CUBE_FORWARD.multiply(halfSize);
        Vec3d bottom = center.add(0, -halfSize, 0);
        Vec3d a = bottom.subtract(right).subtract(forward);
        Vec3d b = bottom.add(right).subtract(forward);
        Vec3d c = bottom.add(right).add(forward);
        Vec3d d = bottom.subtract(right).add(forward);
        double height = halfSize * 2.0;
        Vec3d topA = a.add(0, height, 0);
        Vec3d topB = b.add(0, height, 0);
        Vec3d topC = c.add(0, height, 0);
        Vec3d topD = d.add(0, height, 0);
        int side = ColorUtil.lerp(color, 0xFF11191B, 0.32f);

        face(vertices, a, b, c, d, ColorUtil.lerp(color, 0xFF11191B, 0.46f));
        face(vertices, topA, topD, topC, topB, ColorUtil.lerp(color, 0xFFFFFFFF, 0.28f));
        face(vertices, a, topA, topB, b, color);
        face(vertices, b, topB, topC, c, side);
        face(vertices, c, topC, topD, d, color);
        face(vertices, d, topD, topA, a, side);
    }

    private static void face(VertexConsumer vertices, Vec3d a, Vec3d b, Vec3d c, Vec3d d, int color) {
        vertices.vertex((float) a.x, (float) a.y, (float) a.z).color(color);
        vertices.vertex((float) b.x, (float) b.y, (float) b.z).color(color);
        vertices.vertex((float) c.x, (float) c.y, (float) c.z).color(color);
        vertices.vertex((float) d.x, (float) d.y, (float) d.z).color(color);
    }
}
