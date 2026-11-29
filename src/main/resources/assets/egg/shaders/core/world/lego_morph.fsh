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

vec3 reconstructRel(vec2 pixelXY, vec2 texSize, float depth) {
    vec2 ndc = (pixelXY / texSize) * 2.0 - 1.0;
    float ndcZ = mix(depth * 2.0 - 1.0, depth, ModelDepth.x);
    vec4 rel = InvViewProj * vec4(ndc, ndcZ, 1.0);
    return rel.xyz / rel.w;
}

vec3 safeWorldNormal(ivec2 pixel, ivec2 texDim, vec2 texSize, vec3 relPos, float depth) {
    ivec2 pxR = min(pixel + ivec2(1, 0), texDim - 1);
    ivec2 pxL = max(pixel - ivec2(1, 0), ivec2(0));
    ivec2 pxU = min(pixel + ivec2(0, 1), texDim - 1);
    ivec2 pxD = max(pixel - ivec2(0, 1), ivec2(0));

    float dR = texelFetch(Sampler2, pxR, 0).r;
    float dL = texelFetch(Sampler2, pxL, 0).r;
    float dU = texelFetch(Sampler2, pxU, 0).r;
    float dD = texelFetch(Sampler2, pxD, 0).r;

    bool okR = dR < 0.999 && abs(dR - depth) < 0.015;
    bool okL = dL < 0.999 && abs(dL - depth) < 0.015;
    bool okU = dU < 0.999 && abs(dU - depth) < 0.015;
    bool okD = dD < 0.999 && abs(dD - depth) < 0.015;

    vec3 dX = vec3(0.0);
    if (okR && (!okL || abs(dR - depth) <= abs(dL - depth))) {
        dX = reconstructRel(vec2(pxR) + 0.5, texSize, dR) - relPos;
    } else if (okL) {
        dX = relPos - reconstructRel(vec2(pxL) + 0.5, texSize, dL);
    }

    vec3 dY = vec3(0.0);
    if (okU && (!okD || abs(dU - depth) <= abs(dD - depth))) {
        dY = reconstructRel(vec2(pxU) + 0.5, texSize, dU) - relPos;
    } else if (okD) {
        dY = relPos - reconstructRel(vec2(pxD) + 0.5, texSize, dD);
    }

    vec3 n = cross(dX, dY);
    if (dot(n, n) < 1.0e-10) {
        return normalize(-relPos);
    }
    n = normalize(n);
    if (dot(n, -relPos) < 0.0) {
        n = -n;
    }
    return n;
}

vec3 toAbsPlastic(vec3 c) {
    float luma = dot(c, vec3(0.299, 0.587, 0.114));
    vec3 sat = mix(vec3(luma), c, 1.24);
    vec3 bright = pow(clamp(sat, 0.0, 1.0), vec3(0.92)) * 1.06 + 0.025;
    return clamp(bright, 0.0, 1.0);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 model = texelFetch(Sampler1, pixel, 0);
    float depth = texelFetch(Sampler2, pixel, 0).r;
    if (model.a <= 0.01 || depth >= 1.0) {
        discard;
    }

    gl_FragDepth = depth;

    ivec2 texDim = textureSize(Sampler0, 0);
    vec2 texSize = vec2(texDim);
    vec3 relPos = reconstructRel(gl_FragCoord.xy, texSize, depth);
    vec3 localPos = relPos - VictimOrigin.xyz;

    float hNorm = clamp(localPos.y / max(VictimOrigin.w, 0.4), -0.1, 1.35);
    float front = MorphState.x;
    float convert = 1.0 - smoothstep(front - 0.075, front + 0.025, hNorm);
    float band = smoothstep(front - 0.085, front - 0.01, hNorm) * (1.0 - smoothstep(front, front + 0.05, hNorm));

    if (convert <= 0.005 && band <= 0.005) {
        fragColor = vec4(model.rgb, clamp(MorphState.w, 0.0, 1.0));
        return;
    }

    vec3 worldN = safeWorldNormal(pixel, texDim, texSize, relPos, depth);
    float cosYaw = ModelDepth.y;
    float sinYaw = ModelDepth.z;

    vec3 entPos = vec3(
        localPos.x * cosYaw + localPos.z * sinYaw,
        localPos.y,
        -localPos.x * sinYaw + localPos.z * cosYaw
    );
    vec3 entN = vec3(
        worldN.x * cosYaw + worldN.z * sinYaw,
        worldN.y,
        -worldN.x * sinYaw + worldN.z * cosYaw
    );

    float cubeSize = clamp(VictimOrigin.w / 14.4, 0.06, 0.22);
    vec3 gridP = entPos / cubeSize;
    vec3 cell = floor(gridP + entN * 0.02);
    vec3 f = fract(gridP);

    vec3 absN = abs(entN);
    vec2 faceUV;
    vec3 axisU;
    vec3 axisV;
    if (absN.y >= absN.x && absN.y >= absN.z) {
        faceUV = f.xz;
        axisU = vec3(1.0, 0.0, 0.0);
        axisV = vec3(0.0, 0.0, 1.0);
    } else if (absN.x >= absN.z) {
        faceUV = f.zy;
        axisU = vec3(0.0, 0.0, 1.0);
        axisV = vec3(0.0, 1.0, 0.0);
    } else {
        faceUV = f.xy;
        axisU = vec3(1.0, 0.0, 0.0);
        axisV = vec3(0.0, 1.0, 0.0);
    }

    float dxEdge = min(faceUV.x, 1.0 - faceUV.x);
    float dyEdge = min(faceUV.y, 1.0 - faceUV.y);
    float edgeDist = min(dxEdge, dyEdge);

    float aa = max(fwidth(edgeDist), 0.012);
    float seamMask = 1.0 - smoothstep(0.032 - aa * 0.4, 0.056 + aa * 0.4, edgeDist);
    float bevelMask = smoothstep(0.048, 0.085, edgeDist) * (1.0 - smoothstep(0.11, 0.165, edgeDist));

    vec2 bevelDir2 = vec2(0.0);
    if (dxEdge < dyEdge) {
        bevelDir2.x = faceUV.x < 0.5 ? -1.0 : 1.0;
    } else {
        bevelDir2.y = faceUV.y < 0.5 ? -1.0 : 1.0;
    }
    vec3 entBevelN = normalize(entN + (axisU * bevelDir2.x + axisV * bevelDir2.y) * (bevelMask * 0.45));
    vec3 shadedN = vec3(
        entBevelN.x * cosYaw - entBevelN.z * sinYaw,
        entBevelN.y,
        entBevelN.x * sinYaw + entBevelN.z * cosYaw
    );
    shadedN = normalize(shadedN);

    float tileRand = (hash3(cell) - 0.5) * 0.045;
    vec3 absCol = toAbsPlastic(model.rgb) * (1.0 + tileRand);
    absCol = mix(absCol, absCol * 0.34, seamMask * 0.85);
    absCol = mix(absCol, min(absCol * 1.15 + 0.05, vec3(1.0)), bevelMask * 0.32);

    vec3 sunDir = normalize(vec3(0.45, 0.86, 0.34));
    vec3 fillDir = normalize(vec3(-0.55, 0.40, -0.50));
    vec3 V = normalize(-relPos);

    float wrapSun = clamp((dot(shadedN, sunDir) + 0.35) / 1.35, 0.0, 1.0);
    float wrapFill = clamp((dot(shadedN, fillDir) + 0.25) / 1.25, 0.0, 1.0);
    float hemi = 0.5 + 0.5 * shadedN.y;
    vec3 ambient = mix(vec3(0.32, 0.33, 0.37), vec3(0.48, 0.52, 0.60), hemi);
    vec3 litPlastic = absCol * (ambient + vec3(0.76, 0.74, 0.70) * wrapSun * 0.68 + vec3(0.24, 0.28, 0.36) * wrapFill * 0.28);

    vec3 H = normalize(sunDir + V);
    float specBroad = pow(max(dot(shadedN, H), 0.0), 32.0) * 0.28;
    float specSharp = pow(max(dot(shadedN, H), 0.0), 135.0) * 0.48;
    float fresnel = pow(1.0 - clamp(abs(dot(shadedN, V)), 0.0, 1.0), 3.0) * 0.22;

    litPlastic += vec3(1.0, 0.99, 0.96) * (specBroad + specSharp) + vec3(0.84, 0.92, 1.0) * fresnel;
    litPlastic = litPlastic / (1.0 + litPlastic * 0.14);

    vec3 outRgb = mix(model.rgb, clamp(litPlastic, 0.0, 1.0), convert);
    vec3 scanCol = mix(vec3(1.0, 0.92, 0.48), AccentColor.rgb, 0.25);
    outRgb = mix(outRgb, scanCol, band * 0.42);

    fragColor = vec4(outRgb, clamp(MorphState.w, 0.0, 1.0));
}
