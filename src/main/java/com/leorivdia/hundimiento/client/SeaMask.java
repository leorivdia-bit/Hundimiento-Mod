package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;

import java.util.List;

/**
 * Evita que el mar se dibuje dentro del casco. Guarda la profundidad a la que empieza y acaba el interior del barco en
 * cada pixel, y el dibujo del agua del mundo descarta lo que queda entre las dos.
 */
public final class SeaMask {
    private static final int NEAR_UNIT = 10, FAR_UNIT = 11;
    private static TextureTarget near, far;
    private static boolean active;

    private SeaMask() {
    }

    record Entry(MaskMesh mesh, Matrix4f modelView) {
    }

    static void render(List<Entry> ships, boolean cameraInside, Matrix4f projection) {
        active = false;
        if (ships.isEmpty() || !Config.OCULTAR_MAR.get()) return;
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        near = fit(near, main);
        far = fit(far, main);
        int previous = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);

        RenderSystem.setShader(GameRenderer::getPositionShader);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(true);
        RenderSystem.colorMask(false, false, false, false);
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        GL11.glEnable(GL32.GL_DEPTH_CLAMP);
        draw(near, cameraInside ? 0 : 1, GL11.GL_BACK, ships, projection);
        draw(far, 1, GL11.GL_FRONT, ships, projection);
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

    private static void draw(TextureTarget target, double clear, int cull, List<Entry> ships, Matrix4f projection) {
        target.bindWrite(true);
        RenderSystem.clearDepth(clear);
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        GL11.glCullFace(cull);
        for (Entry e : ships) {
            VertexBuffer buffer = e.mesh.buffer();
            buffer.bind();
            buffer.drawWithShader(e.modelView, projection, RenderSystem.getShader());
        }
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

                """ + source.substring(main, body) + """

                    if (u_HundimientoActive > 0.5) {
                        vec2 hundimientoUv = gl_FragCoord.xy / u_HundimientoScreen;
                        if (gl_FragCoord.z > texture(u_HundimientoNear, hundimientoUv).r && gl_FragCoord.z < texture(u_HundimientoFar, hundimientoUv).r) discard;
                    }
                """ + source.substring(body);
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
        if (!on) return;
        GL20.glUniform2f(GL20.glGetUniformLocation(program, "u_HundimientoScreen"), near.width, near.height);
        int unit = GL11.glGetInteger(GL13_ACTIVE_TEXTURE);
        GlStateManager._activeTexture(GL_TEXTURE0 + NEAR_UNIT);
        GlStateManager._bindTexture(near.getDepthTextureId());
        GlStateManager._activeTexture(GL_TEXTURE0 + FAR_UNIT);
        GlStateManager._bindTexture(far.getDepthTextureId());
        GlStateManager._activeTexture(unit);
    }

    private static final int GL_TEXTURE0 = 0x84C0, GL13_ACTIVE_TEXTURE = 0x84E0;
}
