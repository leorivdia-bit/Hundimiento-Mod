#version 330 compatibility
#include "/lib/comun.glsl"
#include "/lib/cielo.glsl"
#include "/lib/sombra.glsl"
#include "/lib/luces.glsl"
uniform sampler2D gtexture;
uniform float alphaTestRef;
in vec2 uv;
in vec2 lm;
in vec4 color;
/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 salida;

void main() {
    vec4 c = texture(gtexture, uv) * color;
    if (c.a < max(alphaTestRef, 0.02)) discard;
    vec3 a = luz(c.rgb);
    float h = altoSol(), cieloLm = lm.y * lm.y;
    vec3 total = hasSkylight ? luzCielo(h) * cieloLm + luzDirecta(h) * 0.55 * smoothstep(0.5, 1.0, lm.y) : luz(fogColor) * 0.5 + 0.12;
    total += luzAntorcha(lm.x) + 0.01 + nightVision * 0.3;
    // Chispas, llamas y demas: lo que viene a plena luz brilla.
    if (lm.x > 0.95) total = max(total, vec3(1.7));
    salida = vec4(pantalla(a * total * LUZ), c.a);
}
