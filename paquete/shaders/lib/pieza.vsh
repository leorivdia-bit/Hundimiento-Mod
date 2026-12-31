#include "/lib/comun.glsl"

uniform mat4 gbufferModelViewInverse;
uniform mat4 gbufferModelView;
uniform vec3 cameraPosition;
uniform float frameTimeCounter;
uniform float rainStrength;
#ifdef BLOQUES
in vec4 mc_Entity;
in vec4 mc_midTexCoord;
#endif
out vec2 uv;
out vec2 lm;
out vec4 color;
out vec3 normalVista;
out vec3 pie;
flat out int cosa;

void main() {
    uv = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
    lm = clamp(((gl_TextureMatrix[1] * gl_MultiTexCoord1).xy - 0.03125) * 1.0667, 0.0, 1.0);
    color = gl_Color;
    normalVista = normalize(gl_NormalMatrix * gl_Normal);
    vec4 vista = gl_ModelViewMatrix * gl_Vertex;
    pie = (gbufferModelViewInverse * vista).xyz;
    cosa = 0;
#ifdef BLOQUES
    cosa = int(mc_Entity.x + 0.5);
#ifdef VIENTO
    // Hierba, flores y hojas se mecen un poco; las algas, mas despacio y mas ancho.
    if (cosa >= 10020 && cosa <= 10022) {
        vec3 m = pie + cameraPosition;
        float alto = cosa == 10021 ? 0.45 : gl_MultiTexCoord0.y < mc_midTexCoord.y ? 1.0 : 0.0, t = frameTimeCounter * (cosa == 10022 ? 0.7 : 1.6);
        float soplo = (cosa == 10022 ? 0.09 : 0.045 + 0.05 * rainStrength) * (0.6 + 0.4 * sin(t * 0.31 + m.x * 0.05 + m.z * 0.07)) * smoothstep(0.1, 0.9, cosa == 10022 ? 1.0 : lm.y);
        pie.x += alto * soplo * sin(t + m.x * 0.9 + m.z * 0.5);
        pie.z += alto * soplo * sin(t * 0.83 + m.z * 1.1 + m.x * 0.3 + 1.7);
        vista = gbufferModelView * vec4(pie, 1.0);
    }
#endif
#endif
    gl_Position = gl_ProjectionMatrix * vista;
}
