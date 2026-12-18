package ua.simolab.aok.entity;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import ua.simolab.aok.culture.Culture;
import ua.simolab.aok.registry.ModContent;

/**
 * Корабель культури з її гербом на вітрилі. Керує гравець на кормі (W/S уперед і назад, A/D кермо),
 * решта місць для дружини. На суші стоїть, на воді тримається на поверхні.
 */
public final class ShipEntity extends Mob {
    private static final EntityDataAccessor<String> CULTURE = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.STRING);
    private UUID owner;

    public ShipEntity(EntityType<? extends ShipEntity> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 120).add(Attributes.ARMOR, 6).add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.KNOCKBACK_RESISTANCE, 1);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(CULTURE, Culture.NORD.id);
    }

    public Culture culture() { return Culture.byId(entityData.get(CULTURE)); }

    public void setup(Culture c, UUID owner) {
        entityData.set(CULTURE, c.id);
        this.owner = owner;
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(speed(c));
    }

    /** Довгий корабель норд найшвидший, ког англійців повільний, але вміщує більше. */
    public static double speed(Culture c) {
        return switch (c) { case NORD -> 0.42; case ENGLISH -> 0.3; case ROMAN -> 0.36; case JAPANESE -> 0.34; };
    }

    public int seats() {
        return switch (culture()) { case NORD -> 14; case ENGLISH -> 18; case ROMAN -> 16; case JAPANESE -> 14; };
    }

    public boolean free() { return getPassengers().size() < seats(); }

    @Override protected boolean canAddPassenger(Entity e) { return free(); }

    @Override public LivingEntity getControllingPassenger() {
        return getFirstPassenger() instanceof Player p ? p : null;
    }

    /** Кермовий на кормі, решта рядами по двоє вздовж палуби. */
    @Override protected void positionRider(Entity passenger, Entity.MoveFunction move) {
        int i = getPassengers().indexOf(passenger);
        double forward, side;
        if (i <= 0) {
            forward = -3.6;
            side = 0;
        } else {
            int row = (i - 1) / 2;
            forward = 3.2 - row * 0.9;
            side = (i % 2 == 0 ? 0.7 : -0.7);
        }
        float yaw = getYRot() * Mth.DEG_TO_RAD;
        double fx = -Mth.sin(yaw), fz = Mth.cos(yaw);
        move.accept(passenger, getX() + fx * forward + fz * side, getY() + 0.45, getZ() + fz * forward - fx * side);
    }

    @Override protected void tickRidden(Player p, Vec3 input) {
        super.tickRidden(p, input);
        if (isInWater()) setYRot(getYRot() - p.xxa * 3f);
        yBodyRot = yHeadRot = getYRot();
        setRot(getYRot(), 0);
    }

    @Override protected Vec3 getRiddenInput(Player p, Vec3 input) {
        return new Vec3(0, 0, p.zza > 0 ? 1 : p.zza < 0 ? -0.35 : 0);
    }

    @Override protected float getRiddenSpeed(Player p) { return (float) getAttributeValue(Attributes.MOVEMENT_SPEED); }

    /** На воді корабель пливе за своїм носом і тримається поверхні; на суші падає й стоїть. */
    @Override public void travel(Vec3 input) {
        if (!isInWater()) {
            super.travel(Vec3.ZERO);
            return;
        }
        float yaw = getYRot() * Mth.DEG_TO_RAD;
        double target = input.z * getSpeed();
        Vec3 v = getDeltaMovement();
        double hx = Mth.lerp(0.06, v.x, -Mth.sin(yaw) * target), hz = Mth.lerp(0.06, v.z, Mth.cos(yaw) * target);
        BlockPos p = BlockPos.containing(getX(), getY() + 0.3, getZ());
        for (int k = 0; k < 4 && !level().getFluidState(p.above()).isEmpty(); k++) p = p.above();
        double surface = level().getFluidState(p).isEmpty() ? getY() : p.getY() + level().getFluidState(p).getHeight(level(), p);
        double vy = Mth.clamp((surface - 0.45 - getY()) * 0.3, -0.15, 0.15);
        move(MoverType.SELF, new Vec3(hx, vy, hz));
        setDeltaMovement(hx * (horizontalCollision ? 0.2 : 1), 0, hz * (horizontalCollision ? 0.2 : 1));
    }

    @Override public void tick() {
        super.tick();
        yBodyRot = yHeadRot = getYRot();
    }

    @Override public boolean canBreatheUnderwater() { return true; }

    @Override public boolean isPushable() { return false; }

    @Override public boolean removeWhenFarAway(double d) { return false; }

    @Override protected InteractionResult mobInteract(Player p, InteractionHand hand) {
        if (level().isClientSide()) return InteractionResult.SUCCESS;
        if (p.isShiftKeyDown()) {
            // Власник із Shift забирає порожній корабель назад у вигляді предмета.
            if (getPassengers().isEmpty() && (owner == null || owner.equals(p.getUUID()))) {
                ItemStack item = new ItemStack(ModContent.SHIPS.get(culture()).get());
                if (!p.getInventory().add(item)) p.drop(item, false);
                discard();
            }
            return InteractionResult.SUCCESS;
        }
        if (free()) p.startRiding(this);
        return InteractionResult.SUCCESS;
    }

    @Override public boolean hurtServer(ServerLevel level, DamageSource src, float amount) {
        // Свої пасажири корабель не б'ють.
        if (src.getEntity() != null && hasPassenger(src.getEntity())) return false;
        return super.hurtServer(level, src, amount);
    }

    @Override protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        out.putString("aok_culture", entityData.get(CULTURE));
        if (owner != null) out.putString("aok_owner", owner.toString());
    }

    @Override protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        entityData.set(CULTURE, in.getStringOr("aok_culture", Culture.NORD.id));
        in.getString("aok_owner").ifPresent(s -> owner = UUID.fromString(s));
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(speed(culture()));
    }
}
