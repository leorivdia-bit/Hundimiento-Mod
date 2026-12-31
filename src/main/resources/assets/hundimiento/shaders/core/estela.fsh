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
    // uv.x va de banda a banda y uv.y a lo largo de la estela, en metros. tint.g es la mitad del ancho, tint.a la fuerza, tint.r la edad y
    // tint.b vale 1 en la de popa, 0 en las olas de proa y 0,5 en el bigote, que es agua levantada: donde no hay espuma se ve el agua.
    float half_ = max(0.1, tint.g * 25.5), age = tint.r;
    vec2 p = floor(uv * 16.0) / 16.0;
    // Una mancha redonda ya se apaga sola hacia el borde.
    float disc = step(0.7, tint.b) * step(tint.b, 0.9);
    float edge = abs(p.x) / half_ * (1.0 - disc);
    if (edge > 1.0) discard;
    float beat = floor(Seconds * 5.0) / 5.0;
    float churn = noise(p * vec2(1.7, 0.8) + vec2(beat * 0.3, 0.0)) * 0.5 + noise(p * vec2(4.6, 2.6) - vec2(beat * 0.5, beat * 0.2)) * 0.3 + noise(p * 9.0 + beat) * 0.2;
    // Recien revuelta es casi un manto, con claros; despues se rompe en encajes que se van deshaciendo.
    float gaps = 1.0 - abs(noise(p * vec2(0.9, 0.45) + 7.0) - 0.5) * 2.0;
    float cover = tint.a * (0.88 - 0.36 * age) - 0.26 * edge * edge + 0.16 * exp(-14.0 * age) * step(0.05, tint.a) - 0.16 * gaps * tint.b;
    // La mancha se apaga sola hacia fuera, asi que aqui no se le quita nada: con poca fuerza queda un encaje suelto.
    cover = mix(cover, tint.a * (1.02 - 0.30 * age) + 0.10 * step(0.04, tint.a), disc);
    float foam = churn - (1.0 - cover);
    float lifted = step(0.3, tint.b) * step(tint.b, 0.7), body = tint.a * (1.0 - edge * edge) * 0.62 * lifted;
    if (foam < 0.0 && body < 0.04) discard;
    vec3 lit = max(light, vec3(0.06));
    vec4 color = foam < 0.0 ? vec4(lit * vec3(0.22, 0.38, 0.66) * (0.85 + 0.35 * churn), body)
            : vec4(lit * vec3(0.90, 0.96, 1.0) * (foam > 0.15 ? 1.0 : 0.76), min(0.82, 0.32 + foam * 2.4) * (1.0 - 0.6 * age));
    fragColor = linear_fog(color, fogDistance, FogStart, FogEnd, FogColor);
}
