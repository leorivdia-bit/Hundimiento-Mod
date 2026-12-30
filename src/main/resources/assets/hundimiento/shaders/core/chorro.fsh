#version 150

#moj_import <fog.glsl>

uniform sampler2D Sampler0;
uniform vec4 SpriteRect;
uniform vec3 WaterTint;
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

/** Espuma en el sitio donde el chorro rompe contra el agua: anillos que se abren, tambien en pixeles. */
vec4 splash(float radius, float strength) {
    vec2 cell = floor(uv * 16.0) / 16.0 + 0.03125;
    float d = length(cell) / radius;
    if (d > 1.0) discard;
    float angle = atan(cell.y, cell.x) * 2.0;
    float ring = noise(vec2(angle * 2.0 + 11.0, d * radius * 2.6 - Seconds * 2.4));
    float fine = noise(cell * 7.0 + vec2(Seconds * 0.9, -Seconds * 0.7));
    float amount = ring * 0.6 + fine * 0.4 + 0.42 * strength - d * 0.62;
    if (amount < 0.32) discard;
    return vec4(max(light, vec3(0.10)) * vec3(0.88, 0.94, 1.0), amount > 0.52 ? 0.92 : 0.5);
}

/** Lo mismo a lo largo de una cortina: la espuma sale de la linea de caida hacia los dos lados y se va rompiendo. */
vec4 strip(float reach, float strength) {
    vec2 cell = floor(uv * 16.0) / 16.0 + 0.03125;
    float d = abs(cell.y) / reach;
    if (d > 1.0) discard;
    float roll = noise(vec2(cell.x * 1.3, abs(cell.y) * 2.4 - Seconds * 1.9));
    float fine = noise(vec2(cell.x * 5.0 + 3.0, cell.y * 5.0 - Seconds * 0.8 * sign(cell.y)));
    float amount = roll * 0.55 + fine * 0.45 + 0.35 * strength - d * 0.75;
    if (amount < 0.30) discard;
    return vec4(max(light, vec3(0.10)) * vec3(0.88, 0.94, 1.0), amount > 0.50 ? 0.85 : 0.42);
}

void stream() {
    // uv.x va a lo ancho y uv.y a lo largo, en metros. tint.r es la velocidad, tint.g el ancho y tint.b el tiempo de caida.
    float speed = max(tint.r * 25.0, 0.3), size = max(tint.g * tint.g * 32.0, 0.05), fallen = tint.b * 5.0;
    // Al aparecer y al apagarse no se transparenta entera: se va deshaciendo en hebras.
    float thin = 1.0 - clamp(tint.a * 1.75, 0.0, 1.0);
    float cx = floor(uv.x * 16.0) / 16.0, cy = floor(uv.y * 16.0) / 16.0;
    // El dibujo viaja con el agua: donde cae mas deprisa se estira, sin que los pixeles cambien de tamano.
    float time = max(0.0, fallen + (cy - uv.y) / speed);
    float phase = (time - mod(Seconds, 600.0)) * 6.0;
    float broken = smoothstep(0.25, 1.25, time);

    // Hebras que caen juntas al principio y se separan en goterones.
    float strand = noise(vec2(cx * 3.0 + 7.0, phase * 0.35)) * 0.55 + noise(vec2(cx * 8.0 + 3.0, phase * 0.9)) * 0.45;
    float drops = noise(vec2(floor(uv.x * 8.0) * 0.5 + 21.0, phase * 2.2));
    float side = min(cx, size - cx - 0.0625);
    float wobble = (noise(vec2(cx > size * 0.5 ? 14.0 : -4.0, phase * 1.1)) - 0.5) * min(0.35, size * 0.4) * (0.4 + broken);
    float edge = smoothstep(0.0, min(0.30, size * 0.45) * (0.35 + broken), side + wobble);
    float dense = strand * 0.70 + drops * (0.25 + 0.35 * broken) + edge * 0.50 - 0.36 - broken * 0.52 - thin * 0.85;
    if (dense < 0.02) discard;

    float foam = step(0.70 - broken * 0.20, strand) * 0.55 + step(0.84 - broken * 0.22, noise(vec2(cx * 13.0 + 4.0, phase * 2.6))) * 0.35;
    foam = max(foam, step(dense, 0.02 + 0.07 * (0.25 + broken)) * (0.45 + 0.4 * broken));
    foam = floor(max(foam, uv.y < 0.10 ? 0.5 : 0.0) * 3.0 + 0.5) / 3.0;

    // Agua corriente del propio juego, o del paquete de texturas que se use.
    vec4 texel = textureLod(Sampler0, SpriteRect.xy + fract(vec2(cx + 0.03, -phase * 0.17)) * SpriteRect.zw * 0.5, 0.0);
    vec3 lit = max(light, vec3(0.10));
    vec3 color = mix(texel.rgb * WaterTint * lit * 1.18, lit * vec3(0.88, 0.94, 1.0), foam);
    fragColor = linear_fog(vec4(color, min(0.97, tint.a * 1.1) * (0.78 + 0.22 * foam)), fogDistance, FogStart, FogEnd, FogColor);
}

void main() {
    if (SeaSplit.y > 1.5 || SeaSplit.y * (fromCamera.y - SeaSplit.x) < 0.0) discard;
    if (tint.a > 0.99) fragColor = linear_fog(tint.b > 0.5 ? strip(tint.g * 10.0, tint.r) : splash(tint.g * 10.0, tint.r), fogDistance, FogStart, FogEnd, FogColor);
    else stream();
}
