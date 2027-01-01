#version 330 compatibility
#include "/lib/comun.glsl"
#include "/lib/cielo.glsl"

uniform sampler2D colortex0;
uniform sampler2D depthtex0;
uniform mat4 gbufferProjectionInverse;
uniform mat4 gbufferModelViewInverse;
uniform vec3 fogColor;
uniform float fogStart;
uniform float fogEnd;
uniform float far;
uniform float nightVision;
uniform bool hasSkylight;
uniform int isEyeInWater;
uniform ivec2 eyeBrightnessSmooth;
#ifdef DISTANT_HORIZONS
uniform sampler2D dhDepthTex0;
uniform mat4 dhProjectionInverse;
uniform int dhRenderDistance;
#endif
in vec2 uv;

/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 salida;

void main() {
    vec4 c = texture(colortex0, uv);
    float d = texture(depthtex0, uv).r;
    vec4 p = gbufferProjectionInverse * vec4(vec3(uv, d) * 2.0 - 1.0, 1.0);
    float confin = far;
#ifdef DISTANT_HORIZONS
    // Con terreno lejano, el mundo se funde con el cielo donde acaba el, no donde acaba lo cargado; y su distancia sale de su propia profundidad.
    confin = max(far, float(dhRenderDistance));
    float dd = texture(dhDepthTex0, uv).r;
    if (d >= 1.0 && dd < 1.0) {
        p = dhProjectionInverse * vec4(vec3(uv, dd) * 2.0 - 1.0, 1.0);
        d = 0.9999;
    }
#endif
    vec3 v = p.xyz / p.w, dir = normalize(v), pie = mat3(gbufferModelViewInverse) * v;
    float lejos = length(v);
    vec3 l = luz(c.rgb);
    if (isEyeInWater == 1) {
        // El agua se come primero el rojo. El color del fondo lo pone el mod segun la profundidad.
        if (d >= 1.0) lejos = 400.0;
#ifdef MAR_CLARO
        // Mar transparente: el barco entero se ve de punta a punta, y solo muy lejos se pierde en el azul.
        vec3 queda = exp(-lejos * vec3(0.0170, 0.0062, 0.0050) * NEBLINA), fondo = luz(fogColor) * 1.25;
        l = l * queda + fondo * (1.0 - exp(-pow(lejos * 0.0085 * NEBLINA, 1.35)));
#else
        // Un azul hondo, pero que deja ver a doscientos metros: si no, un pecio entero se pierde en el fondo.
        vec3 queda = exp(-lejos * vec3(0.0300, 0.0105, 0.0080) * NEBLINA), fondo = luz(fogColor) * 1.1;
        l = l * queda + fondo * (1.0 - exp(-pow(lejos * 0.0115 * NEBLINA, 1.3)));
#endif
    } else if (isEyeInWater == 2) l = mix(vec3(1.5, 0.35, 0.04), l, exp(-lejos * 1.4));
    else if (isEyeInWater == 3) l = mix(vec3(0.75, 0.85, 0.95), l, exp(-lejos * 0.9));
    else {
        if (hasSkylight) {
            float h = altoSol(), fuera = float(eyeBrightnessSmooth.y) / 240.0;
            if (d < 1.0) {
                float alto = dot(dir, normalize(upPosition));
                vec3 s = cielo(dir, haciaSol(), max(alto, 0.0), h);
                // Una calima azul muy ligera, y al borde de lo cargado todo se funde con el cielo.
                float calima = (1.0 - exp(-pow(lejos * (0.0016 * min(1.0, 320.0 / confin) + 0.006 * rainStrength) * NEBLINA, 1.35))) * mix(0.25, 1.0, fuera), borde = smoothstep(0.70, 0.98, length(pie.xz) / confin);
                l = mix(l, s, max(0.75 * calima, borde * mix(0.3, 1.0, fuera)));
            }
        } else if (d < 1.0) l = mix(l, luz(fogColor) * 1.7 + 0.004, smoothstep(0.1, 1.0, lejos / min(far, 170.0)) * 0.8);
        // Ceguera, oscuridad y el humo de un barco que arde.
        if (fogEnd < 48.0) l = mix(l, luz(fogColor), smoothstep(fogStart, fogEnd, d >= 1.0 ? 1000.0 : lejos));
    }
    salida = vec4(pantalla(l), 1.0);
}
