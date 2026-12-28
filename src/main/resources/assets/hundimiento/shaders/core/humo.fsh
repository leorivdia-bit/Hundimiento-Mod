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
    // Capas de humo que ruedan bajo el techo; cada una con su dibujo y su deriva. tint.r distingue la capa y tint.a lo espeso que es.
    float layer = tint.r * 40.0;
    vec2 p = floor(uv * 16.0) / 16.0 + layer * 3.7;
    float t = Seconds * (0.16 + 0.05 * layer);
    float roll = noise(p * 0.55 + vec2(t, t * 0.6)) * 0.5 + noise(p * 1.3 - vec2(t * 0.7, t * 0.4)) * 0.3 + noise(p * 3.1 + vec2(-t, t) * 1.3) * 0.2;
    float alpha = clamp((roll - 0.62 + tint.a) * 2.6, 0.0, 1.0) * 0.82;
    // De cerca se deshace, para que no se vea una lamina al atravesarla.
    alpha *= smoothstep(0.15, 1.1, length(fromCamera));
    if (alpha < 0.02) discard;
    vec3 color = mix(vec3(0.055, 0.052, 0.05), vec3(0.26, 0.25, 0.24), roll) * (0.25 + 0.75 * light);
    fragColor = linear_fog(vec4(color, alpha), fogDistance, FogStart, FogEnd, FogColor);
}
