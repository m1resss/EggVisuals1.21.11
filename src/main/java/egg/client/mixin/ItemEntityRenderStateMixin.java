package egg.client.mixin;

import egg.client.render.world.ItemGroundPose;
import net.minecraft.client.render.entity.state.ItemEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ItemEntityRenderState.class)
public class ItemEntityRenderStateMixin implements ItemGroundPose.Carrier {
    @Unique
    private ItemGroundPose egg$pose;

    @Override
    public ItemGroundPose egg$getPose() {
        return egg$pose;
    }

    @Override
    public void egg$setPose(ItemGroundPose pose) {
        egg$pose = pose;
    }
}
