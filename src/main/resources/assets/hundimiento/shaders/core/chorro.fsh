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
    p = fract(mod(p, 251.0) * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float soft(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
}

// La lamina que cae. A lo ancho, metros; a lo largo, los segundos que lleva cayendo: lo que nace a la vez va junto, asi que el dibujo baja con el agua y se estira al acelerar. Pixeles de un
// dieciseisavo. Recien salida es cristal con alguna veta; segun cae coge aire y se vuelve blanca; y al final se rompe.
void sheet() {
    float age = max(0.0, uv.y), born = mod(Seconds, 512.0) - age;
    vec2 cell = vec2(floor(uv.x * 16.0) / 16.0, floor(born * 30.0) / 30.0);
    float vein = soft(vec2(cell.x * 9.0, cell.y * 3.0)), lump = soft(vec2(cell.x * 4.6 + 9.0, cell.y * 8.0)), grain = hash(cell * vec2(16.0, 30.0) + 0.5);
    // Una lamina fina no cae entera: se recoge en hilos, con aire entre unos y otros.
    float thin = 1.0 - smoothstep(0.15, 0.70, tint.r), strand = soft(vec2(cell.x * 7.0 + 3.0, cell.y * 1.3)) * 0.65 + soft(vec2(cell.x * 16.0 + 1.0, cell.y * 2.2)) * 0.35;
    float air = smoothstep(0.05, 0.75, age);
    if (strand < thin * (0.30 + 0.22 * air)) discard;
    // Los cantos y las laminas finas se rompen antes.
    float weak = air * 0.55 + (1.0 - tint.g) * (0.25 + 0.5 * air) + (1.0 - tint.r) * 0.10;
    if (lump * 0.65 + vein * 0.35 + (grain - 0.5) * 0.18 < weak * 0.62 - 0.06) discard;
    if (grain > tint.a * 1.6 + 0.1) discard;
    float white = air * 0.75 + vein * 0.55 + (lump - 0.5) * 0.45 + (grain - 0.5) * 0.14 - 0.34 + (1.0 - tint.g) * 0.25 + thin * (0.10 + 1.1 * (strand - 0.42));
    vec3 deep = mix(vec3(0.30, 0.47, 0.50), WaterTint, 0.10);
    vec3 color;
    float alpha;
    if (white > 0.62) { color = vec3(0.95, 0.985, 1.0); alpha = 0.95; }
    else if (white > 0.42) { color = vec3(0.77, 0.88, 0.93); alpha = 0.88; }
    else if (white > 0.24) { color = mix(vec3(0.56, 0.71, 0.75), SkyTint, 0.08); alpha = 0.70; }
    else { color = mix(deep, SkyTint, 0.10); alpha = 0.42 + 0.12 * tint.r; }
    fragColor = linear_fog(vec4(color * max(light, vec3(0.06)), alpha), fogDistance, FogStart, FogEnd, FogColor);
}

// Un pegote de agua: cuatro pixeles de lado, del tamano de los del juego, con el borde mordido y cuatro tonos, del azul del agua al blanco de la espuma. tint: rojo, lo blanco que va; verde, un numero propio.
void main() {
    if (SeaSplit.y > 1.5 || SeaSplit.y * (fromCamera.y - SeaSplit.x) < 0.0) discard;
    if (uv.x > 50.0) {
        sheet();
        return;
    }
    vec2 cell = clamp(floor((uv * 0.5 + 0.5) * 4.0), 0.0, 3.0), q = (cell + 0.5) / 2.0 - 1.0;
    float own = tint.g * 91.0, grain = hash(cell + own), lump = hash(floor(cell / 2.0) + own * 1.7);
    // Al apagarse pierde pixeles, no se vuelve transparente.
    float edge = length(q) + (grain - 0.5) * 0.34 + (lump - 0.5) * 0.30;
    if (edge > 1.08 * sqrt(clamp(tint.a, 0.0, 1.0))) discard;
    float tone = tint.r * 1.15 - 0.10 + (lump - 0.5) * 0.55 + (grain - 0.5) * 0.25 - 0.18 * max(0.0, -q.y) - 0.15 * length(q);
    vec3 color = tone > 0.78 ? vec3(0.96, 0.99, 1.0) : tone > 0.52 ? vec3(0.80, 0.90, 0.95) : tone > 0.28 ? vec3(0.56, 0.75, 0.86) : mix(vec3(0.33, 0.56, 0.72), WaterTint, 0.35);
    float alpha = tone > 0.52 ? 0.96 : tone > 0.28 ? 0.84 : 0.66;
    fragColor = linear_fog(vec4(color * max(light, vec3(0.06)), alpha), fogDistance, FogStart, FogEnd, FogColor);
}
