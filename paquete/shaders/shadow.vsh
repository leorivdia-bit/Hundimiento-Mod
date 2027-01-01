#version 330 compatibility
#include "/lib/comun.glsl"
#include "/lib/sombra.glsl"

in vec4 mc_Entity;
uniform mat4 shadowModelViewInverse;
uniform vec3 cameraPosition;
uniform float frameTimeCounter;
out vec2 uv;
out vec4 color;
out vec3 mundo;
flat out float agua;

void main() {
    uv = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
    color = gl_Color;
    vec4 pie = shadowModelViewInverse * (gl_ModelViewMatrix * gl_Vertex);
    mundo = pie.xyz + cameraPosition;
    agua = abs(mc_Entity.x - 10001.0) < 0.5 ? 1.0 : 0.0;
    gl_Position = gl_ProjectionMatrix * gl_ModelViewMatrix * gl_Vertex;
    gl_Position.xyz = encoger(gl_Position.xyz);
}
