#version 150

#moj_import <fog.glsl>

uniform sampler2D Sampler0;
uniform vec4 SpriteRect;
uniform vec3 SkyTint;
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

// Pendiente de varias ondas cruzadas; la agitacion las hace mas altas.
vec2 slope(vec2 p, float t, float rough) {
    vec2 s = vec2(0.0);
    s += vec2(0.80, 0.60) * cos(dot(p, vec2(0.80, 0.60)) * 1.7 + t * 1.3);
    s += vec2(-0.50, 0.87) * cos(dot(p, vec2(-0.50, 0.87)) * 2.9 - t * 1.9) * 0.7;
    s += vec2(0.98, -0.20) * cos(dot(p, vec2(0.98, -0.20)) * 5.3 + t * 2.7) * 0.45;
    vec2 q = p * 3.0 + vec2(t * 0.6, -t * 0.4);
    s += (vec2(noise(q + vec2(0.35, 0.0)) - noise(q - vec2(0.35, 0.0)), noise(q + vec2(0.0, 0.35)) - noise(q - vec2(0.0, 0.35)))) * 2.2;
    return s * mix(0.035, 0.16, rough);
}

// Agua que cae por un hueco entre dos salas, o la pared de mar que asoma por una via: baja con hebras de espuma.
vec4 curtain(vec3 face, float rough) {
    vec2 p = vec2(uv.x, uv.y + Seconds * 2.4);
    vec2 cell = floor(p * 16.0) / 16.0;
    vec2 dx = dFdx(uv) * SpriteRect.zw, dy = dFdy(uv) * SpriteRect.zw;
    vec4 texel = textureGrad(Sampler0, SpriteRect.xy + fract(p) * SpriteRect.zw, dx, dy);
    float strand = noise(vec2(cell.x * 3.1, cell.y * 0.7)) * 0.6 + noise(vec2(cell.x * 8.0 + 5.0, cell.y * 1.7)) * 0.4;
    float foam = step(0.74 - 0.16 * rough, strand) * 0.32 + step(0.86 - 0.14 * rough, strand) * 0.4;
    vec3 color = mix(texel.rgb * tint.rgb * light, light * vec3(0.88, 0.94, 1.0), foam);
    return vec4(color, min(0.96, 0.74 + foam * 0.25));
}

void main() {
    float rough = tint.a;
    vec3 face = normalize(cross(dFdx(fromCamera), dFdy(fromCamera)));
    if (abs(face.y) < 0.55) {
        fragColor = linear_fog(curtain(face, rough), fogDistance, FogStart, FogEnd, FogColor);
        return;
    }
    // Las ondas tambien van en pixeles, para que brillos y reflejos no desentonen.
    vec2 ripple = slope(floor(uv * 16.0) / 16.0, Seconds, rough);
    vec3 normal = normalize(vec3(-ripple.x, 1.0, -ripple.y));
    vec3 view = normalize(fromCamera);
    if (view.y > 0.0) normal.y = -normal.y;

    vec2 dx = dFdx(uv) * SpriteRect.zw, dy = dFdy(uv) * SpriteRect.zw;
    vec4 texel = textureGrad(Sampler0, SpriteRect.xy + fract(uv + ripple * 0.8) * SpriteRect.zw, dx, dy);
    vec3 water = texel.rgb * tint.rgb * light;

    // Reflejo: casi nada mirando hacia abajo, casi un espejo a ras del agua.
    float facing = clamp(-dot(view, normal), 0.0, 1.0);
    float fresnel = 0.03 + 0.97 * pow(1.0 - facing, 5.0);
    float open = smoothstep(0.25, 0.95, skyLight);
    vec3 mirror = mix(light * tint.rgb * 0.55, SkyTint * light, open);
    vec3 color = mix(water, mirror, clamp(fresnel * 0.8, 0.0, 0.85));

    vec3 sun = normalize(vec3(0.35, 0.8, 0.25));
    float glint = pow(max(dot(reflect(view, normal), sun), 0.0), 120.0);
    color += light * glint * (0.08 + 0.35 * open);

    // Espuma en los bordes y donde cae el agua, dibujada en la rejilla de 16 pixeles por bloque del juego.
    vec2 cell = floor(uv * 16.0) / 16.0;
    float beat = floor(Seconds * 6.0) / 6.0;
    float pattern = noise(cell * 4.2 + vec2(beat * 0.22, -beat * 0.16)) * 0.55 + noise(cell * 11.0 - vec2(beat * 0.35, beat * 0.2)) * 0.45;
    float cover = pattern + rough * 0.95;
    float foam = step(0.94, cover) * 0.34 + step(1.06, cover) * 0.38;
    color = mix(color, light * vec3(0.88, 0.94, 1.0), foam);

    float alpha = clamp(max(texel.a, 0.72) + fresnel * 0.2 + foam * 0.3, 0.0, 0.97);
    fragColor = linear_fog(vec4(color, alpha), fogDistance, FogStart, FogEnd, FogColor);
}
