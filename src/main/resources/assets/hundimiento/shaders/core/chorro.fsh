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

// Un pegote de agua: cuatro pixeles de lado, del tamano de los del juego, con el borde mordido y cuatro tonos, del azul del agua al blanco de la espuma. tint: rojo, lo blanco que va; verde, un numero propio.
void main() {
    if (SeaSplit.y > 1.5 || SeaSplit.y * (fromCamera.y - SeaSplit.x) < 0.0) discard;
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
