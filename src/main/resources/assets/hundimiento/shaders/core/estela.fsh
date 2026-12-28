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
    // uv.x va de banda a banda y uv.y a lo largo de la estela, en metros. tint.g es la mitad del ancho, tint.a la fuerza y tint.r la edad.
    float half_ = max(0.1, tint.g * 25.5), age = tint.r;
    vec2 p = floor(uv * 16.0) / 16.0;
    float edge = abs(p.x) / half_;
    if (edge > 1.0) discard;
    float beat = floor(Seconds * 5.0) / 5.0;
    float churn = noise(p * vec2(1.7, 0.8) + vec2(beat * 0.3, 0.0)) * 0.5 + noise(p * vec2(4.6, 2.6) - vec2(beat * 0.5, beat * 0.2)) * 0.3 + noise(p * 9.0 + beat) * 0.2;
    // Recien revuelta es un manto; despues se rompe en encajes que se van deshaciendo.
    float cover = tint.a * (1.15 - 0.55 * age) - 0.35 * edge * edge;
    float foam = churn - (1.0 - cover);
    if (foam < 0.0) discard;
    float bright = foam > 0.16 ? 1.0 : 0.72;
    vec3 color = max(light, vec3(0.06)) * vec3(0.90, 0.96, 1.0) * bright;
    fragColor = linear_fog(vec4(color, min(0.85, 0.35 + foam * 2.2) * (1.0 - 0.6 * age)), fogDistance, FogStart, FogEnd, FogColor);
}
