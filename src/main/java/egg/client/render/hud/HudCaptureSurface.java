package egg.client.render.hud;

import com.mojang.blaze3d.systems.RenderSystem;
import egg.client.mixin.GameRendererInvoker;
import egg.client.render.msdf.pipeline.DrawBatcher;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.gui.render.state.GuiRenderState;
import net.minecraft.client.render.OutlineVertexConsumerProvider;
import net.minecraft.client.render.command.OrderedRenderCommandQueueImpl;
import net.minecraft.client.render.command.RenderDispatcher;
import net.minecraft.client.render.fog.FogRenderer;

import java.util.List;
import java.util.function.Consumer;

public final class HudCaptureSurface implements AutoCloseable {
    private static HudCaptureSurface active;

    private SimpleFramebuffer framebuffer;
    private GuiRenderState guiState;
    private GuiRenderer guiRenderer;
    private RenderDispatcher itemRenderer;
    private int width;
    private int height;

    public static Framebuffer framebuffer(Framebuffer original) {
        return active == null ? original : active.framebuffer;
    }

    public static int width(int original) {
        return active == null ? original : active.width;
    }

    public static int height(int original) {
        return active == null ? original : active.height;
    }

    public static boolean isActive() {
        return active != null;
    }

    public Framebuffer capture(int width, int height, Consumer<DrawContext> draw) {
        MinecraftClient client = MinecraftClient.getInstance();
        this.width = width;
        this.height = height;
        int scale = client.getWindow().getScaleFactor();
        int textureWidth = width * scale;
        int textureHeight = height * scale;
        if (framebuffer == null) {
            framebuffer = new SimpleFramebuffer("egg_target_hud", textureWidth, textureHeight, true);
        } else if (framebuffer.textureWidth != textureWidth || framebuffer.textureHeight != textureHeight) {
            framebuffer.resize(textureWidth, textureHeight);
        }
        if (guiRenderer == null) {
            guiState = new GuiRenderState();
            var consumers = client.getBufferBuilders().getEntityVertexConsumers();
            var queue = new OrderedRenderCommandQueueImpl();
            itemRenderer = new RenderDispatcher(queue, client.getBlockRenderManager(), consumers, client.getAtlasManager(),
                    new OutlineVertexConsumerProvider(), consumers, client.textRenderer);
            guiRenderer = new GuiRenderer(guiState, consumers, queue, itemRenderer, List.of());
        }

        DrawBatcher.flushPending();
        boolean wasBatching = DrawBatcher.isEnabled();
        var projection = RenderSystem.getProjectionMatrixBuffer();
        var projectionType = RenderSystem.getProjectionType();
        var originalColor = RenderSystem.outputColorTextureOverride;
        var originalDepth = RenderSystem.outputDepthTextureOverride;
        var originalFog = RenderSystem.getShaderFog();
        var originalLights = RenderSystem.getShaderLights();
        var noFog = ((GameRendererInvoker) client.gameRenderer).egg$getFogRenderer().getFogBuffer(FogRenderer.FogType.NONE);
        var modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.identity();
        active = this;
        try {
            RenderSystem.setShaderFog(noFog);
            RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(
                    framebuffer.getColorAttachment(), 0, framebuffer.getDepthAttachment(), 1.0);
            DrawBatcher.setEnabledSilent(true);
            draw.accept(new DrawContext(client, guiState, -1, -1));
            DrawBatcher.flushPending();
            guiRenderer.incrementFrame();
            guiRenderer.render(noFog);
            return framebuffer;
        } finally {
            DrawBatcher.setEnabledSilent(wasBatching);
            active = null;
            guiState.clear();
            modelView.popMatrix();
            RenderSystem.setProjectionMatrix(projection, projectionType);
            RenderSystem.outputColorTextureOverride = originalColor;
            RenderSystem.outputDepthTextureOverride = originalDepth;
            RenderSystem.setShaderFog(originalFog);
            RenderSystem.setShaderLights(originalLights);
        }
    }

    @Override
    public void close() {
        if (guiRenderer != null) {
            guiRenderer.close();
            itemRenderer.close();
            guiRenderer = null;
            itemRenderer = null;
            guiState = null;
        }
        if (framebuffer != null) {
            framebuffer.delete();
            framebuffer = null;
        }
    }
}
