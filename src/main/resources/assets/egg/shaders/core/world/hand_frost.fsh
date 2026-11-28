#version 330

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;

layout(std140) uniform HandFrostUniforms {
    mat4 InvProj;
    vec4 FrostState;
    vec4 LightState;
    vec4 MaskState;
};

out vec4 fragColor;

float hash3(vec3 p) {
    p = fract(p * vec3(443.897, 441.423, 437.195));
    p += dot(p, p.yzx + 19.19);
    return fract((p.x + p.y) * p.z);
}

vec3 hash33(vec3 p) {
    p = vec3(
        dot(p, vec3(127.1, 311.7, 74.7)),
        dot(p, vec3(269.5, 183.3, 246.1)),
        dot(p, vec3(113.5, 271.9, 124.6))
    );
    return fract(sin(p) * 43758.5453123);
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
    float nx00 = mix(n000, n100, f.x);
    float nx10 = mix(n010, n110, f.x);
    float nx01 = mix(n001, n101, f.x);
    float nx11 = mix(n011, n111, f.x);
    return mix(mix(nx00, nx10, f.y), mix(nx01, nx11, f.y), f.z);
}

float fbm3(vec3 p) {
    float v = 0.0;
    float a = 0.52;
    for (int i = 0; i < 3; i++) {
        v += a * noise3(p);
        p = p * 2.07 + vec3(7.3, 13.1, 19.7);
        a *= 0.48;
    }
    return v;
}

vec3 crystalVoronoi(vec3 p) {
    vec3 grid = floor(p);
    vec3 local = fract(p);
    float nearest = 10.0;
    float second = 10.0;
    vec3 owner = grid;
    for (int z = -1; z <= 1; z++) {
        for (int y = -1; y <= 1; y++) {
            for (int x = -1; x <= 1; x++) {
                vec3 off = vec3(float(x), float(y), float(z));
                vec3 cell = grid + off;
                vec3 jitter = hash33(cell);
                vec3 delta = off + 0.18 + jitter * 0.64 - local;
                float d = dot(delta, delta);
                if (d < nearest) {
                    second = nearest;
                    nearest = d;
                    owner = cell;
                } else {
                    second = min(second, d);
                }
            }
        }
    }
    return vec3(second - nearest, hash3(owner + 51.3), sqrt(nearest));
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    float depth = texelFetch(Sampler1, pixel, 0).r;
    if (depth >= 0.9999) {
        discard;
    }
    if (MaskState.x > 0.5) {
        float armDepth = texelFetch(Sampler2, pixel, 0).r;
        if (armDepth <= depth + 0.00025) {
            discard;
        }
    }

    vec2 texSize = vec2(textureSize(Sampler0, 0));
    vec2 ndc = (gl_FragCoord.xy / texSize) * 2.0 - 1.0;
    float ndcZ = mix(depth * 2.0 - 1.0, depth, FrostState.w);
    vec4 vp = InvProj * vec4(ndc, ndcZ, 1.0);
    vec3 viewPos = vp.xyz / vp.w;

    vec3 dPdx = dFdx(viewPos);
    vec3 dPdy = dFdy(viewPos);
    vec3 rawN = cross(dPdx, dPdy);
    float nLen = length(rawN);
    vec3 N = nLen > 1e-6 ? rawN / nLen : vec3(0.0, 0.0, 1.0);
    vec3 V = normalize(-viewPos);
    if (dot(N, V) < 0.0) {
        N = -N;
    }

    float fresnel = pow(1.0 - clamp(dot(N, V), 0.0, 1.0), 1.65);

    float dL = texelFetch(Sampler1, pixel - ivec2(1, 0), 0).r;
    float dR = texelFetch(Sampler1, pixel + ivec2(1, 0), 0).r;
    float dU = texelFetch(Sampler1, pixel + ivec2(0, 1), 0).r;
    float dD = texelFetch(Sampler1, pixel - ivec2(0, 1), 0).r;
    float depthStep = abs(dL - depth) + abs(dR - depth) + abs(dU - depth) + abs(dD - depth);
    float silhouetteEdge = smoothstep(0.0010, 0.011, depthStep);

    vec3 baseCol = texelFetch(Sampler0, pixel, 0).rgb;
    float baseLuma = dot(baseCol, vec3(0.299, 0.587, 0.114));
    vec3 cL = texelFetch(Sampler0, pixel - ivec2(1, 0), 0).rgb;
    vec3 cR = texelFetch(Sampler0, pixel + ivec2(1, 0), 0).rgb;
    vec3 cU = texelFetch(Sampler0, pixel + ivec2(0, 1), 0).rgb;
    vec3 cD = texelFetch(Sampler0, pixel - ivec2(0, 1), 0).rgb;
    float texEdge = smoothstep(0.04, 0.28, length(cL - cR) + length(cU - cD));

    vec3 sp = viewPos * 22.0;
    vec3 warp = (vec3(
        noise3(sp * 0.65),
        noise3(sp * 0.65 + 11.7),
        noise3(sp * 0.65 + 23.4)
    ) - 0.5) * 0.95;

    vec3 vor = crystalVoronoi(sp + warp * 0.45);
    float fbm = fbm3(sp * 1.15 + warp * 0.65);
    float dendrite = 1.0 - abs(noise3(sp * 3.1 + warp * 0.85) * 2.0 - 1.0);
    dendrite = pow(clamp(dendrite, 0.0, 1.0), 2.1);

    float crystalSeam = 1.0 - smoothstep(0.015, 0.15, vor.x);
    float frostP = clamp(FrostState.x, 0.0, 1.0);
    float edgePriority = clamp(fresnel * 0.56 + silhouetteEdge * 0.72 + texEdge * 0.36, 0.0, 1.0);
    float growthField = fbm * 0.56 + dendrite * 0.24 + crystalSeam * 0.18 + edgePriority * 0.48;
    float threshold = mix(1.18, -0.18, smoothstep(0.0, 1.0, frostP));
    float cover = smoothstep(threshold - 0.14, threshold + 0.12, growthField);
    float rimeRim = smoothstep(threshold - 0.19, threshold - 0.02, growthField)
                  * (1.0 - smoothstep(threshold + 0.02, threshold + 0.17, growthField));

    if (cover <= 0.004 && rimeRim <= 0.004) {
        discard;
    }

    vec3 facetJitter = hash33(vec3(vor.y * 91.0, vor.y * 47.0, vor.y * 133.0)) - 0.5;
    vec3 facetN = normalize(N + facetJitter * 0.44);
    vec3 L = normalize(LightState.xyz);
    vec3 H = normalize(L + V);
    float wrapDiff = clamp(dot(facetN, L) * 0.52 + 0.48, 0.18, 1.0);
    float iceSpec = pow(max(dot(facetN, H), 0.0), 30.0) * 0.58;

    vec3 gPos = viewPos * 74.0 + warp * 0.30;
    vec3 gCell = floor(gPos);
    vec3 gLocal = fract(gPos);
    vec3 gJitter = hash33(gCell);
    float gDist = length(gLocal - (0.20 + 0.60 * gJitter));
    vec3 microN = normalize(N + (gJitter - 0.5) * 1.40);
    float microAlign = pow(max(dot(microN, H), 0.0), 18.0);
    float shimmer = 0.55 + 0.45 * sin(FrostState.z * 2.2 + gJitter.x * 31.4);
    float sparkle = step(0.60, hash3(gCell + 73.1))
                  * (1.0 - smoothstep(0.08, 0.34, gDist))
                  * microAlign * shimmer * cover;

    float ambient = clamp(max(LightState.w * 0.78, baseLuma * 1.15), 0.30, 1.08);
    vec3 coolItem = mix(baseCol, vec3(baseLuma) * vec3(0.74, 0.89, 1.05), 0.56);
    vec3 glacialTint = vec3(0.60, 0.82, 0.98) * ambient * (0.68 + 0.32 * wrapDiff);
    vec3 iceBody = mix(coolItem, glacialTint, 0.38 + 0.28 * crystalSeam);

    float crust = clamp(dendrite * 0.56 + rimeRim * 0.64 + silhouetteEdge * 0.48 + fresnel * 0.40, 0.0, 1.0);
    vec3 rimeColor = vec3(0.90, 0.96, 1.00) * ambient * (0.76 + 0.24 * wrapDiff);
    iceBody = mix(iceBody, rimeColor, crust);
    iceBody += vec3(0.80, 0.93, 1.00) * iceSpec * ambient * (0.35 + 0.65 * cover);
    iceBody += vec3(0.95, 0.99, 1.00) * sparkle * 1.15 * ambient;
    iceBody += vec3(1.00, 0.58, 0.24) * FrostState.y * rimeRim * 0.30;

    float blendAlpha = clamp(
        cover * (0.42 + 0.48 * frostP) + rimeRim * 0.34 + silhouetteEdge * cover * 0.24,
        0.0,
        0.92
    );
    fragColor = vec4(mix(baseCol, iceBody, blendAlpha), blendAlpha);
}
