#version 330

in vec2 texCoord;
in vec4 vertexColor;
in vec3 worldNormal;
in vec3 viewPos;
in vec3 viewNormal;

out vec4 fragColor;

float hash3(vec3 p) {
    p = fract(p * vec3(0.1031, 0.11369, 0.13787));
    p += dot(p, p.yzx + 19.19);
    return fract((p.x + p.y) * p.z);
}

void main() {
    vec3 baseCol = vertexColor.rgb;
    vec3 N = normalize(worldNormal);
    vec3 NV = normalize(viewNormal);
    vec3 V = normalize(-viewPos);

    float glossBoost = 0.0;
    float ao = 1.0;

    if (texCoord.x >= -0.02 && texCoord.x <= 1.02) {
        float fx = (texCoord.x - 0.5) * 7.6;
        float fy = (texCoord.y - 0.48) * 2.05;

        vec2 eyeDelta = vec2((abs(fx) - 0.34) * 1.18, (fy - 0.13) * 0.86);
        float eyeDist = length(eyeDelta);
        float eyeAA = max(fwidth(eyeDist), 0.008);
        float eyeMask = 1.0 - smoothstep(0.125 - eyeAA, 0.125 + eyeAA, eyeDist);

        vec2 shineDelta = vec2((abs(fx) - 0.295) * 1.05, (fy - 0.185) * 1.05);
        float shineDist = length(shineDelta);
        float shineAA = max(fwidth(shineDist), 0.005);
        float shineMask = 1.0 - smoothstep(0.040 - shineAA, 0.040 + shineAA, shineDist);

        float browY = 0.32 - 0.18 * (abs(fx) - 0.33) * (abs(fx) - 0.33);
        float browMask = (1.0 - smoothstep(0.016, 0.028, abs(fy - browY)))
                * (1.0 - smoothstep(0.13, 0.16, abs(abs(fx) - 0.33)));

        float smileX = clamp(fx, -0.31, 0.31);
        float smileY = -0.19 + 0.52 * smileX * smileX;
        float smileDist = length(vec2(fx - smileX, fy - smileY));
        float smileAA = max(fwidth(smileDist), 0.006);
        float smileMask = 1.0 - smoothstep(0.024 - smileAA, 0.024 + smileAA, smileDist);

        float faceInk = max(max(eyeMask, browMask), smileMask);
        vec3 inkCol = vec3(0.045, 0.048, 0.058);
        baseCol = mix(baseCol, inkCol, faceInk);
        baseCol = mix(baseCol, vec3(0.98, 0.99, 1.0), shineMask * eyeMask);
        glossBoost = faceInk * 0.28;
    } else if (texCoord.x >= 1.9 && texCoord.x <= 3.1) {
        vec2 d = texCoord - vec2(2.5, 2.5);
        float r = length(d);
        float aa = max(fwidth(r), 0.008);
        float ringGroove = smoothstep(0.25 - aa, 0.29, r) * (1.0 - smoothstep(0.32, 0.36 + aa, r));
        float outerBevel = smoothstep(0.39 - aa, 0.45, r) * (1.0 - smoothstep(0.47, 0.52 + aa, r));
        ao *= mix(1.0, 0.78, ringGroove);
        baseCol = mix(baseCol, min(baseCol * 1.14 + 0.04, vec3(1.0)), outerBevel * 0.55);
        if (r > 0.02 && ringGroove > 0.05) {
            vec2 radial = normalize(d);
            float slope = (r < 0.305) ? -0.25 : 0.25;
            N = normalize(N + vec3(radial.x * slope * ringGroove, 0.0, radial.y * slope * ringGroove));
        }
        glossBoost = 0.12;
    } else if (texCoord.x >= 3.9 && texCoord.x <= 5.1) {
        float u = texCoord.x - 4.0;
        float v = texCoord.y - 4.0;
        float collar = length(vec2((u - 0.5) * 1.45, (v - 0.99) * 2.5));
        float collarLine = 1.0 - smoothstep(0.22, 0.26, collar);
        float collarRim = smoothstep(0.21, 0.24, collar) * (1.0 - smoothstep(0.25, 0.29, collar));
        float seam = (1.0 - smoothstep(0.008, 0.022, abs(u - 0.5))) * step(0.14, v) * step(v, 0.79);
        float belt = 1.0 - smoothstep(0.11, 0.135, v);
        float buckle = (1.0 - smoothstep(0.065, 0.082, abs(u - 0.5))) * smoothstep(0.015, 0.032, v) * (1.0 - smoothstep(0.085, 0.102, v));

        baseCol = mix(baseCol, baseCol * 0.65, collarRim * 0.60 + seam * 0.30);
        baseCol = mix(baseCol, baseCol * 0.85, collarLine * 0.35);
        baseCol = mix(baseCol, vec3(0.10, 0.11, 0.13), belt);
        baseCol = mix(baseCol, vec3(0.76, 0.79, 0.84), buckle);
        glossBoost = buckle * 0.35;
    } else {
        ao = clamp(texCoord.y, 0.45, 1.0);
    }

    vec3 sunDir = normalize(vec3(0.45, 0.86, 0.34));
    vec3 fillDir = normalize(vec3(-0.58, 0.40, -0.52));

    float wrapSun = clamp((dot(N, sunDir) + 0.32) / 1.32, 0.0, 1.0);
    float wrapFill = clamp((dot(N, fillDir) + 0.25) / 1.25, 0.0, 1.0);
    float hemi = 0.5 + 0.5 * N.y;

    vec3 skyAmb = mix(vec3(0.26, 0.27, 0.31), vec3(0.44, 0.48, 0.56), hemi);
    vec3 diffuseLight = skyAmb + vec3(0.84, 0.82, 0.78) * wrapSun * 0.78 + vec3(0.28, 0.33, 0.44) * wrapFill * 0.34;
    vec3 lit = baseCol * diffuseLight * ao;

    vec3 sunView = normalize(vec3(0.32, 0.76, 0.56));
    vec3 H1 = normalize(sunView + V);
    vec3 H2 = normalize(normalize(vec3(-0.42, 0.62, 0.66)) + V);

    float ndv = clamp(abs(dot(NV, V)), 0.0, 1.0);
    float fresnel = pow(1.0 - ndv, 3.0) * (0.24 + glossBoost * 0.25);

    float specBroad = pow(max(dot(NV, H1), 0.0), 34.0) * (0.34 + glossBoost * 0.30);
    float specSharp = pow(max(dot(NV, H1), 0.0), 150.0) * (0.58 + glossBoost * 0.40);
    float specBack = pow(max(dot(NV, H2), 0.0), 64.0) * 0.20;

    float grain = (hash3(floor(viewPos * 220.0)) - 0.5) * 0.012;
    vec3 finalCol = lit + vec3(1.0, 0.99, 0.96) * (specBroad + specSharp)
            + vec3(0.82, 0.90, 1.0) * (specBack + fresnel) + grain;

    finalCol = finalCol / (1.0 + finalCol * 0.14);
    fragColor = vec4(clamp(finalCol, 0.0, 1.0), clamp(vertexColor.a, 0.0, 1.0));
}
