#version 150

#moj_import <fog.glsl>

uniform vec3 SkyTint;
uniform vec3 WaterTint;
uniform float Seconds;
// Con un paquete de shaders el agua la dibuja el paquete, y de aqui solo sale lo que lleva encima: la espuma, las burbujas y el aceite.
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
in vec3 rise;

out vec4 fragColor;

float hash(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

vec2 hash2(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    q += dot(q, q.yzx + 33.33);
    return fract((q.xx + q.yz) * q.zy);
}

float noise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1, 0)), f.x), mix(hash(i + vec2(0, 1)), hash(i + vec2(1, 1)), f.x), f.y);
}

// Ruido con su pendiente: x el valor, yz hacia donde sube.
vec3 hill(vec2 p) {
    vec2 i = floor(p), f = fract(p), u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0), du = 30.0 * f * f * (f * (f - 2.0) + 1.0);
    float a = hash(i), b = hash(i + vec2(1, 0)), c = hash(i + vec2(0, 1)), d = hash(i + vec2(1, 1));
    return vec3(a + (b - a) * u.x + (c - a) * u.y + (a - b - c + d) * u.x * u.y, du * (vec2(b - a, c - a) + (a - b - c + d) * u.yx));
}

// Ondas pequenas, de medio metro a unos centimetros, que se cruzan. Giran de una a otra para que no se vea la cuadricula.
vec2 ripples(vec2 p, float t, float rough, float blur) {
    mat2 turn = mat2(0.80, 0.60, -0.60, 0.80);
    vec2 sum = vec2(0.0);
    float size = 0.9, tall = 0.10 + 0.22 * rough;
    mat2 m = mat2(1.0);
    for (int k = 0; k < 5; k++) {
        float fade = clamp(1.5 - blur * size * 0.6, 0.0, 1.0);
        if (fade <= 0.0) break;
        vec2 way = vec2(k % 2 == 0 ? 1.0 : -0.7, 0.5) * t * (0.55 + 0.25 * float(k));
        sum += (hill(m * p * size + way).yz * m) * tall * fade;
        size *= 2.03;
        tall *= 0.62;
        m = turn * m;
    }
    return sum;
}

// Distancia a la burbuja mas cercana y a la pared entre dos: x e y.
vec2 cells(vec2 p) {
    vec2 i = floor(p), f = p - i;
    float one = 9.0, two = 9.0;
    for (int y = -1; y <= 1; y++) for (int x = -1; x <= 1; x++) {
        vec2 g = vec2(x, y), d = g + 0.15 + 0.7 * hash2(i + g) - f;
        float q = dot(d, d);
        if (q < one) {
            two = one;
            one = q;
        } else two = min(two, q);
    }
    return sqrt(vec2(one, two));
}

// Ruido corrido unos centimetros a lo largo de la corriente: hebras.
float strands(vec2 p, vec2 pull, float size) {
    // Las cinco copias tienen que solaparse: si la corriente las separa mas que el propio grano, sale un peine de rayas.
    pull *= min(1.0, 0.45 / max(1e-4, length(pull) * size));
    return (noise((p - pull * 2.0) * size) + noise((p - pull) * size) + noise(p * size) + noise((p + pull) * size) + noise((p + pull * 2.0) * size)) * 0.2;
}

/** Espuma: grano fino de burbujas en manchas y en hebras a lo largo de la corriente, que al deshacerse se abre en una red. amount, de 0 a 1, es la que hay. */
float lather(vec2 p, vec2 flow, float amount, float blur) {
    vec2 pull = flow * 0.05;
    float far = smoothstep(0.02, 0.10, blur);
    float wide = strands(p, pull * 2.0, 1.3), mid = strands(p + 17.0, pull, 4.1), thin = strands(p + 41.0, pull * 0.6, 12.0);
    // Las medias aplanan el ruido: se vuelve a abrir.
    float pattern = clamp(0.5 + (wide - 0.5) * 0.95 + (mid - 0.5) * 0.85 + (thin - 0.5) * 0.75, 0.0, 1.0), level = 0.98 - 0.86 * amount;
    float body = smoothstep(level - 0.16, level + 0.42, pattern);
    // Grano de burbujas: irregular, de un dedo a una mota. Donde ya queda poca, se abre en una red de hilos.
    vec2 bent = p + 0.10 * (vec2(noise(p * 6.0), noise(p * 6.0 + 19.0)) - 0.5) + 0.035 * (vec2(noise(p * 21.0 + 5.0), noise(p * 21.0 + 43.0)) - 0.5);
    float grain = noise(bent * 19.0) * 0.45 + noise(bent * 43.0) * 0.35 + noise(bent * 90.0) * 0.20;
    vec2 c = cells(bent * (4.5 + 2.0 * noise(p * 0.7)));
    float net = (1.0 - smoothstep(0.02, 0.30, c.y - c.x)) * smoothstep(0.25, 0.60, noise(p * 2.7 + 9.0));
    float dense = smoothstep(0.20, 0.80, body), open = net * 0.75 * smoothstep(0.02, 0.20, body), froth = smoothstep(0.62 - 0.55 * dense, 0.80 - 0.30 * dense, grain);
    float lace = max(open * (0.4 + 0.6 * grain) * 1.3, froth * mix(0.55, 1.0, dense)) * (0.80 + 0.20 * grain);
    return clamp(mix(lace * smoothstep(0.0, 0.12, body), body * 0.85, far), 0.0, 1.0);
}

void main() {
    float rough = tint.a, blur = length(fwidth(uv));
    vec3 view = normalize(fromCamera);
    if (dot(rise, rise) < 0.05) {
        // Pared de agua: la que se ve a traves de un hueco o de un cristal.
        vec2 p = vec2(uv.x, uv.y + Seconds * 0.35);
        float murk = noise(p * vec2(1.3, 0.7)) * 0.6 + noise(p * 3.1) * 0.4;
        vec3 body = mix(WaterTint * vec3(0.35, 0.62, 0.62), vec3(0.62, 0.76, 0.78), rough * murk) * light;
        fragColor = linear_fog(vec4(body, (Veil > 0.5 ? 0.35 : 0.62) + 0.25 * rough * murk), fogDistance, FogStart, FogEnd, FogColor);
        return;
    }
    // La corriente: rojo y verde a lo largo de x y de z, y azul lo honda que es el agua. El dibujo viaja con ella en dos copias que se relevan.
    vec2 flow = (tint.rg - 128.0 / 255.0) * 15.9375;
    float rapid = length(flow), deep = tint.b * tint.b * 4.0;
    if (rapid < 0.06) flow = vec2(0.0);
    float turn = fract(Seconds * 0.7), other = fract(turn + 0.5), blend = abs(1.0 - 2.0 * turn);
    // Cada punto lleva su corriente: con una fuerte, el dibujo se desgarraria entre dos que van distinto. Corre lo justo para que se note hacia donde va.
    flow *= min(1.0, 1.3 / max(rapid, 0.01));
    vec2 one = uv - flow * (turn - 0.5) / 0.7, two = uv - flow * (other - 0.5) / 0.7 + vec2(3.37, 5.61);

    float agitated = clamp(rough + 0.10 * rapid, 0.0, 1.0);
    vec2 wave = ripples(one, Seconds, agitated, blur * 40.0);
    if (rapid >= 0.06) wave = mix(wave, ripples(two, Seconds, agitated, blur * 40.0), blend);
    wave *= smoothstep(0.0, 0.25, deep) * 0.75 + 0.25;
    vec3 normal = normalize(normalize(rise) + vec3(-wave.x, 0.0, -wave.y));
    if (dot(view, normal) > 0.0) normal = -normal;

    float facing = clamp(-dot(view, normal), 0.0, 1.0);
    float fresnel = 0.02 + 0.98 * pow(1.0 - facing, 5.0);

    // Lo que se ve dentro: agua de mar con sedimento y pintura. Se va comiendo la luz segun lo que atraviesa la mirada.
    float through = deep / max(0.30, abs(view.y));
    vec3 clear = exp(-vec3(2.6, 1.55, 1.45) * through);
    float foam = rough < 0.02 ? 0.0 : lather(one, flow, rough, blur);
    if (rough >= 0.02 && rapid >= 0.06) foam = mix(foam, lather(two, flow, rough, blur), blend);
    // Agua batida: llena de burbujas diminutas por dentro, verdosa y lechosa.
    float milky = smoothstep(0.15, 0.85, rough) * (0.45 + 0.35 * noise(one * 1.1 + Seconds * 0.2));
    vec3 deepTone = WaterTint * vec3(0.20, 0.36, 0.24) + vec3(0.030, 0.045, 0.040), body = mix(deepTone, vec3(0.36, 0.50, 0.49), milky) * light;
    // La cresta que mira hacia la luz se ve algo mas clara.
    body *= 0.80 + 0.45 * clamp(dot(normal * sign(normal.y), normalize(vec3(0.35, 0.80, 0.25))), 0.0, 1.0);
    float cover = 1.0 - clear.g;
    cover = max(cover, milky * 0.85 * smoothstep(0.02, 0.35, deep));

    float slick = 0.0;
    vec3 sheen = vec3(0.0);
    if (oil > 0.5) {
        // Agua de sala de maquinas: parda, con una pelicula finisima que hace aguas de colores muy lavados.
        body = mix(body, body * vec3(0.95, 0.80, 0.58), 0.7);
        float film = noise(one * 0.45 + vec2(Seconds * 0.05, -Seconds * 0.04)) * 0.65 + noise(one * 1.7 - vec2(Seconds * 0.07, 0.0)) * 0.35;
        slick = smoothstep(0.44, 0.78, film) * smoothstep(0.05, 0.4, deep);
        sheen = mix(vec3(0.55), 0.5 + 0.5 * cos(6.2832 * (film * 4.0 + dot(wave, vec2(1.2)) + vec3(0.0, 0.33, 0.67))), 0.45);
    }

    // Lo que refleja: el cielo si lo tiene encima, y si no el techo de la sala con sus luces.
    float open = smoothstep(0.25, 0.95, skyLight);
    vec3 bounce = reflect(view, normal);
    vec3 roof = light * mix(vec3(0.16, 0.17, 0.18), vec3(0.46, 0.44, 0.40), smoothstep(0.1, 0.9, abs(bounce.y)) * (0.55 + 0.45 * noise(bounce.xz / max(0.15, abs(bounce.y)) * 1.6)));
    vec3 mirror = mix(roof, SkyTint * light, open);
    vec3 sun = normalize(vec3(0.35, 0.80, 0.25));
    float shine = max(dot(bounce, sun), 0.0), glint = pow(shine, 260.0) * 1.6 + pow(shine, 40.0) * 0.14;

    float shore = smoothstep(0.0, 0.05, deep);
    vec3 white = light * mix(vec3(0.66, 0.74, 0.76), vec3(0.93, 0.96, 0.97), foam);
    float over = foam * 0.92;
    if (Veil > 0.5) {
        // Un velo del color del agua, para que en una bodega a oscuras tambien se note que esta inundada, y la espuma encima.
        // Al aire libre, como en una cubierta que se anega, el agua es la del mar y se tiene que ver igual de clara.
        float veil = max((0.05 + 0.13 * smoothstep(0.0, 1.0, deep)) * (1.0 - 0.85 * open) + slick * 0.05, 0.55 * milky * (1.0 - 0.75 * open));
        float alpha = 1.0 - (1.0 - veil) * (1.0 - over);
        vec3 color = mix(mix(body, light * sheen * 0.5, slick * 0.25), white, over / max(alpha, 0.001));
        fragColor = linear_fog(vec4(color, alpha * shore), fogDistance, FogStart, FogEnd, FogColor);
        return;
    }
    float bright = clamp(fresnel * 0.92, 0.0, 0.92);
    float alpha = 1.0 - (1.0 - cover) * (1.0 - bright);
    vec3 color = (body * cover * (1.0 - bright) + mirror * bright) / max(alpha, 0.001);
    color = mix(color, light * sheen * vec3(0.52, 0.52, 0.50), slick * (0.10 + 0.22 * clamp(fresnel * 2.5, 0.0, 1.0)));
    vec3 spark = light * glint * (0.25 + 0.75 * open) * (1.0 - foam);
    color = mix(color, white, over / max(1.0 - (1.0 - alpha) * (1.0 - over), 0.001));
    alpha = 1.0 - (1.0 - alpha) * (1.0 - over);
    alpha = max(alpha, clamp(dot(spark, vec3(0.4)), 0.0, 1.0));
    // Mojado: hasta la lamina mas fina oscurece un poco el suelo.
    alpha = max(alpha, 0.22);
    fragColor = linear_fog(vec4(color + spark, alpha * shore), fogDistance, FogStart, FogEnd, FogColor);
}
