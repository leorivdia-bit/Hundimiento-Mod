#version 150

#moj_import <fog.glsl>

uniform float Seconds;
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

void main() {
    // uv.x va a lo ancho y uv.y a lo largo, las dos en metros; tint.r es la velocidad y tint.g el ancho de la cara.
    float speed = tint.r * 20.0, size = max(tint.g * 10.0, 0.05);
    float run = uv.y - Seconds * speed;
    float streaks = noise(vec2(uv.x * 6.0, run * 0.8)) * 0.55 + noise(vec2(uv.x * 15.0 + 7.0, run * 1.9)) * 0.45;
    float spray = noise(vec2(uv.x * 4.0 + 3.0, run * 2.4));
    // Transparente y azul al salir; blanca segun rompe.
    float broken = clamp(uv.y / 4.5, 0.0, 1.0);
    float white = smoothstep(0.62 - broken * 0.35, 0.95 - broken * 0.25, streaks);
    vec3 lit = max(light, vec3(0.12));
    vec3 color = mix(vec3(0.34, 0.55, 0.86), vec3(0.94, 0.97, 1.0), white) * lit;
    // Bordes deshilachados para que no parezca una caja.
    float side = min(uv.x, size - uv.x) / min(size, 1.0);
    float edge = smoothstep(0.0, 0.22, side + (spray - 0.5) * 0.18);
    float alpha = tint.a * mix(0.5, 0.92, white) * edge * mix(1.0, smoothstep(0.15, 0.6, spray), broken * 0.7);
    if (alpha < 0.03) discard;
    fragColor = linear_fog(vec4(color, alpha), fogDistance, FogStart, FogEnd, FogColor);
}
