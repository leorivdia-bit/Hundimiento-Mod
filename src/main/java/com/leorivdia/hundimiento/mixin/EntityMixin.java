package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.ShipWater;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import it.unimi.dsi.fastutil.objects.Object2DoubleMap;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.fluids.FluidType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hace que el agua embarcada moje, sostenga, arrastre y ahogue como la de los bloques. */
@Mixin(value = Entity.class, priority = 1500)
public abstract class EntityMixin {
    @Shadow
    private Level level;
    @Shadow
    protected Object2DoubleMap<FluidType> forgeFluidTypeHeight;
    @Shadow
    private FluidType forgeFluidTypeOnEyes;

    @Shadow
    public abstract AABB getBoundingBox();

    @Shadow
    public abstract double getX();

    @Shadow
    public abstract double getZ();

    @Shadow
    public abstract double getEyeY();

    @Shadow
    public abstract void setDeltaMovement(Vec3 movement);

    @Shadow
    public abstract Vec3 getDeltaMovement();

    @WrapMethod(method = "updateFluidHeightAndDoFluidPushing(Lnet/minecraft/tags/TagKey;D)Z")
    private boolean hundimiento$shipWater(TagKey<Fluid> tag, double scale, Operation<Boolean> original) {
        boolean wet = original.call(tag, scale);
        if (tag != FluidTags.WATER || level == null) return wet;
        AABB box = getBoundingBox();
        double surface = ShipWater.surfaceAt(level, getX(), box.minY + 0.05, getZ());
        if (Double.isNaN(surface)) surface = ShipWater.surfaceAt(level, getX(), (box.minY + box.maxY) / 2, getZ());
        if (Double.isNaN(surface)) return wet;
        FluidType water = NeoForgeMod.WATER_TYPE.value();
        double depth = surface - box.minY;
        if (depth <= 0.01) return wet;
        forgeFluidTypeHeight.put(water, Math.max(depth, forgeFluidTypeHeight.getDouble(water)));
        Entity self = (Entity) (Object) this;
        if (self.isPushedByFluid(water)) {
            Vec3 push = ShipWater.currentAt(level, getX(), box.minY + Math.min(depth, box.getYsize()) / 2, getZ());
            if (push != Vec3.ZERO) setDeltaMovement(getDeltaMovement().add(push));
        }
        return true;
    }

    @Inject(method = "updateFluidOnEyes", at = @At("TAIL"))
    private void hundimiento$eyes(CallbackInfo ci) {
        if (level != null && getEyeY() < ShipWater.surfaceAt(level, getX(), getEyeY(), getZ()) - 0.06) {
            forgeFluidTypeOnEyes = NeoForgeMod.WATER_TYPE.value();
        }
    }
}
