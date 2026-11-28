package egg.client.render.hud;

import egg.client.render.msdf.Draw2DProcessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import org.joml.Matrix3x2f;

public record TargetPortrait(Identifier texture, float u0, float v0, float u1, float v1) {
    private static final Identifier FALLBACK = Identifier.of("egg", "textures/icons/menu_singleplayer.png");

    public static TargetPortrait of(LivingEntity target) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (target instanceof PlayerEntity player) {
            var network = client.getNetworkHandler();
            var entry = network == null ? null : network.getPlayerListEntry(player.getUuid());
            var skin = entry == null ? null : entry.getSkinTextures();
            if (skin == null && player instanceof AbstractClientPlayerEntity clientPlayer) skin = clientPlayer.getSkin();
            if (skin == null || skin.body() == null) skin = DefaultSkinHelper.getSkinTextures(player.getUuid());
            return new TargetPortrait(skin.body().texturePath(), 0.125f, 0.125f, 0.25f, 0.25f);
        }

        if (client.getEntityRenderDispatcher().getRenderer(target) instanceof LivingEntityRenderer<?, ?, ?> renderer) {
            var parts = renderer.getModel().getRootPart().createPartGetter();
            ModelPart head = parts.apply("head");
            if (head == null) head = parts.apply("head0");
            if (head == null) head = parts.apply("head_0");
            if (head == null) head = parts.apply("main");
            if (head == null) head = parts.apply("cube");
            if (head == null) head = parts.apply("body");
            if (head == null) head = renderer.getModel().getRootPart();
            HeadFace face = new HeadFace();
            head.forEachCuboid(new MatrixStack(), (entry, path, index, cuboid) -> face.consider(path, cuboid));
            if (face.quad != null) return fromFace(texture(renderer, target), face.quad);
        }
        return new TargetPortrait(FALLBACK, 0f, 0f, 1f, 1f);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Identifier texture(LivingEntityRenderer renderer, LivingEntity entity) {
        LivingEntityRenderState state = (LivingEntityRenderState) renderer.createRenderState();
        renderer.updateRenderState(entity, state, 1f);
        return renderer.getTexture(state);
    }

    private static TargetPortrait fromFace(Identifier texture, ModelPart.Quad quad) {
        float u0 = Float.POSITIVE_INFINITY;
        float v0 = Float.POSITIVE_INFINITY;
        float u1 = Float.NEGATIVE_INFINITY;
        float v1 = Float.NEGATIVE_INFINITY;
        for (ModelPart.Vertex vertex : quad.vertices()) {
            u0 = Math.min(u0, vertex.u());
            v0 = Math.min(v0, vertex.v());
            u1 = Math.max(u1, vertex.u());
            v1 = Math.max(v1, vertex.v());
        }
        return new TargetPortrait(texture, u0, v0, u1, v1);
    }

    public void draw(Matrix3x2f matrices, LivingEntity target, float x, float y, float size, float radius, float alpha) {
        Draw2DProcessor.INSTANCE.drawTargetFace(matrices, texture, target, x, y, size, size, radius, alpha, u0, v0, u1, v1);
    }

    private static final class HeadFace {
        private ModelPart.Quad quad;
        private float area;

        private void consider(String path, ModelPart.Cuboid cube) {
            if (path.contains("hat") || path.contains("overlay") || path.contains("nose")) return;
            float candidateArea = Math.abs((cube.maxX - cube.minX) * (cube.maxY - cube.minY));
            if (!path.isEmpty()) candidateArea *= 0.5f;
            if (candidateArea <= area) return;
            for (ModelPart.Quad side : cube.sides) {
                if (side.direction().z() < -0.9f) {
                    quad = side;
                    area = candidateArea;
                    break;
                }
            }
        }
    }
}
