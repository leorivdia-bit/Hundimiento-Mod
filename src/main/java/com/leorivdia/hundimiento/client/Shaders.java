package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Hundimiento;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.level.block.Blocks;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;

/**
 * El trato con Iris. Con un paquete de shaders puesto, el juego no se dibuja con sus sombreadores sino con los del paquete, y todo lo que use otro
 * se salta. Aqui se pregunta si hay uno, se pide permiso para dibujar lo nuestro y se marca el agua de dentro como agua, para que el paquete la
 * dibuje igual que la del mar.
 */
public final class Shaders {
    // Iris pregunta esto antes de que el juego termine de cargar los mods.
    private static final boolean IRIS = net.neoforged.fml.loading.LoadingModList.get().getModFileById("iris") != null;
    private static boolean broken;
    /** Mientras se dibuja algo con un sombreador nuestro. */
    private static boolean own;

    private Shaders() {
    }

    private static final class Iris {
        static final Object API;
        static final MethodHandle IN_USE, SHADOWS, SETTINGS_IDS, GET_INT, BEGIN;
        static final Object SETTINGS;

        static {
            try {
                MethodHandles.Lookup look = MethodHandles.publicLookup();
                Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi"), settings = Class.forName("net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings"),
                        builder = Class.forName("net.irisshaders.iris.vertices.BlockSensitiveBufferBuilder");
                API = api.getMethod("getInstance").invoke(null);
                IN_USE = look.findVirtual(api, "isShaderPackInUse", MethodType.methodType(boolean.class)).asType(MethodType.methodType(boolean.class, Object.class));
                SHADOWS = look.findVirtual(api, "isRenderingShadowPass", MethodType.methodType(boolean.class)).asType(MethodType.methodType(boolean.class, Object.class));
                SETTINGS = settings.getField("INSTANCE").get(null);
                var ids = settings.getMethod("getBlockStateIds");
                SETTINGS_IDS = look.unreflect(ids).asType(MethodType.methodType(Object.class, Object.class));
                GET_INT = look.findVirtual(Map.class, "getOrDefault", MethodType.methodType(Object.class, Object.class, Object.class));
                BEGIN = look.findVirtual(builder, "beginBlock", MethodType.methodType(void.class, int.class, byte.class, byte.class, int.class, int.class, int.class))
                        .asType(MethodType.methodType(void.class, Object.class, int.class, byte.class, byte.class, int.class, int.class, int.class));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    /** Si hay un paquete de shaders en marcha. */
    public static boolean on() {
        if (!IRIS || broken) return false;
        try {
            return (boolean) Iris.IN_USE.invokeExact(Iris.API);
        } catch (Throwable e) {
            return fail(e);
        }
    }

    private static MethodHandle name;

    /** Si el paquete puesto es el nuestro, que ya cuenta con lo que hace el mod. */
    static boolean ours() {
        if (!on()) return false;
        try {
            if (name == null) name = MethodHandles.publicLookup().findStatic(Class.forName("net.irisshaders.iris.Iris"), "getCurrentPackName", MethodType.methodType(String.class));
            String pack = (String) name.invokeExact();
            return pack != null && pack.toLowerCase(java.util.Locale.ROOT).contains("hundimiento");
        } catch (Throwable e) {
            return false;
        }
    }

    /** Si lo que se esta dibujando ahora son las sombras, vistas desde el sol. */
    public static boolean shadows() {
        if (!IRIS || broken) return false;
        try {
            return (boolean) Iris.SHADOWS.invokeExact(Iris.API);
        } catch (Throwable e) {
            return fail(e);
        }
    }

    private static boolean fail(Throwable e) {
        broken = true;
        Hundimiento.LOG.error("Esta version de Iris no se entiende con el agua de los barcos", e);
        return false;
    }

    /** Lo que se dibuje con ese constructor, el paquete lo toma por agua. */
    static void asWater(BufferBuilder out) {
        try {
            Object ids = (Object) Iris.SETTINGS_IDS.invokeExact(Iris.SETTINGS);
            int id = ids == null ? -1 : (Integer) (Object) Iris.GET_INT.invoke((Map<?, ?>) ids, (Object) Blocks.WATER.defaultBlockState(), (Object) (-1));
            Iris.BEGIN.invokeExact((Object) out, id, (byte) 1, (byte) 0, 0, 0, 0);
        } catch (Throwable e) {
            fail(e);
        }
    }

    /** Dibuja algo con un sombreador nuestro aunque haya un paquete puesto. */
    static void own(Runnable work) {
        if (!on()) {
            work.run();
            return;
        }
        aim();
        Minecraft mc = Minecraft.getInstance();
        light(Math.max(0.05f, mc.level == null ? 1 : Math.min(1, mc.level.getSkyDarken(1))) + (mc.player != null && mc.player.hasEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION) ? 2 : 0));
        own = true;
        try {
            work.run();
        } finally {
            own = false;
            light(0);
            if (target > 0) {
                GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, target);
                GL20.glDrawBuffers(outputs);
                Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
            }
        }
    }

    private static void light(float day) {
        for (ShaderInstance s : new ShaderInstance[]{WaterRenderer.waterShader, WaterRenderer.jetShader, WaterRenderer.smokeShader, WaterRenderer.dropShader, Flotsam.slickShader, Wake.shader}) if (s != null) s.safeGetUniform("Shaded").set(day);
    }

    /** Donde dibuja el paquete sus particulas, y en que imagenes. */
    private static int target;
    private static int[] outputs = {};

    private static void aim() {
        target = 0;
        ShaderInstance theirs = GameRenderer.getParticleShader();
        if (theirs == null) return;
        theirs.apply();
        int bound = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING), n = 0;
        int[] all = new int[8];
        for (int k = 0; k < 8; k++) if ((all[k] = GL11.glGetInteger(GL20.GL_DRAW_BUFFER0 + k)) != GL11.GL_NONE) n = k + 1;
        theirs.clear();
        if (bound == 0 || n == 0 || all[0] == GL11.GL_NONE) return;
        outputs = java.util.Arrays.copyOf(all, n);
        target = bound;
    }

    /** Lo llama Iris al ir a dibujar algo que no es del paquete. */
    public static boolean bind() {
        if (target <= 0) return false;
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, target);
        // Solo el color: las demas imagenes, con la profundidad o el brillo, se quedan como estan.
        GL11.glDrawBuffer(outputs[0]);
        var main = Minecraft.getInstance().getMainRenderTarget();
        GlStateManager._viewport(0, 0, main.width, main.height);
        return true;
    }

    public static boolean isOwn() {
        return own;
    }
}
