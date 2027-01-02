// El terreno lejano de Distant Horizons: no trae textura, solo un color, su luz y de que esta hecho.
#include "/lib/comun.glsl"

uniform mat4 gbufferModelViewInverse;
out vec2 lm;
out vec4 color;
out vec3 normalVista;
out vec3 pie;
flat out int cosa;

void main() {
    lm = clamp(((gl_TextureMatrix[1] * gl_MultiTexCoord1).xy - 0.03125) * 1.0667, 0.0, 1.0);
    color = gl_Color;
    normalVista = normalize(gl_NormalMatrix * gl_Normal);
    vec4 vista = gl_ModelViewMatrix * gl_Vertex;
    pie = (gbufferModelViewInverse * vista).xyz;
    cosa = dhMaterialId;
    gl_Position = gl_ProjectionMatrix * vista;
}
