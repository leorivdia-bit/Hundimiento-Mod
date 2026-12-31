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
    // uv es la distancia al centro en metros, tint.r la semilla, tint.g el radio y tint.a lo que queda de mancha.
    float radius = tint.g * 127.5, seed = tint.r * 255.0;
    vec2 p = floor(uv * 8.0) / 8.0;
    float t = Seconds * 0.05;
    vec2 q = p * 0.16 + seed;
    float warp = noise(q + vec2(t, -t)) * 0.55 + noise(q * 2.3 - vec2(t, t * 0.5)) * 0.3 + noise(q * 5.1 + t) * 0.15;
    // Se estira en lenguas y deja calvas de agua limpia.
    float thick = 1.05 - length(p) / radius - (warp - 0.42) * 1.5;
    thick -= smoothstep(0.55, 0.8, noise(q * 3.1 + vec2(7.3, t))) * 0.35;
    // Se acaba siempre antes del borde del dibujo, para que nunca quede un corte recto.
    thick -= smoothstep(0.68, 0.97, length(p) / radius) * 0.75;
    if (thick < 0.02) discard;
    float film = clamp(thick * 1.8, 0.0, 1.0);
    // La capa fina del borde refleja en colores, como un charco de gasolina; la gruesa es casi negra.
    float bands = thick * 7.0 + warp * 5.0 + dot(normalize(fromCamera), vec3(0.3, 1.0, 0.2)) * 2.0;
    vec3 rainbow = 0.5 + 0.5 * cos(6.2832 * (bands * 0.5 + vec3(0.0, 0.33, 0.67)));
    float edge = 1.0 - smoothstep(0.05, 0.45, thick);
    vec3 color = mix(vec3(0.035, 0.028, 0.022), rainbow * 0.55 + 0.12, edge * 0.55) * (0.2 + 0.8 * light);
    float sheen = pow(1.0 - abs(normalize(fromCamera).y), 3.0);
    color += light * 0.16 * sheen;
    fragColor = linear_fog(vec4(color, tint.a * mix(0.20, 0.62, film)), fogDistance, FogStart, FogEnd, FogColor);
}
