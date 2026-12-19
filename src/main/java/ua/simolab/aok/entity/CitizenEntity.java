package ua.simolab.aok.entity;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import ua.simolab.aok.AgeOfKingdoms;
import ua.simolab.aok.culture.Culture;
import ua.simolab.aok.network.Net;
import ua.simolab.aok.world.CitizenData;
import ua.simolab.aok.registry.ModContent;
import ua.simolab.aok.world.Settlement;

/** Фігура жителя. Не зберігається: запис живе в поселенні, тому дублювання неможливе. */
public final class CitizenEntity extends PathfinderMob {
    private static final Map<UUID, CitizenEntity> LIVE = new HashMap<>();
    private static final EntityDataAccessor<Integer> CULTURE = SynchedEntityData.defineId(CitizenEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> SKIN = SynchedEntityData.defineId(CitizenEntity.class, EntityDataSerializers.INT);
    /** Герб, у кольорах якого ходить варта й дружина (у захопленому місті — нового володаря). */
    private static final EntityDataAccessor<Integer> ARMS = SynchedEntityData.defineId(CitizenEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> JOB = SynchedEntityData.defineId(CitizenEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> CHILD = SynchedEntityData.defineId(CitizenEntity.class, EntityDataSerializers.BOOLEAN);

    public Settlement settlement;
    public CitizenData data;
    private int speech;
    private int talkIn = 20 + (int) (Math.random() * 60);
    private CitizenEntity replyTo;
    private Component reply;
    private int replyIn;
    private Player greeting;
    private int greetLook;
    private final Map<UUID, Integer> greeted = new HashMap<>();

    public CitizenEntity(EntityType<? extends CitizenEntity> type, Level level) {
        super(type, level);
        getNavigation().setCanOpenDoors(true);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.MOVEMENT_SPEED, 0.28).add(Attributes.ATTACK_DAMAGE, 2)
                .add(Attributes.FOLLOW_RANGE, 48).add(Attributes.ARMOR, 0);
    }

    public static boolean isLive(UUID id) {
        CitizenEntity e = LIVE.get(id);
        return e != null && !e.isRemoved();
    }

    public static CitizenEntity live(UUID id) { return isLive(id) ? LIVE.get(id) : null; }

    public static void clearLive() { LIVE.clear(); }

    public void bind(Settlement s, CitizenData d) {
        settlement = s;
        data = d;
        entityData.set(CULTURE, s.culture.ordinal());
        entityData.set(ARMS, s.arms().ordinal());
        entityData.set(SKIN, d.skin);
        nameTag();
        refreshJob();
        LIVE.put(d.id, this);
    }

    /** Звичайно ім'я ховається; полководця ж видно здалеку: золоте «★ Ім'я — полководець». */
    private void nameTag() {
        var q = settlement.commanderOf(data.id);
        if (q != null) {
            setCustomName(Component.literal("★ " + data.res.name + " — ").append(Component.translatable("msg." + AgeOfKingdoms.ID + ".commander_tag")).withStyle(net.minecraft.ChatFormatting.GOLD));
            setCustomNameVisible(true);
        } else {
            setCustomName(Component.literal(data.res.name));
            setCustomNameVisible(false);
        }
    }

    private String gearKey = "";

    private void refreshJob() {
        String job = data.res.profession.id();
        String key = job + data.rank() + data.armed + data.armored + data.child() + settlement.arms();
        if (key.equals(gearKey)) return;
        gearKey = key;
        entityData.set(JOB, job);
        entityData.set(CHILD, data.child());
        boolean guard = job.equals("guard"), warrior = data.warrior();
        int rank = data.rank();
        ItemStack hand = warrior ? new ItemStack(archer() ? ModContent.LONGBOW.get() : data.armed ? ModContent.WEAPONS.get(settlement.arms()).get() : Items.STONE_AXE) : new ItemStack(tool(job));
        setItemSlot(EquipmentSlot.MAINHAND, hand);
        double hp = warrior ? 30 + 6 * rank : guard ? 40 : data.child() ? 12 : 20;
        double armor = warrior ? (data.armored ? 10 : 4) + rank : guard ? 10 : 0;
        double dmg = warrior ? (data.armed ? 6 : 3) * settlement.culture.factor("melee") * (1 + 0.15 * (rank - 1)) : guard ? 4 * settlement.culture.factor("melee") : 2;
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(hp);
        getAttribute(Attributes.ARMOR).setBaseValue(armor);
        getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(dmg);
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(warrior ? 0.31 : data.child() ? 0.32 : 0.28);
        setHealth(getMaxHealth());
    }

    private boolean atWarWith(Player p) {
        if (p.isCreative() || p.isSpectator() || !(level() instanceof ServerLevel sl)) return false;
        var w = ua.simolab.aok.world.WorldState.get(sl.getServer());
        return w.diplomacy.status(ua.simolab.aok.world.Diplomacy.realm(w, p), settlement.culture) == ua.simolab.aok.world.Diplomacy.Status.WAR;
    }

    /** Великий стрій не штовхається: зіткнення сотень істот коштують найбільше. */
    @Override protected void pushEntities() {
        if (!isWarrior()) super.pushEntities();
    }

    /** Англійська дружина наполовину складається з лучників із довгими луками. */
    public boolean archer() { return data != null && data.warrior() && settlement.arms() == Culture.ENGLISH && (data.id.hashCode() & 1) == 0; }

    public boolean isWarrior() { return job().equals("warrior"); }

    /** Знаряддя, при якому воїн у розрахунку (лише на сервері). */
    public SiegeEntity crewOf;

    public UUID uuidKey() { return data == null ? null : data.id; }

    public boolean isChildCitizen() { return entityData.get(CHILD); }

    /** Чи вороги: дружина в набігу та захисники поселення, на яке набіг. */
    public static boolean hostile(CitizenEntity a, CitizenEntity b) {
        if (a.settlement == null || b.settlement == null || a.settlement == b.settlement || !b.isGuard()) return false;
        boolean aRaids = a.isWarrior() && a.settlement.army.mode == ua.simolab.aok.world.Army.Mode.RAID && b.settlement.id.equals(a.settlement.army.target);
        boolean bRaids = b.isWarrior() && b.settlement.army.mode == ua.simolab.aok.world.Army.Mode.RAID && a.settlement.id.equals(b.settlement.army.target);
        return aRaids || bRaids;
    }

    private int shootIn;

    private void shoot(LivingEntity t) {
        net.minecraft.world.entity.projectile.Arrow arrow = new net.minecraft.world.entity.projectile.Arrow(level(), this, new ItemStack(Items.ARROW), getMainHandItem());
        double dx = t.getX() - getX(), dy = t.getY(0.33) - arrow.getY(), dz = t.getZ() - getZ();
        arrow.shoot(dx, dy + Math.sqrt(dx * dx + dz * dz) * 0.2, dz, 1.8f, 6f);
        arrow.setBaseDamage(2.5 + data.rank() * 0.5);
        arrow.pickup = net.minecraft.world.entity.projectile.AbstractArrow.Pickup.DISALLOWED;
        level().addFreshEntity(arrow);
        playSound(net.minecraft.sounds.SoundEvents.ARROW_SHOOT, 1f, 1f / (getRandom().nextFloat() * 0.4f + 0.8f));
        swing(net.minecraft.world.InteractionHand.MAIN_HAND);
    }


    private Item tool(String job) {
        return switch (job) {
            case "farmer" -> Items.IRON_HOE;
            case "lumberjack" -> Items.IRON_AXE;
            case "miner" -> Items.IRON_PICKAXE;
            case "builder" -> Items.IRON_SHOVEL;
            case "baker" -> Items.BREAD;
            case "blacksmith" -> Items.IRON_INGOT;
            case "trader" -> Items.PAPER;
            case "guard" -> settlement.arms() == Culture.NORD ? Items.IRON_AXE : Items.IRON_SWORD;
            default -> Items.AIR;
        };
    }

    public Culture culture() { return Culture.values()[Math.floorMod(entityData.get(CULTURE), 4)]; }

    public Culture arms() { return Culture.values()[Math.floorMod(entityData.get(ARMS), 4)]; }

    public int skin() { return Math.floorMod(entityData.get(SKIN), 4); }

    public String job() { return entityData.get(JOB); }

    /** Озброєний: варта або дружина. Не тікає, б'ється. */
    public boolean isGuard() { String j = job(); return j.equals("guard") || j.equals("warrior"); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(CULTURE, 0);
        b.define(SKIN, 0);
        b.define(ARMS, 0);
        b.define(JOB, "");
        b.define(CHILD, false);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, true));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.15, true) {
            @Override public boolean canUse() { return isGuard() && !archer() && super.canUse(); }
            @Override public boolean canContinueToUse() { return isGuard() && !archer() && super.canContinueToUse(); }
        });
        goalSelector.addGoal(3, new FleeGoal(this));
        goalSelector.addGoal(5, new LifeGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this) {
            @Override public boolean canUse() { return isGuard() && super.canUse(); }
        });
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, CitizenEntity.class, 10, true, false, (target, level) -> target instanceof CitizenEntity o && hostile(this, o)) {
            @Override public boolean canUse() { return isGuard() && super.canUse(); }
        });
        // Варта й дружина держави б'ють гравця, з яким держава воює.
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false, (target, level) -> target instanceof Player pl && atWarWith(pl)) {
            @Override public boolean canUse() { return isGuard() && settlement != null && ua.simolab.aok.world.States.CROWN.equals(settlement.owner) && super.canUse(); }
        });
        // На монстра йдуть лише ті, чия ділянка поруч, і не більше трьох: решта тримає свої пости.
        targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Monster.class, 10, true, false, (target, level) -> mine(target)) {
            @Override public boolean canUse() { return isGuard() && super.canUse(); }
        });
    }

    /** Пост вартового (ставить LifeGoal); від нього рахується ділянка, яку він боронить. */
    public BlockPos guardPost;

    private boolean mine(net.minecraft.world.entity.LivingEntity target) {
        BlockPos home = guardPost != null ? guardPost : blockPosition();
        if (target.blockPosition().distSqr(home) > 18 * 18) return false;
        int busy = level().getEntitiesOfClass(CitizenEntity.class, target.getBoundingBox().inflate(24), o -> o != this && o.getTarget() == target).size();
        return busy < 3;
    }

    /** Особистий зсув розпорядку дня, щоб жителі не рухалися натовпом. */
    public long shift() { return data == null ? 0 : Math.floorMod(data.id.getLeastSignificantBits(), 1400L); }

    /** Фраза над головою на кілька секунд. */
    public void say(Component text) {
        if (data == null) return;
        setCustomName(Component.literal(data.res.name + ": ").withStyle(net.minecraft.ChatFormatting.GRAY).append(text.copy().withStyle(net.minecraft.ChatFormatting.WHITE)));
        setCustomNameVisible(true);
        speech = 90;
    }

    void scream() { if (getRandom().nextInt(2) == 0) say(Talk.danger(getRandom())); }

    /** Розмови між жителями та вітання господаря. Викликається щотіку з розпорядку. */
    void chatter(boolean working) {
        if (replyTo != null && --replyIn <= 0) {
            if (replyTo.isAlive()) {
                replyTo.say(reply);
                replyTo.getLookControl().setLookAt(this);
            }
            replyTo = null;
        }
        if (tickCount % 20 != 0 || isSleeping()) return;
        greet();
        if (--talkIn > 0 || speech > 0) return;
        talkIn = 10 + getRandom().nextInt(20);
        List<CitizenEntity> near = level().getEntitiesOfClass(CitizenEntity.class, getBoundingBox().inflate(4, 2, 4),
                o -> o != this && o.settlement == settlement && !o.isSleeping() && o.speech == 0);
        if (near.isEmpty()) {
            if (working && getRandom().nextInt(3) == 0) say(Talk.job(this));
            return;
        }
        CitizenEntity o = near.get(getRandom().nextInt(near.size()));
        say(Talk.topic(this));
        replyTo = o;
        reply = Talk.reply(getRandom());
        replyIn = 45;
        o.talkIn = Math.max(o.talkIn, 20);
    }

    private void greet() {
        for (Player p : level().players()) {
            if (!(p instanceof ServerPlayer sp) || !settlement.isMember(sp) || p.isSpectator() || distanceToSqr(p) > (isGuard() ? 49 : 16)) continue;
            Integer last = greeted.get(p.getUUID());
            if (last != null && tickCount - last < 3600) continue;
            if (!isGuard() && getRandom().nextInt(3) != 0) {
                greeted.put(p.getUUID(), tickCount);
                continue;
            }
            greeted.put(p.getUUID(), tickCount);
            greeting = p;
            greetLook = 60;
            say(Talk.greet(this));
            return;
        }
    }

    @Override protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        if (data == null || settlement == null || LIVE.get(data.id) != this || settlement.citizen(data.id) != data) {
            discard();
            return;
        }
        LivingEntity tgt = getTarget();
        if (archer() && tgt != null && tgt.isAlive()) {
            double d = distanceToSqr(tgt);
            getLookControl().setLookAt(tgt, 30, 30);
            if (d < 144 && hasLineOfSight(tgt)) getNavigation().stop();
            else if (tickCount % 10 == 0) getNavigation().moveTo(tgt, 1.1);
            if (--shootIn <= 0 && d < 400 && hasLineOfSight(tgt)) {
                shoot(tgt);
                shootIn = Math.max(18, 34 - 3 * data.rank());
            }
        }
        if (speech > 0 && --speech == 0) nameTag();
        if (greetLook > 0 && greeting != null) {
            // Вартовий зупиняється й дивиться на господаря, поки вітається.
            greetLook--;
            getLookControl().setLookAt(greeting, 30, 30);
            if (isGuard() && getTarget() == null) getNavigation().stop();
        }
        if (tickCount % 20 == 0) {
            refreshJob();
            data.last = blockPosition();
            if (tickCount % 200 == 0 && getHealth() < getMaxHealth() && data.res.hungryDays == 0) heal(2);
        }
    }

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (player instanceof ServerPlayer p && data != null) {
            if (data.res.profession.id().equals("trader")) Net.open(p, settlement);
            else p.displayClientMessage(Component.literal(data.res.name + ", ").append(Component.translatable("profession." + AgeOfKingdoms.ID + "." + data.res.profession.id())), true);
        }
        return InteractionResult.SUCCESS;
    }

    @Override public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        // Стіну могли звести просто на жителеві: він виходить назовні, а не гине.
        if (source.is(DamageTypes.IN_WALL) && settlement != null) {
            if (isSleeping()) return false;
            // Застряг у блоці: піднімаємо на поверхню тут же, а вдома — до входу ратуші.
            boolean home = blockPosition().closerThan(settlement.center, Settlement.RADIUS);
            BlockPos out = home ? Settlement.surface(level, settlement.buildings.getFirst().entrance())
                    : level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, blockPosition());
            getNavigation().stop();
            teleportTo(out.getX() + 0.5, out.getY(), out.getZ() + 0.5);
            return false;
        }
        if (isSleeping()) stopSleeping();
        return super.hurtServer(level, source, amount);
    }

    @Override public void die(DamageSource source) {
        super.die(source);
        if (level() instanceof ServerLevel l && data != null && settlement.citizen(data.id) == data) {
            settlement.died(l, data);
            LIVE.remove(data.id);
        }
    }

    @Override public boolean removeWhenFarAway(double distance) { return false; }

    @Override protected SoundEvent getHurtSound(DamageSource s) { return SoundEvents.PLAYER_HURT; }

    @Override protected SoundEvent getDeathSound() { return SoundEvents.PLAYER_DEATH; }

    @Override protected void dropCustomDeathLoot(ServerLevel level, DamageSource s, boolean byPlayer) {}
}
