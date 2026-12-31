#version 330 compatibility
#include "/lib/comun.glsl"
uniform sampler2D colortex0;
uniform sampler2D colortex5;
uniform float viewWidth;
uniform float viewHeight;
in vec2 uv;
out vec4 salida;

vec3 mirar(vec2 p) { return min(texture(colortex0, p).rgb, vec3(1.6)); }

#ifdef BORDES
// Suaviza los dientes de sierra: busca hacia donde va el borde y mezcla a lo largo de el.
vec3 suave(vec2 p) {
    vec2 px = 1.0 / vec2(viewWidth, viewHeight);
    vec3 m = mirar(p), a = mirar(p + px * vec2(-1, -1)), b = mirar(p + px * vec2(1, -1)), c = mirar(p + px * vec2(-1, 1)), d = mirar(p + px * vec2(1, 1));
    float lm = brillo(m), la = brillo(a), lb = brillo(b), lc = brillo(c), ld = brillo(d), bajo = min(lm, min(min(la, lb), min(lc, ld))), alto = max(lm, max(max(la, lb), max(lc, ld)));
    if (alto - bajo < max(0.035, 0.11 * alto)) return m;
    vec2 dir = vec2(-((la + lb) - (lc + ld)), (la + lc) - (lb + ld));
    float corto = 1.0 / (min(abs(dir.x), abs(dir.y)) + max((la + lb + lc + ld) * 0.03, 0.008));
    dir = clamp(dir * corto, -6.0, 6.0) * px;
    vec3 cerca = 0.5 * (mirar(p - dir / 6.0) + mirar(p + dir / 6.0)), lejos = 0.5 * cerca + 0.25 * (mirar(p - dir * 0.5) + mirar(p + dir * 0.5));
    float ll = brillo(lejos);
    return ll < bajo || ll > alto ? cerca : lejos;
}
#endif

// Curva de pelicula suave: conserva los medios y dobla los brillos en vez de cortarlos.
vec3 curva(vec3 x) { return clamp(x * (2.51 * x + 0.03) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0); }

void main() {
#ifdef BORDES
    vec3 c = suave(uv);
#else
    vec3 c = mirar(uv);
#endif
    c = luz(c) + texture(colortex5, uv).rgb * 0.42 * BRILLO;
    c *= 0.92;
    // Mitad por color y mitad por luminosidad: asi un rojo muy vivo no se vuelve blanco.
    float l = brillo(c);
    c = mix(curva(c), c * (brillo(curva(vec3(l))) / max(l, 0.0001)), 0.35);
    // Colores vivos: sube sobre todo lo apagado, para que lo que ya es intenso no parezca de neon.
    float alto = max(c.r, max(c.g, c.b)), bajo = min(c.r, min(c.g, c.b)), viva = alto > 0.0 ? (alto - bajo) / alto : 0.0;
    c = mix(vec3(brillo(c)), c, 1.0 + COLOR * (0.30 - 0.20 * viva));
    c = pow(clamp(c, 0.0, 1.0), vec3(1.0 / 2.2));
    salida = vec4(c + (trama(gl_FragCoord.xy) - 0.5) / 255.0, 1.0);
}
