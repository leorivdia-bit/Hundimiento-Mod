package com.leorivdia.hundimiento.mixin;

import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/** Activa los cambios de Sodium, Create y Create Aeronautics solo cuando estan instalados. */
public final class Plugin implements IMixinConfigPlugin {
    private boolean iris, sodium, create, simulated, aeronautics;

    @Override
    public void onLoad(String mixinPackage) {
        sodium = LoadingModList.get().getModFileById("sodium") != null;
        iris = LoadingModList.get().getModFileById("iris") != null;
        create = LoadingModList.get().getModFileById("create") != null;
        simulated = LoadingModList.get().getModFileById("simulated") != null;
        aeronautics = LoadingModList.get().getModFileById("aeronautics") != null;
    }

    @Override
    public boolean shouldApplyMixin(String target, String mixin) {
        if (mixin.contains(".prueba.")) return System.getProperty("hundimiento.prueba") != null;
        return (!mixin.contains(".iris.") || iris) && (!mixin.contains(".sodium.") || sodium) && (!mixin.contains(".create.") || create) && (!mixin.contains(".simulated.") || simulated && create) && (!mixin.contains(".aeronautics.") || aeronautics && create);
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public void acceptTargets(Set<String> mine, Set<String> others) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {
    }

    @Override
    public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {
    }
}
