package ua.simolab.aok.entity;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import ua.simolab.aok.AgeOfKingdoms;
import ua.simolab.aok.culture.Culture;
import ua.simolab.aok.test.SelfTest;
import ua.simolab.aok.world.Building;
import ua.simolab.aok.world.BuildingType;
import ua.simolab.aok.world.Goods;
import ua.simolab.aok.world.Settlement;

/** Розпорядок дня: робота, вечір біля ратуші, сон. Рішення раз на кілька тіків, шлях перераховується рідко. */
final class LifeGoal extends Goal {
    private final CitizenEntity c;
    private int cooldown;
    private int stuck;
    private BlockPos walkTo;
    private BlockPos idleAt;
    private final Deque<BlockPos> tree = new ArrayDeque<>();
    private BlockPos treeFoot;
    private int searchDelay;
    private final Set<BlockPos> unreachable = new HashSet<>();

    LifeGoal(CitizenEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override public boolean canUse() { return c.settlement != null && c.data != null; }

    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override public void stop() {
        if (c.isSleeping()) c.stopSleeping();
        walkTo = null;
    }

    private ServerLevel level() { return (ServerLevel) c.level(); }

    @Override public void tick() {
        // Кожен живе за своїм годинником: прокидаються й ідуть на роботу не всі разом.
        long t = Math.floorMod(level().getDayTime() - c.shift(), 24000L);
        boolean guard = c.isGuard();
        boolean night = t >= 13500 && t < 23300;
        boolean warrior = c.isWarrior();
        boolean marching = warrior && c.settlement.army.mode != ua.simolab.aok.world.Army.Mode.HOME;
        if (night && (!guard || warrior && !marching)) {
            sleep();
            return;
        }
        if (c.isSleeping()) c.stopSleeping();
        if (!marching) c.chatter(t < 11000 && !guard);
        if (c.data.child()) play();
        else if (warrior) army(t < 11000);
        else if (guard) patrol();
        else if (t < 11000) work();
        else leisure();
    }

    // ---- рух

    /** @return true, коли житель уже на місці */
    private boolean go(BlockPos p, double near, double speed) {
        double d = c.position().distanceToSqr(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
        if (d <= near * near) {
            walkTo = null;
            stuck = 0;
            c.getNavigation().stop();
            return true;
        }
        if (!p.equals(walkTo)) {
            walkTo = p;
            stuck = 0;
        }
        if (stuck++ % 30 == 0 || c.getNavigation().isDone() && stuck % 10 == 0)
            c.getNavigation().moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, speed);
        // Захист від вічного застрягання: через 40 секунд житель опиняється на місці.
        if (stuck > 800) {
            c.teleportTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
            stuck = 0;
        }
        return false;
    }

    private void look(BlockPos p) { c.getLookControl().setLookAt(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5); }

    private void act(BlockPos at, SoundEvent sound, boolean dust) {
        look(at);
        c.swing(InteractionHand.MAIN_HAND);
        level().playSound(null, at, sound, SoundSource.NEUTRAL, 0.5f, 0.9f + c.getRandom().nextFloat() * 0.2f);
        BlockState s = level().getBlockState(at);
        if (dust && !s.isAir()) level().sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 6, 0.3, 0.3, 0.3, 0.05);
    }

    // ---- ніч і вечір

    private void sleep() {
        if (c.isSleeping()) return;
        Building home = c.settlement.building(c.data.home);
        if (home == null || home.type.beds == 0) {
            go(c.settlement.buildings.getFirst().center(), 3, 0.9);
            return;
        }
        List<BlockPos> beds = home.toWorld(home.print().beds);
        int n = 0;
        for (var o : c.settlement.citizens) {
            if (o == c.data) break;
            if (home.id.equals(o.home)) n++;
        }
        BlockPos bed = beds.get(n % beds.size());
        BlockState s = level().getBlockState(bed);
        if (go(bed, 1.8, 0.95) && s.getBlock() instanceof BedBlock) c.startSleeping(bed);
    }

    /** Точка біля входу, але не на даху сусідньої будівлі. */
    private BlockPos near(BlockPos entrance, int dx, int dz) {
        BlockPos p = Settlement.surface(level(), entrance.offset(dx, 0, dz));
        return Math.abs(p.getY() - entrance.getY()) <= 2 && !inside(p) ? p : entrance;
    }

    private void leisure() {
        if (idleAt == null || --cooldown <= 0) {
            List<Building> spots = new ArrayList<>();
            for (Building b : c.settlement.buildings) if (b.done() && (b.type == BuildingType.TOWN_HALL || b.type == BuildingType.MARKET)) spots.add(b);
            BlockPos e = spots.isEmpty() ? c.settlement.center : spots.get(c.getRandom().nextInt(spots.size())).entrance();
            idleAt = near(e, c.getRandom().nextInt(9) - 4, c.getRandom().nextInt(5) - 2);
            cooldown = 200 + c.getRandom().nextInt(300);
        }
        if (go(idleAt, 2, 0.75) && c.getRandom().nextInt(60) == 0) {
            List<CitizenEntity> near = level().getEntitiesOfClass(CitizenEntity.class, c.getBoundingBox().inflate(5), o -> o != c);
            if (!near.isEmpty()) look(near.get(0).blockPosition().above());
        }
    }

    private void wander(BlockPos around) {
        if (--cooldown > 0) return;
        cooldown = 80 + c.getRandom().nextInt(120);
        Vec3 v = c.blockPosition().closerThan(around, 12) ? DefaultRandomPos.getPos(c, 8, 3) : Vec3.atBottomCenterOf(around);
        if (v != null) c.getNavigation().moveTo(v.x, v.y, v.z, 0.75);
    }

    private BlockPos myPost;
    private int postCheck;

    private void patrol() {
        if (c.getTarget() != null) return;
        if (--postCheck <= 0) {
            // Пости розподіляються між вартовими й щочверть доби міняються: зміна караулу.
            postCheck = 100;
            List<BlockPos> posts = c.settlement.guardPosts();
            List<java.util.UUID> guards = c.settlement.citizens.stream().filter(o -> o.res.profession.id().equals("guard")).map(o -> o.id).sorted().toList();
            int i = guards.indexOf(c.data.id), shift = (int) (level().getDayTime() / 6000);
            int slot = i < 0 ? -1 : Math.floorMod(i + shift, Math.max(posts.size(), guards.size()));
            // Кому поста не вистачило, той обходить поселення.
            myPost = slot >= 0 && slot < posts.size() ? posts.get(slot) : null;
        }
        if (myPost != null) {
            BlockPos at = myPost;
            double dx = at.getX() + 0.5 - c.getX(), dz = at.getZ() + 0.5 - c.getZ();
            // На башту вартовий піднімається драбиною: шлях туди не прокладається, тож коли він поруч, ставимо його нагору.
            if (dx * dx + dz * dz < 9 && Math.abs(at.getY() - c.getY()) > 2) {
                c.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
                c.getNavigation().stop();
                return;
            }
            if (!go(at, 1.2, 0.8)) return;
            if (c.tickCount % 80 == 0) look(at.offset(c.getRandom().nextInt(17) - 8, 0, c.getRandom().nextInt(17) - 8));
            return;
        }
        if (idleAt == null || go(idleAt, 3, 0.8) && --cooldown <= 0) {
            List<Building> all = c.settlement.buildings.stream().filter(b -> b.type != BuildingType.WALL).toList();
            Building b = all.get(c.getRandom().nextInt(all.size()));
            idleAt = near(b.entrance(), c.getRandom().nextInt(7) - 3, c.getRandom().nextInt(7) - 3);
            cooldown = 60 + c.getRandom().nextInt(100);
        }
    }

    // ---- робота

    private int pace() { return Math.max(40, 9000 / Math.max(1, (int) Math.ceil(c.settlement.economy.dailyLimit(c.data.res)))); }

    private boolean produce() { return c.settlement.economy.liveCycle(c.data.res); }

    private void work() {
        Building b = c.settlement.building(c.data.job);
        if (b == null) {
            wander(c.settlement.buildings.getFirst().entrance());
            return;
        }
        switch (b.type) {
            case TOWN_HALL -> build();
            case FARM -> farm(b);
            case LUMBER_CAMP -> chop(b);
            case MINE -> dig(b);
            case HUNTER_LODGE -> hunt(b);
            case FISHERY -> fish(b);
            case TAVERN, TEMPLE, SHIPYARD -> wander(post(b));
            case SMITHY -> station(b, SoundEvents.ANVIL_PLACE, false);
            case BAKERY -> station(b, SoundEvents.FIRE_EXTINGUISH, false);
            default -> station(b, null, false);
        }
    }

    private BlockPos post(Building b) {
        List<BlockPos> w = b.toWorld(b.print().work);
        // Будівля без робочих місць у кресленні: стоять біля входу.
        if (w.isEmpty()) return b.entrance();
        int n = 0;
        for (var o : c.settlement.citizens) {
            if (o == c.data) break;
            if (b.id.equals(o.job)) n++;
        }
        return w.get(n % w.size());
    }

    private void station(Building b, SoundEvent sound, boolean dust) {
        BlockPos at = post(b);
        if (!go(at, 1.3, 0.9)) return;
        Direction back = b.front.getOpposite();
        BlockPos face = at.relative(back).above(dust ? 1 : 0);
        look(face);
        if (sound == null) return;
        cooldown--;
        if (cooldown > 0 && cooldown < 60 && cooldown % 12 == 0) act(face, sound == SoundEvents.ANVIL_PLACE ? SoundEvents.CHAIN_HIT : sound == SoundEvents.FIRE_EXTINGUISH ? SoundEvents.WOOL_HIT : sound, dust);
        if (cooldown <= 0) {
            if (b.type == BuildingType.SMITHY) smith();
            else produce();
            cooldown = pace();
        }
    }

    /** Коваль спершу забезпечує дружину, потім сокири, а без заліза робить кам'яні. */
    private void smith() {
        var e = c.settlement.economy;
        int army = c.settlement.maxWarriors();
        if (army > 0 && e.market.stock("weapon") < c.settlement.warriors() / 2 + 3 && e.liveCycle(c.data.res, Goods.PROFESSIONS.get(Goods.WEAPON_SMITH))) return;
        if (army > 0 && e.market.stock("armor") < c.settlement.warriors() / 2 + 2 && e.liveCycle(c.data.res, Goods.PROFESSIONS.get(Goods.ARMOR_SMITH))) return;
        if (produce()) return;
        e.liveCycle(c.data.res, Goods.PROFESSIONS.get(Goods.STONE_SMITH));
    }

    // ---- діти

    private BlockPos playAt;

    /** Діти бігають біля дому й ратуші та граються одне з одним. */
    private void play() {
        if (playAt == null || go(playAt, 2, 1.1) && --cooldown <= 0) {
            List<CitizenEntity> kids = level().getEntitiesOfClass(CitizenEntity.class, c.getBoundingBox().inflate(20), o -> o != c && o.isChildCitizen());
            BlockPos base = !kids.isEmpty() && c.getRandom().nextBoolean() ? kids.get(0).blockPosition() : c.settlement.buildings.getFirst().entrance();
            playAt = near(base, c.getRandom().nextInt(11) - 5, c.getRandom().nextInt(11) - 5);
            cooldown = 20 + c.getRandom().nextInt(60);
        }
    }

    // ---- дружина

    private BlockPos slot(BlockPos at, Direction facing) {
        int i = c.settlement.armyIndex(c.data.id, level().getGameTime());
        // Шеренги по п'ять позаду ватажка.
        int row = i / 5 + 1, col = i % 5 - 2;
        Direction side = facing.getClockWise();
        return at.relative(facing.getOpposite(), row * 2).relative(side, col * 2);
    }

    private BlockPos formAt;

    private void army(boolean day) {
        var a = c.settlement.army;
        net.minecraft.server.level.ServerPlayer leader = a.player == null ? null : level().getServer().getPlayerList().getPlayer(a.player);
        if (leader != null && leader.level() != level()) leader = null;
        switch (a.mode) {
            case FOLLOW -> {
                if (leader == null) { train(day); return; }
                // Ватажок на кораблі: дружина сідає на вільні місця; зійшов на берег — і вона сходить.
                if (leader.getVehicle() instanceof ShipEntity ship) {
                    if (c.getVehicle() != ship && ship.free() && c.distanceToSqr(ship) < 40 * 40) {
                        if (c.isPassenger()) c.stopRiding();
                        c.startRiding(ship);
                    }
                    if (c.getVehicle() == ship) return;
                } else if (c.getVehicle() instanceof ShipEntity) c.stopRiding();
                if (c.getTarget() == null) {
                    // Б'ємо того, хто напав на ватажка або на кого напав він.
                    net.minecraft.world.entity.LivingEntity foe = leader.getLastHurtByMob() != null ? leader.getLastHurtByMob() : leader.getLastHurtMob();
                    if (foe != null && foe.isAlive() && foe != c && !(foe instanceof CitizenEntity o && o.settlement == c.settlement) && foe.distanceToSqr(c) < 900) c.setTarget(foe);
                }
                if (c.getTarget() != null) return;
                if (c.distanceToSqr(leader) > 48 * 48) {
                    c.teleportTo(leader.getX(), leader.getY(), leader.getZ());
                    return;
                }
                // Місце в строю перераховується раз на пів секунди: для великої дружини це помітно дешевше.
                if (formAt == null || (c.tickCount + c.getId()) % 10 == 0) formAt = Settlement.surface(level(), slot(leader.blockPosition(), leader.getDirection()));
                go(formAt, 1.5, c.distanceToSqr(leader) > 100 ? 1.3 : 1.0);
            }
            case HOLD -> {
                if (c.getTarget() != null || a.point == null) return;
                if (formAt == null || (c.tickCount + c.getId()) % 20 == 0) formAt = Settlement.surface(level(), slot(a.point, Direction.NORTH));
                go(formAt, 1.5, 1.1);
            }
            case ATTACK -> {
                net.minecraft.world.entity.Entity t = a.target == null ? null : level().getEntity(a.target);
                if (t instanceof net.minecraft.world.entity.LivingEntity l && l.isAlive()) c.setTarget(l);
                else a.set(leader != null ? ua.simolab.aok.world.Army.Mode.FOLLOW : ua.simolab.aok.world.Army.Mode.HOME, null, null, null);
            }
            case DEFEND -> {
                Settlement s = byId(a.target);
                if (s == null) { a.set(ua.simolab.aok.world.Army.Mode.HOME, null, null, null); return; }
                if (c.getTarget() != null) return;
                BlockPos hall = s.buildings.getFirst().entrance();
                if (c.blockPosition().distSqr(hall) > 160 * 160) {
                    // Похід до іншого села через незавантажені землі: дружина приходить туди сама.
                    BlockPos at = Settlement.surface(level(), slot(hall, Direction.NORTH));
                    if (level().isLoaded(at)) c.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
                    return;
                }
                if (go(Settlement.surface(level(), slot(hall, Direction.NORTH)), 2, 1.0) && c.tickCount % 100 == 0) look(hall.offset(c.getRandom().nextInt(21) - 10, 0, c.getRandom().nextInt(21) - 10));
            }
            case RAID -> raid(a, leader);
            default -> train(day);
        }
    }

    private void raid(ua.simolab.aok.world.Army a, net.minecraft.server.level.ServerPlayer leader) {
        Settlement enemy = byId(a.target);
        if (c.getVehicle() instanceof ShipEntity) return;
        if (enemy == null) { a.set(ua.simolab.aok.world.Army.Mode.HOME, null, null, null); return; }
        if (c.getTarget() != null) return;
        BlockPos hall = enemy.buildings.getFirst().entrance();
        if (c.blockPosition().distSqr(hall) > 40 * 40) {
            // Іде на ворога; якщо відстав від ватажка, наздоганяє його.
            if (leader != null && c.distanceToSqr(leader) > 48 * 48 && leader.blockPosition().distSqr(hall) < c.blockPosition().distSqr(hall)) {
                c.teleportTo(leader.getX(), leader.getY(), leader.getZ());
                return;
            }
            BlockPos step = c.blockPosition().offset(Integer.signum(hall.getX() - c.getBlockX()) * 12, 0, Integer.signum(hall.getZ() - c.getBlockZ()) * 12);
            go(Settlement.surface(level(), step), 2, 1.15);
            return;
        }
        go(Settlement.surface(level(), slot(hall, Direction.NORTH)), 2, 1.15);
        // Біля ратуші й нікого, хто боронить: поселення взяте.
        if (c.tickCount % 40 == 0 && c.blockPosition().distSqr(hall) < 12 * 12) {
            boolean defended = level().getEntitiesOfClass(CitizenEntity.class, new net.minecraft.world.phys.AABB(hall).inflate(32, 12, 32), o -> o.settlement == enemy && o.isGuard() && o.isAlive()).size() > 0;
            if (!defended) c.settlement.plunder(level(), enemy);
        }
    }

    private Settlement byId(java.util.UUID id) {
        if (id == null) return null;
        for (Settlement s : ua.simolab.aok.world.WorldState.get(level().getServer()).settlements) if (s.id.equals(id)) return s;
        return null;
    }

    /** Удень дружина вчиться біля казарми, увечері відпочиває. */
    private void train(boolean day) {
        Building b = c.settlement.buildings.stream().filter(x -> x.type == BuildingType.BARRACKS && x.done()).findFirst().orElse(null);
        if (b == null || !day) {
            leisure();
            return;
        }
        BlockPos at = post(b);
        if (!go(at, 2.5, 0.9)) return;
        if (--cooldown > 0) return;
        cooldown = 25 + c.getRandom().nextInt(15);
        look(at.relative(b.front, 2).above());
        c.swing(InteractionHand.MAIN_HAND);
        level().playSound(null, c.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.NEUTRAL, 0.4f, 0.9f + c.getRandom().nextFloat() * 0.3f);
        c.data.res.cyclesToday++;
    }

    private void build() {
        Building b = c.settlement.unfinished();
        if (b == null || b.type == BuildingType.TOWN_HALL && b.level == 1) {
            wander(c.settlement.buildings.getFirst().entrance());
            return;
        }
        // Мур довгий: будівельник іде вздовж нього до наступного блока, а куди не пройти (вода, урвище), туди перебирається.
        if (b.type == BuildingType.WALL) {
            BlockPos np = b.nextPos();
            if (c.blockPosition().distSqr(np) > 100) {
                BlockPos e = Settlement.surface(level(), np);
                if (!go(e, 6, 1.0)) {
                    if (stuck > 160) {
                        c.teleportTo(e.getX() + 0.5, e.getY(), e.getZ() + 0.5);
                        stuck = 0;
                    }
                    return;
                }
            }
        } else if (!go(Settlement.surface(level(), b.entrance()), 5, 1.0)) return;
        if (--cooldown > 0) return;
        cooldown = 5;
        if (!b.pay(c.settlement.economy.market)) {
            // Чекає на матеріал біля будови, поки його хтось не привезе.
            cooldown = 60;
            return;
        }
        BlockPos placed = b.buildNext(level());
        // На мурі кладе по кілька блоків за раз, інакше кільце будувалося б тижнями.
        if (b.type == BuildingType.WALL) for (int k = 0; k < 7 && placed != null && !b.done() && b.nextPos().closerThan(c.blockPosition(), 10); k++) {
            if (!b.pay(c.settlement.economy.market)) break;
            b.buildNext(level());
        }
        if (placed != null) act(placed, level().getBlockState(placed).getSoundType().getPlaceSound(), true);
        if (b.done()) c.settlement.finished(level(), b);
    }

    private void farm(Building b) {
        if (--cooldown > 0) return;
        if (walkTo == null) {
            BlockPos best = null;
            double d = Double.MAX_VALUE;
            for (BlockPos local : b.print().crops) {
                BlockPos p = b.toWorld(local);
                BlockState s = level().getBlockState(p);
                boolean ripe = s.getBlock() instanceof CropBlock crop && crop.isMaxAge(s);
                boolean empty = s.isAir() && level().getBlockState(p.below()).is(Blocks.FARMLAND);
                boolean trampled = s.isAir() && level().getBlockState(p.below()).is(Blocks.DIRT);
                if (trampled) level().setBlock(p.below(), Blocks.FARMLAND.defaultBlockState(), Block.UPDATE_ALL);
                if (!ripe && !empty) continue;
                double q = p.distSqr(c.blockPosition());
                if (q < d) {
                    d = q;
                    best = p;
                }
            }
            if (best == null) {
                cooldown = 60;
                BlockPos w = b.toWorld(b.print().crops.get(c.getRandom().nextInt(b.print().crops.size())));
                c.getNavigation().moveTo(w.getX() + 0.5, w.getY(), w.getZ() + 0.5, 0.7);
                return;
            }
            walkTo = best;
        }
        BlockPos p = walkTo;
        if (!go(p, 1.6, 0.85)) return;
        BlockState s = level().getBlockState(p);
        act(p, SoundEvents.CROP_BREAK, true);
        if (s.getBlock() instanceof CropBlock crop && crop.isMaxAge(s)) {
            // Урожай понад денну норму лишається рости: нічого не зникає.
            if (c.settlement.economy.gather("wheat", 1 + c.getRandom().nextInt(2)) > 0) {
                level().setBlock(p, Blocks.WHEAT.defaultBlockState(), Block.UPDATE_ALL);
                c.data.res.cyclesToday++;
            }
        } else if (s.isAir()) level().setBlock(p, Blocks.WHEAT.defaultBlockState(), Block.UPDATE_ALL);
        cooldown = 30;
    }

    private void chop(Building b) {
        if (c.settlement.economy.full("log")) {
            // Склад повний: ліс не рубають на смітник.
            go(post(b), 2, 0.8);
            return;
        }
        if (tree.isEmpty()) {
            if (--searchDelay > 0) {
                go(post(b), 2, 0.8);
                return;
            }
            searchDelay = 60;
            findTree(b);
            if (tree.isEmpty()) {
                unreachable.clear();
                grow(b);
                searchDelay = 300;
            } else cooldown = 100;
            return;
        }
        if (!go(treeFoot, 5.5, 0.95)) {
            // До цього дерева немає дороги: забуваємо його та шукаємо інше.
            if (stuck > 500) {
                unreachable.add(treeFoot);
                tree.clear();
                stuck = 0;
                searchDelay = 20;
            }
            return;
        }
        look(treeFoot.above());
        if (--cooldown > 0) {
            if (cooldown % 15 == 0) act(treeFoot.above(), SoundEvents.WOOD_HIT, true);
            return;
        }
        // Дерево падає цілком: усі колоди йдуть на склад, листя опадає саме.
        BlockState was = level().getBlockState(treeFoot);
        int logs = 0;
        while (!tree.isEmpty()) {
            BlockPos log = tree.poll();
            BlockState s = level().getBlockState(log);
            if (!s.is(BlockTags.LOGS)) continue;
            if (logs % 3 == 0) level().sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), log.getX() + 0.5, log.getY() + 0.5, log.getZ() + 0.5, 8, 0.4, 0.4, 0.4, 0.05);
            level().removeBlock(log, false);
            logs++;
        }
        level().playSound(null, treeFoot, SoundEvents.WOOD_BREAK, SoundSource.NEUTRAL, 1f, 0.7f);
        if (c.settlement.economy.gather("log", logs) > 0) c.data.res.cyclesToday++;
        if (was.is(BlockTags.LOGS) && level().getBlockState(treeFoot.below()).is(BlockTags.DIRT)) level().setBlock(treeFoot, sapling(was).defaultBlockState(), Block.UPDATE_ALL);
        if (logs >= 4) c.settlement.news(net.minecraft.network.chat.Component.translatable("talk.age_of_kingdoms.felled", c.data.res.name));
        searchDelay = 40;
    }

    // ---- мисливець і рибалка

    private net.minecraft.world.entity.animal.Animal prey;
    private int hits;

    /** Справжнє полювання: лише дорослі тварини і лише там, де їх більше двох, щоб стадо не зникло. */
    private void hunt(Building b) {
        if (c.settlement.economy.full("meat")) {
            go(post(b), 2, 0.8);
            return;
        }
        if (prey == null || !prey.isAlive()) {
            prey = null;
            if (--searchDelay > 0) {
                go(post(b), 2, 0.8);
                return;
            }
            searchDelay = 100;
            List<net.minecraft.world.entity.animal.Animal> all = level().getEntitiesOfClass(net.minecraft.world.entity.animal.Animal.class, new net.minecraft.world.phys.AABB(b.center()).inflate(48, 16, 48),
                    a -> a.isAlive() && !a.isBaby() && !(a instanceof net.minecraft.world.entity.TamableAnimal) && meat(a) > 0);
            for (net.minecraft.world.entity.animal.Animal a : all) {
                long same = all.stream().filter(o -> o.getType() == a.getType()).count();
                if (same > 2 && (prey == null || a.distanceToSqr(c) < prey.distanceToSqr(c))) prey = a;
            }
            hits = 0;
            return;
        }
        c.getLookControl().setLookAt(prey);
        if (c.distanceToSqr(prey) > 6) {
            if (c.tickCount % 10 == 0) c.getNavigation().moveTo(prey, 1.1);
            if (++stuck > 600) { prey = null; stuck = 0; }
            return;
        }
        stuck = 0;
        if (--cooldown > 0) return;
        cooldown = 20;
        c.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        prey.hurtServer(level(), c.damageSources().mobAttack(c), 0.01f);
        if (++hits < 3) return;
        int meat = meat(prey);
        boolean hide = prey.getType() == net.minecraft.world.entity.EntityType.COW;
        level().sendParticles(ParticleTypes.POOF, prey.getX(), prey.getY() + 0.5, prey.getZ(), 8, 0.3, 0.3, 0.3, 0.02);
        prey.discard();
        prey = null;
        if (c.settlement.economy.gather("meat", meat) > 0) c.data.res.cyclesToday++;
        if (hide) c.settlement.economy.gather("leather", 1);
        searchDelay = 200;
    }

    private static int meat(net.minecraft.world.entity.animal.Animal a) {
        var t = a.getType();
        if (t == net.minecraft.world.entity.EntityType.COW || t == net.minecraft.world.entity.EntityType.PIG) return 2;
        if (t == net.minecraft.world.entity.EntityType.SHEEP || t == net.minecraft.world.entity.EntityType.CHICKEN || t == net.minecraft.world.entity.EntityType.RABBIT) return 1;
        return 0;
    }

    private BlockPos shore, water;

    /** Рибалка шукає берег біля хатини, стоїть і ловить: улов приходить лише з води. */
    private void fish(Building b) {
        if (c.settlement.economy.full("fish")) {
            go(post(b), 2, 0.8);
            return;
        }
        if (shore == null) {
            if (--searchDelay > 0) return;
            searchDelay = 200;
            BlockPos center = b.center();
            double best = Double.MAX_VALUE;
            for (BlockPos p : BlockPos.betweenClosed(center.offset(-20, -4, -20), center.offset(20, 3, 20))) {
                if (!level().getFluidState(p).is(net.minecraft.tags.FluidTags.WATER) || !level().getBlockState(p.above()).isAir()) continue;
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockPos q = p.relative(d).above();
                    if (!level().getBlockState(q).isAir() || !level().getBlockState(q.above()).isAir() || level().getBlockState(q.below()).getCollisionShape(level(), q.below()).isEmpty()) continue;
                    double dist = q.distSqr(center);
                    if (dist < best) { best = dist; shore = q.immutable(); water = p.immutable(); }
                }
            }
            if (shore == null) {
                go(post(b), 2, 0.8);
                return;
            }
        }
        if (!go(shore, 1.2, 0.8)) {
            if (stuck > 600) { shore = null; stuck = 0; }
            return;
        }
        look(water);
        if (--cooldown > 0) {
            if (cooldown % 40 == 0) level().sendParticles(ParticleTypes.FISHING, water.getX() + 0.5, water.getY() + 1, water.getZ() + 0.5, 3, 0.2, 0, 0.2, 0);
            return;
        }
        cooldown = 300 + c.getRandom().nextInt(300);
        level().playSound(null, water, SoundEvents.FISHING_BOBBER_SPLASH, SoundSource.NEUTRAL, 0.6f, 1f);
        if (c.settlement.economy.gather("fish", 1) > 0) c.data.res.cyclesToday++;
    }

    // ---- шахта

    private final BlockPos.MutableBlockPos digAt = new BlockPos.MutableBlockPos();

    /** Наступний блок кар'єру: зверху вниз, шар за шаром. Блоки біля води чи лави лишаються стінкою. */
    private BlockPos nextInQuarry(Building b) {
        int z0 = ua.simolab.aok.build.Blueprint.QUARRY_Z0;
        int bottom = level().getMinY() + 6;
        for (int y = -1; b.origin.getY() + y > bottom && y > -120; y--) for (int z = z0; z <= z0 + 4; z++) for (int x = -2; x <= 2; x++) {
            BlockPos p = b.toWorld(new BlockPos(x, y, z));
            BlockState s = level().getBlockState(p);
            if (!s.getFluidState().isEmpty()) {
                // Воду, що натекла в кар'єр, вичерпують, а щілину в стінці закладають кругляком.
                int[][] side = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                for (int[] d : side) {
                    int nx = x + d[0], nz = z + d[1];
                    if (Math.abs(nx) <= 2 && nz >= z0 && nz <= z0 + 4) continue;
                    BlockPos q = b.toWorld(new BlockPos(nx, y, nz));
                    if (!level().getFluidState(q).isEmpty()) level().setBlock(q, Blocks.COBBLESTONE.defaultBlockState(), Block.UPDATE_ALL);
                }
                level().setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                continue;
            }
            if (s.isAir() || s.getDestroySpeed(level(), p) < 0 || s.hasBlockEntity()) continue;
            // Вода чи лава поруч: шахтар закладає її кругляком, як справжні гірники, і копає далі.
            for (Direction d : Direction.values()) {
                BlockPos q = p.relative(d);
                if (!level().getFluidState(q).isEmpty() && d != Direction.UP) level().setBlock(q, Blocks.COBBLESTONE.defaultBlockState(), Block.UPDATE_ALL);
            }
            if (level().getFluidState(p.above()).isEmpty()) return p;
        }
        return null;
    }

    private void dig(Building b) {
        BlockPos at = post(b);
        if (!go(at, 1.4, 0.9)) return;
        BlockPos target = nextInQuarry(b);
        if (target == null) {
            wander(at);
            return;
        }
        look(target);
        if (--cooldown > 0) {
            if (cooldown % 12 == 0) act(target, SoundEvents.STONE_HIT, true);
            return;
        }
        cooldown = Math.max(30, (int) (60 / c.settlement.economy.productivity()));
        BlockState s = level().getBlockState(target);
        String good = null;
        int n = 1;
        if (s.is(BlockTags.IRON_ORES)) { good = "raw_iron"; n = 1 + c.getRandom().nextInt(2); }
        else if (s.is(BlockTags.COAL_ORES)) { good = "coal"; n = 1 + c.getRandom().nextInt(2); }
        else if (s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(Blocks.COBBLESTONE) || s.is(BlockTags.COPPER_ORES)) good = "cobblestone";
        // Коли склад каменю повний, шахтар зрідка все одно копає глибше до руди, а зайвий камінь іде у відвал.
        if (good != null && good.equals("cobblestone") && c.settlement.economy.full(good) && c.getRandom().nextInt(3) != 0) return;
        act(target, s.getSoundType().getBreakSound(), true);
        level().removeBlock(target, false);
        // Робота зарахована й тоді, коли йде порожня порода: пісок, земля, гравій.
        c.data.res.cyclesToday++;
        if (good != null) c.settlement.economy.gather(good, n);
        if ("raw_iron".equals(good)) c.settlement.news(net.minecraft.network.chat.Component.translatable("talk.age_of_kingdoms.ore", c.data.res.name));
    }

    /** Навколо немає лісу: лісоруб садить власний гай і доглядає його. */
    private void grow(Building b) {
        BlockPos o = b.center();
        Block kind = switch (c.settlement.culture) {
            case NORD, JAPANESE -> Blocks.SPRUCE_SAPLING;
            default -> Blocks.OAK_SAPLING;
        };
        int have = 0, planted = 0, grown = 0;
        for (int i = 0; i < 36; i++) {
            double a = i * Math.PI / 6 + i / 12 * 0.26, r = 12 + i / 12 * 7;
            BlockPos p = Settlement.surface(level(), o.offset((int) Math.round(Math.cos(a) * r), 0, (int) Math.round(Math.sin(a) * r)));
            BlockState s = level().getBlockState(p);
            if (s.getBlock() instanceof SaplingBlock sapling) {
                have++;
                if (c.getRandom().nextInt(2) == 0) {
                    sapling.advanceTree(level(), p, s, c.getRandom());
                    if (level().getBlockState(p).is(BlockTags.LOGS)) grown++;
                }
            } else if (have < 12 && s.canBeReplaced() && s.getFluidState().isEmpty() && level().getBlockState(p.below()).is(BlockTags.DIRT) && !inside(p)) {
                level().setBlock(p, (c.settlement.culture == Culture.JAPANESE && i % 4 == 0 ? Blocks.CHERRY_SAPLING : kind).defaultBlockState(), Block.UPDATE_ALL);
                have++;
                planted++;
            }
        }
        if (!SelfTest.MODE.isEmpty()) AgeOfKingdoms.LOG.info("[selftest] grove {} at {} saplings {} planted {} grown {} unreachable {}", c.settlement.culture.id, o, have, planted, grown, unreachable.size());
    }

    private static Block sapling(BlockState log) {
        if (log.is(BlockTags.SPRUCE_LOGS)) return Blocks.SPRUCE_SAPLING;
        if (log.is(BlockTags.BIRCH_LOGS)) return Blocks.BIRCH_SAPLING;
        if (log.is(BlockTags.JUNGLE_LOGS)) return Blocks.JUNGLE_SAPLING;
        if (log.is(BlockTags.ACACIA_LOGS)) return Blocks.ACACIA_SAPLING;
        if (log.is(BlockTags.CHERRY_LOGS)) return Blocks.CHERRY_SAPLING;
        return Blocks.OAK_SAPLING;
    }

    /** Шукає найближче справжнє дерево: стовбур на землі з природним листям і поза будівлями. */
    private void findTree(Building b) {
        BlockPos o = b.center(), best = null;
        double d = Double.MAX_VALUE;
        for (int x = -40; x <= 40; x++) for (int z = -40; z <= 40; z++) {
            BlockPos col = o.offset(x, 0, z);
            if (!level().isLoaded(col)) continue;
            double q = x * x + z * z;
            if (q >= d) continue;
            BlockPos p = Settlement.surface(level(), col).below();
            if (!level().getBlockState(p).is(BlockTags.LOGS)) continue;
            BlockPos foot = p;
            while (level().getBlockState(foot.below()).is(BlockTags.LOGS)) foot = foot.below();
            BlockState under = level().getBlockState(foot.below());
            if (!under.is(BlockTags.DIRT) || inside(foot) || unreachable.contains(foot) || Math.abs(foot.getY() - o.getY()) > 14 || !leafy(p)) continue;
            d = q;
            best = foot;
        }
        if (best == null) return;
        Set<BlockPos> seen = new HashSet<>();
        Deque<BlockPos> open = new ArrayDeque<>(List.of(best));
        List<BlockPos> logs = new ArrayList<>();
        while (!open.isEmpty() && logs.size() < 48) {
            BlockPos p = open.poll();
            if (!seen.add(p) || !level().getBlockState(p).is(BlockTags.LOGS)) continue;
            logs.add(p);
            for (BlockPos n : BlockPos.betweenClosed(p.offset(-1, 0, -1), p.offset(1, 1, 1))) open.add(n.immutable());
        }
        logs.sort((x, y) -> y.getY() - x.getY());
        tree.addAll(logs);
        treeFoot = best;
    }

    private boolean inside(BlockPos p) {
        for (Building b : c.settlement.buildings) if (b.type != BuildingType.WALL && b.bounds().inflatedBy(1).isInside(p)) return true;
        return false;
    }

    private boolean leafy(BlockPos top) {
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(top.offset(-2, -1, -2), top.offset(2, 2, 2))) {
            BlockState s = level().getBlockState(p);
            if (s.is(BlockTags.LEAVES) && s.hasProperty(LeavesBlock.PERSISTENT) && !s.getValue(LeavesBlock.PERSISTENT) && ++n >= 4) return true;
        }
        return false;
    }
}
