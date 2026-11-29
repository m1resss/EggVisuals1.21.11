package egg.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import egg.client.module.render.KillEffect;
import egg.client.render.BedrockRunState;
import egg.client.render.WalkAnimationHelper;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.state.BipedEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BipedEntityModel.class)
public class BipedEntityModelMixin {
    @ModifyExpressionValue(method = "setAngles(Lnet/minecraft/client/render/entity/state/BipedEntityRenderState;)V",
            at = @At(value = "FIELD", target = "Lnet/minecraft/client/render/entity/state/BipedEntityRenderState;limbSwingAmplitude:F", ordinal = 0))
    private float egg$shortenRunningStride(float amplitude, BipedEntityRenderState state) {
        return amplitude * BedrockRunState.strideScale(state);
    }

    @Inject(method = "setAngles(Lnet/minecraft/client/render/entity/state/BipedEntityRenderState;)V", at = @At("HEAD"))
    private void egg$clearWalkBends(BipedEntityRenderState state, CallbackInfo ci) {
        WalkAnimationHelper.clearBends((BipedEntityModel<?>) (Object) this);
    }

    @Inject(method = "setAngles(Lnet/minecraft/client/render/entity/state/BipedEntityRenderState;)V", at = @At("RETURN"))
    private void egg$applyShahedWalkPose(BipedEntityRenderState state, CallbackInfo ci) {
        WalkAnimationHelper.applyBiped(state, (BipedEntityModel<?>) (Object) this);
        KillEffect.applyShahedPose(state, (BipedEntityModel<?>) (Object) this);
        KillEffect.applyCrystalPose(state, (BipedEntityModel<?>) (Object) this);
    }
}
