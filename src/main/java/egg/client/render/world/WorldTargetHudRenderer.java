package egg.client.render.world;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.VertexFormat.DrawMode;
import egg.client.render.hud.HudCaptureSurface;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.util.ColorUtil;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.function.Consumer;

public final class WorldTargetHudRenderer {
    private static final float WORLD_PIXEL = 0.0132f;
    public static final int PADDING = 24;
    private static final RenderPipeline PANEL = RenderPipelines.register(
            RenderPipeline.builder()
                    .withLocation(Identifier.of("egg", "pipeline/target_hud_panel"))
                    .withVertexShader(Identifier.of("egg", "core/world/jump_caustic"))
                    .withFragmentShader(Identifier.of("egg", "core/world/target_hud_panel"))
                    .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
                    .withUniform("Projection", UniformType.UNIFORM_BUFFER)
                    .withSampler("Sampler0")
                    .withBlend(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA)
                    .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
                    .withDepthWrite(false)
                    .withCull(false)
                    .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
                    .build());

    private final HudCaptureSurface surface = new HudCaptureSurface();
    private BufferAllocator allocator;
    private LivingEntity attached;
    private Vec3d front;
    private Vec3d right;

    public void reset() {
        attached = null;
    }

    public void close() {
        reset();
        surface.close();
        if (allocator != null) {
            allocator.close();
            allocator = null;
        }
    }

    public void render(Camera camera, float tickDelta, LivingEntity target, int width, int height,
                       float scale, float revealScale, float alpha, Consumer<DrawContext> draw) {
        if (!camera.isReady() || alpha < 0.02f) return;
        Vec3d targetPos = new Vec3d(
                MathHelper.lerp(tickDelta, target.lastRenderX, target.getX()),
                MathHelper.lerp(tickDelta, target.lastRenderY, target.getY()) + target.getHeight() * 0.64,
                MathHelper.lerp(tickDelta, target.lastRenderZ, target.getZ()));
        Vec3d eye = camera.getCameraPos();
        if (attached != target) {
            attached = target;
            Vec3d direction = eye.subtract(targetPos).multiply(1, 0, 1);
            front = direction.lengthSquared() < 1e-5 ? new Vec3d(0, 0, 1) : direction.normalize();
            right = new Vec3d(front.z, 0, -front.x);
        }

        double separation = target.getWidth() * 0.5 + 0.29 + width * WORLD_PIXEL * scale * 0.5;
        Vec3d center = targetPos.subtract(right.multiply(separation)).add(front.multiply(0.04)).subtract(eye);
        if (center.dotProduct(front) > -0.04) return;

        int canvasWidth = width + PADDING * 2;
        int canvasHeight = height + PADDING * 2;
        var framebuffer = surface.capture(canvasWidth, canvasHeight, draw);
        float unit = WORLD_PIXEL * scale * revealScale;
        Vec3d across = right.multiply(canvasWidth * unit * 0.5);
        float halfHeight = canvasHeight * unit * 0.5f;
        int color = ColorUtil.withAlphaFloat(0xFFFFFFFF, alpha);

        if (allocator == null) allocator = new BufferAllocator(256);
        try {
            BufferBuilder mesh = new BufferBuilder(allocator, DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
            vertex(mesh, center.subtract(across), halfHeight, 0f, 1f, color);
            vertex(mesh, center.subtract(across), -halfHeight, 0f, 0f, color);
            vertex(mesh, center.add(across), -halfHeight, 1f, 0f, color);
            vertex(mesh, center.add(across), halfHeight, 1f, 1f, color);
            MeshDrawUtil.drawWithTexture(PANEL, mesh.end(), framebuffer.getColorAttachmentView(),
                    RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
        } finally {
            allocator.reset();
        }
    }

    private static void vertex(BufferBuilder mesh, Vec3d base, float y, float u, float v, int color) {
        mesh.vertex((float) base.x, (float) base.y + y, (float) base.z).texture(u, v).color(color);
    }
}
