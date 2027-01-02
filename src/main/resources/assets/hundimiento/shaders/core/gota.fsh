#version 150

#moj_import <fog.glsl>

uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;

in vec4 tint;
in vec3 light;
in vec2 uv;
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

// tint: rojo, si es gota, pulverizada o burbuja; verde, un numero propio; azul, cuanto lleva vivida.
void main() {
    float d = length(uv);
    if (d > 1.0) discard;
    vec3 lit = max(light, vec3(0.05));
    vec3 color;
    float alpha;
    if (tint.r < 0.25) {
        // Una gota se ve por el borde, que refleja lo de alrededor, y por un brillo.
        float rim = smoothstep(0.35, 0.95, d), shine = smoothstep(0.42, 0.0, length(uv - vec2(-0.30, 0.38)));
        color = lit * mix(vec3(0.62, 0.72, 0.74), vec3(0.95, 0.98, 1.0), max(rim * 0.6, shine));
        alpha = (0.34 + 0.30 * rim + 0.55 * shine) * smoothstep(1.0, 0.80, d);
    } else if (tint.r < 0.45) {
        float n = noise(uv * 2.2 + tint.g * 37.0) * 0.65 + noise(uv * 5.3 - tint.g * 61.0) * 0.35;
        float soft = 1.0 - d;
        color = lit * vec3(0.86, 0.91, 0.92);
        alpha = smoothstep(0.15, 0.95, soft * 0.9 + (n - 0.5) * 0.9) * soft;
    } else if (tint.r > 0.80) {
        color = lit * mix(vec3(0.62, 0.60, 0.52), vec3(0.74, 0.78, 0.74), tint.g);
        alpha = (1.0 - d) * (1.0 - d);
    } else {
        // Burbuja: un anillo fino y claro, hueca por dentro.
        float rim = smoothstep(0.55, 0.88, d) * smoothstep(1.0, 0.92, d), shine = smoothstep(0.26, 0.0, length(uv - vec2(-0.34, 0.40)));
        color = lit * vec3(0.80, 0.90, 0.92);
        alpha = 0.06 + 0.50 * rim + 0.70 * shine;
    }
    alpha *= tint.a;
    if (alpha < 0.01) discard;
    fragColor = linear_fog(vec4(color, alpha), fogDistance, FogStart, FogEnd, FogColor);
}
