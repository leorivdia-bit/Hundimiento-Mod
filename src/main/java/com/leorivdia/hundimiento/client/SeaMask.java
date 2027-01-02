package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;

import java.util.List;

/**
 * Evita que el mar se dibuje dentro del casco. Lo importante es la superficie: es un plano, asi que se corta con las salas del barco y se
 * apunta a que distancia queda ese corte en cada pixel; el dibujo del agua del mundo descarta lo que coincide con el. Sirve se mire desde
 * donde se mire, aunque haya que atravesar varias salas. Para el agua que no es plana, como una cascada, se guarda ademas donde empieza y
 * donde acaba el primer interior que se cruza en cada pixel.
 */
public final class SeaMask {
    private static final int CUT_UNIT = 9, HIGH_UNIT = 40;
    private static final java.util.regex.Pattern MAIN = java.util.regex.Pattern.compile("void\\s+main\\s*\\(\\s*(void)?\\s*\\)\\s*\\{");
    /** Lo que se perdona al comparar distancias, en partes de la distancia: el casco, el mar y el corte se dibujan por caminos distintos. */
    private static final float SLACK = 0.004f, INSET = 0.0015f, NEAR_PLANE = 0.05f;
    private static final boolean SODIUM = ModList.get().isLoaded("sodium");
    private static TextureTarget near, far, cut;
    private static @Nullable VertexBuffer cutBuffer;
    private static int program, matrix;

    /** Un sombreador minimo, solo para apuntar distancias. Va por su cuenta para que ni Iris ni nadie lo cambie por otro. */
    private static int plain() {
        if (program != 0) return program;
        int v = GL20.glCreateShader(GL20.GL_VERTEX_SHADER), f = GL20.glCreateShader(GL20.GL_FRAGMENT_SHADER);
        GL20.glShaderSource(v, "#version 150\nin vec3 Position;\nuniform mat4 Whole;\nvoid main() { gl_Position = Whole * vec4(Position, 1.0); }\n");
        GL20.glShaderSource(f, "#version 150\nout vec4 color;\nvoid main() { color = vec4(1.0); }\n");
        GL20.glCompileShader(v);
        GL20.glCompileShader(f);
        program = GL20.glCreateProgram();
        GL20.glAttachShader(program, v);
        GL20.glAttachShader(program, f);
        GL20.glBindAttribLocation(program, 0, "Position");
        GL20.glLinkProgram(program);
        GL20.glDeleteShader(v);
        GL20.glDeleteShader(f);
        if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == 0) throw new IllegalStateException("No se puede preparar el recorte del mar: " + GL20.glGetProgramInfoLog(program));
        matrix = GL20.glGetUniformLocation(program, "Whole");
        return program;
    }

    private static final float[] VALUES = new float[16];

    private static void draw(VertexBuffer buffer, Matrix4f modelView, Matrix4f projection) {
        buffer.bind();
        GL20.glUniformMatrix4fv(matrix, false, new Matrix4f(projection).mul(modelView).get(VALUES));
        buffer.draw();
    }

    /** Las tarjetas muy justas no admiten mas texturas en el agua de un paquete de shaders. */
    public static boolean fits() {
        return GL11.glGetInteger(GL20.GL_MAX_TEXTURE_IMAGE_UNITS) >= 20;
    }
    private static boolean active;
    /** Lo que se perdona ahora, en partes de la distancia. El mar se dibuja con un par de milimetros de error, y con los ojos a ras de agua un milimetro de alto son metros de lejos. */
    private static float slack = SLACK;

    /** height, lo que hay de los ojos a la superficie del mar. */
    static void eyes(double height) {
        slack = (float) Math.max(SLACK, Math.min(0.15, 0.012 / Math.max(0.01, Math.abs(height))));
    }

    private SeaMask() {
    }

    record Entry(MaskMesh mesh, Matrix4f modelView) {
    }

    /** section es el corte del mar con las salas, en posiciones respecto a la camara, o null si no lo hay. */
    static void render(List<Entry> ships, boolean cameraInside, @Nullable MeshData section, Matrix4f view, Matrix4f projection) {
        active = false;
        if (ships.isEmpty() || !Config.OCULTAR_MAR.get()) {
            if (section != null) section.close();
            return;
        }
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        if (SODIUM) cut = fit(cut, main);
        else {
            near = fit(near, main);
            far = fit(far, main);
        }
        int previous = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        if (section != null) {
            if (cutBuffer == null) cutBuffer = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
            cutBuffer.bind();
            cutBuffer.upload(section);
        }

        int before = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        GL20.glUseProgram(plain());
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(true);
        RenderSystem.colorMask(false, false, false, false);
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        GL11.glEnable(GL32.GL_DEPTH_CLAMP);
        if (!SODIUM) {
            // El volumen se encoge un pelo: los cristales de color del casco estan justo en su borde y no deben desaparecer.
            draw(near, cameraInside ? 0 : 1, GL11.GL_BACK, ships, 1 + INSET, projection);
            if (section != null) plane(view, projection, 1 - slack, GL11.GL_LEQUAL);
            draw(far, 1, GL11.GL_FRONT, ships, 1 - INSET, projection);
            if (section != null) plane(view, projection, 1 + slack, GL11.GL_GEQUAL);
        } else {
            // El mar es un plano: basta con el. El volumen del casco dejaba pasar algun pixel por las juntas de sus caras, y ahi el mar tenia rayas de puntos blancos.
            cut.bindWrite(true);
            RenderSystem.clearDepth(1);
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            if (section != null) plane(view, projection, 1, GL11.GL_LEQUAL);
        }
        GL20.glUseProgram(before);
        GL11.glCullFace(GL11.GL_BACK);
        GL11.glDisable(GL32.GL_DEPTH_CLAMP);
        VertexBuffer.unbind();
        RenderSystem.clearDepth(1);
        RenderSystem.colorMask(true, true, true, true);
        // Por la puerta de siempre: asi Iris se entera de que se ha vuelto a la imagen principal, y lo que venga detras lo dibuja el paquete.
        main.bindWrite(true);
        if (previous != main.frameBufferId) GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, previous);
        active = true;
    }

    private static TextureTarget fit(TextureTarget target, RenderTarget main) {
        if (target == null) return new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
        if (target.width != main.width || target.height != main.height) target.resize(main.width, main.height, Minecraft.ON_OSX);
        return target;
    }

    private static void draw(TextureTarget target, double clear, int cull, List<Entry> ships, float scale, Matrix4f projection) {
        target.bindWrite(true);
        RenderSystem.clearDepth(clear);
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        GL11.glCullFace(cull);
        for (Entry e : ships) {
            VertexBuffer buffer = e.mesh.buffer();
            GL20.glUseProgram(program);
            draw(buffer, away(e.modelView, scale), projection);
        }
    }

    /** Dibuja el corte del mar, un poco mas cerca o mas lejos de lo que esta. */
    private static void plane(Matrix4f view, Matrix4f projection, float scale, int compare) {
        RenderSystem.disableCull();
        RenderSystem.depthFunc(compare);
        draw(cutBuffer, away(view, scale), projection);
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.enableCull();
    }

    /** Aleja o acerca a la camara sin que nada cambie de sitio en la pantalla. */
    private static Matrix4f away(Matrix4f modelView, float scale) {
        return scale == 1 ? modelView : new Matrix4f().scaling(scale).mul(modelView);
    }

    static void disable() {
        active = false;
    }

    public static boolean isActive() {
        return active;
    }

    /** Dibujado normal de Minecraft: Sable ya prepara el shader del agua; solo se cambian las texturas. */
    public static void setup(ShaderInstance shader) {
        if (near == null) {
            shader.safeGetUniform("SableWaterOcclusionEnabled").set(0f);
            return;
        }
        shader.safeGetUniform("SableWaterOcclusionEnabled").set(1f);
        shader.safeGetUniform("ScreenSize").set((float) near.width, (float) near.height);
        shader.setSampler("SableCloseSampler", near.getDepthTextureId());
        shader.setSampler("SableFarSampler", far.getDepthTextureId());
    }

    /** Anade la misma comprobacion al shader del terreno de Sodium. */
    public static String patchSodium(String source) {
        java.util.regex.Matcher found = MAIN.matcher(source);
        if (!found.find()) return source;
        int main = found.start(), body = found.end();
        return source.substring(0, main) + """
                uniform float u_HundimientoActive;
                uniform float u_HundimientoLoose;
                uniform float u_HundimientoSlack;
                uniform vec2 u_HundimientoScreen;
                uniform sampler2D u_HundimientoCut;

                """ + source.substring(main, body) + """

                    if (u_HundimientoActive > 0.5) {
                        vec2 hundimientoUv = gl_FragCoord.xy / u_HundimientoScreen;
                        float hundimientoCut = texture(u_HundimientoCut, hundimientoUv).r;
                        if (hundimientoCut < 1.0 && abs(gl_FragCoord.z - hundimientoCut) < (%s * u_HundimientoSlack + %s * u_HundimientoLoose * gl_FragCoord.w) * gl_FragCoord.w) discard;
                    }
                """.formatted(Float.toString(NEAR_PLANE), Float.toString(NEAR_PLANE)) + source.substring(body);
    }

    /** Se llama con el programa de Sodium ya activo. */
    public static void setupSodium(boolean translucent) {
        int program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int enabled = GL20.glGetUniformLocation(program, "u_HundimientoActive");
        if (enabled < 0) {
            return;
        }
        boolean shaded = Shaders.on(), on = active && translucent && !Shaders.shadows();
        GL20.glUniform1f(enabled, on ? 1 : 0);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "u_HundimientoCut"), shaded ? HIGH_UNIT : CUT_UNIT);
        if (!on) return;
        GL20.glUniform2f(GL20.glGetUniformLocation(program, "u_HundimientoScreen"), cut.width, cut.height);
        // Los paquetes de shaders mueven el agua con sus olas: el corte ya no cae justo donde el plano.
        GL20.glUniform1f(GL20.glGetUniformLocation(program, "u_HundimientoLoose"), shaded ? 0.22f : 0);
        GL20.glUniform1f(GL20.glGetUniformLocation(program, "u_HundimientoSlack"), slack);
        int unit = GL11.glGetInteger(GL13_ACTIVE_TEXTURE);
        if (shaded) {
            // Los huecos de siempre los usa el paquete para lo suyo: aqui va en uno que nadie toca.
            org.lwjgl.opengl.GL13.glActiveTexture(GL_TEXTURE0 + HIGH_UNIT);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, cut.getDepthTextureId());
            org.lwjgl.opengl.GL13.glActiveTexture(unit);
            return;
        }
        texture(CUT_UNIT, cut);
        GlStateManager._activeTexture(unit);
    }

    private static void texture(int unit, TextureTarget target) {
        GlStateManager._activeTexture(GL_TEXTURE0 + unit);
        GlStateManager._bindTexture(target.getDepthTextureId());
    }

    private static final int GL_TEXTURE0 = 0x84C0, GL13_ACTIVE_TEXTURE = 0x84E0;
}
