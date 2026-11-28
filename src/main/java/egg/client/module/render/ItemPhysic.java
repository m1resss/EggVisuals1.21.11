package egg.client.module.render;

import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.render.world.ItemGroundPose;
import net.minecraft.client.render.entity.state.ItemEntityRenderState;
import net.minecraft.entity.ItemEntity;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.RaycastContext;

import java.util.Map;
import java.util.WeakHashMap;

public class ItemPhysic extends Module {
    private final BooleanSetting smallItems = new BooleanSetting("Small Items", false, "Уменьшить размер лежащих предметов");
    private final Map<ItemEntity, Motion> motions = new WeakHashMap<>();

    public ItemPhysic() {
        super("ItemPhysic", "Кладет выброшенные предметы плашмя на землю с анимацией падения", Category.ESP);
        addSettings(smallItems);
    }

    public boolean isSmall() {
        return smallItems.get();
    }

    public ItemGroundPose poseFor(ItemEntity entity, ItemEntityRenderState state) {
        float resting = ItemGroundPose.restingPitch(state.itemRenderState.getModelBoundingBox());
        float age = state.age;
        boolean grounded = hasSupport(entity);
        Motion motion = motions.computeIfAbsent(entity, ignored -> new Motion());
        if (!grounded) {
            float speed = entity.isTouchingWater() ? 0.075f : 0.24f;
            float yaw = entity.uniqueOffset + age * speed;
            float pitch = resting * 0.5f + MathHelper.sin(age * 0.42f + entity.uniqueOffset) * 1.1f;
            motion.set(yaw, pitch, age, false);
            return new ItemGroundPose(yaw, pitch, 0f);
        }
        if (!motion.grounded) {
            boolean justLanded = age - motion.age <= 2.5f && age >= motion.age;
            motion.set(justLanded ? motion.yaw : entity.uniqueOffset,
                    justLanded ? motion.pitch : resting, justLanded ? age : age - 5f, true);
        }
        float t = MathHelper.clamp((age - motion.age) / 5f, 0f, 1f);
        float eased = t * (2f - t);
        return new ItemGroundPose(motion.yaw, MathHelper.lerp(eased, motion.pitch, resting), eased);
    }

    private static boolean hasSupport(ItemEntity entity) {
        if (entity.isOnGround()) return true;
        if (entity.isTouchingWater() || Math.abs(entity.getVelocity().y) > 0.025) return false;
        var pos = entity.getEntityPos();
        return entity.getEntityWorld().raycast(new RaycastContext(pos.add(0, 0.03, 0), pos.add(0, -0.045, 0),
                RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, entity)).getType() == HitResult.Type.BLOCK;
    }

    private static final class Motion {
        private float yaw;
        private float pitch;
        private float age = Float.NEGATIVE_INFINITY;
        private boolean grounded;

        private void set(float yaw, float pitch, float age, boolean grounded) {
            this.yaw = yaw;
            this.pitch = pitch;
            this.age = age;
            this.grounded = grounded;
        }
    }
}
