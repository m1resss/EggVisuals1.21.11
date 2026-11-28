package egg.client.render.world;

import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.state.ItemEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.random.Random;

public record ItemGroundPose(float yaw, float pitch, float settled) {
    public static final float FLAT_ANGLE = MathHelper.HALF_PI;

    public static float restingPitch(Box box) {
        return box.getLengthZ() < Math.min(box.getLengthX(), box.getLengthY()) * 0.65 ? FLAT_ANGLE : 0f;
    }

    public void place(MatrixStack matrices, Box box, float scale) {
        float sine = MathHelper.sin(pitch);
        float cosine = MathHelper.cos(pitch);
        double bottom = Math.min(box.minY * cosine, box.maxY * cosine)
                + Math.min(-box.minZ * sine, -box.maxZ * sine);
        matrices.translate(0, -bottom * scale + 0.006, 0);
        matrices.scale(scale, scale, scale);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotation(yaw));
        matrices.multiply(RotationAxis.POSITIVE_X.rotation(pitch));
    }

    public static void renderStack(ItemEntityRenderState state, MatrixStack matrices, OrderedRenderCommandQueue queue,
                                   int light, Box bounds, Random random) {
        if (state.renderedAmount <= 0) return;
        state.itemRenderState.render(matrices, queue, light, OverlayTexture.DEFAULT_UV, state.outlineColor);
        boolean flat = restingPitch(bounds) == FLAT_ANGLE;
        random.setSeed(state.seed);
        for (int i = 1; i < state.renderedAmount; i++) {
            float side = (random.nextFloat() - 0.5f) * 0.16f;
            float depth = (random.nextFloat() - 0.5f) * 0.16f;
            matrices.push();
            if (flat) matrices.translate(side, depth, -(bounds.getLengthZ() + 0.005) * i);
            else matrices.translate(side, Math.min(0.12, bounds.getLengthY() * 0.2) * i, depth);
            state.itemRenderState.render(matrices, queue, light, OverlayTexture.DEFAULT_UV, state.outlineColor);
            matrices.pop();
        }
    }

    public interface Carrier {
        ItemGroundPose egg$getPose();
        void egg$setPose(ItemGroundPose pose);
    }
}
