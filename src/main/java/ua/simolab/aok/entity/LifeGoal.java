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
        long t = level().getDayTime() % 24000;
        boolean guard = c.isGuard();
        boolean night = t >= 13500 && t < 23300;
        if (night && !guard) {
            sleep();
            return;
        }
        if (c.isSleeping()) c.stopSleeping();
        if (guard) patrol();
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

    private void patrol() {
        if (c.getTarget() != null) return;
        if (idleAt == null || go(idleAt, 3, 0.8) && --cooldown <= 0) {
            List<Building> all = c.settlement.buildings;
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
            case MINE -> station(b, SoundEvents.STONE_HIT, true);
            case SMITHY -> station(b, SoundEvents.ANVIL_PLACE, false);
            case BAKERY -> station(b, SoundEvents.FIRE_EXTINGUISH, false);
            default -> station(b, null, false);
        }
    }

    private BlockPos post(Building b) {
        List<BlockPos> w = b.toWorld(b.print().work);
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
            produce();
            cooldown = pace();
        }
    }

    private void build() {
        Building b = c.settlement.unfinished();
        if (b == null || b.type == BuildingType.TOWN_HALL) {
            wander(c.settlement.buildings.getFirst().entrance());
            return;
        }
        BlockPos e = Settlement.surface(level(), b.entrance());
        if (!go(e, 5, 1.0)) return;
        if (--cooldown > 0) return;
        cooldown = 5;
        BlockPos placed = b.buildNext(level());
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
            if (produce()) level().setBlock(p, Blocks.WHEAT.defaultBlockState(), Block.UPDATE_ALL);
        } else if (s.isAir()) level().setBlock(p, Blocks.WHEAT.defaultBlockState(), Block.UPDATE_ALL);
        cooldown = Math.min(120, pace() / 2);
    }

    private void chop(Building b) {
        if (tree.isEmpty()) {
            if (--searchDelay > 0) {
                go(post(b), 2, 0.8);
                return;
            }
            searchDelay = 300;
            findTree(b);
            if (tree.isEmpty()) {
                unreachable.clear();
                grow(b);
            }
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
        cooldown--;
        if (cooldown > 0 && cooldown % 14 == 0 && cooldown < 90) act(treeFoot, SoundEvents.WOOD_HIT, true);
        if (cooldown > 0) return;
        cooldown = Math.min(240, pace() / 2);
        BlockPos log = tree.peek();
        if (!level().getBlockState(log).is(BlockTags.LOGS)) {
            tree.poll();
            return;
        }
        if (!produce()) return;
        tree.poll();
        BlockState was = level().getBlockState(log);
        act(log, SoundEvents.WOOD_BREAK, true);
        level().removeBlock(log, false);
        if (tree.isEmpty() && level().getBlockState(treeFoot.below()).is(BlockTags.DIRT)) level().setBlock(treeFoot, sapling(was).defaultBlockState(), Block.UPDATE_ALL);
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
        for (Building b : c.settlement.buildings) if (b.bounds().inflatedBy(1).isInside(p)) return true;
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
