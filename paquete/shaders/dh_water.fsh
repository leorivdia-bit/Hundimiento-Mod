#version 330 compatibility
#include "/lib/comun.glsl"
#include "/lib/cielo.glsl"
#include "/lib/sombra.glsl"
#include "/lib/luces.glsl"
#include "/lib/agua.glsl"

uniform sampler2D depthtex1;
uniform sampler2D dhDepthTex1;
uniform mat4 dhProjectionInverse;
uniform mat4 gbufferProjectionInverse;
uniform mat4 gbufferModelView;
uniform mat4 gbufferModelViewInverse;
uniform vec3 cameraPosition;
uniform float frameTimeCounter;
uniform float viewWidth;
uniform float viewHeight;
uniform float far;
in vec2 lm;
in vec4 color;
in vec3 normalVista;
in vec3 pie;
flat in int cosa;

/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 salida;

// El mismo mar que el de cerca, con las mismas cuentas pero sin reflejos de la escena: a esa distancia todo es cielo.
void main() {
    float enPlano = length(pie.xz);
    vec2 donde = gl_FragCoord.xy / vec2(viewWidth, viewHeight);
    if (enPlano < far - 14.0) discard;
    // Cada uno lleva su propia profundidad: lo que ya esta dibujado tapa al agua de detras, y el casco de un barco lejano se ve a traves de la que tiene delante.
    float dCerca = texture(depthtex1, donde).r, fondoCerca = -1.0e9;
    if (dCerca < 1.0) {
        vec4 c4 = gbufferProjectionInverse * vec4(vec3(donde, dCerca) * 2.0 - 1.0, 1.0);
        fondoCerca = c4.z / c4.w;
        if (fondoCerca > (gbufferModelView * vec4(pie, 1.0)).z) discard;
    }
    vec3 n = normalize(normalVista), nm = mat3(gbufferModelViewInverse) * n;
    float h = altoSol();
    if (cosa != DH_BLOCK_WATER) {
        salida = vec4(pantalla(iluminar(luz(color.rgb), n, pie, nm, lm, 1.0, 0.5, 1.0)), color.a);
        return;
    }
    vec3 mundo = pie + cameraPosition, vista = (gbufferModelView * vec4(pie, 1.0)).xyz, mira = normalize(vista);
    float lejos = length(vista), plana = smoothstep(0.6, 0.9, abs(nm.y));
    if (plana > 0.0) nm = normalize(mix(nm, normalAgua(mundo.xz, frameTimeCounter, lejos), plana));
    vec3 nv = mat3(gbufferModelView) * nm;
    float de = max(dot(-mira, nv), 0.0);
    vec3 sol = hasSkylight ? luzDirecta(h) * smoothstep(0.3, 0.8, lm.y) : vec3(0.0);
    vec3 ambiente = (hasSkylight ? luzCielo(h) * lm.y * lm.y : luz(fogColor) * 0.4) + luzAntorcha(lm.x) * 0.7 + 0.004 + nightVision * 0.10;
    vec4 f4 = dhProjectionInverse * vec4(vec3(donde, texture(dhDepthTex1, donde).r) * 2.0 - 1.0, 1.0);
    float grueso = max(0.0, -max(f4.z / f4.w, fondoCerca) + vista.z) / max(0.2, -mira.z), hondo = grueso * mix(1.0, max(0.15, -(mat3(gbufferModelViewInverse) * mira).y), plana);
    vec3 tinte = luz(color.rgb);
    tinte /= max(0.05, max(tinte.r, max(tinte.g, tinte.b)));
    vec3 mar = mix(vec3(0.050, 0.420, 0.430), vec3(0.012, 0.115, 0.300), 1.0 - exp(-0.13 * hondo)) * mix(vec3(1.0), tinte * vec3(1.6, 1.15, 1.0), 0.35);
    float tapa = 0.10 + 0.90 * (1.0 - exp(-0.10 * grueso - 0.05 * hondo));
    vec3 c = mar * (sol * 0.62 + ambiente * 1.05);
    float f = min(0.02 + 0.98 * pow(1.0 - de, 5.0), 0.86);
    vec3 r = reflect(mira, nv), rm = mat3(gbufferModelViewInverse) * r;
    if (rm.y < 0.02) {
        rm = normalize(vec3(rm.x, 0.02, rm.z));
        r = mat3(gbufferModelView) * rm;
    }
    vec3 espejo = hasSkylight ? cielo(r, haciaSol(), rm.y, h) * smoothstep(0.1, 0.9, lm.y) : luz(fogColor) * 0.5;
#if REFLEJOS == 0
    f *= 0.6;
#endif
    vec3 medio = normalize(normalize(shadowLightPosition) - mira);
    vec3 chispa = sol * (pow(max(dot(nv, medio), 0.0), 420.0) * 7.0 + pow(max(dot(nv, medio), 0.0), 60.0) * 0.18) * (1.0 - rainStrength);
    float alfa = 1.0 - (1.0 - tapa) * (1.0 - f);
    vec3 junto = (c * tapa * (1.0 - f) + espejo * f) / max(alfa, 0.001);
    salida = vec4(pantalla((junto + chispa) * LUZ), clamp(alfa + brillo(chispa) * 0.5, 0.0, 1.0));
}
