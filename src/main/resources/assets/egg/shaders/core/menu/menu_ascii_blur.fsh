#version 330

uniform sampler2D Sampler0;

layout(std140) uniform MenuAsciiBlurData {
    vec4 Step;
};

in vec2 screenUv;
in vec4 tintColor;

out vec4 fragColor;

void main() {
    vec4 sum = texture(Sampler0, screenUv) * 0.2270270270;
    sum += texture(Sampler0, screenUv + Step.xy * 1.3846153846) * 0.3162162162;
    sum += texture(Sampler0, screenUv - Step.xy * 1.3846153846) * 0.3162162162;
    sum += texture(Sampler0, screenUv + Step.xy * 3.2307692308) * 0.0702702703;
    sum += texture(Sampler0, screenUv - Step.xy * 3.2307692308) * 0.0702702703;
    fragColor = sum;
}
