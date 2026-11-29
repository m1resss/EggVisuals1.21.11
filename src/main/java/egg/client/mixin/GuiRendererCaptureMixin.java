package egg.client.mixin;

import egg.client.render.hud.HudCaptureSurface;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.util.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(GuiRenderer.class)
public class GuiRendererCaptureMixin {
    @Redirect(method = "renderPreparedDraws", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/MinecraftClient;getFramebuffer()Lnet/minecraft/client/gl/Framebuffer;"))
    private Framebuffer egg$hudFramebuffer(MinecraftClient client) {
        return HudCaptureSurface.framebuffer(client.getFramebuffer());
    }

    @Redirect(method = "renderPreparedDraws", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/util/Window;getFramebufferWidth()I"))
    private int egg$hudWidth(Window window) {
        return HudCaptureSurface.isActive() ? HudCaptureSurface.width(0) * window.getScaleFactor() : window.getFramebufferWidth();
    }

    @Redirect(method = "renderPreparedDraws", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/util/Window;getFramebufferHeight()I"))
    private int egg$hudHeight(Window window) {
        return HudCaptureSurface.isActive() ? HudCaptureSurface.height(0) * window.getScaleFactor() : window.getFramebufferHeight();
    }
}
