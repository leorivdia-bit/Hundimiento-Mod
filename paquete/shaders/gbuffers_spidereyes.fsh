#version 330 compatibility
uniform sampler2D gtexture;
uniform float alphaTestRef;
in vec2 uv;
in vec4 color;
/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 salida;

void main() {
    vec4 c = texture(gtexture, uv) * color;
    if (c.a < max(alphaTestRef, 0.004)) discard;
    salida = vec4(c.rgb * 1.5, c.a);
}
