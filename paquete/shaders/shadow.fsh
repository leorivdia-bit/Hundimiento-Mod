#version 330 compatibility
#include "/lib/comun.glsl"
#include "/lib/agua.glsl"

uniform sampler2D gtexture;
uniform float frameTimeCounter;
in vec2 uv;
in vec4 color;
in vec3 mundo;
flat in float agua;

/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 salida;

void main() {
    if (agua > 0.5) {
        float red = 1.0;
#ifdef CAUSTICAS
        red = 0.72 + 0.85 * causticas(mundo.xz, frameTimeCounter);
#endif
        // Guardado a la quinta parte de dos, que las lineas de luz pasan de uno; el alfa a la mitad dice que es agua.
        salida = vec4(vec3(0.78, 0.93, 1.0) * red / 2.5, 0.5);
        return;
    }
    vec4 c = texture(gtexture, uv) * color;
    if (c.a < 0.1) discard;
    salida = vec4(c.a > 0.95 ? vec3(0.0) : mix(vec3(1.0), luz(c.rgb) * 1.4, sqrt(c.a)), 1.0);
}
