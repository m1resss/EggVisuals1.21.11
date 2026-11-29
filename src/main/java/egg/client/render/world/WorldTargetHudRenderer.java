package egg.client.render.world;

import egg.client.render.ItemRenderHelper;
import egg.client.render.hud.TargetPortrait;
import egg.client.ui.theme.Theme;
import egg.client.util.ColorUtil;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemDisplayContext;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.function.BiConsumer;

public final class WorldTargetHudRenderer {
    private static final int LIGHT = LightmapTextureManager.MAX_LIGHT_COORDINATE;
    private static final float WORLD_PIXEL = 0.0122f;
    private static final EquipmentSlot[] EQUIPMENT = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
            EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};

    private LivingEntity attached;
    private Vec3d front;
    private Vec3d right;
    private float yaw;

    public void reset() {
        attached = null;
    }

    public void render(Camera camera, VertexConsumerProvider.Immediate buffers, float tickDelta,
                       LivingEntity target, TargetPortrait portrait, Style style, Health health, ItemStack consumed) {
        if (!camera.isReady() || style.alpha < 0.02f) return;
        Vec3d targetPos = new Vec3d(
                MathHelper.lerp(tickDelta, target.lastRenderX, target.getX()),
                MathHelper.lerp(tickDelta, target.lastRenderY, target.getY()) + target.getHeight() * 0.72,
                MathHelper.lerp(tickDelta, target.lastRenderZ, target.getZ()));
        Vec3d eye = camera.getCameraPos();
        if (attached != target) {
            attached = target;
            Vec3d direction = eye.subtract(targetPos).multiply(1, 0, 1);
            front = direction.lengthSquared() < 1e-5 ? new Vec3d(0, 0, 1) : direction.normalize();
            right = new Vec3d(front.z, 0, -front.x);
            yaw = (float) Math.atan2(front.x, front.z);
        }

        float width = style.split ? 155f : 134f;
        float height = style.split ? 34f : 44f;
        float unit = WORLD_PIXEL * style.scale;
        double separation = target.getWidth() * 0.5 + 0.28 + width * unit * 0.5;
        Vec3d center = targetPos.add(right.multiply(separation)).add(front.multiply(0.07)).subtract(eye);
        if (center.dotProduct(front) > -0.04) return;

        MatrixStack pose = new MatrixStack();
        pose.translate(center.x, center.y, center.z);
        pose.multiply(RotationAxis.POSITIVE_Y.rotation(yaw));
        pose.scale(unit, -unit, unit);
        pose.translate(-width * 0.5f, -height * 0.5f, 0);
        Matrix4f panel = pose.peek().getPositionMatrix();

        MinecraftClient client = MinecraftClient.getInstance();
        TextRenderer font = client.textRenderer;
        float infoX = 39f;
        float portraitSize = 26f;
        float portraitX = style.split ? 3f : 5f;
        float portraitY = style.split ? 4f : 5f;
        float alpha = style.alpha;
        int face = ColorUtil.lerp(0xFF151820, Theme.getAccent() | 0xFF000000, style.gradient * 0.15f);
        int backdrop = ColorUtil.withAlphaFloat(face, alpha * style.opacity);
        int rim = ColorUtil.withAlphaFloat(0xFF6F7588, alpha * style.opacity * 0.78f);
        VertexConsumer shapes = buffers.getBuffer(RenderLayers.debugQuads());
        if (style.split) {
            roundBox(shapes, panel, 0, 1, 32, height - 2, 5f, 0, rim);
            roundBox(shapes, panel, 1, 2, 30, height - 4, 4f, 0.15f, backdrop);
            roundBox(shapes, panel, 35, 0, width - 35, height, 5f, 0, rim);
            roundBox(shapes, panel, 36, 1, width - 37, height - 2, 4f, 0.15f, backdrop);
        } else {
            roundBox(shapes, panel, 0, 0, width, height, 6f, 0, rim);
            roundBox(shapes, panel, 1, 1, width - 2, height - 2, 5f, 0.15f, backdrop);
        }

        float ratio = Math.clamp(health.value / health.max, 0, 1);
        int healthColor = ColorUtil.lerp(0xFFFF676E, 0xFF77E5A6, ratio);
        float nameY = style.split ? 5 : 6;
        float equipY = style.split ? 18f : 17f;
        float endX = width - 6f;
        String hp = Integer.toString(Math.max(0, Math.round(health.value + health.absorption))) + " hp";
        float hpX = endX - font.getWidth(hp);
        if (style.split) {
            roundBox(shapes, panel, hpX - 3, nameY - 1, font.getWidth(hp) + 6, 10, 3, 0.28f,
                    ColorUtil.withAlphaFloat(healthColor, 0.20f * alpha));
        } else {
            float trackWidth = width - 12f;
            roundBox(shapes, panel, 6, 35, trackWidth, 4, 2, 0.29f, ColorUtil.withAlphaFloat(0xFF3C4150, alpha));
            float ghost = Math.clamp(health.ghost / health.max, ratio, 1f);
            if (ghost > ratio) roundBox(shapes, panel, 6, 35, trackWidth * ghost, 4, 2, 0.36f,
                    ColorUtil.withAlphaFloat(healthColor, alpha * 0.43f));
            if (ratio > 0) roundBox(shapes, panel, 6, 35, trackWidth * ratio, 4, 2, 0.43f,
                    ColorUtil.withAlphaFloat(healthColor, alpha));
            float shield = Math.clamp(health.absorption / health.max, 0f, 1f - ratio);
            if (shield > 0) roundBox(shapes, panel, 6 + trackWidth * ratio, 35, trackWidth * shield, 4, 2, 0.44f,
                    ColorUtil.withAlphaFloat(0xFFFFD277, alpha));
        }

        int count = style.split ? EQUIPMENT.length : EQUIPMENT.length - 1;
        float stride = (endX - infoX) / count;
        float slotSize = Math.min(13, stride - 2);
        for (int i = 0; i < count; i++) {
            float x = infoX + i * stride;
            roundBox(shapes, panel, x, equipY, slotSize, slotSize, 2, 0.26f,
                    ColorUtil.withAlphaFloat(0xFF49505E, 0.44f * alpha));
        }
        if (style.hitParticles && target.hurtTime > 0) {
            float age = Math.clamp((10f - target.hurtTime + tickDelta) / 10f, 0, 1);
            for (int i = 0; i < 5; i++) {
                float x = hpX + (i - 2) * (2 + age * 7);
                float y = nameY - age * (4 + i % 3 * 4);
                rect(shapes, panel, x, y, 1, 1, 0.58f, ColorUtil.withAlphaFloat(healthColor, alpha * (1 - age)));
            }
        }
        buffers.draw(RenderLayers.debugQuads());

        if (portrait != null) drawPortrait(buffers, panel, portrait, portraitX, portraitY, portraitSize,
                target.hurtTime, consumed.isEmpty() ? alpha : alpha * 0.45f);
        Matrix4f labelPose = new Matrix4f(panel).translate(0, 0, 0.75f);
        String name = font.trimToWidth(target.getName().getString(), Math.max(0, (int) (hpX - infoX - 5)));
        font.draw(name, infoX, nameY, ColorUtil.withAlphaFloat(0xFFF0F2FA, alpha), false, labelPose, buffers,
                TextRenderer.TextLayerType.NORMAL, 0, LIGHT);
        font.draw(hp, hpX, nameY, ColorUtil.withAlphaFloat(healthColor, alpha), false, labelPose, buffers,
                TextRenderer.TextLayerType.NORMAL, 0, LIGHT);

        float itemSize = slotSize * 0.82f * alpha;
        ItemRenderHelper.renderItems(target, ItemDisplayContext.GUI, buffers, LIGHT, submit -> {
            for (int i = 0; i < count; i++) {
                ItemStack stack = target.getEquippedStack(EQUIPMENT[i]);
                if (stack.isEmpty()) continue;
                float x = infoX + i * stride + slotSize * 0.5f;
                submitItem(pose, submit, stack, x, equipY + slotSize * 0.5f, itemSize);
            }
            if (!consumed.isEmpty()) {
                submitItem(pose, submit, consumed, portraitX + portraitSize * 0.5f, portraitY + portraitSize * 0.5f,
                        portraitSize * 0.73f * alpha);
            }
        });
        for (int i = 0; i < count; i++) {
            ItemStack stack = target.getEquippedStack(EQUIPMENT[i]);
            if (style.durability && stack.isDamageable()) {
                String percent = Math.round(100f * (stack.getMaxDamage() - stack.getDamage()) / stack.getMaxDamage()) + "%";
                Matrix4f label = new Matrix4f(panel).translate(infoX + i * stride, equipY + slotSize - 5f, 7f).scale(0.57f);
                font.draw(percent, 0, 0, ColorUtil.withAlphaFloat(0xFFF0F4FF, alpha), true, label, buffers,
                        TextRenderer.TextLayerType.NORMAL, 0, LIGHT);
            }
        }
        buffers.draw();
    }

    private static void submitItem(MatrixStack pose, BiConsumer<ItemStack, MatrixStack> submit, ItemStack stack,
                                   float x, float y, float scale) {
        pose.push();
        pose.translate(x, y, 2f);
        pose.scale(scale, -scale, scale);
        submit.accept(stack, pose);
        pose.pop();
    }

    private static void drawPortrait(VertexConsumerProvider.Immediate buffers, Matrix4f matrix, TargetPortrait portrait,
                                     float x, float y, float size, int hurt, float alpha) {
        var layer = RenderLayers.entityTranslucentEmissiveNoOutline(portrait.texture());
        var verts = buffers.getBuffer(layer);
        int tint = ColorUtil.withAlphaFloat(ColorUtil.lerp(0xFFFFFFFF, 0xFFFF7790, Math.clamp(hurt / 10f, 0, 1)), alpha);
        portraitVertex(verts, matrix, x, y, portrait.u0(), portrait.v0(), tint);
        portraitVertex(verts, matrix, x, y + size, portrait.u0(), portrait.v1(), tint);
        portraitVertex(verts, matrix, x + size, y + size, portrait.u1(), portrait.v1(), tint);
        portraitVertex(verts, matrix, x + size, y, portrait.u1(), portrait.v0(), tint);
        buffers.draw(layer);
    }

    private static void portraitVertex(VertexConsumer out, Matrix4f mat, float x, float y, float u, float v, int tint) {
        out.vertex(mat, x, y, 0.58f).color(tint).texture(u, v).overlay(OverlayTexture.DEFAULT_UV).light(LIGHT).normal(0, 0, 1);
    }

    private static void roundBox(VertexConsumer out, Matrix4f mat, float x, float y, float w, float h,
                                 float r, float z, int color) {
        if (w <= 0 || h <= 0) return;
        r = Math.min(r, Math.min(w, h) * 0.5f);
        rect(out, mat, x + r, y, w - 2 * r, h, z, color);
        rect(out, mat, x, y + r, r, h - 2 * r, z, color);
        rect(out, mat, x + w - r, y + r, r, h - 2 * r, z, color);
        for (int corner = 0; corner < 4; corner++) {
            float cx = x + (corner == 0 || corner == 3 ? w - r : r);
            float cy = y + (corner < 2 ? h - r : r);
            for (int i = 0; i < 5; i++) {
                float start = (corner + i / 5f) * MathHelper.HALF_PI;
                float end = start + MathHelper.HALF_PI / 5f;
                out.vertex(mat, cx, cy, z).color(color);
                out.vertex(mat, cx + MathHelper.cos(end) * r, cy + MathHelper.sin(end) * r, z).color(color);
                out.vertex(mat, cx + MathHelper.cos(start) * r, cy + MathHelper.sin(start) * r, z).color(color);
                out.vertex(mat, cx, cy, z).color(color);
            }
        }
    }

    private static void rect(VertexConsumer out, Matrix4f mat, float x, float y, float w, float h, float z, int color) {
        if (w <= 0 || h <= 0) return;
        out.vertex(mat, x, y, z).color(color);
        out.vertex(mat, x, y + h, z).color(color);
        out.vertex(mat, x + w, y + h, z).color(color);
        out.vertex(mat, x + w, y, z).color(color);
    }

    public record Style(boolean split, float scale, float alpha, float opacity, float gradient,
                        boolean durability, boolean hitParticles) {}
    public record Health(float value, float max, float ghost, float absorption) {}
}
