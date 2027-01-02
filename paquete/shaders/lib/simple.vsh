#include "/lib/comun.glsl"
out vec2 uv;
out vec2 lm;
out vec4 color;

void main() {
    uv = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
    lm = clamp(((gl_TextureMatrix[1] * gl_MultiTexCoord1).xy - 0.03125) * 1.0667, 0.0, 1.0);
    color = gl_Color;
    gl_Position = ftransform();
}
