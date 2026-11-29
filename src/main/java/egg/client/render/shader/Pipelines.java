package egg.client.render.shader;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import com.mojang.blaze3d.vertex.VertexFormat.DrawMode;
import egg.client.EggClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.Identifier;

public final class Pipelines {
    private Pipelines() {
    }

    private static RenderPipeline register(RenderPipeline pipeline) {
        return RenderPipelines.register(pipeline);
    }

    public static final RenderPipeline ARMOR_HURT = armorHurt("armor_hurt", DepthTestFunction.LEQUAL_DEPTH_TEST);
    public static final RenderPipeline ARMOR_HURT_DECAL = armorHurt("armor_hurt_decal", DepthTestFunction.EQUAL_DEPTH_TEST);

    private static RenderPipeline armorHurt(String name, DepthTestFunction depthTest) {
        return register(RenderPipeline.builder(RenderPipelines.ENTITY_SNIPPET)
                .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/" + name))
                .withShaderDefine("ALPHA_CUTOUT", 0.1f)
                .withShaderDefine("PER_FACE_LIGHTING")
                .withSampler("Sampler1")
                .withCull(false)
                .withDepthTestFunction(depthTest)
                .build());
    }

    public static final RenderPipeline LIGHTNING = register(
        RenderPipeline.builder(RenderPipelines.RENDERTYPE_LINES_SNIPPET)
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/lightning"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/world/line"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/world/lightning"))
            .withBlend(new BlendFunction(SourceFactor.SRC_ALPHA, DestFactor.ONE, SourceFactor.ONE, DestFactor.ZERO))
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .build()
    );

    public static final RenderPipeline LIGHTNING_DEPTH = register(
        RenderPipeline.builder(RenderPipelines.RENDERTYPE_LINES_SNIPPET)
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/lightning_depth"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/world/line"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/world/lightning"))
            .withBlend(new BlendFunction(SourceFactor.SRC_ALPHA, DestFactor.ONE, SourceFactor.ONE, DestFactor.ZERO))
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(false)
            .build()
    );

    public static final RenderPipeline TRAJECTORY_LINE = register(
        RenderPipeline.builder(RenderPipelines.RENDERTYPE_LINES_SNIPPET)
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/trajectory_line"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/world/line"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/world/line"))
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .build()
    );

    public static final RenderPipeline JUMP_CAUSTIC = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/jump_caustic"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withUniform("CausticUniforms", UniformType.UNIFORM_BUFFER)
            .withBlend(new BlendFunction(SourceFactor.SRC_ALPHA, DestFactor.ONE, SourceFactor.ONE, DestFactor.ZERO))
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline JUMP_PHASE = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/jump_phase"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/world/jump_phase"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withUniform("CausticUniforms", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline AURA_BLOOM = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/aura_bloom"))
            .withVertexShader("core/position_tex_color")
            .withFragmentShader("core/position_tex_color")
            .withSampler("Sampler0")
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(new BlendFunction(SourceFactor.SRC_ALPHA, DestFactor.ONE, SourceFactor.ONE, DestFactor.ZERO))
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline AURA_BLOOM_DEPTH = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/aura_bloom_depth"))
            .withVertexShader("core/position_tex_color")
            .withFragmentShader("core/position_tex_color")
            .withSampler("Sampler0")
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(new BlendFunction(SourceFactor.SRC_ALPHA, DestFactor.ONE, SourceFactor.ONE, DestFactor.ZERO))
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline TOTEM_SOUL = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/totem_soul"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/glow/composite"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/fullscreen/totem_soul"))
            .withSampler("Sampler0")
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline TOTEM_SILHOUETTE = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/totem_silhouette"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/glow/composite"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/fullscreen/totem_silhouette"))
            .withSampler("Sampler0")
            .withUniform("EggFlame", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline TOTEM_VOXEL = register(
        RenderPipeline.builder(RenderPipelines.POSITION_COLOR_SNIPPET)
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/totem_voxel"))
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(true)
            .withCull(true)
            .withVertexFormat(VertexFormats.POSITION_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline AURA_TEXTURE = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/aura_texture"))
            .withVertexShader("core/position_tex_color")
            .withFragmentShader("core/position_tex_color")
            .withSampler("Sampler0")
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline AURA_TEXTURE_DEPTH = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/aura_texture_depth"))
            .withVertexShader("core/position_tex_color")
            .withFragmentShader("core/position_tex_color")
            .withSampler("Sampler0")
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline TARGET_BRACKETS = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/target_brackets"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/world/target_brackets"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(true)
            .withCull(true)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline TARGET_BRACKETS_FLAT = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/target_brackets_flat"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/world/target_brackets"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline REACH_CIRCLE = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/reach_circle"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/world/reach_circle"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline BLOCK_OVERLAY_FACE = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/block_overlay_face"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/world/block_overlay_face"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline BLOCK_OVERLAY_FACE_DEPTH = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/block_overlay_face_depth"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/world/block_overlay_face"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline SHAHED_FIRE = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/shahed_fire"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/world/shahed_fire"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline TARGET_IRON_DUST = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/target_iron_dust"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/world/target_iron_dust"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline HIT_SLASH = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/hit_slash"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/world/hit_slash"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(new BlendFunction(SourceFactor.SRC_ALPHA, DestFactor.ONE, SourceFactor.ONE, DestFactor.ZERO))
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline HIT_IMPACT = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/hit_impact"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/world/hit_impact"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(new BlendFunction(SourceFactor.SRC_ALPHA, DestFactor.ONE, SourceFactor.ONE, DestFactor.ZERO))
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline COLOR_COPY = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/color_copy"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/fullscreen/pass"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/fullscreen/copy"))
            .withSampler("Sampler0")
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(CustomVertexFormats.POSITION_TEX_LINE_WIDTH, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline TARGET_FOCUS = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/target_focus"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/world/target_focus"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/world/target_focus"))
            .withSampler("Sampler0")
            .withSampler("Sampler1")
            .withSampler("Sampler2")
            .withSampler("Sampler3")
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline ICE_FRACTURE_MODEL = register(
        RenderPipeline.builder(RenderPipelines.ENTITY_SNIPPET)
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/ice_fracture_model"))
            .withShaderDefine("ALPHA_CUTOUT", 0.1f)
            .withShaderDefine("NO_OVERLAY")
            .withCull(false)
            .build()
    );

    public static final RenderPipeline ICE_FREEZE = killModel("ice_freeze", true);
    public static final RenderPipeline ASH_MODEL = killModel("ash_model", true);
    public static final RenderPipeline LEGO_MORPH = killModel("lego_morph", true);

    private static RenderPipeline killModel(String name, boolean depthWrite) {
        return register(RenderPipeline.builder()
                .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/" + name))
                .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/world/ice_freeze"))
                .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/world/" + name))
                .withSampler("Sampler0")
                .withSampler("Sampler1")
                .withSampler("Sampler2")
                .withUniform("KillModelUniforms", UniformType.UNIFORM_BUFFER)
                .withBlend(BlendFunction.TRANSLUCENT)
                .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
                .withDepthWrite(depthWrite)
                .withCull(false)
                .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
                .build());
    }

    public static final RenderPipeline ASH_EFFECT = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/ash_effect"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/world/ash_effect"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withUniform("AshFireUniforms", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline ICE_CRYSTAL = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/ice_crystal"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/world/ice_crystal"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline LEGO_FIGURE = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/lego_figure"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/world/lego_figure"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/world/lego_figure"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(true)
            .withCull(true)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR_NORMAL, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline TRAIL_COMIC = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/trail_comic"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/world/trail_comic"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline WORLD_LYRICS = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/world_lyrics"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/world/jump_caustic"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/world/lyrics_paint"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withUniform("LyricPaint", UniformType.UNIFORM_BUFFER)
            .withSampler("Sampler0")
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline DISCHARGE_SHELL = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/discharge_shell"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/glow/composite"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/glow/discharge"))
            .withSampler("Sampler0")
            .withSampler("Sampler1")
            .withUniform("EggFlame", UniformType.UNIFORM_BUFFER)
            .withBlend(new BlendFunction(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA))
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline GLOW_MASK = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/glow_mask"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/fullscreen/pass"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/glow/mask"))
            .withSampler("Sampler0")
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(CustomVertexFormats.POSITION_TEX_LINE_WIDTH, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline GLOW_BLUR = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/glow_blur"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/fullscreen/pass"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/glow/blur"))
            .withSampler("Sampler0")
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(CustomVertexFormats.POSITION_TEX_LINE_WIDTH, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline PARTICLE_FLUFF_COMPOSITE = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/fluff_composite"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/fullscreen/pass"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/particle/fluff_composite"))
            .withSampler("Sampler0")
            .withBlend(new BlendFunction(SourceFactor.SRC_ALPHA, DestFactor.ONE, SourceFactor.ONE, DestFactor.ONE))
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(CustomVertexFormats.POSITION_TEX_LINE_WIDTH, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline CLAMP_COPY = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/clamp_copy"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/fullscreen/pass"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/fullscreen/clamp_copy"))
            .withSampler("Sampler0")
            .withUniform("EggBlurRect", UniformType.UNIFORM_BUFFER)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(CustomVertexFormats.POSITION_TEX_LINE_WIDTH, DrawMode.QUADS)
            .build()
    );
    public static final RenderPipeline WEATHER_SNOW = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/weather_snow"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/snow/vertex"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/snow/fragment"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withUniform("EggSnowData", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(true)
            .withVertexFormat(VertexFormats.POSITION_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline MOTION_BLUR = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/motion_blur"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/fullscreen/pass"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/fullscreen/motion_blur"))
            .withSampler("Sampler0")
            .withSampler("Sampler1")
            .withUniform("EggMotionBlur", UniformType.UNIFORM_BUFFER)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(CustomVertexFormats.POSITION_TEX_LINE_WIDTH, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline MOTION_BLUR_ACCUM = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/motion_blur_accum"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/fullscreen/pass"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/fullscreen/motion_blur_accum"))
            .withSampler("Sampler0")
            .withSampler("Sampler1")
            .withUniform("EggAccumBlur", UniformType.UNIFORM_BUFFER)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(CustomVertexFormats.POSITION_TEX_LINE_WIDTH, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline MENU_ASCII_FIELD = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/menu_ascii_field"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/menu/menu_bg"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/menu/menu_ascii_field"))
            .withUniform("MenuAsciiFieldData", UniformType.UNIFORM_BUFFER)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline MENU_ASCII_AUX = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/menu_ascii_aux"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/menu/menu_bg"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/menu/menu_ascii_aux"))
            .withUniform("MenuAsciiAuxData", UniformType.UNIFORM_BUFFER)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline MENU_ASCII_HALO = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/menu_ascii_halo"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/menu/menu_bg"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/menu/menu_ascii_halo"))
            .withSampler("Sampler0")
            .withSampler("Sampler1")
            .withSampler("Sampler2")
            .withUniform("MenuAsciiHaloData", UniformType.UNIFORM_BUFFER)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline MENU_ASCII_BLUR = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/menu_ascii_blur"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/menu/menu_bg"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/menu/menu_ascii_blur"))
            .withSampler("Sampler0")
            .withUniform("MenuAsciiBlurData", UniformType.UNIFORM_BUFFER)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline MENU_BG = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/menu_bg"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/menu/menu_bg"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/menu/menu_bg"))
            .withSampler("Sampler0")
            .withSampler("Sampler1")
            .withSampler("Sampler2")
            .withSampler("Sampler3")
            .withUniform("MenuBgData", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline MENU_SIDE_RAYS = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/menu_side_rays"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/menu/menu_bg"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/menu/menu_side_rays"))
            .withUniform("MenuSideRaysData", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline MENU_LIGHT_RAYS = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/menu_light_rays"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/menu/menu_bg"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/menu/menu_light_rays"))
            .withUniform("MenuLightRaysData", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline MENU_GLYPHS = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/menu_glyphs"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/menu/menu_glyphs"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/menu/menu_glyphs"))
            .withSampler("Sampler0")
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );

    public static final RenderPipeline HAND_FROST = register(
        RenderPipeline.builder()
            .withLocation(Identifier.of(EggClient.MOD_ID, "pipeline/hand_frost"))
            .withVertexShader(Identifier.of(EggClient.MOD_ID, "core/world/ice_freeze"))
            .withFragmentShader(Identifier.of(EggClient.MOD_ID, "core/world/hand_frost"))
            .withSampler("Sampler0")
            .withSampler("Sampler1")
            .withSampler("Sampler2")
            .withUniform("HandFrostUniforms", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, DrawMode.QUADS)
            .build()
    );
}
