#version 330

uniform sampler2D Sampler0;

in vec2 texCoord;
in vec4 vertexColor;
out vec4 fragColor;

void main() {
    vec4 card = texture(Sampler0, texCoord);
    if (card.a < 0.005) discard;
    fragColor = card * vertexColor.a;
}
