#version 330 compatibility
#include "/lib/comun.glsl"
#include "/lib/cielo.glsl"
#include "/lib/sombra.glsl"
#include "/lib/luces.glsl"

uniform mat4 gbufferModelViewInverse;
uniform vec3 cameraPosition;
uniform float far;
in vec2 lm;
in vec4 color;
in vec3 normalVista;
in vec3 pie;
flat in int cosa;

/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 salida;

void main() {
    // Cerca manda el terreno de verdad: el lejano empieza un poco antes de donde se acaba, a salpicones, para que no se vea la costura.
    float lejos = length(pie.xz);
    if (lejos < far * 0.5 || lejos < far - 20.0 + 12.0 * trama(gl_FragCoord.xy)) discard;
    vec3 n = normalize(normalVista), nm = mat3(gbufferModelViewInverse) * n, mundo = pie + cameraPosition;
    // Sin textura quedaria de plastico: unas motas del tamano de un pixel de bloque, que con la distancia se funden.
    vec3 q = floor((mundo + nm * 0.01) * 4.0);
    float mota = (azar(q.xz + q.y * 7.31) - 0.5) * 0.16 * exp(-lejos * 0.0022) + (ruido(mundo.xz * 0.06) - 0.5) * 0.10;
    vec3 albedo = luz(color.rgb) * (1.0 + mota);
    vec3 total = iluminar(albedo, n, pie, nm, lm, 1.0, cosa == DH_BLOCK_LEAVES ? 0.6 : 0.0, 1.0);
    if (cosa == DH_BLOCK_LAVA) total = albedo * vec3(2.6, 2.1, 1.8);
    else if (cosa == DH_BLOCK_ILLUMINATED) total += albedo * 1.4;
    salida = vec4(pantalla(total), 1.0);
}
