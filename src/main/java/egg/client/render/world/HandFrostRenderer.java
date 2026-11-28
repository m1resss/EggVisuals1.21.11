package egg.client.render.world;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexFormat.DrawMode;
import egg.client.render.shader.FrameBufferPool;
import egg.client.render.shader.FullscreenPass;
import egg.client.render.shader.GlStateSnapshot;
import egg.client.render.shader.Pipelines;
import egg.client.render.shader.ProjectionUtil;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CampfireBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.DynamicUniformStorage;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.GpuSampler;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.command.RenderDispatcher;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LightType;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;

public final class HandFrostRenderer {
    private static final float HEAT_RADIUS = 5.2f;
    private static final int ROOF_SCAN_HEIGHT = 18;
    private static final List<ArmDraw> capturedArms = new ArrayList<>(2);
    private static final List<ItemFrame> capturedItems = new ArrayList<>(2);
    private static final Matrix4f IDENTITY = new Matrix4f();
    private static final Matrix4f invHandProj = new Matrix4f();
    private static final Matrix4f workItemMat = new Matrix4f();
    private static final Vector3f sunViewDir = new Vector3f();
    private static final Vector3f workCenter = new Vector3f();
    private static final Quaternionf invCamRot = new Quaternionf();
    private static final BlockPos.Mutable scanPos = new BlockPos.Mutable();

    private static SimpleFramebuffer handColorCopy;
    private static SimpleFramebuffer handDepthCopy;
    private static SimpleFramebuffer armMask;
    private static DynamicUniformStorage<HandFrostUniform> uniforms;
    private static BufferAllocator quadAllocator;
    private static boolean capturingArms;
    private static float cachedSkyFactor = 0.88f;

    private float frost;
    private float prevFrost;
    private float meltWarmth;
    private float prevMeltWarmth;
    private boolean indoorCached;
    private float campfireHeatCached;
    private int scanCooldown;

    public static boolean isCapturingArms() {
        return capturingArms;
    }

    public static void beginHandCapture() {
        capturedArms.clear();
        capturedItems.clear();
        capturingArms = true;
    }

    public static void endHandCapture() {
        capturingArms = false;
    }

    public static void recordArm(ModelPart arm, PlayerEntityModel model, MatrixStack matrices,
                                 RenderLayer layer, int light, int overlay, Sprite sprite) {
        if (!capturingArms || model == null) return;
        MatrixStack copy = new MatrixStack();
        MatrixStack.Entry src = matrices.peek();
        copy.peek().getPositionMatrix().set(src.getPositionMatrix());
        copy.peek().getNormalMatrix().set(src.getNormalMatrix());
        capturedArms.add(new ArmDraw(
                arm, model, model.leftSleeve.visible, model.rightSleeve.visible,
                copy, layer, light, overlay, sprite
        ));
    }

    public static void recordItemMatrix(MatrixStack matrices) {
        if (!capturingArms || matrices == null) return;
        workItemMat.set(RenderSystem.getModelViewMatrix()).mul(matrices.peek().getPositionMatrix());
        if (Math.abs(workItemMat.determinant()) < 1.0e-6f) return;
        workItemMat.transformPosition(workCenter.set(0.0f, 0.0f, 0.0f));
        for (ItemFrame existing : capturedItems) {
            if (existing.center.distanceSquared(workCenter) < 0.0225f) {
                return;
            }
        }
        if (capturedItems.size() >= 2) return;
        Matrix4f viewToItem = new Matrix4f(workItemMat).invert();
        capturedItems.add(new ItemFrame(viewToItem, new Vector3f(workCenter)));
    }

    public static boolean canApply(MinecraftClient client, float frostAmount) {
        if (client == null || client.player == null || frostAmount <= 0.005f || !GlStateSnapshot.isOpenGl()) {
            return false;
        }
        if (client.player.getMainHandStack().isEmpty() && client.player.getOffHandStack().isEmpty()) {
            return false;
        }
        Framebuffer frame = client.getFramebuffer();
        if (frame == null || frame.getColorAttachmentView() == null || frame.getDepthAttachmentView() == null) {
            return false;
        }
        if (RenderSystem.outputColorTextureOverride != null
                && RenderSystem.outputColorTextureOverride != frame.getColorAttachmentView()) {
            return false;
        }
        return RenderSystem.outputDepthTextureOverride == null
                || RenderSystem.outputDepthTextureOverride == frame.getDepthAttachmentView();
    }

    public static void applyFrost(MinecraftClient client, Camera camera, RenderDispatcher dispatcher,
                                  VertexConsumerProvider.Immediate immediate, float handFovDeg,
                                  float frostAmount, float meltWarmth, float clockSec) {
        Framebuffer frame = client.getFramebuffer();
        if (frame == null || frame.getColorAttachmentView() == null || frame.getDepthAttachmentView() == null) {
            capturedArms.clear();
            capturedItems.clear();
            return;
        }

        handColorCopy = resize(handColorCopy, "Egg hand frost color", frame, false);
        handDepthCopy = resize(handDepthCopy, "Egg hand frost depth", frame, true);
        boolean hasArms = !capturedArms.isEmpty();
        if (hasArms || armMask == null) {
            armMask = resize(armMask, "Egg hand frost arms", frame, true);
        }

        try (var ignored = FullscreenPass.guardState()) {
            var nearest = RenderSystem.getSamplerCache().get(FilterMode.NEAREST);
            FullscreenPass.blitUnflipped(Pipelines.COLOR_COPY, handColorCopy, frame.getColorAttachmentView(), nearest, 0);
            handDepthCopy.copyDepthFrom(frame);
            if (hasArms) {
                renderArmMask(dispatcher, immediate);
            }
            float aspect = frame.textureWidth / (float) Math.max(1, frame.textureHeight);
            invHandProj.setPerspective(handFovDeg * MathHelper.RADIANS_PER_DEGREE, aspect, 0.05f, 100.0f).invert();
            computeLightVector(client, camera);
            compositeFrost(frame, frostAmount, meltWarmth, clockSec, hasArms, nearest);
        } finally {
            capturedArms.clear();
            capturedItems.clear();
        }
    }

    private static void renderArmMask(RenderDispatcher dispatcher, VertexConsumerProvider.Immediate immediate) {
        GlStateSnapshot snapshot = GlStateSnapshot.capture();
        RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(
                armMask.getColorAttachment(), 0, armMask.getDepthAttachment(), 1.0);
        GpuTextureView prevColor = RenderSystem.outputColorTextureOverride;
        GpuTextureView prevDepth = RenderSystem.outputDepthTextureOverride;
        RenderSystem.outputColorTextureOverride = armMask.getColorAttachmentView();
        RenderSystem.outputDepthTextureOverride = armMask.getDepthAttachmentView();
        try {
            var queue = dispatcher.getQueue();
            for (ArmDraw draw : capturedArms) {
                boolean prevLeftSleeve = draw.model.leftSleeve.visible;
                boolean prevRightSleeve = draw.model.rightSleeve.visible;
                draw.model.leftSleeve.visible = draw.leftSleeveVisible;
                draw.model.rightSleeve.visible = draw.rightSleeveVisible;
                queue.submitModelPart(draw.arm, draw.matrices, draw.layer, draw.light, draw.overlay, draw.sprite);
                dispatcher.render();
                immediate.draw();
                draw.model.leftSleeve.visible = prevLeftSleeve;
                draw.model.rightSleeve.visible = prevRightSleeve;
            }
        } finally {
            RenderSystem.outputColorTextureOverride = prevColor;
            RenderSystem.outputDepthTextureOverride = prevDepth;
            snapshot.restore();
        }
    }

    private static void computeLightVector(MinecraftClient client, Camera camera) {
        sunViewDir.set(0.38f, 0.84f, 0.39f).normalize();
        if (camera != null) {
            camera.getRotation().conjugate(invCamRot);
            sunViewDir.rotate(invCamRot);
        }
        float skyFactor = 0.88f;
        if (client.world != null && client.player != null) {
            int sky = client.world.getLightLevel(LightType.SKY, client.player.getBlockPos());
            int block = client.world.getLightLevel(LightType.BLOCK, client.player.getBlockPos());
            skyFactor = MathHelper.clamp(0.35f + Math.max(sky, block) / 15.0f * 0.65f, 0.35f, 1.0f);
        }
        cachedSkyFactor = skyFactor;
    }

    private static void compositeFrost(Framebuffer frame, float frostAmount, float meltWarmth,
                                       float clockSec, boolean hasArms, GpuSampler nearest) {
        if (uniforms == null) uniforms = new DynamicUniformStorage<>("EggHandFrost", 272, 16);
        uniforms.clear();
        ItemFrame item0 = capturedItems.isEmpty() ? null : capturedItems.get(0);
        ItemFrame item1 = capturedItems.size() > 1 ? capturedItems.get(1) : null;
        GpuBufferSlice uniformSlice = uniforms.write(new HandFrostUniform(
                invHandProj,
                item0 != null ? item0.viewToItem : IDENTITY,
                item1 != null ? item1.viewToItem : IDENTITY,
                item0 != null ? item0.center.x : 0.0f,
                item0 != null ? item0.center.y : 0.0f,
                item0 != null ? item0.center.z : 0.0f,
                item0 != null ? 1.0f : 0.0f,
                item1 != null ? item1.center.x : 0.0f,
                item1 != null ? item1.center.y : 0.0f,
                item1 != null ? item1.center.z : 0.0f,
                item1 != null ? 1.0f : 0.0f,
                frostAmount,
                meltWarmth,
                clockSec,
                ProjectionUtil.isZeroToOneDepth() ? 1.0f : 0.0f,
                sunViewDir.x,
                sunViewDir.y,
                sunViewDir.z,
                cachedSkyFactor,
                hasArms ? 1.0f : 0.0f
        ));

        if (quadAllocator == null) quadAllocator = new BufferAllocator(256);
        try {
            BufferBuilder mesh = new BufferBuilder(quadAllocator, DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
            mesh.vertex(-1, 1, 0).texture(0, 1).color(255, 255, 255, 255);
            mesh.vertex(-1, -1, 0).texture(0, 0).color(255, 255, 255, 255);
            mesh.vertex(1, -1, 0).texture(1, 0).color(255, 255, 255, 255);
            mesh.vertex(1, 1, 0).texture(1, 1).color(255, 255, 255, 255);
            try (var built = mesh.end()) {
                var vertices = FrameBufferPool.createBuffer(() -> "Egg hand frost quad", built.getBuffer());
                var indices = RenderSystem.getSequentialBuffer(DrawMode.QUADS);
                var indexBuffer = indices.getIndexBuffer(built.getDrawParameters().indexCount());
                try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                        () -> "Egg hand frost composite",
                        frame.getColorAttachmentView(),
                        OptionalInt.empty())) {
                    pass.setPipeline(Pipelines.HAND_FROST);
                    pass.bindTexture("Sampler0", handColorCopy.getColorAttachmentView(), nearest);
                    pass.bindTexture("Sampler1", handDepthCopy.getDepthAttachmentView(), nearest);
                    pass.bindTexture("Sampler2", armMask.getDepthAttachmentView(), nearest);
                    pass.setUniform("HandFrostUniforms", uniformSlice);
                    pass.setVertexBuffer(0, vertices);
                    pass.setIndexBuffer(indexBuffer, indices.getIndexType());
                    pass.drawIndexed(0, 0, built.getDrawParameters().indexCount(), 1);
                }
            }
        } finally {
            quadAllocator.reset();
        }
    }

    private static SimpleFramebuffer resize(SimpleFramebuffer target, String name, Framebuffer source, boolean depth) {
        if (target == null) return new SimpleFramebuffer(name, source.textureWidth, source.textureHeight, depth);
        if (target.textureWidth != source.textureWidth || target.textureHeight != source.textureHeight) {
            target.resize(source.textureWidth, source.textureHeight);
        }
        return target;
    }

    public static void clearGpu() {
        capturedArms.clear();
        capturedItems.clear();
        capturingArms = false;
        if (handColorCopy != null) {
            handColorCopy.delete();
            handColorCopy = null;
        }
        if (handDepthCopy != null) {
            handDepthCopy.delete();
            handDepthCopy = null;
        }
        if (armMask != null) {
            armMask.delete();
            armMask = null;
        }
        if (uniforms != null) {
            uniforms.close();
            uniforms = null;
        }
        if (quadAllocator != null) {
            quadAllocator.close();
            quadAllocator = null;
        }
    }

    public void reset() {
        frost = 0.0f;
        prevFrost = 0.0f;
        meltWarmth = 0.0f;
        prevMeltWarmth = 0.0f;
        indoorCached = false;
        campfireHeatCached = 0.0f;
        scanCooldown = 0;
    }

    public void tick(MinecraftClient client, boolean moduleAndFrostEnabled, boolean snowWeather, float snowStrength) {
        prevFrost = frost;
        prevMeltWarmth = meltWarmth;
        if (client == null || client.world == null || client.player == null) {
            reset();
            return;
        }
        if (frost <= 0.0001f && !snowWeather) {
            meltWarmth = 0.0f;
            return;
        }

        if (--scanCooldown <= 0) {
            scanCooldown = 2;
            scanEnvironment(client.world, client.player);
        }

        float dt = 0.05f;
        if (!moduleAndFrostEnabled) {
            frost = Math.max(0.0f, frost - dt * 0.90f);
            meltWarmth = MathHelper.lerp(0.25f, meltWarmth, 0.0f);
            return;
        }

        if (!snowWeather) {
            float rate = 0.16f + 0.45f * campfireHeatCached;
            frost = Math.max(0.0f, frost - dt * rate);
            meltWarmth = MathHelper.lerp(0.22f, meltWarmth, campfireHeatCached);
            return;
        }

        PlayerEntity player = client.player;
        if (campfireHeatCached > 0.05f) {
            float campfireMelt = 0.15f + 0.46f * campfireHeatCached;
            frost = Math.max(0.0f, frost - dt * campfireMelt);
        } else if (player.isOnFire() || player.isInLava()) {
            frost = Math.max(0.0f, frost - dt * 0.72f);
        } else if (player.isSubmergedInWater()) {
            frost = Math.max(0.0f, frost - dt * 0.28f);
        } else if (indoorCached) {
            frost = Math.max(0.0f, frost - dt * 0.062f);
        } else {
            float buildup = 0.088f * MathHelper.clamp(0.75f + 0.25f * snowStrength, 0.75f, 1.25f);
            frost = Math.min(1.0f, frost + dt * buildup);
        }

        float targetWarmth = frost > 0.01f ? campfireHeatCached : 0.0f;
        meltWarmth = MathHelper.lerp(0.24f, meltWarmth, targetWarmth);
    }

    public float frost(float tickDelta) {
        return MathHelper.lerp(tickDelta, prevFrost, frost);
    }

    public float warmth(float tickDelta) {
        return MathHelper.lerp(tickDelta, prevMeltWarmth, meltWarmth);
    }

    private void scanEnvironment(ClientWorld world, PlayerEntity player) {
        Vec3d handOrigin = player.getEyePos().add(0.0, -0.35, 0.0);
        BlockPos center = BlockPos.ofFloored(handOrigin);

        float maxHeat = 0.0f;
        int rH = 5;
        for (int dy = -3; dy <= 3; dy++) {
            for (int dz = -rH; dz <= rH; dz++) {
                for (int dx = -rH; dx <= rH; dx++) {
                    scanPos.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    BlockState state = world.getBlockState(scanPos);
                    if (state.isAir()) continue;
                    float sourceWeight = heatSourceWeight(state);
                    if (sourceWeight <= 0.0f) continue;
                    double dSq = handOrigin.squaredDistanceTo(
                            scanPos.getX() + 0.5, scanPos.getY() + 0.35, scanPos.getZ() + 0.5);
                    if (dSq > HEAT_RADIUS * HEAT_RADIUS) continue;
                    float dist = (float) Math.sqrt(dSq);
                    float falloff = MathHelper.clamp(1.0f - (dist - 1.15f) / (HEAT_RADIUS - 1.15f), 0.0f, 1.0f);
                    float shaped = falloff * (0.42f + 0.58f * falloff) * sourceWeight;
                    if (shaped > maxHeat) maxHeat = shaped;
                }
            }
        }
        campfireHeatCached = MathHelper.clamp(maxHeat, 0.0f, 1.0f);

        BlockPos eyeBlock = BlockPos.ofFloored(player.getEyePos());
        int roofed = 0;
        boolean centerRoofed = isColumnRoofed(world, eyeBlock.getX(), eyeBlock.getY(), eyeBlock.getZ());
        if (centerRoofed) roofed++;
        if (isColumnRoofed(world, eyeBlock.getX() + 1, eyeBlock.getY(), eyeBlock.getZ())) roofed++;
        if (isColumnRoofed(world, eyeBlock.getX() - 1, eyeBlock.getY(), eyeBlock.getZ())) roofed++;
        if (isColumnRoofed(world, eyeBlock.getX(), eyeBlock.getY(), eyeBlock.getZ() + 1)) roofed++;
        if (isColumnRoofed(world, eyeBlock.getX(), eyeBlock.getY(), eyeBlock.getZ() - 1)) roofed++;
        int skyLight = world.getLightLevel(LightType.SKY, eyeBlock);
        indoorCached = centerRoofed && (roofed >= 3 || skyLight <= 10);
    }

    private static float heatSourceWeight(BlockState state) {
        if (state.isOf(Blocks.CAMPFIRE) || state.isOf(Blocks.SOUL_CAMPFIRE)) {
            return (!state.contains(CampfireBlock.LIT) || state.get(CampfireBlock.LIT)) ? 1.0f : 0.0f;
        }
        if (state.isOf(Blocks.FIRE) || state.isOf(Blocks.SOUL_FIRE) || state.isOf(Blocks.LAVA)) {
            return 0.88f;
        }
        if (state.isOf(Blocks.FURNACE) || state.isOf(Blocks.BLAST_FURNACE) || state.isOf(Blocks.SMOKER)) {
            return state.contains(Properties.LIT) && state.get(Properties.LIT) ? 0.55f : 0.0f;
        }
        if (state.isOf(Blocks.MAGMA_BLOCK)) {
            return 0.40f;
        }
        return 0.0f;
    }

    private static boolean isColumnRoofed(ClientWorld world, int x, int startY, int z) {
        int top = Math.min(world.getTopYInclusive(), startY + ROOF_SCAN_HEIGHT);
        for (int y = startY + 1; y <= top; y++) {
            scanPos.set(x, y, z);
            BlockState state = world.getBlockState(scanPos);
            if (state.isAir() || state.isIn(BlockTags.LEAVES)) continue;
            if (!state.getCollisionShape(world, scanPos).isEmpty() || state.isOpaque()) {
                return true;
            }
        }
        return false;
    }

    private record ItemFrame(Matrix4f viewToItem, Vector3f center) {}

    private record ArmDraw(ModelPart arm, PlayerEntityModel model, boolean leftSleeveVisible,
                           boolean rightSleeveVisible, MatrixStack matrices, RenderLayer layer,
                           int light, int overlay, Sprite sprite) {}

    private record HandFrostUniform(Matrix4fc invProj, Matrix4fc viewToItem0, Matrix4fc viewToItem1,
                                    float c0x, float c0y, float c0z, float c0Valid,
                                    float c1x, float c1y, float c1z, float c1Valid,
                                    float frostAmount, float meltWarmth, float timeSec, float zeroToOneDepth,
                                    float sunX, float sunY, float sunZ, float skyLight,
                                    float hasArmMask) implements DynamicUniformStorage.Uploadable {
        @Override
        public void write(ByteBuffer buffer) {
            putMatrix(buffer, invProj);
            putMatrix(buffer, viewToItem0);
            putMatrix(buffer, viewToItem1);
            buffer.putFloat(c0x).putFloat(c0y).putFloat(c0z).putFloat(c0Valid);
            buffer.putFloat(c1x).putFloat(c1y).putFloat(c1z).putFloat(c1Valid);
            buffer.putFloat(frostAmount).putFloat(meltWarmth).putFloat(timeSec).putFloat(zeroToOneDepth);
            buffer.putFloat(sunX).putFloat(sunY).putFloat(sunZ).putFloat(skyLight);
            buffer.putFloat(hasArmMask).putFloat(0.0f).putFloat(0.0f).putFloat(0.0f);
        }

        private static void putMatrix(ByteBuffer buffer, Matrix4fc matrix) {
            for (float v : matrix.get(new float[16])) {
                buffer.putFloat(v);
            }
        }
    }
}
