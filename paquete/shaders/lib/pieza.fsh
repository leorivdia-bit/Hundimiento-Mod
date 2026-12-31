#include "/lib/comun.glsl"
#include "/lib/cielo.glsl"
#include "/lib/sombra.glsl"
#include "/lib/luces.glsl"
#include "/lib/agua.glsl"

uniform sampler2D gtexture;
uniform mat4 gbufferModelViewInverse;
uniform float alphaTestRef;
uniform float wetness;
#define MOJADO max(wetness, 0.75 * rainStrength)
uniform vec3 cameraPosition;
uniform float frameTimeCounter;
uniform mat4 gbufferModelView;
#ifdef SERES
uniform vec4 entityColor;
#endif
in vec2 uv;
in vec2 lm;
in vec4 color;
in vec3 normalVista;
in vec3 pie;
flat in int cosa;

/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 salida;

void main() {
    vec4 c = texture(gtexture, uv);
#ifdef BLOQUES
    c.rgb *= color.rgb;
    float ao = color.a;
#else
    c *= color;
    float ao = 1.0;
#endif
    if (c.a < alphaTestRef) discard;
#ifdef SERES
    c.rgb = mix(c.rgb, entityColor.rgb, entityColor.a);
#endif
    vec3 n = normalize(gl_FrontFacing ? normalVista : -normalVista), albedo = luz(c.rgb);
    vec3 nm = mat3(gbufferModelViewInverse) * n;
#if defined BLOQUES && defined CHARCOS
    // Con la lluvia todo lo que esta al raso se oscurece, y donde se junta el agua refleja el cielo.
    float charco = 0.0;
    if (MOJADO > 0.01 && nm.y > 0.3 && cosa != 10010 && cosa != 10011) {
        vec3 mundo = pie + cameraPosition;
        float moja = MOJADO * smoothstep(0.88, 0.98, lm.y);
        albedo *= 1.0 - 0.38 * moja;
        if (cosa < 10020 && nm.y > 0.9) charco = moja * smoothstep(0.46, 0.64, 0.7 * ruido(mundo.xz * 0.31) + 0.3 * ruido(mundo.xz * 1.1));
    }
#endif
    float traslucido = cosa >= 10020 && cosa <= 10022 ? 1.0 : 0.0;
    float red = 1.0;
#ifdef CAUSTICAS
    if (isEyeInWater == 1 && hasSkylight && altoSol() > 0.0) {
        // Sigue el rayo de sol hasta la superficie, para que el dibujo corra tambien por las paredes.
        vec3 haz = mat3(gbufferModelViewInverse) * normalize(shadowLightPosition), mundo = pie + cameraPosition;
        red = 0.72 + 0.85 * causticas(mundo.xz - haz.xz / max(haz.y, 0.2) * mundo.y, frameTimeCounter);
    }
#endif
    vec3 total = iluminar(albedo, n, pie, nm, lm, ao * ao, traslucido, red);
#if defined BLOQUES && defined CHARCOS
    if (charco > 0.01) {
        vec3 v = normalize(mat3(gbufferModelView) * pie), r = reflect(v, n);
        float f = charco * (0.05 + 0.75 * pow(1.0 - max(dot(-v, n), 0.0), 4.0));
        total = mix(total, cielo(r, haciaSol(), max(dot(r, normalize(upPosition)), 0.0), altoSol()), f);
    }
#endif
#ifdef BLOQUES
    // Lo que da luz brilla por si mismo, mas donde su dibujo es mas claro.
    if (cosa == 10010) total += albedo * (0.25 + 2.6 * smoothstep(0.25, 0.85, brillo(albedo)));
    if (cosa == 10011) total = albedo * vec3(2.6, 2.1, 1.8);
#endif
    salida = vec4(pantalla(total), c.a);
}
