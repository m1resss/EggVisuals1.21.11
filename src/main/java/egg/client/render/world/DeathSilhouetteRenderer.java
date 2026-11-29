package egg.client.render.world;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import egg.client.render.shader.FlameUniformStorage;
import egg.client.render.shader.FlameUniforms;
import egg.client.render.shader.FullscreenPass;
import egg.client.render.shader.GlStateSnapshot;
import egg.client.render.shader.Pipelines;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.command.RenderDispatcher;
import net.minecraft.client.render.entity.EntityRenderManager;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class DeathSilhouetteRenderer {
    private static final int MAX_SILHOUETTES = 8;

    private final List<Silhouette> entries = new ArrayList<>();
    private SimpleFramebuffer target;

    public void capture(PlayerEntity player) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null || player == null) return;

        float tickDelta = client.getRenderTickCounter().getTickProgress(false);
        EntityRenderState model = captureModel(client.getEntityRenderDispatcher().getRenderer(player), player, tickDelta);
        model.displayName = null;
        model.outlineColor = EntityRenderState.NO_OUTLINE;
        model.shadowPieces.clear();
        model.shadowRadius = 0;
        model.leashDatas = null;
        model.onFire = false;
        model.light = LightmapTextureManager.MAX_LIGHT_COORDINATE;
        if (model instanceof LivingEntityRenderState living) living.hurt = false;

        float yawRad = player.getYaw(tickDelta) * MathHelper.RADIANS_PER_DEGREE;
        Vec3d backDir = new Vec3d(MathHelper.sin(yawRad), 0.18, -MathHelper.cos(yawRad));

        if (entries.size() >= MAX_SILHOUETTES) {
            entries.removeFirst();
        }
        entries.add(new Silhouette(client.world, new Vec3d(model.x, model.y, model.z), backDir, model, System.nanoTime()));
    }

    private static <S extends EntityRenderState> S captureModel(EntityRenderer<? super PlayerEntity, S> renderer,
                                                               PlayerEntity player, float tickDelta) {
        S snapshot = renderer.createRenderState();
        renderer.updateRenderState(player, snapshot, tickDelta);
        return snapshot;
    }

    public void render(Camera camera, GpuBufferSlice fog, float durationSeconds, int colorRgb,
                       boolean glitchEnabled, boolean glowEnabled, int motionMode) {
        if (entries.isEmpty()) return;
        MinecraftClient client = MinecraftClient.getInstance();
        long durationNanos = Math.max(200_000_000L, (long) (durationSeconds * 1_000_000_000.0));
        long now = System.nanoTime();
        entries.removeIf(e -> e.world() != client.world || now - e.started() >= durationNanos);
        if (entries.isEmpty()) return;

        Framebuffer screen = client.getFramebuffer();
        if (screen.getDepthAttachment() == null || screen.textureWidth <= 0 || screen.textureHeight <= 0) return;
        if (target == null) {
            target = new SimpleFramebuffer("egg_death_silhouette", screen.textureWidth, screen.textureHeight, true);
        } else if (target.textureWidth != screen.textureWidth || target.textureHeight != screen.textureHeight) {
            target.resize(screen.textureWidth, screen.textureHeight);
        }

        Vec3d cameraPos = camera.getCameraPos();
        CameraRenderState cameraState = new CameraRenderState();
        cameraState.pos = cameraPos;
        cameraState.entityPos = cameraPos;
        cameraState.blockPos = BlockPos.ofFloored(cameraPos);
        cameraState.initialized = camera.isReady();
        cameraState.orientation = camera.getRotation();

        entries.sort(Comparator.comparingDouble((Silhouette s) -> s.origin().squaredDistanceTo(cameraPos)).reversed());
        EntityRenderManager manager = client.getEntityRenderDispatcher();
        RenderDispatcher dispatcher = client.gameRenderer.getEntityRenderDispatcher();
        var consumers = client.getBufferBuilders().getEntityVertexConsumers();
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        var sampler = RenderSystem.getSamplerCache().get(FilterMode.NEAREST);
        GpuBufferSlice previousFog = RenderSystem.getShaderFog();
        GpuTextureView previousColor = RenderSystem.outputColorTextureOverride;
        GpuTextureView previousDepth = RenderSystem.outputDepthTextureOverride;
        GlStateSnapshot glState = GlStateSnapshot.capture();
        consumers.draw();
        try {
            RenderSystem.setShaderFog(fog);
            for (Silhouette s : entries) {
                float elapsedSec = (now - s.started()) / 1_000_000_000.0f;
                float progress = MathHelper.clamp(elapsedSec / durationSeconds, 0.0f, 1.0f);
                float ease = 1.0f - (1.0f - progress) * (1.0f - progress) * (1.0f - progress);
                float opacity = 0.72f * smoothstep(progress / 0.08f) * (1.0f - smoothstep((progress - 0.35f) / 0.65f));
                if (opacity <= 0.004f) continue;

                Vec3d drift = switch (motionMode) {
                    case 1 -> new Vec3d(0.0, 0.06 + 1.35 * ease, 0.0); // Взлёт
                    case 2 -> s.backDir().multiply(0.95 * ease).add(0.0, 0.25 * ease, 0.0); // Отдача
                    default -> Vec3d.ZERO; // На месте
                };
                Vec3d offset = s.origin().add(drift).subtract(cameraPos);
                MatrixStack matrices = new MatrixStack();
                matrices.translate(offset.x, offset.y, offset.z);

                encoder.clearColorTexture(target.getColorAttachment(), 0);
                target.copyDepthFrom(screen);
                RenderSystem.outputColorTextureOverride = target.getColorAttachmentView();
                RenderSystem.outputDepthTextureOverride = target.getDepthAttachmentView();
                EntityRenderState model = s.model();
                manager.getRenderer(model).render(model, matrices, dispatcher.getQueue(), cameraState);
                dispatcher.render();
                consumers.draw();

                RenderSystem.outputColorTextureOverride = previousColor;
                RenderSystem.outputDepthTextureOverride = previousDepth;

                int tint = (Math.round(opacity * 255.0f) << 24) | (colorRgb & 0x00FFFFFF);
                GpuBufferSlice uniforms = FlameUniformStorage.write(new FlameUniforms(
                        elapsedSec,
                        progress,
                        glitchEnabled ? 1.0f : 0.0f,
                        glowEnabled ? 1.0f : 0.0f,
                        0.0f, 0.0f, 0.0f, 0.0f, 0.0f
                ));
                FullscreenPass.compositeWithFlame(Pipelines.TOTEM_SILHOUETTE, screen.getColorAttachmentView(),
                        target.getColorAttachmentView(), sampler, tint, uniforms);
            }
        } finally {
            RenderSystem.outputColorTextureOverride = previousColor;
            RenderSystem.outputDepthTextureOverride = previousDepth;
            RenderSystem.setShaderFog(previousFog);
            glState.restore();
        }
    }

    public void clear() {
        entries.clear();
        if (target != null) {
            target.delete();
            target = null;
        }
    }

    private static float smoothstep(float progress) {
        float t = MathHelper.clamp(progress, 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }

    private record Silhouette(ClientWorld world, Vec3d origin, Vec3d backDir, EntityRenderState model, long started) {
    }
}
