package egg.client.module.render;

import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.ModuleManager;
import egg.client.module.combat.NoFriendDamage;
import egg.client.module.setting.BooleanSetting;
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
import org.joml.Vector3f;

public final class BeastHelper extends Module {
    private final BooleanSetting onlyPlayers = new BooleanSetting("Только игроки", true, "Показывать метку только на игроках");

    public BeastHelper() {
        super("BeastHelper", "Отмечает ближайшую точку удара по цели для кита Бисты", Category.ESP);
        addSettings(onlyPlayers);
    }

    public void render(MinecraftClient client, Camera camera, float tickDelta, VertexConsumerProvider consumers, Vec3d camPos) {
        if (client.options.hudHidden || client.currentScreen != null || client.player.isSpectator()) return;

        var player = client.player;
        Vec3d eye = player.getLerpedPos(tickDelta).add(0, player.getEyeY() - player.getY(), 0);
        double reach = player.getEntityInteractionRange();
        Vec3d point = findPoint(client, eye, player.getRotationVec(tickDelta), tickDelta, reach + 3.0);
        if (point == null) return;

        Vec3d towardCamera = camPos.subtract(point);
        double cameraDistance = towardCamera.length();
        if (cameraDistance < 0.1) return;
        Vec3d center = point.subtract(camPos).add(towardCamera.multiply(0.018 / cameraDistance));
        float size = (float) Math.clamp(cameraDistance * 0.013, 0.027, 0.09);
        var rotation = camera.getRotation();
        var right = new Vector3f(1, 0, 0).rotate(rotation);
        var up = new Vector3f(0, 1, 0).rotate(rotation);
        int color = eye.squaredDistanceTo(point) <= reach * reach ? 0xFF9CF0AE : 0xFFFFCB83;
        VertexConsumer vertices = consumers.getBuffer(RenderLayers.debugQuads());
        diamond(vertices, center, right, up, size, 0xFF17191D);
        diamond(vertices, center.add(towardCamera.multiply(0.002 / cameraDistance)), right, up, size * 0.65f, color);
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

    private static void diamond(VertexConsumer vertices, Vec3d center, Vector3f right, Vector3f up, float size, int color) {
        vertex(vertices, center, up, size, color);
        vertex(vertices, center, right, -size, color);
        vertex(vertices, center, up, -size, color);
        vertex(vertices, center, right, size, color);
    }

    private static void vertex(VertexConsumer vertices, Vec3d center, Vector3f axis, float size, int color) {
        vertices.vertex((float) center.x + axis.x * size, (float) center.y + axis.y * size,
                (float) center.z + axis.z * size).color(color);
    }
}
