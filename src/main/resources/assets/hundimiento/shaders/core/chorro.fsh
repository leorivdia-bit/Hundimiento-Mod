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
    // uv.x va a lo ancho y uv.y a lo largo, las dos en metros; tint.r es la velocidad.
    float speed = tint.r * 20.0;
    float run = uv.y - Seconds * speed;
    float streaks = noise(vec2(uv.x * 9.0, run * 0.9)) * 0.6 + noise(vec2(uv.x * 21.0 + 7.0, run * 2.1)) * 0.4;
    float spray = noise(vec2(uv.x * 5.0, run * 3.0));
    float white = smoothstep(0.35, 0.8, streaks + uv.y * 0.04);
    vec3 color = mix(vec3(0.30, 0.52, 0.72), vec3(0.93, 0.97, 1.0), white) * light;
    float alpha = tint.a * mix(0.55, 0.95, white) * smoothstep(0.05, 0.4, spray + tint.a * 0.35);
    if (alpha < 0.03) discard;
    fragColor = linear_fog(vec4(color, alpha), fogDistance, FogStart, FogEnd, FogColor);
}
