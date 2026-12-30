package com.leorivdia.hundimiento.wreck;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.ship.Rubble;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.physics.config.block_properties.PhysicsBlockPropertyHelper;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.IEntityWithComplexSpawn;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Un trozo arrancado de un barco: uno o varios bloques que salen despedidos, dan vueltas, flotan o se hunden segun su peso,
 * y al quedarse quietos vuelven a ser bloques alli donde han caido. Nada desaparece.
 */
public final class Debris extends Entity implements IEntityWithComplexSpawn {
    public static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, Hundimiento.MOD_ID);
    public static final DeferredHolder<EntityType<?>, EntityType<Debris>> TYPE = TYPES.register("escombro", () ->
            EntityType.Builder.<Debris>of(Debris::new, MobCategory.MISC).sized(0.9f, 0.9f).clientTrackingRange(10).updateInterval(3).build("escombro"));

    public static final int MAX_PIECES = 24;
    private static final EntityDataAccessor<Boolean> RESTING = SynchedEntityData.defineId(Debris.class, EntityDataSerializers.BOOLEAN);
    /** Gravedad de Sable, en bloques por tick al cuadrado. */
    private static final double GRAVITY = 11 / 400.0;

    public record Piece(BlockPos offset, BlockState state, @Nullable CompoundTag data) {
    }

    private List<Piece> pieces = List.of();
    /** Giro con el que se separo del barco y eje sobre el que da vueltas. */
    public final Quaternionf turn = new Quaternionf();
    private final Vector3f axis = new Vector3f(0, 1, 0);
    private float spin, density = 1, size = 1;
    private int rest, ghost;

    // Solo en el cliente: giro dibujado.
    public final Quaternionf shown = new Quaternionf(), shownBefore = new Quaternionf();
    /** Solo en el cliente: su dibujo ya preparado, que no cambia. */
    public Object drawing;

    public Debris(EntityType<? extends Debris> type, Level level) {
        super(type, level);
        blocksBuilding = false;
    }

    public List<Piece> pieces() {
        return pieces;
    }

    // ---------------------------------------------------------------- creacion

    /** Suelta un trozo en el mundo. Con demasiados a la vez, los que sobran se van directos al fondo. Velocidad en m/s. */
    public static void spawn(ServerLevel level, List<Piece> pieces, Vector3d center, Quaternionf turn, Vector3d velocity, RandomSource random) {
        if (pieces.isEmpty()) return;
        Debris d = new Debris(TYPE.get(), level);
        d.setPieces(pieces);
        d.turn.set(turn);
        d.axis.set(random.nextFloat() - 0.5f, random.nextFloat() - 0.5f, random.nextFloat() - 0.5f).normalize();
        d.spin = (0.02f + 0.05f * random.nextFloat()) * (float) Math.min(4, 1 + velocity.length() * 0.2) / (float) Math.sqrt(d.size);
        d.ghost = 8;
        d.setPos(center.x, center.y - 0.45, center.z);
        double cap = Math.min(1, 30 / Math.max(1, velocity.length()));
        d.setDeltaMovement(velocity.x * cap / 20, velocity.y * cap / 20, velocity.z * cap / 20);
        if (level.getEntities(EntityTypeTest.forClass(Debris.class), e -> true).size() >= Config.MAX_ESCOMBROS.get()) {
            d.dropToBottom(level, random);
        } else {
            level.addFreshEntity(d);
        }
    }

    private void setPieces(List<Piece> list) {
        pieces = list;
        double mass = 0, volume = 0;
        for (Piece p : list) {
            mass += Math.max(0.02, PhysicsBlockPropertyHelper.getMass(level(), BlockPos.ZERO, p.state));
            volume += Math.max(0.1, PhysicsBlockPropertyHelper.getVolume(p.state));
        }
        density = (float) Math.max(0.15, Math.min(8, mass / volume / 0.955));
        size = (float) Math.cbrt(list.size());
        refreshDimensions();
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        float s = 0.9f * Math.min(1.6f, Math.max(1, size * 0.7f));
        return EntityDimensions.scalable(s, 0.9f);
    }

    // ---------------------------------------------------------------- movimiento

    @Override
    public void tick() {
        super.tick();
        boolean resting = entityData.get(RESTING);
        if (level().isClientSide) turnClient(resting);
        noPhysics = ghost > 0;
        if (ghost > 0) ghost--;
        // Quieto y apoyado no hace falta volver a calcular choques en cada tick.
        if (!level().isClientSide && resting && rest > 3 && tickCount % 4 != getId() % 4) {
            rest++;
            return;
        }
        Vec3 v = getDeltaMovement();
        if (!(v.lengthSqr() < 9)) v = v.lengthSqr() < 1e6 ? v.normalize().scale(1.5) : Vec3.ZERO;
        double wet = 0;
        if (isInWater()) {
            double height = getFluidHeight(FluidTags.WATER);
            wet = height <= 0 ? 1 : Math.min(1, height / getBbHeight());
        }
        double up = GRAVITY * (wet / density - 1) / (1 + 0.5 * wet / density);
        double speed = v.length(), drag = Math.min(0.6, wet * (1.1 * speed / (density * size) + 0.03) + 0.004);
        v = v.scale(1 - drag).add(0, up, 0);
        // La madera arrancada flota un buen rato, pero acaba empapandose y se hunde.
        if (wet > 0.3 && density < 1.12f) density += 0.00012f;
        // La corriente se lleva lo que cae, y mas lo que mas tarda en bajar: por eso los restos quedan en abanico a un lado del pecio.
        if (wet > 0.9 && !onGround()) {
            v = v.add(0.0034 / Math.max(0.6, density), 0, 0.0029 / Math.max(0.6, density));
            // Una plancha suelta no baja recta: planea de un lado a otro, como una hoja.
            if (pieces.size() < 5) {
                double beat = tickCount * 0.12 + getId(), glide = 0.011 / size;
                v = v.add(glide * Math.cos(beat) * Math.cos(getId()), 0, glide * Math.cos(beat) * Math.sin(getId()));
            }
        }
        setDeltaMovement(v);
        move(MoverType.SELF, v);
        if (onGround()) setDeltaMovement(getDeltaMovement().multiply(0.6, 0, 0.6));
        if (!(level() instanceof ServerLevel level)) return;

        if (speed > 0.5 && tickCount > 4) {
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0.2))) {
                e.hurt(damageSources().flyIntoWall(), (float) Math.min(12, speed * 5));
            }
        }
        if (getY() < level.getMinBuildHeight() - 16) {
            discard();
            return;
        }
        boolean still = onGround() && speed < 0.06;
        rest = still ? rest + 1 : 0;
        if (still != resting && (rest > 3 || !still)) entityData.set(RESTING, still);
        // Nada se queda dando vueltas para siempre: lo que sigue flotando se empapa y se va al fondo.
        if (tickCount > 420 && rest == 0) {
            dropToBottom(level, random);
            return;
        }
        if (rest < 14) return;
        SubLevel ship = Sable.HELPER.getTrackingSubLevel(this);
        if (ship == null) {
            settle(level, blockPosition());
        } else if (rest > 60) {
            // Sobre una cubierta: se queda como un monton de escombros del propio barco.
            Vector3d local = ship.logicalPose().transformPositionInverse(new Vector3d(getX(), getY() + 0.4, getZ()));
            settle(level, BlockPos.containing(local.x, local.y, local.z));
        }
    }

    private void turnClient(boolean resting) {
        if (tickCount <= 1) shown.set(turn);
        shownBefore.set(shown);
        if (resting) shown.slerp(new Quaternionf(), 0.35f);
        else if (isInWater() && pieces.size() < 5) {
            // Al planear se ladea hacia el lado al que va.
            float beat = tickCount * 0.12f + getId();
            shown.premul(new Quaternionf().rotateAxis(0.075f * (float) Math.sin(beat), -(float) Math.sin(getId()), 0, (float) Math.cos(getId()))).premul(new Quaternionf().rotateAxis(0.25f * spin, axis));
        } else shown.premul(new Quaternionf().rotateAxis(spin * (isInWater() ? 0.6f : 1), axis));
    }

    private void dropToBottom(ServerLevel level, RandomSource random) {
        // Cuanto mas hondo esta el fondo, mas se dispersan al bajar: por eso alrededor de un pecio queda un campo de restos.
        double fall = getY() - level.getHeight(Heightmap.Types.OCEAN_FLOOR, blockPosition().getX(), blockPosition().getZ());
        int spread = 4 + (int) Math.max(0, Math.min(14, 0.25 * fall));
        BlockPos.MutableBlockPos at = BlockPos.containing(getX() + random.nextInt(2 * spread + 1) - spread, getY(), getZ() + random.nextInt(2 * spread + 1) - spread).mutable();
        if (!level.isLoaded(at)) at.set(getX(), getY(), getZ());
        settle(level, at.immutable());
    }

    /** Vuelve a colocar los bloques: cada uno cae hasta tocar algo y ocupa el primer sitio libre. */
    private void settle(ServerLevel level, BlockPos base) {
        int low = Integer.MAX_VALUE;
        for (Piece p : pieces) low = Math.min(low, p.offset.getY());
        List<Piece> sorted = new ArrayList<>(pieces);
        sorted.sort(Comparator.comparingInt(p -> p.offset.getY()));
        // En el mundo, los bloques ruedan hasta formar un monton; en la cubierta de un barco se quedan donde caen.
        boolean aboard = ShipManager.at(level, base) != null;
        for (Piece p : sorted) {
            if (!aboard) {
                if (!Rubble.put(level, base.offset(p.offset.getX(), p.offset.getY() - low, p.offset.getZ()), p, random)) drop(level, p);
                continue;
            }
            BlockPos.MutableBlockPos at = base.offset(p.offset.getX(), p.offset.getY() - low, p.offset.getZ()).mutable();
            for (int k = 0; k < 6 && !level.getBlockState(at).canBeReplaced(); k++) at.move(0, 1, 0);
            for (int k = 0; k < 24 && level.getBlockState(at).canBeReplaced() && level.getBlockState(at.below()).canBeReplaced()
                    && at.getY() > level.getMinBuildHeight(); k++) at.move(0, -1, 0);
            Ship hull = ShipManager.at(level, at);
            if (place(level, at.immutable(), p)) {
                // Lo que ha saltado por los aires no aterriza entero.
                if (hull != null && Scrap.suits(p.state)) hull.bruise(at.immutable(), 0.45f + 0.4f * random.nextFloat(), random.nextInt(6), 0, 0, 0);
            } else if (!Rubble.put(level, blockPosition(), p, random)) drop(level, p);
        }
        BlockState first = sorted.getFirst().state;
        level.playSound(null, getX(), getY(), getZ(), first.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.35f, 0.6f);
        discard();
    }

    private void drop(ServerLevel level, Piece p) {
        ItemStack item = new ItemStack(p.state.getBlock());
        if (!item.isEmpty()) Block.popResource(level, BlockPos.containing(position()), item);
    }

    public static boolean place(ServerLevel level, BlockPos at, Piece p) {
        BlockState there = level.getBlockState(at);
        if (!there.canBeReplaced() && (there.hasBlockEntity() || !there.getCollisionShape(level, at).isEmpty()) || !level.isInWorldBounds(at)) return false;
        // En la parcela de un barco solo cabe donde ya hay barco.
        Ship ship = ShipManager.at(level, at);
        if (ship != null && !ship.covers(at)) return false;
        BlockState state = p.state;
        if (state.hasProperty(BlockStateProperties.WATERLOGGED)) {
            state = state.setValue(BlockStateProperties.WATERLOGGED, there.getFluidState().is(FluidTags.WATER));
        }
        level.setBlock(at, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        if (p.data != null) {
            BlockEntity entity = level.getBlockEntity(at);
            if (entity != null) {
                CompoundTag tag = p.data.copy();
                tag.putInt("x", at.getX());
                tag.putInt("y", at.getY());
                tag.putInt("z", at.getZ());
                entity.loadWithComponents(tag, level.registryAccess());
                entity.setChanged();
            }
        }
        // La arena y la grava siguen cayendo por su cuenta.
        level.scheduleTick(at, state.getBlock(), 2);
        return true;
    }

    // ---------------------------------------------------------------- datos

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(RESTING, false);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        List<Piece> list = new ArrayList<>();
        ListTag blocks = tag.getList("bloques", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(blocks.size(), 256); i++) {
            CompoundTag b = blocks.getCompound(i);
            BlockState state = NbtUtils.readBlockState(level().holderLookup(Registries.BLOCK), b.getCompound("estado"));
            if (!state.isAir()) list.add(new Piece(BlockPos.of(b.getLong("sitio")), state, b.contains("datos") ? b.getCompound("datos") : null));
        }
        if (list.isEmpty()) list.add(new Piece(BlockPos.ZERO, Blocks.OAK_PLANKS.defaultBlockState(), null));
        setPieces(list);
        if (tag.contains("densidad")) density = tag.getFloat("densidad");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        ListTag blocks = new ListTag();
        for (Piece p : pieces) {
            CompoundTag b = new CompoundTag();
            b.putLong("sitio", p.offset.asLong());
            b.put("estado", NbtUtils.writeBlockState(p.state));
            if (p.data != null) b.put("datos", p.data);
            blocks.add(b);
        }
        tag.put("bloques", blocks);
        tag.putFloat("densidad", density);
    }

    @Override
    public void writeSpawnData(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(pieces.size());
        for (Piece p : pieces) {
            buf.writeBlockPos(p.offset);
            buf.writeVarInt(Block.getId(p.state));
        }
        for (float f : new float[]{turn.x, turn.y, turn.z, turn.w, axis.x, axis.y, axis.z, spin, density}) buf.writeFloat(f);
    }

    @Override
    public void readSpawnData(RegistryFriendlyByteBuf buf) {
        int n = Math.min(256, buf.readVarInt());
        List<Piece> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) list.add(new Piece(buf.readBlockPos(), Block.stateById(buf.readVarInt()), null));
        setPieces(list);
        turn.set(buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat());
        axis.set(buf.readFloat(), buf.readFloat(), buf.readFloat());
        spin = buf.readFloat();
        density = buf.readFloat();
        ghost = 8;
        shown.set(turn);
        shownBefore.set(turn);
    }

    @Override
    public boolean hurt(net.minecraft.world.damagesource.DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    /** Nombre legible del bloque principal, para las pruebas. */
    public String describe() {
        return pieces.size() + " x " + BuiltInRegistries.BLOCK.getKey(pieces.getFirst().state.getBlock()).getPath();
    }
}
