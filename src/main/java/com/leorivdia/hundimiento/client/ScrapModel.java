package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.core.Strain;
import com.leorivdia.hundimiento.core.Wear;
import com.leorivdia.hundimiento.wreck.Scrap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.IDynamicBakedModel;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Vector3f;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/** El dibujo de los restos posados en el fondo: la misma chapa rota que salto del casco, aplastada, torcida y medio hundida en la arena. */
final class ScrapModel implements IDynamicBakedModel {
    private static final int STEPS = 24;
    private static final ChunkRenderTypeSet CUTOUT = ChunkRenderTypeSet.of(RenderType.cutoutMipped()), CLEAR = ChunkRenderTypeSet.of(RenderType.translucent());
    /** Los que hay cargados, para que se oxiden a la vez que el pecio. */
    private static final List<WeakReference<Scrap.Piece>> PIECES = new ArrayList<>();
    private static int cursor;

    private final BakedModel plain;

    ScrapModel(BakedModel plain) {
        this.plain = plain;
    }

    static void listen() {
        Scrap.loaded = piece -> PIECES.add(new WeakReference<>(piece));
    }

    /** Unos pocos cada vez: el que ya ha cambiado bastante de color se vuelve a dibujar. */
    static void tick() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            PIECES.clear();
            return;
        }
        for (int k = 0, drawn = 0; k < 60 && !PIECES.isEmpty() && drawn < 3; k++) {
            cursor = cursor + 1 >= PIECES.size() ? 0 : cursor + 1;
            Scrap.Piece piece = PIECES.get(cursor).get();
            if (piece == null || piece.isRemoved() || piece.getLevel() != level) {
                PIECES.set(cursor, PIECES.getLast());
                PIECES.removeLast();
                continue;
            }
            if (piece.look().step < 0 || step(piece.look(), level.getGameTime()) == piece.look().step) continue;
            piece.redraw();
            drawn++;
        }
    }

    private static int step(Scrap.Look look, long now) {
        double hours = Config.SERVER.isLoaded() ? Config.VEJEZ.get() : 0;
        return hours <= 0 ? 0 : (int) Math.max(0, Math.min(STEPS, STEPS * (now - look.since) / (hours * 72000)));
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType type) {
        Scrap.Look look = data.get(Scrap.LOOK);
        if (side != null || look == null || look.state.isAir()) return List.of();
        boolean under = state != null && state.hasProperty(Scrap.UNDER) && state.getValue(Scrap.UNDER);
        ClientLevel level = Minecraft.getInstance().level;
        int step = level == null ? 0 : step(look, level.getGameTime());
        Object ready = under ? look.full : look.low;
        if (look.step == step && ready != null) return (List<BakedQuad>) ready;
        List<BakedQuad> out = List.copyOf(draw(look, under, step / (float) STEPS));
        if (look.step != step) look.low = look.full = null;
        look.step = step;
        if (under) look.full = out;
        else look.low = out;
        return out;
    }

    private static List<BakedQuad> draw(Scrap.Look look, boolean under, float age) {
        BlockState state = look.state;
        if (Scrap.thin(state)) return flat(look);
        int kind = Wounds.kind(state), x = look.at.getX(), y = look.at.getY(), z = look.at.getZ();
        double a = Strain.hash(x, y, z), b = Strain.hash(z, x, y), c = Strain.hash(y, z, x), d = Strain.hash(x + 31, y, z + 17);
        int mark = Wear.pack((int) (5.99 * a), 0, 0, 0, (int) (kind == Wear.STONE ? 40 + 30 * b : 34 + 50 * b), 0, kind);
        List<Warp.Shard> shards = Warp.spare().shard(state, look.at, (px, py, pz) -> px == x && py == y && pz == z ? mark : Wear.NOTHING, Minecraft.getInstance().getBlockRenderer().getBlockModel(state), RandomSource.create(42), age);
        if (shards == null) return List.of();
        float tall = under ? 0.95f : Scrap.height(state) * (float) (0.7 + 0.6 * c), wide = (float) (kind == Wear.WOOD ? 0.5 + 0.35 * b : kind == Wear.STONE ? 0.7 + 0.2 * b : 0.95 + 0.15 * b);
        // Un colchon queda tumbado.
        boolean soft = state.is(net.minecraft.tags.BlockTags.WOOL);
        if (soft) {
            tall = 0.24f;
            wide = 0.85f;
        }
        float lean = (float) ((under ? 0.12 : kind == Wear.STONE ? 0.5 : soft ? 0.1 : 0.3) * (d - 0.5) * 2);
        // Aplastado, inclinado hacia un lado cualquiera y girado: ninguno cae a escuadra.
        Matrix3f turn = new Matrix3f().rotateY((float) (Math.PI * 2 * a)).rotateX(lean).rotateY((float) (Math.PI * 2 * c)).scale(wide, tall, soft ? 1.5f : kind == Wear.WOOD ? 1.15f : wide);
        List<BakedQuad> out = new ArrayList<>(shards.size());
        float low = 9;
        float[][] all = new float[shards.size()][12];
        Vector3f p = new Vector3f();
        for (int i = 0; i < all.length; i++) {
            int[] v = shards.get(i).quad().getVertices();
            int stride = v.length / 4;
            for (int k = 0; k < 4; k++) {
                turn.transform(p.set(Float.intBitsToFloat(v[k * stride]) - 0.5f, Float.intBitsToFloat(v[k * stride + 1]) - 0.5f, Float.intBitsToFloat(v[k * stride + 2]) - 0.5f));
                all[i][3 * k] = p.x;
                all[i][3 * k + 1] = p.y;
                all[i][3 * k + 2] = p.z;
                low = Math.min(low, p.y);
            }
        }
        float sink = -low - (under ? 0.02f : 0.05f + 0.07f * (float) b), dx = under ? 0 : 0.12f * (float) (b - 0.5), dz = under ? 0 : 0.12f * (float) (c - 0.5);
        for (int i = 0; i < all.length; i++) {
            BakedQuad quad = shards.get(i).quad();
            float[] n = Warp.normal(all[i]);
            if (n == null) continue;
            int[] v = quad.getVertices().clone();
            int stride = v.length / 4, normal = (byte) (n[0] * 127) & 255 | ((byte) (n[1] * 127) & 255) << 8 | ((byte) (n[2] * 127) & 255) << 16;
            float glow = Math.min(1, shards.get(i).glow());
            for (int k = 0; k < 4; k++) {
                v[k * stride] = Float.floatToRawIntBits(all[i][3 * k] + 0.5f + dx);
                v[k * stride + 1] = Float.floatToRawIntBits(all[i][3 * k + 1] + sink);
                v[k * stride + 2] = Float.floatToRawIntBits(all[i][3 * k + 2] + 0.5f + dz);
                int own = v[k * stride + 3], dim = own & 0xFF000000;
                for (int s = 0; s < 24; s += 8) dim |= (int) ((own >> s & 255) * glow) << s;
                v[k * stride + 3] = dim;
                if (stride >= 8) v[k * stride + 7] = normal;
            }
            out.add(new BakedQuad(v, quad.getTintIndex(), Direction.getNearest(n[0], n[1], n[2]), quad.getSprite(), true, false));
        }
        return out;
    }

    /** Lo fino, con su propia forma: una puerta, entera y tumbada; lo demas, torcido. */
    private static List<BakedQuad> flat(Scrap.Look look) {
        BlockState state = look.state;
        int x = look.at.getX(), y = look.at.getY(), z = look.at.getZ();
        float a = (float) Strain.hash(x, y, z), b = (float) Strain.hash(z, x, y), c = (float) Strain.hash(y, z, x);
        boolean door = state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock;
        Matrix3f turn = new Matrix3f().rotateY((float) (Math.PI * 2 * a)).rotateX(0.16f * (b - 0.5f)).rotateZ(0.16f * (c - 0.5f));
        List<BlockState> parts = List.of(state);
        if (door) {
            state = state.setValue(net.minecraft.world.level.block.DoorBlock.OPEN, false);
            if (state.getValue(net.minecraft.world.level.block.DoorBlock.FACING).getAxis() == Direction.Axis.Z) turn.rotateX((float) (b < 0.5 ? Math.PI / 2 : -Math.PI / 2));
            else turn.rotateZ((float) (b < 0.5 ? Math.PI / 2 : -Math.PI / 2));
            parts = List.of(state, state.setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        }
        List<BakedQuad> from = new ArrayList<>();
        List<float[]> all = new ArrayList<>();
        RandomSource random = RandomSource.create(7);
        Vector3f p = new Vector3f();
        float low = 9;
        for (int part = 0; part < parts.size(); part++) {
            BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(parts.get(part));
            for (int d = 0; d < 7; d++) for (BakedQuad quad : model.getQuads(parts.get(part), d == 6 ? null : Direction.from3DDataValue(d), random, ModelData.EMPTY, null)) {
                int[] v = quad.getVertices();
                int stride = v.length / 4;
                float[] at = new float[12];
                for (int k = 0; k < 4; k++) {
                    turn.transform(p.set(Float.intBitsToFloat(v[k * stride]) - 0.5f, Float.intBitsToFloat(v[k * stride + 1]) + part - (door ? 1 : 0), Float.intBitsToFloat(v[k * stride + 2]) - 0.5f));
                    at[3 * k] = p.x;
                    at[3 * k + 1] = p.y;
                    at[3 * k + 2] = p.z;
                    low = Math.min(low, p.y);
                }
                from.add(quad);
                all.add(at);
            }
        }
        List<BakedQuad> out = new ArrayList<>();
        for (int i = 0; i < from.size(); i++) {
            float[] at = all.get(i), n = Warp.normal(at);
            if (n == null) continue;
            BakedQuad quad = from.get(i);
            int[] v = quad.getVertices().clone();
            int stride = v.length / 4, normal = (byte) (n[0] * 127) & 255 | ((byte) (n[1] * 127) & 255) << 8 | ((byte) (n[2] * 127) & 255) << 16;
            for (int k = 0; k < 4; k++) {
                v[k * stride] = Float.floatToRawIntBits(at[3 * k] + 0.5f);
                v[k * stride + 1] = Float.floatToRawIntBits(at[3 * k + 1] - low - 0.06f);
                v[k * stride + 2] = Float.floatToRawIntBits(at[3 * k + 2] + 0.5f);
                if (stride >= 8) v[k * stride + 7] = normal;
            }
            out.add(new BakedQuad(v, quad.getTintIndex(), Direction.getNearest(n[0], n[1], n[2]), quad.getSprite(), true, false));
        }
        return out;
    }

    private static BakedModel of(ModelData data) {
        Scrap.Look look = data.get(Scrap.LOOK);
        return look == null || look.state.isAir() ? null : Minecraft.getInstance().getBlockRenderer().getBlockModel(look.state);
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
        Scrap.Look look = data.get(Scrap.LOOK);
        BakedModel model = of(data);
        return model != null && model.getRenderTypes(look.state, random, ModelData.EMPTY).contains(RenderType.translucent()) ? CLEAR : CUTOUT;
    }

    @Override
    public TextureAtlasSprite getParticleIcon(ModelData data) {
        BakedModel model = of(data);
        return model == null ? getParticleIcon() : model.getParticleIcon(ModelData.EMPTY);
    }

    @Override
    @SuppressWarnings("deprecation")
    public TextureAtlasSprite getParticleIcon() {
        return plain.getParticleIcon();
    }

    @Override
    public boolean useAmbientOcclusion() {
        return false;
    }

    @Override
    public boolean isGui3d() {
        return false;
    }

    @Override
    public boolean usesBlockLight() {
        return true;
    }

    @Override
    public boolean isCustomRenderer() {
        return false;
    }

    @Override
    public ItemOverrides getOverrides() {
        return ItemOverrides.EMPTY;
    }
}
