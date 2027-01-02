#include "/lib/ajustes.glsl"

const float PI = 3.14159265;

// El paquete guarda los colores tal como se ven en pantalla, sin pasarlos a luz de verdad hasta que hace cuentas con ellos. Asi lo que dibujan otros mods
// con sus propios sombreadores, como la espuma y el agua de los barcos, cae en el mismo sitio.
vec3 luz(vec3 c) { return pow(max(c, 0.0), vec3(2.2)); }
vec3 pantalla(vec3 c) { return pow(max(c, 0.0), vec3(1.0 / 2.2)); }

float brillo(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }

float azar(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float ruido(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(azar(i), azar(i + vec2(1, 0)), f.x), mix(azar(i + vec2(0, 1)), azar(i + vec2(1, 1)), f.x), f.y);
}

// Trama fija para repartir muestras: con filtrado encima apenas se nota.
float trama(vec2 p) { return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715)))); }
