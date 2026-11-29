package egg.client.mixin;

import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.fog.FogRenderer;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(GameRenderer.class)
public interface GameRendererInvoker {
    @Accessor("fogRenderer")
    FogRenderer egg$getFogRenderer();

    @Invoker("getFov")
    float invokeGetFov(Camera camera, float tickDelta, boolean changingFov);

    @Invoker("setPostProcessor")
    void invokeSetPostProcessor(Identifier id);
}
