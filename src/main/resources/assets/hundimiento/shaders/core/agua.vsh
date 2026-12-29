#version 150

#moj_import <fog.glsl>

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;

uniform sampler2D Sampler2;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform int FogShape;

out vec4 tint;
out vec3 light;
out float skyLight;
out vec2 uv;
out vec3 fromCamera;
out float fogDistance;
out float oil;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    // Las posiciones ya vienen respecto a la camara, en ejes del mundo.
    fromCamera = Position;
    fogDistance = fog_distance(Position, FogShape);
    tint = Color;
    // Con 4096 de mas en la primera coordenada, es agua con aceite.
    oil = step(2048.0, UV0.x);
    uv = vec2(UV0.x - 4096.0 * oil, UV0.y);
    vec2 lightUv = clamp(vec2(UV2) / 256.0, vec2(0.5 / 16.0), vec2(15.5 / 16.0));
    light = texture(Sampler2, lightUv).rgb;
    skyLight = lightUv.y;
}
