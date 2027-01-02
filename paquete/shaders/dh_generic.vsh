#version 330 compatibility
out vec4 color;

void main() {
    color = gl_Color;
    gl_Position = gl_ProjectionMatrix * gl_ModelViewMatrix * gl_Vertex;
}
