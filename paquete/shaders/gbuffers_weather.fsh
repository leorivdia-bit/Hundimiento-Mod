#version 330 compatibility
#include "/lib/comun.glsl"
#include "/lib/cielo.glsl"
uniform sampler2D gtexture;
in vec2 uv;
in vec2 lm;
in vec4 color;
/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 salida;

void main() {
    vec4 c = texture(gtexture, uv) * color;
    if (c.a < 0.01) discard;
    float h = altoSol();
    salida = vec4(pantalla(mix(luz(c.rgb), vec3(0.75, 0.82, 0.90), 0.75) * (luzCielo(h) * 1.7 + 0.02) * (0.3 + 0.7 * lm.y)), c.a * 0.34);
}
