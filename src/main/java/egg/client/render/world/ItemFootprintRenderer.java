package egg.client.render.world;

import egg.client.mixin.ItemRenderStateAccessor;
import egg.client.util.ColorUtil;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.state.ItemEntityRenderState;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

public final class ItemFootprintRenderer {
    private static final float RANGE = 24f;

    private ItemFootprintRenderer() {
    }

    public static boolean isInRange(ItemEntityRenderState state) {
        return state.squaredDistanceToCamera < RANGE * RANGE;
    }

    public static void render(ItemEntityRenderState state, MatrixStack matrices, OrderedRenderCommandQueue queue,
                              int accent, float intensity) {
        var client = MinecraftClient.getInstance();
        if (client.world == null || client.player == null || state.itemRenderState.isEmpty()) return;

        Vec3d center = new Vec3d(state.x, state.y + 0.1, state.z);
        var hit = client.world.raycast(new RaycastContext(center, center.add(0, -1.35, 0),
                RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, client.player));
        if (hit.getType() != HitResult.Type.BLOCK || hit.getSide() != Direction.UP) return;

        float distance = (float) Math.sqrt(state.squaredDistanceToCamera);
        float strength = MathHelper.clamp((RANGE - distance) / 7f, 0f, 1f)
                * MathHelper.clamp(state.age / 8f, 0f, 1f) * intensity;
        if (strength <= 0.01f) return;

        Sprite sprite = findSprite((ItemRenderStateAccessor) state.itemRenderState);
        float phase = MathHelper.fractionalPart(state.age / 57f + state.uniqueOffset);
        int ink = ColorUtil.withAlpha(ColorUtil.lerp(0xFFFFFFFF, accent, 0.30f), alpha(132f * strength));
        int glint = ColorUtil.withAlpha(0xFFF1F7FF, alpha(110f * strength * MathHelper.sin(phase * MathHelper.PI)));
        int frame = ColorUtil.withAlpha(accent, alpha((140f + 35f * MathHelper.sin(phase * MathHelper.TAU)) * strength));

        matrices.push();
        matrices.translate(0, hit.getPos().y - state.y + 0.012 + MathHelper.fractionalPart(state.uniqueOffset) * 0.003, 0);
        if (sprite != null) {
            float width = sprite.getContents().getWidth();
            float height = sprite.getContents().getHeight();
            float side = Math.max(width, height);
            float halfX = 0.265f * width / side;
            float halfZ = 0.265f * height / side;
            queue.submitCustom(matrices, RenderLayers.entityTranslucentEmissiveNoOutline(sprite.getAtlasId()), (entry, vertices) -> {
                drawSprite(entry, vertices, sprite, halfX, halfZ, 0f, 1f, 0f, ink);
                float sweep = phase * 1.26f - 0.13f;
                float from = Math.max(0f, sweep - 0.075f);
                float to = Math.min(1f, sweep + 0.075f);
                if (to > from && (glint >>> 24) > 0) drawSprite(entry, vertices, sprite, halfX, halfZ, from, to, 0.002f, glint);
            });
        }
        queue.submitCustom(matrices, RenderLayers.debugQuads(), (entry, vertices) -> drawCorners(entry, vertices, frame));
        matrices.pop();
    }

    private static Sprite findSprite(ItemRenderStateAccessor item) {
        Sprite fallback = null;
        for (int layer = 0; layer < item.getLayerCount(); layer++) {
            for (var quad : item.getLayers()[layer].getQuads()) {
                Sprite sprite = quad.sprite();
                if (sprite == null || sprite.getContents().getId().getPath().equals("missingno")) continue;
                if (quad.face() == Direction.SOUTH || quad.face() == Direction.NORTH) return sprite;
                if (fallback == null) fallback = sprite;
            }
        }
        return fallback;
    }

    private static void drawSprite(MatrixStack.Entry entry, VertexConsumer vertices, Sprite sprite, float halfX,
                                   float halfZ, float from, float to, float y, int color) {
        float z0 = MathHelper.lerp(from, -halfZ, halfZ);
        float z1 = MathHelper.lerp(to, -halfZ, halfZ);
        float v0 = MathHelper.lerp(from, sprite.getMinV(), sprite.getMaxV());
        float v1 = MathHelper.lerp(to, sprite.getMinV(), sprite.getMaxV());
        float u0 = sprite.getMinU();
        float u1 = sprite.getMaxU();
        texturedVertex(entry, vertices, -halfX, y, z0, u0, v0, color);
        texturedVertex(entry, vertices, -halfX, y, z1, u0, v1, color);
        texturedVertex(entry, vertices, halfX, y, z1, u1, v1, color);
        texturedVertex(entry, vertices, halfX, y, z0, u1, v0, color);
    }

    private static void texturedVertex(MatrixStack.Entry entry, VertexConsumer vertices, float x, float y, float z,
                                       float u, float v, int color) {
        vertices.vertex(entry, x, y, z).color(color).texture(u, v)
                .overlay(OverlayTexture.DEFAULT_UV).light(15728880).normal(entry, 0f, 1f, 0f);
    }

    private static void drawCorners(MatrixStack.Entry entry, VertexConsumer vertices, int color) {
        float outer = 0.33f;
        float inset = 0.018f;
        float inner = 0.225f;
        for (int x = -1; x <= 1; x += 2) {
            for (int z = -1; z <= 1; z += 2) {
                quad(entry, vertices, x * outer, z * outer, x * inner, z * (outer - inset), color);
                quad(entry, vertices, x * outer, z * (outer - inset), x * (outer - inset), z * inner, color);
            }
        }
    }

    private static void quad(MatrixStack.Entry entry, VertexConsumer vertices, float x0, float z0, float x1, float z1, int color) {
        float left = Math.min(x0, x1);
        float right = Math.max(x0, x1);
        float near = Math.min(z0, z1);
        float far = Math.max(z0, z1);
        vertices.vertex(entry, left, 0f, near).color(color);
        vertices.vertex(entry, left, 0f, far).color(color);
        vertices.vertex(entry, right, 0f, far).color(color);
        vertices.vertex(entry, right, 0f, near).color(color);
    }

    private static int alpha(float value) {
        return MathHelper.clamp(Math.round(value), 0, 255);
    }
}
