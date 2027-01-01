#version 150

#moj_import <fog.glsl>

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;
in vec3 Normal;

uniform sampler2D Sampler2;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform int FogShape;
// Con un paquete de shaders puesto, lo claro que esta el dia, de 0 a 1, y 2 mas si se ve en la oscuridad; sin el, 0.
uniform float Shaded;
uniform float Veil;
// Segundos desde que se hizo la malla de lo que cae: cada trozo sigue a su velocidad, que va en el azul.
uniform float Drift;

out vec4 tint;
out vec3 light;
out float skyLight;
out vec2 uv;
out vec3 fromCamera;
out float fogDistance;
out float oil;
// Hacia donde mira la superficie, en ejes del mundo. Cero en las paredes de agua.
out vec3 rise;

void main() {
    vec3 at = Position + Normal * Color.b * 25.0 * Drift;
    if (Veil > 0.5) {
        // El paquete de shaders mueve su agua con las olas: la espuma se acerca un poco al que mira para quedar siempre por encima.
        float far = max(length(Position), 0.001);
        at *= 1.0 - min(0.45, min(0.5, 0.06 / max(0.08, abs(Position.y) / far)) / far);
    }
    gl_Position = ProjMat * ModelViewMat * vec4(at, 1.0);
    // Las posiciones ya vienen respecto a la camara, en ejes del mundo.
    fromCamera = Position;
    fogDistance = fog_distance(Position, FogShape);
    tint = Color;
    rise = Normal;
    // Con 4096 de mas en la primera coordenada, es agua con aceite.
    oil = step(2048.0, UV0.x);
    uv = vec2(UV0.x - 4096.0 * oil, UV0.y);
    vec2 lightUv = clamp(vec2(UV2) / 256.0, vec2(0.5 / 16.0), vec2(15.5 / 16.0));
    light = texture(Sampler2, lightUv).rgb;
    skyLight = lightUv.y;
    // Los paquetes dejan los interiores mucho mas oscuros que el juego: si no, el agua de una bodega pareceria encendida.
    if (Shaded > 0.0) {
        float cat = step(1.5, Shaded), day = Shaded - 2.0 * cat;
        light = min(light, vec3(0.07) + cat * vec3(0.16, 0.18, 0.22) + lightUv.x * lightUv.x * vec3(0.95, 0.78, 0.55) + lightUv.y * lightUv.y * lightUv.y * vec3(0.92 * day));
    }
}
