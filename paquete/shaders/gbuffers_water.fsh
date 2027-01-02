#version 330 compatibility
#include "/lib/comun.glsl"
#include "/lib/cielo.glsl"
#include "/lib/sombra.glsl"
#include "/lib/luces.glsl"
#include "/lib/agua.glsl"

uniform sampler2D gtexture;
uniform sampler2D colortex4;
uniform sampler2D depthtex1;
uniform mat4 gbufferModelView;
uniform mat4 gbufferModelViewInverse;
uniform mat4 gbufferProjection;
uniform mat4 gbufferProjectionInverse;
uniform vec3 cameraPosition;
uniform float frameTimeCounter;
uniform float viewWidth;
uniform float viewHeight;
uniform float alphaTestRef;
uniform ivec2 eyeBrightnessSmooth;
in vec2 uv;
in vec2 lm;
in vec4 color;
in vec3 normalVista;
in vec3 pie;
flat in int cosa;

/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 salida;

vec3 aVista(vec2 p, float d) {
    vec4 v = gbufferProjectionInverse * vec4(vec3(p, d) * 2.0 - 1.0, 1.0);
    return v.xyz / v.w;
}

vec3 aPantalla(vec3 v) {
    vec4 p = gbufferProjection * vec4(v, 1.0);
    return p.xyz / p.w * 0.5 + 0.5;
}

#if REFLEJOS > 1
// Sigue el rayo por la pantalla. El alfa dice cuanto fiarse de lo que ha encontrado.
vec4 reflejar(vec3 desde, vec3 dir) {
    const int PASOS = REFLEJOS == 2 ? 14 : 26;
    float paso = REFLEJOS == 2 ? 0.55 : 0.35, crece = REFLEJOS == 2 ? 1.42 : 1.22;
    vec3 v = desde + dir * paso * (0.35 + 0.65 * trama(gl_FragCoord.xy));
    for (int k = 0; k < PASOS; k++) {
        vec3 s = aPantalla(v);
        if (s.x < 0.0 || s.y < 0.0 || s.x > 1.0 || s.y > 1.0 || s.z >= 1.0) return vec4(0.0);
        float d = texture(depthtex1, s.xy).r;
        if (s.z > d && d > 0.56) {
            float hay = aVista(s.xy, d).z;
            if (hay - v.z < paso * 2.2 + 0.6) {
                // Afina entre el ultimo punto libre y este.
                vec3 a = v - dir * paso, b = v;
                for (int j = 0; j < 4; j++) {
                    vec3 m = 0.5 * (a + b), q = aPantalla(m);
                    if (q.z > texture(depthtex1, q.xy).r) b = m;
                    else a = m;
                }
                s = aPantalla(b);
                vec2 filo = smoothstep(vec2(0.0), vec2(0.08), s.xy) * smoothstep(vec2(0.0), vec2(0.08), 1.0 - s.xy);
                return vec4(luz(texture(colortex4, s.xy).rgb), filo.x * filo.y);
            }
            return vec4(0.0);
        }
        paso *= crece;
        v += dir * paso;
    }
    return vec4(0.0);
}
#endif

void main() {
    vec3 n = normalize(gl_FrontFacing ? normalVista : -normalVista), nm = mat3(gbufferModelViewInverse) * n;
    float h = altoSol();
    if (cosa != 10001) {
        // Cristal de colores, hielo, slime.
        vec4 c = texture(gtexture, uv);
        c.rgb *= color.rgb;
        if (c.a < alphaTestRef) discard;
        vec3 total = iluminar(luz(c.rgb), n, pie, nm, lm, color.a, 0.5, 1.0);
        vec3 v = normalize(mat3(gbufferModelView) * pie), r = reflect(v, n);
        float f = 0.03 + 0.35 * pow(1.0 - max(dot(-v, n), 0.0), 5.0);
        if (hasSkylight) total = mix(total, cielo(r, haciaSol(), dot(r, normalize(upPosition)), h) * lm.y, f * lm.y);
        salida = vec4(pantalla(total), max(c.a, f * lm.y));
        return;
    }
    vec3 mundo = pie + cameraPosition, vista = (gbufferModelView * vec4(pie, 1.0)).xyz, mira = normalize(vista);
    float lejos = length(vista), plana = smoothstep(0.6, 0.9, abs(nm.y));
    vec3 olaM = normalAgua(mundo.xz, frameTimeCounter, lejos);
    if (plana > 0.0) nm = normalize(mix(nm, olaM * sign(nm.y), plana));
    else nm = normalize(nm + 0.25 * vec3(olaM.x, 0.0, olaM.z));
    vec3 nv = mat3(gbufferModelView) * nm;
    float de = max(dot(-mira, nv), 0.0);

    float mojado, cara = max(dot(n, normalize(shadowLightPosition)), 0.0);
    vec3 sol = hasSkylight ? luzDirecta(h) : vec3(0.0);
    float techo = 1.0;
#ifdef SOMBRAS
    vec3 paso = sombra(pie + vec3(0.0, 0.06, 0.0), vec3(0.0, 1.0, 0.0), max(cara, 0.2), false, mojado);
    // Si lo que tapa es la propia agua, no es sombra.
    techo = mojado > 0.0 ? 1.0 : paso.g;
    sol *= techo;
#endif
    sol *= smoothstep(0.3, 0.8, lm.y);
    // Dentro de un barco no hay cielo que alumbre ni que reflejar, aunque el agua crea que esta al raso.
    float raso = mix(min(techo, smoothstep(0.05, 0.6, float(eyeBrightnessSmooth.y) / 240.0)), 1.0, smoothstep(10.0, 45.0, lejos));
    vec3 arriba = hasSkylight ? luzCielo(h) * lm.y * lm.y * mix(0.25, 1.0, raso) : luz(fogColor) * 0.4;
    vec3 ambiente = arriba + luzAntorcha(lm.x) * 0.7 + 0.004 + nightVision * 0.10;

    if (isEyeInWater == 1) {
        // Desde abajo: una ventana redonda por la que se ve el cielo, y fuera de ella el mar se refleja a si mismo.
        float ventana = smoothstep(0.62, 0.74, de);
        vec3 fondo = luz(fogColor) * 1.6 + sol * vec3(0.02, 0.09, 0.12);
        vec3 fuera = hasSkylight ? cielo(refract(mira, nv, 1.0 / 1.02), haciaSol(), 0.8, h) * lm.y : ambiente;
        vec3 c = mix(fondo, fuera * vec3(0.72, 0.95, 1.0), ventana * 0.55) + sol * 0.10 * pow(ola(mundo.xz, frameTimeCounter), 3.0);
        salida = vec4(pantalla(c * LUZ), mix(0.92, 0.42, ventana) * smoothstep(0.01, 0.30, color.a));
        return;
    }

    vec2 donde = gl_FragCoord.xy / vec2(viewWidth, viewHeight);
    float grueso = max(0.0, -aVista(donde, texture(depthtex1, donde).r).z + vista.z) / max(0.2, -mira.z) ;
    // Contando desde arriba, que es como se ve de hondo.
    float hondo = grueso * mix(1.0, max(0.15, -(mat3(gbufferModelViewInverse) * mira).y), plana);
    vec3 orilla = vec3(0.050, 0.420, 0.430), abierto = vec3(0.012, 0.115, 0.300), tinte = luz(color.rgb);
    tinte /= max(0.05, max(tinte.r, max(tinte.g, tinte.b)));
    vec3 mar = mix(orilla, abierto, 1.0 - exp(-0.13 * hondo)) * mix(vec3(1.0), tinte * vec3(1.6, 1.15, 1.0), 0.35);
    float tapa = 1.0 - exp(-0.10 * grueso - 0.05 * hondo);
    tapa = 0.10 + 0.90 * tapa;
    vec3 c = mar * (sol * 0.62 + ambiente * 1.05);
    // Donde la ola es fina, el sol la atraviesa y se ve mas verde.
    c += sol * vec3(0.01, 0.055, 0.045) * pow(max(ola(mundo.xz, frameTimeCounter) - 0.35, 0.0) * 1.6, 2.0) * plana;

    float f = 0.02 + 0.98 * pow(1.0 - de, 5.0);
    f = min(f, 0.86);
    vec3 r = reflect(mira, nv), rm = mat3(gbufferModelViewInverse) * r;
    if (rm.y < 0.02 && plana > 0.5) {
        rm.y = 0.02;
        rm = normalize(rm);
        r = mat3(gbufferModelView) * rm;
    }
    vec3 espejo = hasSkylight ? cielo(r, haciaSol(), rm.y, h) * smoothstep(0.1, 0.9, lm.y) : luz(fogColor) * 0.5;
    espejo = mix(ambiente * vec3(0.10, 0.12, 0.14), espejo, raso);
#if REFLEJOS > 1
    vec4 escena = reflejar(vista + nv * 0.05, r);
    espejo = mix(espejo, escena.rgb, escena.a);
#endif
#if REFLEJOS == 0
    f *= 0.6;
#endif
    // El camino de sol sobre el mar.
    vec3 medio = normalize(normalize(shadowLightPosition) - mira);
    float destello = pow(max(dot(nv, medio), 0.0), 420.0) * 7.0 + pow(max(dot(nv, medio), 0.0), 60.0) * 0.18;
    vec3 chispa = sol * destello * (1.0 - rainStrength);
    // Una linea de espuma muy fina donde el agua toca la orilla.
    float borde = plana * smoothstep(0.42, 0.05, hondo + 0.30 * (ruido(mundo.xz * 3.0 + frameTimeCounter * 0.35) - 0.5)) * 0.40;

    float alfa = 1.0 - (1.0 - tapa) * (1.0 - f);
    vec3 junto = (c * tapa * (1.0 - f) + espejo * f) / max(alfa, 0.001);
    junto = mix(junto, (sol * 0.8 + ambiente) * 0.9, borde);
    alfa = clamp(max(alfa, borde) + brillo(chispa) * 0.5, 0.0, 1.0);
    // El agua de dentro de un barco se afina en la orilla hasta fundirse con el suelo.
    alfa *= smoothstep(0.01, 0.30, color.a);
    salida = vec4(pantalla((junto + chispa) * LUZ), alfa);
}
