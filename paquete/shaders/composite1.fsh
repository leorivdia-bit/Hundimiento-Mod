#version 330 compatibility
#include "/lib/comun.glsl"
/*
const bool colortex0MipmapEnabled = true;
*/
uniform sampler2D colortex0;
uniform float viewWidth;
in vec2 uv;

/* RENDERTARGETS: 5 */
layout(location = 0) out vec4 salida;

vec3 vivo(vec2 p, float lod) {
    vec3 c = luz(textureLod(colortex0, p, lod).rgb);
    return c * smoothstep(1.05, 2.8, max(c.r, max(c.g, c.b)));
}

// Lo mas brillante, repartido a lo ancho en dos tamanos: un halo pequeno y otro grande y tenue.
void main() {
    vec3 s = vec3(0.0);
    float n = 0.0;
    for (int k = -6; k <= 6; k++) {
        float w = exp(-0.5 * float(k * k) / 7.0);
        s += w * (0.68 * vivo(uv + vec2(float(k) * 4.0 / viewWidth, 0.0), 2.0) + 0.32 * vivo(uv + vec2(float(k) * 18.0 / viewWidth, 0.0), 4.0));
        n += w;
    }
    salida = vec4(s / n, 1.0);
}
