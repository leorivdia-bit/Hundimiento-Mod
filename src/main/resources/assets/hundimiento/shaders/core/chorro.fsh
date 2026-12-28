#version 150

#moj_import <fog.glsl>

uniform sampler2D Sampler0;
uniform vec4 SpriteRect;
uniform vec3 WaterTint;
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
    vec2 flow = vec2(uv.x, uv.y - Seconds * speed);

    // Agua corriente del propio juego (o del paquete de texturas), arrastrada por el chorro. El dibujo mide medio sprite.
    vec2 scale = SpriteRect.zw * 0.5;
    vec4 texel = textureGrad(Sampler0, SpriteRect.xy + fract(vec2(flow.x, -flow.y)) * scale, dFdx(flow) * scale, dFdy(flow) * scale);
    vec3 lit = max(light, vec3(0.10));
    vec3 color = texel.rgb * WaterTint * lit * 1.15;

    // Vetas de espuma en pixeles: pocas al salir, muchas cuando el agua rompe.
    vec2 cell = floor(flow * 16.0) / 16.0;
    float broken = clamp(uv.y / 5.0, 0.0, 1.0);
    float streak = noise(vec2(cell.x * 5.0, cell.y * 0.9)) * 0.6 + noise(vec2(cell.x * 13.0 + 4.0, cell.y * 2.2)) * 0.4;
    float foam = step(0.72 - broken * 0.22 - tint.r * 0.12, streak) * 0.55 + step(0.86 - broken * 0.24, streak) * 0.35;
    color = mix(color, lit * vec3(0.88, 0.94, 1.0), foam);

    // Bordes rotos, tambien en pixeles.
    float side = min(uv.x, size - uv.x);
    float ragged = noise(vec2(cell.x * 3.0 + 9.0, cell.y * 3.0));
    if (side < 0.12 * ragged + 0.10 * broken * ragged) discard;
    if (broken > 0.35 && ragged < (broken - 0.35) * 0.55) discard;

    float alpha = tint.a * mix(max(texel.a, 0.68), 0.95, foam);
    if (alpha < 0.03) discard;
    fragColor = linear_fog(vec4(color, alpha), fogDistance, FogStart, FogEnd, FogColor);
}
