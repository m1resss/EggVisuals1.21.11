#version 330

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;

layout(std140) uniform KillModelUniforms {
    mat4 InvViewProj;
    vec4 VictimOrigin;
    vec4 MorphState;
    vec4 ModelDepth;
    vec4 AccentColor;
};

out vec4 fragColor;

float hash3(vec3 p) {
    p = fract(p * vec3(0.1031, 0.11369, 0.13787));
    p += dot(p, p.yzx + 19.19);
    return fract((p.x + p.y) * p.z);
}

float noise3(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float n000 = hash3(i);
    float n100 = hash3(i + vec3(1.0, 0.0, 0.0));
    float n010 = hash3(i + vec3(0.0, 1.0, 0.0));
    float n110 = hash3(i + vec3(1.0, 1.0, 0.0));
    float n001 = hash3(i + vec3(0.0, 0.0, 1.0));
    float n101 = hash3(i + vec3(1.0, 0.0, 1.0));
    float n011 = hash3(i + vec3(0.0, 1.0, 1.0));
    float n111 = hash3(i + vec3(1.0, 1.0, 1.0));
    return mix(
        mix(mix(n000, n100, f.x), mix(n010, n110, f.x), f.y),
        mix(mix(n001, n101, f.x), mix(n011, n111, f.x), f.y),
        f.z
    );
}

vec3 toAbsPlastic(vec3 c) {
    vec3 quant = floor(c * 7.0 + 0.5) / 7.0;
    float luma = dot(quant, vec3(0.299, 0.587, 0.114));
    vec3 sat = mix(vec3(luma), quant, 1.24);
    return clamp(sat * 1.06 + 0.02, 0.0, 1.0);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 model = texelFetch(Sampler1, pixel, 0);
    float depth = texelFetch(Sampler2, pixel, 0).r;
    if (model.a <= 0.01 || depth >= 1.0) {
        discard;
    }

    vec2 texSize = vec2(textureSize(Sampler0, 0));
    vec2 ndc = (gl_FragCoord.xy / texSize) * 2.0 - 1.0;
    float ndcZ = mix(depth * 2.0 - 1.0, depth, ModelDepth.x);
    vec4 rel = InvViewProj * vec4(ndc, ndcZ, 1.0);
    vec3 p = rel.xyz / rel.w - VictimOrigin.xyz;

    float hNorm = clamp(p.y / max(VictimOrigin.w, 0.4), -0.1, 1.35);
    float wave = (noise3(p * 7.5 + vec3(0.0, MorphState.z * 1.8, 0.0)) - 0.5) * 0.045;
    float front = MorphState.x;
    float pos = hNorm + wave;

    float converted = 1.0 - smoothstep(front - 0.06, front + 0.03, pos);
    float fadeOut = smoothstep(front - 0.24, front - 0.02, pos);
    float outAlpha = clamp(MorphState.w * fadeOut, 0.0, 1.0);
    if (outAlpha <= 0.015) {
        discard;
    }

    gl_FragDepth = depth;

    float band = smoothstep(front - 0.09, front - 0.01, pos) * (1.0 - smoothstep(front, front + 0.055, pos));
    vec3 plastic = toAbsPlastic(model.rgb);
    vec3 seamGrid = abs(fract(p * 10.0) - 0.5);
    float edgeLine = smoothstep(0.42, 0.495, max(seamGrid.x, max(seamGrid.y, seamGrid.z)));
    plastic = mix(plastic, plastic * 0.72, edgeLine * 0.35);

    vec3 rgb = mix(model.rgb, plastic, converted);
    vec3 scanCol = mix(vec3(1.0, 0.88, 0.36), AccentColor.rgb, 0.35);
    rgb = mix(rgb, scanCol, band * 0.65);

    fragColor = vec4(rgb, outAlpha);
}
