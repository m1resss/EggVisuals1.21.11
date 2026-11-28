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

vec2 crystalVoronoi(vec3 p) {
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
                vec3 delta = off + 0.14 + jitter * 0.72 - local;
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
    return vec2(second - nearest, hash3(owner + 51.3));
}

float depthBoundaryAt(ivec2 pixel, float centerDepth, int r) {
    float n1 = abs(texelFetch(Sampler1, pixel + ivec2(r, 0), 0).r - centerDepth);
    float n2 = abs(texelFetch(Sampler1, pixel - ivec2(r, 0), 0).r - centerDepth);
    float n3 = abs(texelFetch(Sampler1, pixel + ivec2(0, r), 0).r - centerDepth);
    float n4 = abs(texelFetch(Sampler1, pixel - ivec2(0, r), 0).r - centerDepth);
    float d1 = abs(texelFetch(Sampler1, pixel + ivec2(r, r), 0).r - centerDepth);
    float d2 = abs(texelFetch(Sampler1, pixel + ivec2(-r, r), 0).r - centerDepth);
    float d3 = abs(texelFetch(Sampler1, pixel + ivec2(r, -r), 0).r - centerDepth);
    float d4 = abs(texelFetch(Sampler1, pixel + ivec2(-r, -r), 0).r - centerDepth);
    float m = max(max(max(n1, n2), max(n3, n4)), max(max(d1, d2), max(d3, d4)));
    return smoothstep(0.0009, 0.0085, m);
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

    float fresnel = pow(1.0 - clamp(dot(N, V), 0.0, 1.0), 1.9);

    float resScale = clamp(texSize.y / 1080.0, 0.65, 2.2);
    float b1 = depthBoundaryAt(pixel, depth, max(1, int(round(2.0 * resScale))));
    float b2 = depthBoundaryAt(pixel, depth, max(2, int(round(5.0 * resScale))));
    float b3 = depthBoundaryAt(pixel, depth, max(4, int(round(10.0 * resScale))));
    float b4 = depthBoundaryAt(pixel, depth, max(6, int(round(16.0 * resScale))));

    float edgeRim = b1;
    float edgeZone = clamp(b1 * 0.45 + b2 * 0.34 + b3 * 0.24 + b4 * 0.16 + fresnel * 0.42, 0.0, 1.0);

    vec3 baseCol = texelFetch(Sampler0, pixel, 0).rgb;
    float baseLuma = dot(baseCol, vec3(0.299, 0.587, 0.114));

    vec3 sp = viewPos * 14.5;
    vec3 warp = (vec3(
        noise3(sp * 0.95),
        noise3(sp * 0.95 + 11.7),
        noise3(sp * 0.95 + 23.4)
    ) - 0.5) * 0.92;

    vec3 branchPos = sp + warp * 0.58;
    vec2 vMain = crystalVoronoi(branchPos);
    float mainVein = 1.0 - smoothstep(0.008, 0.068, vMain.x);
    float mainGlow = 1.0 - smoothstep(0.02, 0.16, vMain.x);

    vec3 subPos = branchPos * 2.15 + vec3(3.7, -5.2, 8.1);
    vec2 vSub = crystalVoronoi(subPos + warp * 0.45);
    float subVein = (1.0 - smoothstep(0.006, 0.056, vSub.x)) * clamp(mainGlow * 0.85 + edgeZone * 0.70, 0.0, 1.0);

    vec3 needlePos = branchPos * 5.2;
    float n1 = 1.0 - abs(noise3(needlePos + vec3(needlePos.y * 0.7, -needlePos.x * 0.7, 0.0)) * 2.0 - 1.0);
    float n2 = 1.0 - abs(noise3(needlePos * 1.15 + vec3(-needlePos.y * 0.65, needlePos.x * 0.65, 9.4)) * 2.0 - 1.0);
    float needles = pow(clamp(max(n1, n2), 0.0, 1.0), 3.2);
    float feather = needles * clamp(mainGlow * 0.90 + subVein * 0.80 + edgeZone * 0.55, 0.0, 1.0);

    float frostP = clamp(FrostState.x, 0.0, 1.0);
    float reach = smoothstep(0.02, 1.0, frostP);

    float branchPattern = clamp(mainVein * 0.92 + subVein * 0.72 + feather * 0.58, 0.0, 1.0);
    float patchNoise = noise3(sp * 0.85 + 31.2);
    float edgeMask = smoothstep(mix(1.02, 0.08, reach), mix(1.08, 0.48, reach), edgeZone + patchNoise * 0.24);

    float veinVisible = branchPattern * smoothstep(mix(0.95, 0.02, reach), mix(1.02, 0.42, reach), edgeZone * 0.88 + patchNoise * 0.34);
    float outerCrust = edgeRim * smoothstep(0.04, 0.45, frostP) * (0.45 + 0.55 * needles);
    float softAura = mainGlow * edgeMask * 0.26;

    float frostAlpha = clamp(veinVisible * 0.68 + outerCrust * 0.54 + softAura, 0.0, 0.78) * smoothstep(0.01, 0.22, frostP);
    if (frostAlpha <= 0.008) {
        discard;
    }

    vec3 L = normalize(LightState.xyz);
    vec3 H = normalize(L + V);
    float wrapDiff = clamp(dot(N, L) * 0.45 + 0.55, 0.30, 1.0);

    vec3 gPos = viewPos * 76.0 + warp * 0.25;
    vec3 gCell = floor(gPos);
    vec3 gLocal = fract(gPos);
    vec3 gJitter = hash33(gCell);
    float gDist = length(gLocal - (0.22 + 0.56 * gJitter));
    vec3 microN = normalize(N + (gJitter - 0.5) * 1.35);
    float microAlign = pow(max(dot(microN, H), 0.0), 18.0);
    float shimmer = 0.55 + 0.45 * sin(FrostState.z * 2.1 + gJitter.x * 31.4);
    float sparkle = step(0.64, hash3(gCell + 73.1))
                  * (1.0 - smoothstep(0.06, 0.28, gDist))
                  * microAlign * shimmer * clamp(veinVisible + outerCrust, 0.0, 1.0);

    float nightLift = mix(0.62, 1.0, LightState.w);
    float iceLight = clamp(max(nightLift, baseLuma * 1.15), 0.60, 1.05);

    vec3 iceBlue = vec3(0.64, 0.84, 0.99) * iceLight * wrapDiff;
    vec3 iceWhite = vec3(0.92, 0.97, 1.00) * iceLight;
    float coreSharpness = clamp(mainVein * 0.85 + subVein * 0.65 + outerCrust * 0.75 + feather * 0.45, 0.0, 1.0);
    vec3 frostColor = mix(iceBlue, iceWhite, coreSharpness);
    frostColor += vec3(0.96, 0.99, 1.00) * sparkle * 0.85;

    float meltGlow = FrostState.y * (1.0 - smoothstep(0.0, 0.45, frostAlpha)) * veinVisible;
    frostColor += vec3(1.00, 0.58, 0.24) * meltGlow * 0.35;

    fragColor = vec4(frostColor, frostAlpha);
}
