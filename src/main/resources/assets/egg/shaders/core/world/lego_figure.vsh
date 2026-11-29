#version 330

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
    mat4 TextureMat;
};

layout(std140) uniform Projection {
    mat4 ProjMat;
};

in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;

out vec2 texCoord;
out vec4 vertexColor;
out vec3 worldNormal;
out vec3 viewPos;
out vec3 viewNormal;

void main() {
    vec4 vPos = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * vPos;
    viewPos = vPos.xyz;
    worldNormal = normalize(Normal);
    viewNormal = normalize(mat3(ModelViewMat) * Normal);
    texCoord = UV0;
    vertexColor = Color * ColorModulator;
}
