#version 150

#moj_import <fog.glsl>

uniform sampler2D Sampler0;
uniform vec4 SpriteRect;
uniform vec3 SkyTint;
uniform vec3 WaterTint;
uniform float Seconds;
// Con un paquete de shaders el agua la dibuja el paquete, y de aqui solo sale lo que lleva encima: la espuma y el aceite.
uniform float Veil;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;

in vec4 tint;
in vec3 light;
in float skyLight;
in vec2 uv;
in vec3 fromCamera;
in float fogDistance;
in float oil;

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

// Hebra de espuma: ruido corrido a lo largo de la corriente.
float streak(vec2 p, vec2 way) {
    float sum = 0.0;
    for (int k = -3; k <= 3; k++) sum += noise((p + way * float(k) * 0.17) * 6.5);
    return clamp((sum / 7.0 - 0.5) * 2.1 + 0.5, 0.0, 1.0);
}

// Agua que cae por un hueco entre dos salas, o la pared de mar que asoma por una via: baja con hebras de espuma.
vec4 curtain(vec3 face, float rough) {
    // Baja deprisa, con hilos blancos de aire y huecos por los que se ve lo de detras: no es una lamina de plastico.
    vec2 p = vec2(uv.x, uv.y + Seconds * 3.4);
    vec2 cell = floor(p * 16.0) / 16.0;
    float strand = noise(vec2(cell.x * 2.4, cell.y * 0.45)) * 0.45 + noise(vec2(cell.x * 6.3 + 5.0, cell.y * 0.9)) * 0.33 + noise(vec2(cell.x * 14.0 + 9.0, cell.y * 1.9)) * 0.22;
    float white = clamp((0.25 + 0.75 * rough) * (0.20 + 1.5 * strand * strand), 0.0, 1.0);
    white = floor(white * 6.0 + 0.5) / 6.0;
    vec4 texel = textureLod(Sampler0, SpriteRect.xy + fract(p) * SpriteRect.zw, 0.0);
    vec3 color = mix(mix(texel.rgb, vec3(0.75), 0.35) * WaterTint * light * 1.2, light * vec3(0.90, 0.95, 1.0), white);
    return vec4(color, mix(0.38, 0.78, white) * (0.55 + 0.45 * smoothstep(0.25, 0.5, strand)));
}

void sheet(float rough) {
    // La corriente: rojo y verde a lo largo de x y de z, y azul lo honda que es el agua. El dibujo viaja con ella en dos copias que se relevan.
    vec2 flow = (tint.rg - 128.0 / 255.0) * 15.9375;
    float rapid = length(flow), deep = tint.b;
    if (rapid < 0.12) flow = vec2(0.0);
    float turn = fract(Seconds * 0.8), other = fract(Seconds * 0.8 + 0.5), blend = abs(1.0 - 2.0 * turn);
    vec2 one = uv - flow * (turn - 0.5) * 1.25, two = uv - flow * (other - 0.5) * 1.25 + vec2(0.37, 0.61);

    // Las ondas tambien van en pixeles, para que brillos y reflejos no desentonen.
    vec2 ripple = slope(floor(one * 16.0) / 16.0, Seconds, rough);
    if (rapid > 0.12) ripple = mix(ripple, slope(floor(two * 16.0) / 16.0, Seconds, rough), blend);
    vec3 normal = normalize(vec3(-ripple.x, 1.0, -ripple.y));
    vec3 view = normalize(fromCamera);
    if (view.y > 0.0) normal.y = -normal.y;

    vec2 dx = dFdx(uv) * SpriteRect.zw, dy = dFdy(uv) * SpriteRect.zw;
    vec4 texel = textureGrad(Sampler0, SpriteRect.xy + fract(one + ripple * 0.8) * SpriteRect.zw, dx, dy);
    if (rapid > 0.12) texel = mix(texel, textureGrad(Sampler0, SpriteRect.xy + fract(two + ripple * 0.8) * SpriteRect.zw, dx, dy), blend);
    vec3 water = texel.rgb * WaterTint * light;
    float slick = 0.0;
    vec3 sheen = vec3(0.0);
    if (oil > 0.5) {
        // Agua de sala de maquinas: turbia y parda, con manchas que hacen aguas de colores.
        vec2 q = floor(one * 16.0) / 16.0;
        float film = noise(q * 0.45 + vec2(Seconds * 0.05, -Seconds * 0.04)) * 0.65 + noise(q * 1.7 - vec2(Seconds * 0.07, 0.0)) * 0.35;
        water = mix(water, water * vec3(0.72, 0.68, 0.58), 0.7);
        // Una pelicula de aceite es finisima: plateada en el borde, con colores muy lavados en el centro, y sin contorno marcado.
        slick = smoothstep(0.44, 0.78, film) * smoothstep(0.05, 0.4, deep);
        float band = film * 4.0 + dot(ripple, vec2(1.2));
        sheen = mix(vec3(0.55), 0.5 + 0.5 * cos(6.2832 * (band + vec3(0.0, 0.33, 0.67))), 0.45);
    }

    // Reflejo: casi nada mirando hacia abajo, casi un espejo a ras del agua.
    float facing = clamp(-dot(view, normal), 0.0, 1.0);
    float fresnel = 0.03 + 0.97 * pow(1.0 - facing, 5.0);
    float open = smoothstep(0.25, 0.95, skyLight);
    vec3 mirror = mix(light * WaterTint * 0.55, SkyTint * light, open);
    vec3 color = mix(water, mirror, clamp(fresnel * 0.8, 0.0, 0.85));

    vec3 sun = normalize(vec3(0.35, 0.8, 0.25));
    float glint = pow(max(dot(reflect(view, normal), sun), 0.0), 120.0);
    color += light * glint * (0.08 + 0.35 * open);

    color = mix(color, light * sheen * vec3(0.52, 0.52, 0.50), slick * (0.10 + 0.22 * clamp(fresnel * 2.5, 0.0, 1.0)));

    // Espuma en los bordes y donde cae el agua, dibujada en la rejilla de 16 pixeles por bloque del juego.
    float beat = floor(Seconds * 6.0) / 6.0;
    vec2 cell = floor(one * 16.0) / 16.0;
    float pattern = noise(cell * 4.2 + vec2(beat * 0.22, -beat * 0.16)) * 0.55 + noise(cell * 11.0 - vec2(beat * 0.35, beat * 0.2)) * 0.45;
    if (rapid > 0.12) {
        // Donde corre deprisa la espuma se estira en hebras a lo largo de la corriente: la media del ruido siguiendo su direccion.
        vec2 cell2 = floor(two * 16.0) / 16.0, way = flow / rapid;
        float still = mix(pattern, noise(cell2 * 4.2) * 0.55 + noise(cell2 * 11.0) * 0.45, blend);
        float strands = mix(streak(cell, way), streak(cell2, way), blend);
        pattern = mix(still, strands, smoothstep(0.4, 2.5, rapid) * 0.8);
    }
    float cover = pattern + rough * 0.78;
    // Sin agua revuelta no hay espuma: ni un cuadradito suelto.
    // El agua batida se llena de burbujas: toda ella se aclara, y encima lleva hebras de espuma que van de menos a mas, no manchas recortadas.
    float milky = 0.42 * smoothstep(0.12, 0.8, rough);
    color = mix(color, light * vec3(0.50, 0.64, 0.74), milky);
    float foam = floor(smoothstep(0.82, 1.42, cover) * 5.0 + 0.5) / 5.0 * 0.62 * smoothstep(0.05, 0.16, rough);
    color = mix(color, light * vec3(0.84, 0.91, 0.97), foam);

    // Una lamina fina deja ver el suelo mojado que tiene debajo.
    float alpha = clamp(max(texel.a, 0.72) * mix(0.42, 1.0, smoothstep(0.0, 0.6, deep)) + fresnel * 0.2 + foam * 0.3, 0.0, 0.97);
    // En la orilla la lamina se afina hasta desaparecer.
    float shore = smoothstep(0.0, 0.10, deep);
    alpha *= shore;
    if (Veil > 0.5) {
        // Un velo del color del agua, para que en una bodega a oscuras tambien se note que esta inundada.
        alpha = max(0.10 + 0.24 * smoothstep(0.0, 0.6, deep) + slick * 0.05, foam > 0.02 ? foam + 0.12 : 0.0) * shore;
    }
    fragColor = linear_fog(vec4(color, alpha), fogDistance, FogStart, FogEnd, FogColor);
}

void main() {
    float rough = tint.a;
    vec3 face = normalize(cross(dFdx(fromCamera), dFdy(fromCamera)));
    if (abs(face.y) < 0.55) fragColor = linear_fog(curtain(face, rough), fogDistance, FogStart, FogEnd, FogColor);
    else sheet(rough);
}
