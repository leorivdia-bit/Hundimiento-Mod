#version 330 compatibility
#include "/lib/comun.glsl"
#include "/lib/cielo.glsl"

/*
const int colortex0Format = RGBA16F;
const int colortex4Format = R11F_G11F_B10F;
const int colortex5Format = R11F_G11F_B10F;
const vec4 colortex0ClearColor = vec4(0.0, 0.0, 0.0, 1.0);
const bool colortex4Clear = false;
const bool colortex5Clear = false;
*/
uniform sampler2D colortex0;
uniform sampler2D depthtex0;
uniform mat4 gbufferProjectionInverse;
uniform mat4 gbufferModelViewInverse;
uniform vec3 fogColor;
uniform bool hasSkylight;
uniform float viewWidth;
uniform float viewHeight;
uniform float far;
#ifdef DISTANT_HORIZONS
uniform sampler2D dhDepthTex0;
#endif
in vec2 uv;

/* RENDERTARGETS: 0,4 */
layout(location = 0) out vec4 salida;
layout(location = 1) out vec4 copia;

vec3 aVista(vec2 p, float d) {
    vec4 v = gbufferProjectionInverse * vec4(vec3(p, d) * 2.0 - 1.0, 1.0);
    return v.xyz / v.w;
}

#if OCLUSION > 0
// Los rincones, un poco mas oscuros: mira alrededor de cada punto cuanto hay por delante.
float rincones(vec3 p, vec2 en) {
    vec2 px = 1.0 / vec2(viewWidth, viewHeight);
    vec3 dx = aVista(en + vec2(px.x, 0.0), texture(depthtex0, en + vec2(px.x, 0.0)).r) - p, dx2 = p - aVista(en - vec2(px.x, 0.0), texture(depthtex0, en - vec2(px.x, 0.0)).r);
    vec3 dy = aVista(en + vec2(0.0, px.y), texture(depthtex0, en + vec2(0.0, px.y)).r) - p, dy2 = p - aVista(en - vec2(0.0, px.y), texture(depthtex0, en - vec2(0.0, px.y)).r);
    if (abs(dx2.z) < abs(dx.z)) dx = dx2;
    if (abs(dy2.z) < abs(dy.z)) dy = dy2;
    vec3 n = normalize(cross(dx, dy));
    const int MUESTRAS = OCLUSION == 1 ? 6 : 10;
    float giro = trama(gl_FragCoord.xy) * 6.2832, radio = 0.85, tapado = 0.0, escala = radio / max(1.0, -p.z) * 0.9;
    for (int k = 0; k < MUESTRAS; k++) {
        float a = giro + float(k) * 2.39996, r = sqrt((float(k) + 0.5) / float(MUESTRAS)) * escala;
        vec2 q = en + vec2(cos(a) * viewHeight / viewWidth, sin(a)) * r;
        vec3 v = aVista(q, texture(depthtex0, q).r) - p;
        float d = length(v);
        tapado += max(0.0, dot(n, v / max(d, 0.001)) - 0.12) * smoothstep(radio * 2.0, radio * 0.4, d);
    }
    return 1.0 - min(0.75, 1.5 * tapado / float(MUESTRAS));
}
#endif

void main() {
    vec4 c = texture(colortex0, uv);
    float d = texture(depthtex0, uv).r;
    vec3 v = aVista(uv, d);
#ifdef DISTANT_HORIZONS
    // Donde solo hay terreno lejano no va cielo.
    bool vacio = d >= 1.0 && texture(dhDepthTex0, uv).r >= 1.0;
#else
    bool vacio = d >= 1.0;
#endif
    if (vacio) {
        vec3 dir = normalize(v);
        if (hasSkylight) {
            float h = altoSol(), alto = dot(dir, normalize(upPosition));
            vec3 s = cielo(dir, haciaSol(), alto, h);
            // El sol, la luna y las estrellas ya estan dibujados: se suman. Bajo el horizonte no se ven.
            c.rgb = pantalla(s + luz(c.rgb) * 2.2 * smoothstep(-0.04, 0.03, alto) * (1.0 - 0.9 * rainStrength));
            c.rgb += (trama(gl_FragCoord.xy) - 0.5) / 200.0;
        } else c.rgb = max(c.rgb, 0.8 * fogColor);
    }
#if OCLUSION > 0
    else if (d < 1.0 && d > 0.56 && -v.z < 90.0) c.rgb *= mix(1.0, rincones(v, uv), 0.75 * smoothstep(90.0, 40.0, -v.z));
#endif
    salida = vec4(max(c.rgb, 0.0), 1.0);
    copia = salida;
}
