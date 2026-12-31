#version 330 compatibility
in vec4 color;
/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 salida;

void main() {
    // El degradado del cielo lo pinta deferred; de aqui solo valen las estrellas, que son grises.
    if (color.r <= 0.001 || abs(color.r - color.g) > 0.002 || abs(color.g - color.b) > 0.002) discard;
    salida = vec4(color.rgb * color.a, 1.0);
}
