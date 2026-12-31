#ifdef SOMBRAS
const bool shadowHardwareFiltering = true;
const float sunPathRotation = -28.0;
const float shadowIntervalSize = 2.0;
const float shadowDistanceRenderMul = 1.0;
uniform sampler2DShadow shadowtex0;
uniform sampler2DShadow shadowtex1;
uniform sampler2D shadowcolor0;
uniform mat4 shadowModelView;
uniform mat4 shadowProjection;
#endif

// Mas detalle cerca del que mira que lejos.
vec3 encoger(vec3 p) {
    float f = length(p.xy) * 0.86 + 0.14;
    return vec3(p.xy / f, p.z * 0.25);
}

#ifdef SOMBRAS
// Lo que llega del sol a un punto, de 0 a 1 en cada color: el cristal y el agua lo tinen. pie es la posicion respecto a los pies de la camara.
// Con soloSolido no cuenta el agua: buceando, sus lineas de luz se calculan aparte, porque el trozo de mar de arriba puede no estar en el mapa.
vec3 sombra(vec3 pie, vec3 normal, float cara, bool soloSolido, out float mojado) {
    mojado = 0.0;
    float lejos = length(pie.xz) / shadowDistance;
    if (lejos >= 1.0) return vec3(1.0);
    float ancho = (length((shadowProjection * (shadowModelView * vec4(pie, 1.0))).xy) * 0.86 + 0.14);
    pie += normal * (0.035 + 0.16 * ancho * (1.15 - cara)) * (2048.0 / float(shadowMapResolution)) * (shadowDistance / 112.0);
    vec3 p = encoger((shadowProjection * (shadowModelView * vec4(pie, 1.0))).xyz) * 0.5 + 0.5;
    if (any(greaterThan(abs(p.xy - 0.5), vec2(0.498)))) return vec3(1.0);
    p.z -= 0.00012;
    float paso = 1.35 / float(shadowMapResolution), solido = 0.0, todo = 0.0;
#if FILTRO == 1
    for (int k = 0; k < 4; k++) {
        vec2 d = vec2(k & 1, k >> 1) - 0.5;
        solido += texture(shadowtex1, p + vec3(d * paso, 0.0));
    }
    solido *= 0.25;
    todo = texture(shadowtex0, p);
#else
    const int R = FILTRO - 1;
    float n = 0.0;
    for (int x = -R; x <= R; x++) for (int y = -R; y <= R; y++) {
        float w = 1.0 / (1.0 + 0.35 * float(x * x + y * y));
        solido += w * texture(shadowtex1, p + vec3(vec2(x, y) * paso, 0.0));
        n += w;
    }
    solido /= n;
    todo = 0.5 * (texture(shadowtex0, p + vec3(vec2(-0.6, 0.4) * paso, 0.0)) + texture(shadowtex0, p + vec3(vec2(0.6, -0.4) * paso, 0.0)));
#endif
    vec3 c = vec3(solido);
    if (!soloSolido && solido > todo + 0.01) {
        vec4 tinte = texture(shadowcolor0, p.xy);
        mojado = tinte.a < 0.75 ? 1.0 - todo : 0.0;
        c = solido * mix(tinte.rgb * (tinte.a < 0.75 ? 2.5 : 1.0), vec3(1.0), todo);
    }
    return mix(c, vec3(1.0), smoothstep(0.85, 1.0, lejos));
}
#endif
