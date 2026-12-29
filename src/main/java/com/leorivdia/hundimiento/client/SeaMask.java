package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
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
    private static final int NEAR_UNIT = 10, FAR_UNIT = 11, CUT_UNIT = 9;
    /** Lo que se perdona al comparar distancias, en partes de la distancia: el casco, el mar y el corte se dibujan por caminos distintos. */
    private static final float SLACK = 0.004f, INSET = 0.0015f, NEAR_PLANE = 0.05f;
    private static final boolean SODIUM = ModList.get().isLoaded("sodium");
    private static TextureTarget near, far, cut;
    private static @Nullable VertexBuffer cutBuffer;
    private static boolean active;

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
        near = fit(near, main);
        far = fit(far, main);
        if (SODIUM) cut = fit(cut, main);
        int previous = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        if (section != null) {
            if (cutBuffer == null) cutBuffer = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
            cutBuffer.bind();
            cutBuffer.upload(section);
        }

        RenderSystem.setShader(GameRenderer::getPositionShader);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(true);
        RenderSystem.colorMask(false, false, false, false);
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        GL11.glEnable(GL32.GL_DEPTH_CLAMP);
        // El volumen se encoge un pelo: los cristales de color del casco estan justo en su borde y no deben desaparecer.
        draw(near, cameraInside ? 0 : 1, GL11.GL_BACK, ships, 1 + INSET, projection);
        if (!SODIUM && section != null) plane(view, projection, 1 - SLACK, GL11.GL_LEQUAL);
        draw(far, 1, GL11.GL_FRONT, ships, 1 - INSET, projection);
        if (!SODIUM && section != null) plane(view, projection, 1 + SLACK, GL11.GL_GEQUAL);
        if (SODIUM) {
            cut.bindWrite(true);
            RenderSystem.clearDepth(1);
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            if (section != null) plane(view, projection, 1, GL11.GL_LEQUAL);
        }
        GL11.glCullFace(GL11.GL_BACK);
        GL11.glDisable(GL32.GL_DEPTH_CLAMP);
        VertexBuffer.unbind();
        RenderSystem.clearDepth(1);
        RenderSystem.colorMask(true, true, true, true);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, previous);
        GlStateManager._viewport(0, 0, main.width, main.height);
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
            buffer.bind();
            buffer.drawWithShader(away(e.modelView, scale), projection, RenderSystem.getShader());
        }
    }

    /** Dibuja el corte del mar, un poco mas cerca o mas lejos de lo que esta. */
    private static void plane(Matrix4f view, Matrix4f projection, float scale, int compare) {
        RenderSystem.disableCull();
        RenderSystem.depthFunc(compare);
        cutBuffer.bind();
        cutBuffer.drawWithShader(away(view, scale), projection, RenderSystem.getShader());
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
        shader.safeGetUniform("SableWaterOcclusionEnabled").set(1f);
        shader.safeGetUniform("ScreenSize").set((float) near.width, (float) near.height);
        shader.setSampler("SableCloseSampler", near.getDepthTextureId());
        shader.setSampler("SableFarSampler", far.getDepthTextureId());
    }

    /** Anade la misma comprobacion al shader del terreno de Sodium. */
    public static String patchSodium(String source) {
        int main = source.indexOf("void main()");
        if (main < 0) return source;
        int body = source.indexOf('{', main) + 1;
        return source.substring(0, main) + """
                uniform float u_HundimientoActive;
                uniform vec2 u_HundimientoScreen;
                uniform sampler2D u_HundimientoNear;
                uniform sampler2D u_HundimientoFar;
                uniform sampler2D u_HundimientoCut;

                """ + source.substring(main, body) + """

                    if (u_HundimientoActive > 0.5) {
                        vec2 hundimientoUv = gl_FragCoord.xy / u_HundimientoScreen;
                        float hundimientoCut = texture(u_HundimientoCut, hundimientoUv).r;
                        if (hundimientoCut < 1.0 && abs(gl_FragCoord.z - hundimientoCut) < %s * gl_FragCoord.w) discard;
                        if (gl_FragCoord.z > texture(u_HundimientoNear, hundimientoUv).r && gl_FragCoord.z < texture(u_HundimientoFar, hundimientoUv).r) discard;
                    }
                """.formatted(Float.toString(SLACK * NEAR_PLANE)) + source.substring(body);
    }

    /** Se llama con el programa de Sodium ya activo. */
    public static void setupSodium(boolean translucent) {
        int program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int enabled = GL20.glGetUniformLocation(program, "u_HundimientoActive");
        if (enabled < 0) return;
        boolean on = active && translucent;
        GL20.glUniform1f(enabled, on ? 1 : 0);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "u_HundimientoNear"), NEAR_UNIT);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "u_HundimientoFar"), FAR_UNIT);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "u_HundimientoCut"), CUT_UNIT);
        if (!on) return;
        GL20.glUniform2f(GL20.glGetUniformLocation(program, "u_HundimientoScreen"), near.width, near.height);
        int unit = GL11.glGetInteger(GL13_ACTIVE_TEXTURE);
        texture(NEAR_UNIT, near);
        texture(FAR_UNIT, far);
        texture(CUT_UNIT, cut);
        GlStateManager._activeTexture(unit);
    }

    private static void texture(int unit, TextureTarget target) {
        GlStateManager._activeTexture(GL_TEXTURE0 + unit);
        GlStateManager._bindTexture(target.getDepthTextureId());
    }

    private static final int GL_TEXTURE0 = 0x84C0, GL13_ACTIVE_TEXTURE = 0x84E0;
}
