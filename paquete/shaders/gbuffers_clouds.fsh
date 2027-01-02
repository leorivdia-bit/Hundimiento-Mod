#version 330 compatibility
#include "/lib/comun.glsl"
#include "/lib/cielo.glsl"
uniform sampler2D gtexture;
in vec2 uv;
in vec4 color;
/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 salida;

void main() {
    vec4 c = texture(gtexture, uv);
    if (c.a < 0.1) discard;
    float h = altoSol(), cara = brillo(color.rgb);
    // Blancas y con la barriga azulada; al ponerse el sol, rosas.
    vec3 l = luzCielo(h) * 1.15 + luzDirecta(h) * mix(0.25, 0.55, smoothstep(0.65, 1.0, cara)) + ocaso(h) * vec3(0.32, 0.12, 0.10);
    salida = vec4(pantalla(l), 0.72);
}
