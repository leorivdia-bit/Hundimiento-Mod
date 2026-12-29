package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Hundimiento;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

/** Los dibujos de los golpes: surcos, sus puntas, pintura rozada, desconchones, grietas en estrella, metal rasgado y madera astillada. */
record Marks(TextureAtlas atlas, TextureAtlasSprite probe, TextureAtlasSprite[][] lines, TextureAtlasSprite[][] tips, TextureAtlasSprite[][] rubs, TextureAtlasSprite[][] chips, TextureAtlasSprite[][] stars,
             TextureAtlasSprite[] torn, TextureAtlasSprite[] split, TextureAtlasSprite[] tides, TextureAtlasSprite[][] weed, TextureAtlasSprite[][] shells) {
    private static volatile Marks art;

    static Marks get() {
        TextureAtlas blocks = Minecraft.getInstance().getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS);
        TextureAtlasSprite probe = blocks.getSprite(Hundimiento.id("block/dano/rasgado0"));
        Marks now = art;
        if (now != null && now.atlas == blocks && now.probe == probe) return now;
        return art = new Marks(blocks, probe, load(blocks, "rayas", 8, 3), load(blocks, "punta", 8, 3), load(blocks, "roce", 8, 3), load(blocks, "desconchon", 6, 3), load(blocks, "estrella", 3, 4), load(blocks, "rasgado"), load(blocks, "astilla"), load(blocks, "marea"),
                load(blocks, "algas", 4, 4), load(blocks, "percebes", 4, 3));
    }

    private static TextureAtlasSprite[][] load(TextureAtlas blocks, String name, int variants, int stages) {
        TextureAtlasSprite[][] out = new TextureAtlasSprite[variants][stages];
        for (int v = 0; v < variants; v++) for (int k = 0; k < stages; k++) out[v][k] = blocks.getSprite(Hundimiento.id("block/dano/" + name + v + "_" + k));
        return out;
    }

    private static TextureAtlasSprite[] load(TextureAtlas blocks, String name) {
        TextureAtlasSprite[] out = new TextureAtlasSprite[4];
        for (int v = 0; v < 4; v++) out[v] = blocks.getSprite(Hundimiento.id("block/dano/" + name + v));
        return out;
    }
}
