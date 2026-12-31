#version 330 compatibility
in vec4 color;
/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 salida;

void main() {
    if (color.a < 0.003) discard;
    salida = color;
}
