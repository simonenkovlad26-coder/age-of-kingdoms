package ua.simolab.aok.entity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import ua.simolab.aok.AgeOfKingdoms;
import ua.simolab.aok.culture.Culture;
import ua.simolab.aok.registry.ModContent;
import ua.simolab.aok.world.Army;
import ua.simolab.aok.world.Building;
import ua.simolab.aok.world.BuildingType;
import ua.simolab.aok.world.Diplomacy;
import ua.simolab.aok.world.Settlement;
import ua.simolab.aok.world.States;
import ua.simolab.aok.world.Walls;
import ua.simolab.aok.world.WorldState;

/**
 * Облогове знаряддя поселення: таран, катапульта або требушет.
 * Без розрахунку (воїнів біля нього) не рушає й не стріляє; загиблого з розрахунку одразу заміняє інший вільний воїн.
 * Їде за дружиною або за гравцем, що його веде; само обирає цілі: ворожу варту, мур і будівлі міста, з яким війна чи набіг.
 */
public final class SiegeEntity extends PathfinderMob {
    public enum Kind {
        RAM(4, 0, 160, 120), CATAPULT(3, 42, 110, 90), TREBUCHET(4, 72, 150, 110);

        public final int crew, range, reload, health;

        Kind(int crew, int range, int reload, int health) {
            this.crew = crew;
            this.range = range;
            this.reload = reload;
            this.health = health;
        }

        public String id() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    public enum Order { FOLLOW, HOLD, HOME }

    private static final EntityDataAccessor<String> CULTURE = SynchedEntityData.defineId(SiegeEntity.class, EntityDataSerializers.STRING);
    /** Тіків від останнього пострілу/удару — для анімації важеля й тарана. */
    private static final EntityDataAccessor<Integer> SHOT = SynchedEntityData.defineId(SiegeEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> CREW = SynchedEntityData.defineId(SiegeEntity.class, EntityDataSerializers.INT);

    /** Воїни, що вже стоять при якомусь знарядді (щоб один не служив двом). */
    private static final Set<UUID> BUSY = new HashSet<>();

    public UUID home, leader;
    public Order order = Order.HOME;
    public final List<UUID> crew = new ArrayList<>();
    private int reloadIn = 60, shotAgo = 1000;

    public SiegeEntity(EntityType<? extends SiegeEntity> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    public Kind kind() {
        EntityType<?> t = getType();
        return t == ModContent.RAM.get() ? Kind.RAM : t == ModContent.TREBUCHET.get() ? Kind.TREBUCHET : Kind.CATAPULT;
    }

    public static AttributeSupplier.Builder createAttributes(int health) {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, health).add(Attributes.ARMOR, 8).add(Attributes.MOVEMENT_SPEED, 0.16)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.FOLLOW_RANGE, 64);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(CULTURE, Culture.NORD.id);
        b.define(SHOT, 1000);
        b.define(CREW, 0);
    }

    public Culture culture() { return Culture.byId(entityData.get(CULTURE)); }

    public int shotAgo() { return entityData.get(SHOT); }

    public int crewNow() { return entityData.get(CREW); }

    public void setup(Settlement s) {
        home = s.id;
        entityData.set(CULTURE, s.culture.id);
        setHealth(getMaxHealth());
    }

    private Settlement settlement() {
        return level() instanceof ServerLevel sl && home != null ? WorldState.get(sl.getServer()).byId(home) : null;
    }

    @Override public boolean isPushable() { return false; }

    @Override public boolean removeWhenFarAway(double d) { return false; }


    /** Місце воїна розрахунку біля знаряддя: з боків і ззаду. */
    public Vec3 crewSlot(int i) {
        float yaw = getYRot() * Mth.DEG_TO_RAD;
        double fx = -Mth.sin(yaw), fz = Mth.cos(yaw);
        double side = (i % 2 == 0 ? 1 : -1) * (getBbWidth() / 2 + 0.9), back = -0.6 - (i / 2) * 1.4;
        if (kind() == Kind.RAM) back = 1.2 - (i / 2) * 2.0;
        return new Vec3(getX() + fx * back + fz * side, getY(), getZ() + fz * back - fx * side);
    }

    public int crewIndex(UUID id) { return crew.indexOf(id); }

    @Override protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        Settlement s = settlement();
        if (s == null) return;
        if (shotAgo < 1000) shotAgo++;
        if (tickCount % 5 == 0) entityData.set(SHOT, shotAgo);
        if (tickCount % 20 == 0) refillCrew(s);
        // Опинилось на даху чи стіні (зіштовхнули, чи впало з пагорба) — з'їжджає на землю поруч.
        if (tickCount % 100 == 0 && onGround()) {
            BlockState under = level.getBlockState(blockPosition().below());
            if (under.is(net.minecraft.tags.BlockTags.STAIRS) || under.is(net.minecraft.tags.BlockTags.SLABS) || under.is(net.minecraft.tags.BlockTags.PLANKS) || under.is(net.minecraft.tags.BlockTags.LOGS)) {
                BlockPos g = ground(level, blockPosition().offset(getRandom().nextInt(9) - 4, 0, getRandom().nextInt(9) - 4));
                if (Math.abs(g.getY() - getY()) > 2) teleportTo(g.getX() + 0.5, g.getY(), g.getZ() + 0.5);
            }
        }
        int ready = crew.size();
        entityData.set(CREW, ready);
        boolean manned = ready * 2 >= kind().crew;
        if (!manned) {
            getNavigation().stop();
            return;
        }
        // Куди їхати: за ватажком, на місце, або до казарми.
        BlockPos goal = goal(level, s);
        Settlement enemy = enemyNear(level, s);
        if (enemy != null && kind() != Kind.RAM) {
            BlockPos hall = enemy.buildings.getFirst().center();
            double d = Math.sqrt(blockPosition().distSqr(hall));
            // Стає на відстань пострілу, далі не лізе під стіни.
            if (d < kind().range - 6) goal = null;
        }
        if (enemy != null && kind() == Kind.RAM) goal = ramGoal(enemy);
        speedFactor = ready >= kind().crew ? 1.0 : 0.6;
        if (goal != null && tickCount % 20 == 0) {
            if (blockPosition().distSqr(goal) > 16) getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, speedFactor);
            else getNavigation().stop();
        }
        if (--reloadIn > 0) return;
        if (kind() == Kind.RAM) ram(level, s);
        else fire(level, s, enemy);
    }

    private double speedFactor = 1;

    private BlockPos goal(ServerLevel level, Settlement s) {
        if (order == Order.FOLLOW && leader != null) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(leader);
            if (p != null && p.level() == level) {
                if (distanceToSqr(p) < 10 * 10) return null;
                return p.blockPosition();
            }
        }
        if (order == Order.HOLD) return null;
        // Дружина в поході — знаряддя за нею.
        if (s.army.mode != Army.Mode.HOME && s.army.player != null) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(s.army.player);
            if (p != null && p.level() == level && distanceToSqr(p) > 12 * 12) return p.blockPosition();
            return null;
        }
        BlockPos spot = parking(s);
        return spot;
    }

    /** Місце в осадному дворі (за номером знаряддя); без двору — біля казарми, на землі. */
    public int slot;

    public BlockPos parking(Settlement s) {
        Building yard = s.buildings.stream().filter(x -> x.type == BuildingType.SIEGE_YARD && x.done()).findFirst().orElse(null);
        if (yard != null) {
            List<BlockPos> spots = yard.toWorld(yard.print().work);
            if (!spots.isEmpty()) return spots.get(Math.floorMod(slot, spots.size()));
        }
        Building b = s.buildings.stream().filter(x -> x.type == BuildingType.BARRACKS && x.done()).findFirst().orElse(s.buildings.getFirst());
        return ground((ServerLevel) level(), b.entrance().relative(b.front, 8).relative(b.front.getClockWise(), slot * 4 - 4));
    }

    /** Земля під ногами, а не дах: спускаємось крізь будівлі до першої трави/землі/каменю під відкритим небом. */
    public static BlockPos ground(ServerLevel level, BlockPos at) {
        BlockPos p = Settlement.surface(level, at);
        for (int i = 0; i < 24; i++) {
            BlockState below = level.getBlockState(p.below());
            boolean natural = below.is(net.minecraft.tags.BlockTags.DIRT) || below.is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK)
                    || below.is(net.minecraft.world.level.block.Blocks.DIRT_PATH) || below.is(net.minecraft.world.level.block.Blocks.GRAVEL) || below.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD)
                    || below.is(net.minecraft.world.level.block.Blocks.SAND) || below.is(net.minecraft.world.level.block.Blocks.COBBLESTONE);
            if (natural) return p;
            p = p.below();
        }
        return Settlement.surface(level, at);
    }

    /** Ворог поруч: місто, на яке набіг, або місто держави, з якою війна. */
    private Settlement enemyNear(ServerLevel level, Settlement s) {
        WorldState w = WorldState.get(level.getServer());
        Settlement best = null;
        double bd = Double.MAX_VALUE;
        for (Settlement e : w.settlements) {
            if (e == s || e.owner.equals(s.owner)) continue;
            boolean raid = s.army.mode == Army.Mode.RAID && e.id.equals(s.army.target);
            boolean war = States.CROWN.equals(e.owner) && w.diplomacy.status(s.owner, e.culture) == Diplomacy.Status.WAR;
            if (!raid && !war) continue;
            double d = blockPosition().distSqr(e.buildings.getFirst().center());
            if (d < bd && d < (double) (kind().range + 90) * (kind().range + 90)) {
                bd = d;
                best = e;
            }
        }
        return best;
    }

    private boolean foe(LivingEntity l, Settlement s, Settlement enemy) {
        if (!l.isAlive()) return false;
        if (l instanceof BanditEntity || l instanceof Monster) return true;
        return enemy != null && l instanceof CitizenEntity c && c.settlement == enemy && c.isGuard();
    }

    private void fire(ServerLevel level, Settlement s, Settlement enemy) {
        Vec3 aim = null;
        double r = kind().range;
        LivingEntity t = null;
        double best = r * r;
        for (LivingEntity l : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(r, 24, r), l -> foe(l, s, enemy))) {
            double d = distanceToSqr(l);
            // Не стріляє впритул: каменем по своїх не можна.
            if (d < 10 * 10 || d > best) continue;
            if (!level.getEntitiesOfClass(CitizenEntity.class, l.getBoundingBox().inflate(4), c -> c.settlement == s).isEmpty()) continue;
            best = d;
            t = l;
        }
        if (t != null) aim = t.position();
        else if (enemy != null) {
            // Варти в межах пострілу немає — б'є по муру або будівлях ворожого міста.
            List<BlockPos> spots = new ArrayList<>();
            Building wall = Walls.current(enemy);
            for (Building b : enemy.buildings) {
                if (b == wall) continue;
                BlockPos c = b.center();
                if (distanceToSqr(Vec3.atCenterOf(c)) < r * r && distanceToSqr(Vec3.atCenterOf(c)) > 15 * 15) spots.add(c.above(3));
            }
            if (wall != null && wall.done()) {
                BlockPos hall = enemy.buildings.getFirst().center();
                Vec3 dir = Vec3.atCenterOf(hall).subtract(position()).normalize();
                BlockPos w = BlockPos.containing(hall.getX() - dir.x * wall.wallRadius, hall.getY() + 3, hall.getZ() - dir.z * wall.wallRadius);
                if (distanceToSqr(Vec3.atCenterOf(w)) < r * r) spots.add(w);
            }
            if (!spots.isEmpty()) aim = Vec3.atCenterOf(spots.get(getRandom().nextInt(spots.size())));
        }
        if (aim == null) {
            reloadIn = 20;
            return;
        }
        // Обертаємось до цілі й кидаємо камінь по дузі.
        double dx = aim.x - getX(), dz = aim.z - getZ();
        float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f;
        setYRot(yaw);
        yBodyRot = yHeadRot = yaw;
        SiegeStone stone = new SiegeStone(level, this, kind() == Kind.TREBUCHET ? 3.2f : 2.2f, isOwnLand(level, s, aim));
        Vec3 from = position().add(0, kind() == Kind.TREBUCHET ? 5 : 2.5, 0);
        stone.setPos(from);
        double flat = Math.sqrt(dx * dx + dz * dz), dy = aim.y - from.y;
        double g = SiegeStone.GRAVITY;
        // 45°: швидкість на відстань з поправкою на висоту й опір повітря.
        double v = Math.sqrt(g * flat * flat / Math.max(1, flat - dy)) * 1.06;
        stone.setDeltaMovement(dx / flat * v * 0.7071, v * 0.7071, dz / flat * v * 0.7071);
        level.addFreshEntity(stone);
        level.playSound(null, blockPosition(), SoundEvents.CROSSBOW_SHOOT, SoundSource.HOSTILE, 1.5f, 0.5f);
        level.playSound(null, blockPosition(), SoundEvents.WOOD_BREAK, SoundSource.HOSTILE, 1f, 0.6f);
        shotAgo = 0;
        reloadIn = (int) (kind().reload * (crew.size() >= kind().crew ? 1 : 1.6));
    }

    /** Своєї землі камінь не руйнує: вибух тоді тільки ранить ворогів. */
    private static boolean isOwnLand(ServerLevel level, Settlement s, Vec3 at) {
        for (Settlement o : WorldState.get(level.getServer()).settlements)
            if (o.owner.equals(s.owner) && o.buildings.getFirst().center().distSqr(BlockPos.containing(at)) < (long) (o.territory() + 10) * (o.territory() + 10)) return true;
        return false;
    }

    /** Таран іде до найближчої до нього клітини ворожого муру (або до ратуші, якщо муру немає). */
    private BlockPos ramGoal(Settlement enemy) {
        Building wall = Walls.current(enemy);
        BlockPos hall = enemy.buildings.getFirst().center();
        if (wall == null || !wall.done()) return hall;
        Vec3 dir = Vec3.atCenterOf(hall).subtract(position());
        double len = dir.horizontalDistance();
        if (len < 1) return hall;
        double k = (len - wall.wallRadius + 1) / len;
        return BlockPos.containing(getX() + dir.x * k, getY(), getZ() + dir.z * k);
    }

    private void ram(ServerLevel level, Settlement s) {
        reloadIn = 20;
        Settlement enemy = enemyNear(level, s);
        if (enemy == null || isOwnLand(level, s, position())) return;
        float yaw = getYRot() * Mth.DEG_TO_RAD;
        double fx = -Mth.sin(yaw), fz = Mth.cos(yaw);
        BlockPos front = BlockPos.containing(getX() + fx * (getBbWidth() / 2 + 1.2), getY() + 0.5, getZ() + fz * (getBbWidth() / 2 + 1.2));
        int broke = 0;
        for (int a = -1; a <= 1; a++) for (int y = 0; y <= 2; y++) {
            BlockPos p = front.offset((int) Math.round(fz * a), y, (int) Math.round(-fx * a));
            BlockState st = level.getBlockState(p);
            float hard = st.getDestroySpeed(level, p);
            if (st.isAir() || hard < 0 || hard > 30) continue;
            level.destroyBlock(p, false, this);
            broke++;
        }
        for (LivingEntity l : level.getEntitiesOfClass(LivingEntity.class, new AABB(front).inflate(1.5), l -> foe(l, s, enemy))) l.hurtServer(level, damageSources().mobAttack(this), 9);
        if (broke > 0 || shotAgo > 60) {
            level.playSound(null, front, SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.HOSTILE, 1.6f, 0.6f);
            shotAgo = 0;
            reloadIn = (int) (kind().reload * (crew.size() >= kind().crew ? 1 : 1.6));
        }
    }

    /** Розрахунок: живі й поруч лишаються, на місце загиблих стають найближчі вільні воїни дружини. */
    private void refillCrew(Settlement s) {
        crew.removeIf(id -> {
            CitizenEntity c = CitizenEntity.live(id);
            boolean gone = c == null || !c.isAlive() || c.distanceToSqr(this) > 40 * 40 || c.settlement != s || !c.isWarrior();
            if (gone) {
                BUSY.remove(id);
                if (c != null) c.crewOf = null;
            }
            return gone;
        });
        if (crew.size() >= kind().crew) return;
        List<CitizenEntity> free = level().getEntitiesOfClass(CitizenEntity.class, getBoundingBox().inflate(32, 8, 32),
                c -> c.settlement == s && c.isWarrior() && c.isAlive() && c.crewOf == null && !BUSY.contains(c.uuidKey()) && !s.inSquad(c.uuidKey()));
        free.sort((a, b) -> Double.compare(a.distanceToSqr(this), b.distanceToSqr(this)));
        for (CitizenEntity c : free) {
            if (crew.size() >= kind().crew) break;
            crew.add(c.uuidKey());
            BUSY.add(c.uuidKey());
            c.crewOf = this;
            if (!crew.isEmpty() && crew.size() > 1 && tickCount > 100) c.say(Component.translatable("talk." + AgeOfKingdoms.ID + ".crew_take"));
        }
    }

    @Override public void remove(RemovalReason reason) {
        for (UUID id : crew) {
            BUSY.remove(id);
            CitizenEntity c = CitizenEntity.live(id);
            if (c != null && c.crewOf == this) c.crewOf = null;
        }
        super.remove(reason);
    }

    @Override protected InteractionResult mobInteract(Player p, InteractionHand hand) {
        if (level().isClientSide()) return InteractionResult.SUCCESS;
        Settlement s = settlement();
        if (s == null || !s.isMember(p)) return InteractionResult.PASS;
        if (p.isShiftKeyDown()) {
            // Розібрати: половина матеріалу назад на склад.
            s.economy.market.add("log", cost(kind())[0] / 2);
            s.economy.market.add("cobblestone", cost(kind())[1] / 2);
            p.displayClientMessage(Component.translatable("msg." + AgeOfKingdoms.ID + ".siege_dismantled", Component.translatable("entity." + AgeOfKingdoms.ID + "." + kind().id())), true);
            discard();
            return InteractionResult.SUCCESS;
        }
        // Звичайний клік: «за мною» ↔ «стояти тут» ↔ «додому».
        order = switch (order) {
            case HOME -> Order.FOLLOW;
            case FOLLOW -> Order.HOLD;
            case HOLD -> Order.HOME;
        };
        leader = p.getUUID();
        p.displayClientMessage(Component.translatable("msg." + AgeOfKingdoms.ID + ".siege_order." + order.name().toLowerCase(java.util.Locale.ROOT),
                Component.translatable("entity." + AgeOfKingdoms.ID + "." + kind().id()), crew.size(), kind().crew), true);
        return InteractionResult.SUCCESS;
    }

    /** Колоди, камінь, руда, монети; потрібний рівень казарми. */
    public static int[] cost(Kind k) {
        return switch (k) {
            case RAM -> new int[] {60, 0, 8, 150, 1};
            case CATAPULT -> new int[] {80, 30, 10, 250, 2};
            case TREBUCHET -> new int[] {140, 60, 20, 450, 3};
        };
    }

    @Override public boolean hurtServer(ServerLevel level, DamageSource src, float amount) {
        // Свої воїни й власний камінь знаряддя не ламають.
        if (src.getEntity() instanceof CitizenEntity c && c.settlement != null && c.settlement.id.equals(home)) return false;
        if (src.getDirectEntity() instanceof SiegeStone) amount *= 0.5f;
        return super.hurtServer(level, src, amount);
    }

    @Override protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        out.putString("aok_culture", entityData.get(CULTURE));
        if (home != null) out.putString("aok_home", home.toString());
        out.putString("aok_order", order.name());
        out.putInt("aok_slot", slot);
    }

    @Override protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        entityData.set(CULTURE, in.getStringOr("aok_culture", Culture.NORD.id));
        in.getString("aok_home").ifPresent(s -> home = UUID.fromString(s));
        slot = in.getIntOr("aok_slot", 0);
        try {
            order = Order.valueOf(in.getStringOr("aok_order", "HOME"));
        } catch (IllegalArgumentException e) {
            order = Order.HOME;
        }
    }
}
