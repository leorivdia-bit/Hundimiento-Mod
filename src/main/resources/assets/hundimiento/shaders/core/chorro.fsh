#version 150

#moj_import <fog.glsl>

uniform sampler2D Sampler0;
uniform vec4 SpriteRect;
uniform vec3 WaterTint;
uniform vec3 SkyTint;
uniform float Seconds;
/** Altura del mar respecto a la camara, y que parte se dibuja: -1 lo de debajo, 1 lo de encima, 0 todo y 2 nada. */
uniform vec2 SeaSplit;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;

in vec4 tint;
in vec3 light;
in float skyLight;
in vec2 uv;
in vec3 fromCamera;
in float fogDistance;
in vec3 rise;

out vec4 fragColor;

float hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float noise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1, 0)), f.x), mix(hash(i + vec2(0, 1)), hash(i + vec2(1, 1)), f.x), f.y);
}

float cloud(vec2 p) {
    return noise(p) * 0.55 + noise(p * 2.3 + 7.1) * 0.29 + noise(p * 5.1 + 3.7) * 0.16;
}

/** La espuma que sale de un punto o de una linea hacia fuera: way, hacia donde corre ahi; out, lo lejos que esta, de 0 a 1. Dos copias que se relevan, para que corra sin estirarse. */
vec4 froth(vec2 p, vec2 way, float out_, float strength) {
    float turn = fract(Seconds * 0.8), other = fract(turn + 0.5), blend = abs(1.0 - 2.0 * turn);
    float one = cloud(p * 1.9 - way * turn * 1.7), two = cloud(p * 1.9 + 5.3 - way * other * 1.7);
    float grain = noise(p * 17.0 - way * Seconds * 1.1) * 0.6 + noise(p * 39.0 - way * Seconds * 1.6) * 0.4;
    float amount = mix(one, two, blend) + 0.62 * strength * (1.0 - out_) - 0.78 * out_ - 0.10;
    float body = smoothstep(0.18, 0.62, amount), lace = smoothstep(0.62 - 0.55 * body, 0.86 - 0.40 * body, grain);
    float alpha = body * mix(0.35, 0.95, lace) * smoothstep(1.0, 0.72, out_);
    if (alpha < 0.02) discard;
    return vec4(max(light, vec3(0.06)) * mix(vec3(0.70, 0.79, 0.80), vec3(0.93, 0.96, 0.97), lace), alpha * 0.92);
}

vec4 splash(float radius, float strength) {
    float d = length(uv) / radius;
    if (d > 1.0) discard;
    return froth(uv, uv / max(length(uv), 0.05), d, strength);
}

/** Lo mismo a lo largo de una cortina: la espuma sale de la linea de caida hacia los dos lados y se va rompiendo. */
vec4 strip(float reach, float strength) {
    float d = abs(uv.y) / reach;
    if (d > 1.0) discard;
    return froth(uv, vec2(0.0, sign(uv.y)), d, strength);
}

float ropes(float x, float born) {
    return noise(vec2(x * 1.9 + 3.0, born * 1.3)) * 0.46 + noise(vec2(x * 5.1 + 11.0, born * 3.1)) * 0.32 + noise(vec2(x * 13.0, born * 7.0)) * 0.22;
}

void stream() {
    // uv.x va a lo ancho y uv.y a lo largo de la caida, en metros. tint.r es el grueso, tint.g el ancho (o 1 si sigue mas alla) y tint.b el tiempo de caida.
    vec3 view = normalize(fromCamera), n = normalize(rise);
    // Es un cuerpo cerrado: solo se ve la cara que mira a la camara, nunca la de detras a traves de ella.
    if (dot(view, n) > 0.02) discard;
    float thick = tint.r * 1.5, fallen = tint.b * 5.0, blur = max(fwidth(uv.x), 0.0005), shown = clamp(tint.a * 1.06, 0.0, 1.0);
    // Todo lo que hay en la lamina salio del borde hace un rato, y con ese instante se dibuja: asi viaja con el agua y se estira al acelerar.
    float born = Seconds - fallen, x = uv.x + uv.y * 0.03;
    float rope = ropes(x, born), beside = ropes(x + 0.045, born);
    float fine = noise(vec2(x * 29.0, born * 17.0)) * smoothstep(0.05, 0.01, blur);
    // Los hilos tienen bulto: cada uno coge la luz por su lado.
    vec3 across = normalize(cross(n, vec3(0.0, 1.0, 0.0)) + vec3(1e-4, 0.0, 0.0));
    float torn = smoothstep(0.10, 0.75, fallen);
    n = normalize(n - across * (beside - rope) * mix(3.0, 9.0, torn));
    float facing = clamp(-dot(view, n), 0.0, 1.0), fresnel = 0.03 + 0.97 * pow(1.0 - facing, 5.0);
    // Sale transparente y se va llenando de aire. Cuanto mas grueso, mas revuelto sale ya.
    float air = 1.0 - (1.0 - 0.80 * smoothstep(0.04, 0.35, thick)) * exp(-5.0 * fallen);
    float white = smoothstep(0.30, 0.66, air * 0.84 + (rope - 0.5) * 0.95 + 0.16 * fine);
    // Los claros entre hilo e hilo, cada vez mayores.
    float hole = smoothstep(0.52 * torn, 0.52 * torn + 0.20, rope + 0.5 * thick + 0.10 * fine);
    vec3 lit = max(light, vec3(0.05));
    float path = thick / max(0.30, facing);
    vec3 look = reflect(view, n);
    vec3 around = mix(lit * mix(0.20, 0.62, clamp(look.y * 0.5 + 0.5, 0.0, 1.0)), SkyTint * lit, 0.5 * smoothstep(0.3, 0.95, skyLight));
    float shine = pow(max(dot(look, normalize(vec3(0.35, 0.80, 0.25))), 0.0), 48.0);
    // El agua limpia casi no se ve: se come un poco de luz, verdosa, segun lo que se atraviesa, y brilla por los cantos.
    float body = 1.0 - exp(-1.5 * path);
    float clearAlpha = 1.0 - (1.0 - body) * (1.0 - 0.75 * fresnel);
    vec3 clear = (lit * (WaterTint * vec3(0.24, 0.42, 0.33) + vec3(0.03, 0.05, 0.05)) * body + around * fresnel * 0.75) / max(clearAlpha, 0.02);
    vec3 foam = lit * mix(vec3(0.66, 0.74, 0.76), vec3(0.96, 0.98, 0.98), clamp(0.55 * rope + 0.45 * clamp(n.y * 0.5 + 0.6, 0.0, 1.0) + 0.15 * fine, 0.0, 1.0));
    float foamAlpha = mix(0.50, 0.95, smoothstep(0.35, 0.75, rope + 0.6 * thick)) * smoothstep(0.02, 0.40, facing);
    vec3 color = mix(clear, foam, white) + lit * shine * 0.55;
    float alpha = mix(clearAlpha, foamAlpha, white) * mix(1.0, hole, torn) + shine * 0.35;
    // Los cantos no son un corte limpio: el agua se abre en hilos y gotas, mas cuanto mas lleva cayendo.
    if (tint.g < 0.99) {
        float wide = tint.g * tint.g * 32.0, side = min(uv.x, wide - uv.x), fray = min(0.45 * wide, 0.06 + 0.34 * torn);
        alpha *= smoothstep(0.0, 0.5 * fray + 0.02, side - fray * (0.9 - 0.9 * beside - 0.25 * fine));
    }
    // Donde se deshace, se van los hilos finos antes que los gruesos.
    alpha *= smoothstep(1.0 - shown, 1.25 - shown, rope + 0.25) * smoothstep(0.02, 0.25, shown);
    if (alpha < 0.012) discard;
    fragColor = linear_fog(vec4(color, min(alpha, 0.97)), fogDistance, FogStart, FogEnd, FogColor);
}

void main() {
    if (SeaSplit.y > 1.5 || SeaSplit.y * (fromCamera.y - SeaSplit.x) < 0.0) discard;
    if (tint.a > 0.99) fragColor = linear_fog(tint.b > 0.5 ? strip(tint.g * 10.0, tint.r) : splash(tint.g * 10.0, tint.r), fogDistance, FogStart, FogEnd, FogColor);
    else stream();
}
