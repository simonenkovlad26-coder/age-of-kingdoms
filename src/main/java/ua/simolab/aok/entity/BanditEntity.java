package ua.simolab.aok.entity;

import java.util.EnumSet;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import ua.simolab.aok.AgeOfKingdoms;
import ua.simolab.aok.core.economy.Money;
import ua.simolab.aok.registry.ModContent;
import ua.simolab.aok.world.Settlement;
import ua.simolab.aok.world.WorldState;

/** Розбійник б'ється з вартою та гравцями, мирних не чіпає: іде до ратуші, краде зі скарбниці й тікає. Убитий повертає вкрадене монетами. */
public final class BanditEntity extends Monster {
    private UUID goalSettlement;
    private long loot;

    public BanditEntity(EntityType<? extends BanditEntity> type, Level level) {
        super(type, level);
        getNavigation().setCanOpenDoors(true);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 24).add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.ATTACK_DAMAGE, 3).add(Attributes.FOLLOW_RANGE, 40);
    }

    public void raid(Settlement s) {
        goalSettlement = s.id;
        setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(random.nextBoolean() ? Items.STONE_SWORD : Items.STONE_AXE));
        setDropChance(EquipmentSlot.MAINHAND, 0);
        setPersistenceRequired();
    }

    /** Міцніші розбійники для хвиль набігу; атаман — у залізі, з великим запасом здоров'я. */
    public void harden(int power, boolean chief) {
        double hp = chief ? 90 + power * 10 : 26 + power * 4;
        getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(hp);
        setHealth((float) hp);
        getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE).setBaseValue(chief ? 9 : 3 + power * 0.6);
        getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR).setBaseValue(chief ? 12 : Math.min(10, power * 1.5));
        if (chief || random.nextInt(3) == 0) setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(chief ? Items.IRON_AXE : Items.IRON_SWORD));
        if (chief) {
            setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            setCustomName(net.minecraft.network.chat.Component.translatable("msg." + ua.simolab.aok.AgeOfKingdoms.ID + ".bandit_chief").withStyle(net.minecraft.ChatFormatting.DARK_RED));
            setCustomNameVisible(true);
        } else if (random.nextInt(2) == 0) setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
        for (EquipmentSlot sl : EquipmentSlot.values()) setDropChance(sl, 0);
    }

    private Settlement target() { return goalSettlement != null && level() instanceof ServerLevel l ? WorldState.get(l.getServer()).byId(goalSettlement) : null; }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, false));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.1, false));
        goalSelector.addGoal(4, new Steal());
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
        targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, CitizenEntity.class, 10, true, false, (t, l) -> t instanceof CitizenEntity c && c.isGuard()));
    }

    @Override protected boolean shouldDropLoot(ServerLevel level) { return true; }

    @Override protected void dropCustomDeathLoot(ServerLevel level, DamageSource s, boolean byPlayer) {
        long sum = loot + 5 + random.nextInt(10);
        spawnAtLocation(level, new ItemStack(ModContent.SILVER_COIN.get(), (int) Math.min(64, sum / Money.SILVER)));
        if (sum % Money.SILVER > 0) spawnAtLocation(level, new ItemStack(ModContent.COPPER_COIN.get(), (int) (sum % Money.SILVER)));
    }

    @Override protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        if (goalSettlement != null) out.putString("settlement", goalSettlement.toString());
        out.putLong("loot", loot);
    }

    @Override protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        in.getString("settlement").ifPresent(s -> goalSettlement = UUID.fromString(s));
        loot = in.getLongOr("loot", 0);
    }

    @Override protected SoundEvent getHurtSound(DamageSource s) { return SoundEvents.PILLAGER_HURT; }

    @Override protected SoundEvent getDeathSound() { return SoundEvents.PILLAGER_DEATH; }

    private final class Steal extends Goal {
        private int time;

        Steal() { setFlags(EnumSet.of(Flag.MOVE)); }

        @Override public boolean canUse() { return target() != null; }

        @Override public void tick() {
            Settlement s = target();
            if (s == null || ++time % 10 != 0) return;
            if (loot > 0) {
                BlockPos out = s.center.offset(blockPosition().subtract(s.center).multiply(3));
                if (!blockPosition().closerThan(s.center, 70) && level().getNearestPlayer(BanditEntity.this, 24) == null) discard();
                else getNavigation().moveTo(out.getX(), Settlement.surface((ServerLevel) level(), out).getY(), out.getZ(), 1.15);
                return;
            }
            BlockPos hall = s.buildings.getFirst().center();
            if (blockPosition().closerThan(hall, 4)) {
                loot = Math.min(s.economy.treasury, 30 + random.nextInt(60));
                s.economy.treasury -= loot;
                if (loot > 0) s.tell((ServerLevel) level(), Component.translatable("msg." + AgeOfKingdoms.ID + ".stolen", Money.format(loot)));
                else loot = 1;
            } else getNavigation().moveTo(hall.getX() + 0.5, hall.getY(), hall.getZ() + 0.5, 1.0);
        }

        @Override public boolean requiresUpdateEveryTick() { return true; }
    }
}
