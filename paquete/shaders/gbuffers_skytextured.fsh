#version 330 compatibility
uniform sampler2D gtexture;
uniform bool hasSkylight;
in vec2 uv;
in vec4 color;
/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 salida;

void main() {
    vec4 c = texture(gtexture, uv) * color;
    salida = vec4(c.rgb * (hasSkylight ? 1.35 : 1.0), c.a);
}
