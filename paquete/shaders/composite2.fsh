#version 330 compatibility
#include "/lib/comun.glsl"
uniform sampler2D colortex5;
uniform float viewHeight;
in vec2 uv;

/* RENDERTARGETS: 5 */
layout(location = 0) out vec4 salida;

void main() {
    vec3 s = vec3(0.0);
    float n = 0.0;
    for (int k = -7; k <= 7; k++) {
        float w = exp(-0.5 * float(k * k) / 8.0), lejos = abs(k) > 4 ? 2.2 : 1.0;
        s += w * texture(colortex5, uv + vec2(0.0, float(k) * 4.0 * lejos / viewHeight)).rgb;
        n += w;
    }
    salida = vec4(s / n, 1.0);
}
