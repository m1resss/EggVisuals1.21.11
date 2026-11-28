package egg.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import egg.client.module.ModuleManager;
import egg.client.module.render.ItemESP;
import egg.client.module.render.ItemPhysic;
import egg.client.render.world.ItemGroundPose;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.ItemEntityRenderer;
import net.minecraft.client.render.entity.state.ItemEntityRenderState;
import net.minecraft.client.render.entity.state.ItemStackEntityRenderState;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.ItemEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.random.Random;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemEntityRenderer.class)
public class ItemEntityRendererMixin {

    @Inject(method = "render(Lnet/minecraft/client/render/entity/state/ItemEntityRenderState;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;Lnet/minecraft/client/render/state/CameraRenderState;)V",
            at = @At("HEAD"))
    private void egg$renderFootprint(ItemEntityRenderState state, MatrixStack matrices, OrderedRenderCommandQueue queue,
                                     CameraRenderState camera, CallbackInfo ci) {
        ItemESP itemESP = ModuleManager.getInstance().getModule(ItemESP.class);
        if (itemESP != null) itemESP.renderFootprint(state, matrices, queue, camera);
    }

    @Inject(method = "updateRenderState(Lnet/minecraft/entity/ItemEntity;Lnet/minecraft/client/render/entity/state/ItemEntityRenderState;F)V", at = @At("TAIL"))
    private void egg$updateGroundPose(ItemEntity entity, ItemEntityRenderState state, float tickProgress, CallbackInfo ci) {
        ItemPhysic itemPhysic = ModuleManager.getInstance().getModule(ItemPhysic.class);
        ItemESP itemESP = ModuleManager.getInstance().getModule(ItemESP.class);
        boolean animate = itemPhysic != null && (itemPhysic.isEnabled() || itemESP != null && itemESP.isExhibit());
        ItemGroundPose pose = animate && !state.itemRenderState.isEmpty() ? itemPhysic.poseFor(entity, state) : null;
        ((ItemGroundPose.Carrier) state).egg$setPose(pose);
    }

    @WrapOperation(
            method = "render(Lnet/minecraft/client/render/entity/state/ItemEntityRenderState;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;Lnet/minecraft/client/render/state/CameraRenderState;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/entity/ItemEntityRenderer;render(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;ILnet/minecraft/client/render/entity/state/ItemStackEntityRenderState;Lnet/minecraft/util/math/random/Random;Lnet/minecraft/util/math/Box;)V")
    )
    private void wrapRenderStack(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, ItemStackEntityRenderState itemStackState, Random random, Box box, Operation<Void> original, ItemEntityRenderState state, MatrixStack ms, OrderedRenderCommandQueue q, CameraRenderState camera) {
        ItemESP itemESP = ModuleManager.getInstance().getModule(ItemESP.class);
        ItemGroundPose pose = ((ItemGroundPose.Carrier) state).egg$getPose();
        if (pose == null) {
            if (itemESP == null || !itemESP.renderItem(state, matrices, queue, camera, light)) {
                original.call(matrices, queue, light, itemStackState, random, box);
            }
            return;
        }
        ItemPhysic itemPhysic = ModuleManager.getInstance().getModule(ItemPhysic.class);
        float scale = itemPhysic != null && itemPhysic.isEnabled() && itemPhysic.isSmall() ? 0.5f : 1f;
        float vanillaBob = MathHelper.sin((double) (state.age / 10f + state.uniqueOffset)) * 0.1f + 0.1f;
        matrices.push();
        matrices.multiply(RotationAxis.POSITIVE_Y.rotation(-ItemEntity.getRotation(state.age, state.uniqueOffset)));
        matrices.translate(0f, -(vanillaBob - (float) box.minY + 0.0625f), 0f);
        pose.place(matrices, box, scale);
        if (itemESP == null || !itemESP.renderItem(state, matrices, queue, camera, light)) {
            ItemGroundPose.renderStack(state, matrices, queue, light, box, random);
            if (itemESP != null) itemESP.renderExhibit(state, matrices, queue, camera, box, pose);
        }
        matrices.pop();
    }
}
