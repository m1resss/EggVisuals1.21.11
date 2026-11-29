package egg.client.mixin;

import egg.client.render.BendablePart;
import egg.client.render.WalkAnimationHelper;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(ModelPart.class)
public class ModelPartMixin implements BendablePart {

    @Shadow @Final private List<ModelPart.Cuboid> cuboids;

    @Unique private float egg$bendAngle = 0.0f;
    @Unique private float egg$jointY = 6.0f;
    @Unique private float egg$jointCenterZ = 0.0f;

    @Override
    public void egg$setBend(float angle, float jointY, float centerZ) {
        this.egg$bendAngle = angle;
        this.egg$jointY = jointY;
        this.egg$jointCenterZ = centerZ;
    }

    @Override
    public float egg$getBendAngle() {
        return this.egg$bendAngle;
    }

    @Override
    public float egg$getJointY() {
        return this.egg$jointY;
    }

    @Override
    public float egg$getJointCenterZ() {
        return this.egg$jointCenterZ;
    }

    @Inject(method = "resetTransform", at = @At("RETURN"))
    private void egg$clearBendOnReset(CallbackInfo ci) {
        this.egg$bendAngle = 0.0f;
    }

    @Inject(method = "setTransform", at = @At("RETURN"))
    private void egg$clearBendOnSet(ModelTransform transform, CallbackInfo ci) {
        this.egg$bendAngle = 0.0f;
    }

    @Inject(method = "renderCuboids", at = @At("HEAD"), cancellable = true)
    private void egg$renderBentCuboids(MatrixStack.Entry entry, VertexConsumer vertexConsumer,
                                       int light, int overlay, int color, CallbackInfo ci) {
        if (Math.abs(this.egg$bendAngle) < 0.002f) {
            return;
        }
        for (ModelPart.Cuboid cuboid : this.cuboids) {
            WalkAnimationHelper.renderBentCuboid(
                    cuboid, entry, vertexConsumer, light, overlay, color,
                    this.egg$bendAngle, this.egg$jointY, this.egg$jointCenterZ
            );
        }
        ci.cancel();
    }
}
