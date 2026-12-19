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
import net.minecraft.util.Mth;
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
        // Мирні йдуть додому із заходом сонця, щоб не застала ніч на вулиці.
        // Увечері частина городян іде до таверни й лягає спати пізніше; корчмар — до кінця гулянки за стійкою.
        Building tavern = Tavern.of(c.settlement);
        boolean goer = tavern != null && !c.isGuard() && !c.data.child() && (Tavern.goer(c.data) || c.data.job != null && c.data.job.equals(tavern.id));
        boolean party = goer && t >= 11800 && t < Tavern.CLOSE;
        boolean night = !party && t >= (c.isGuard() ? 13500 : goer ? Tavern.CLOSE : 11800) && t < 23300;
        if (!party && drinking) {
            drinking = false;
            c.setItemInHand(InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
        }
        if (party && !(c.data.job != null && c.data.job.equals(tavern.id))) {
            if (c.isSleeping()) c.stopSleeping();
            tavernEvening(tavern);
            return;
        }
        boolean warrior = c.isWarrior();
        var sq = warrior ? c.settlement.squadOf(c.data.id) : null;
        boolean marching = warrior && (sq != null ? sq.led != null : c.settlement.army.mode != ua.simolab.aok.world.Army.Mode.HOME);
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
        // Застряг: відходить убік і пробує знову. Ніяких телепортів — усе пішки.
        if (stuck > 800 && stuck % 200 == 0) {
            BlockPos side = Settlement.surface(level(), c.blockPosition().offset(c.getRandom().nextInt(9) - 4, 0, c.getRandom().nextInt(9) - 4));
            c.getNavigation().moveTo(side.getX() + 0.5, side.getY(), side.getZ() + 0.5, speed);
        }
        // Безнадійно застряг (понад півтори хвилини), і ніхто з гравців цього не бачить —
        // переходить на місце непомітно, щоб робота не стала назавжди. На очах у гравця так не буває.
        if (stuck > 1800 && level().getNearestPlayer(c, 40) == null && level().isLoaded(p)) {
            c.teleportTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
            stuck = 0;
            walkTo = null;
            return true;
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
        // Дружина ночує в казармі.
        if (c.isWarrior()) home = c.settlement.buildings.stream().filter(x -> x.type == BuildingType.BARRACKS && x.done()).findFirst().orElse(null);
        // Без власного ліжка ночує в ратуші (там є лави й ліжка для прийшлих).
        if (home == null || home.print().beds.isEmpty()) home = c.settlement.buildings.getFirst();
        if (home.print().beds.isEmpty()) {
            if (go(Settlement.surface(level(), home.entrance()), 3, 0.9)) c.startSleeping(c.blockPosition());
            return;
        }
        List<BlockPos> beds = home.toWorld(home.print().beds);
        int n = 0;
        for (var o : c.settlement.citizens) {
            if (o == c.data) break;
            if (c.isWarrior() ? o.warrior() : home.id.equals(o.home)) n++;
        }
        // Ліжок у казармі на всіх не вистачає: решта лягає на підлозі поруч, кожен на своєму місці.
        if (c.isWarrior() && n >= beds.size()) {
            BlockPos spot = near(home.entrance(), (n % 9) - 4, -1 - (n / 9) % 3);
            if (go(spot, 1.2, 0.9)) c.startSleeping(c.blockPosition());
            return;
        }
        BlockPos bed = beds.get(n % beds.size());
        BlockState s = level().getBlockState(bed);
        // Дійшов до ліжка (або стоїть зовсім поруч і не може обійти меблі) — лягає.
        boolean there = go(bed, 1.8, 0.95) || stuck > 300 && c.blockPosition().closerThan(bed, 3);
        if (there && s.getBlock() instanceof BedBlock) c.startSleeping(bed);
        else if (there || stuck > 1200) c.startSleeping(c.blockPosition());
    }

    /** Точка біля входу, але не на даху сусідньої будівлі. */
    private BlockPos near(BlockPos entrance, int dx, int dz) {
        BlockPos p = Settlement.surface(level(), entrance.offset(dx, 0, dz));
        return Math.abs(p.getY() - entrance.getY()) <= 2 && !inside(p) ? p : entrance;
    }

    private boolean drinking;
    private BlockPos tavernSpot;
    private int sips;

    /** Гулянка в таверні: знайти місце серед гостей, тримати кухоль, пити, хитатися, балакати й співати. */
    private void tavernEvening(Building tavern) {
        if (tavernSpot == null || c.getRandom().nextInt(900) == 0) tavernSpot = Tavern.spot(level(), tavern, c.getRandom());
        boolean there = go(tavernSpot, 1.4, 0.8);
        if (!there) return;
        if (!drinking && Tavern.hasAle(c.settlement)) {
            drinking = true;
            c.setItemInHand(InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(c.getRandom().nextInt(4) == 0 && c.settlement.economy.market.stock("mead") > 0
                    ? ua.simolab.aok.registry.ModContent.MEAD.get() : ua.simolab.aok.registry.ModContent.ALE.get()));
        }
        if (--cooldown > 0) return;
        cooldown = 40 + c.getRandom().nextInt(80);
        // Ковток: замах кухлем, звук, а після кількох — уже хитається.
        if (drinking) {
            sips++;
            c.swing(InteractionHand.MAIN_HAND);
            level().playSound(null, c.blockPosition(), SoundEvents.GENERIC_DRINK.value(), SoundSource.NEUTRAL, 0.35f, 0.9f + c.getRandom().nextFloat() * 0.2f);
        }
        if (sips > 3 && c.getRandom().nextInt(3) == 0) {
            // Хмільний крок убік.
            BlockPos step = c.blockPosition().offset(c.getRandom().nextInt(3) - 1, 0, c.getRandom().nextInt(3) - 1);
            c.getNavigation().moveTo(step.getX() + 0.5, step.getY(), step.getZ() + 0.5, 0.5);
        }
        List<CitizenEntity> near = level().getEntitiesOfClass(CitizenEntity.class, c.getBoundingBox().inflate(4), o -> o != c);
        if (!near.isEmpty()) look(near.get(c.getRandom().nextInt(near.size())).blockPosition().above());
        if (c.getRandom().nextInt(4) == 0) c.say(Tavern.line(c.settlement, c.getRandom(), sips, drinking));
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
    /** Драбина: [низ, верх], напрямок (1 угору, -1 донизу), куди ступити нагорі. */
    private BlockPos[] climbCol;
    private int climbDir;
    private BlockPos climbExit;

    /** Стовпчик драбини поруч із точкою (у межах 3 блоків, до 14 униз). */
    private BlockPos[] ladder(BlockPos near) {
        BlockPos best = null;
        for (BlockPos p : BlockPos.betweenClosed(near.offset(-3, -14, -3), near.offset(3, 1, 3)))
            if (level().getBlockState(p).is(Blocks.LADDER) && (best == null || p.distSqr(near) < best.distSqr(near))) best = p.immutable();
        if (best == null) return null;
        BlockPos lo = best, hi = best;
        while (level().getBlockState(lo.below()).is(Blocks.LADDER)) lo = lo.below();
        while (level().getBlockState(hi.above()).is(Blocks.LADDER)) hi = hi.above();
        return new BlockPos[] {lo, hi};
    }

    private void startClimb(BlockPos[] col, int dir, BlockPos exit) {
        climbCol = col;
        climbDir = dir;
        climbExit = exit;
        c.getNavigation().stop();
    }

    /** Підйом чи спуск драбиною блок за блоком. @return true, поки ліземо */
    private boolean climb() {
        if (climbCol == null) return false;
        BlockPos col = climbCol[0];
        double x = col.getX() + 0.5, z = col.getZ() + 0.5;
        c.getNavigation().stop();
        if (climbDir > 0 && c.getY() >= climbCol[1].getY() + 1.0) {
            // Нагорі: ступає з драбини на поміст до поста.
            climbCol = null;
            if (climbExit != null) c.getNavigation().moveTo(climbExit.getX() + 0.5, climbExit.getY(), climbExit.getZ() + 0.5, 0.7);
            return false;
        }
        if (climbDir < 0 && c.getY() <= climbCol[0].getY() + 0.05) {
            climbCol = null;
            return false;
        }
        c.setPos(Mth.lerp(0.3, c.getX(), x), c.getY(), Mth.lerp(0.3, c.getZ(), z));
        c.setDeltaMovement(0, climbDir > 0 ? 0.16 : -0.14, 0);
        if (c.tickCount % 8 == 0) level().playSound(null, c.blockPosition(), SoundEvents.LADDER_STEP, SoundSource.NEUTRAL, 0.4f, 1f);
        return true;
    }
    private int postCheck, postShift = -1;
    private BlockPos postRaw;

    private void patrol() {
        if (c.getTarget() != null) return;
        if (--postCheck <= 0) {
            // Пости розподіляються між вартовими й щочверть доби міняються: зміна караулу.
            postCheck = 100;
            List<BlockPos> posts = c.settlement.guardPosts();
            List<java.util.UUID> guards = c.settlement.citizens.stream().filter(o -> o.res.profession.id().equals("guard")).map(o -> o.id).sorted().toList();
            int i = guards.indexOf(c.data.id), shift = (int) (level().getDayTime() / 6000);
            int slot = i < 0 ? -1 : Math.floorMod(i + shift, Math.max(posts.size(), guards.size()));
            // Кому поста не вистачило, той обходить поселення. Свій пост не міняємо до зміни караулу.
            BlockPos fresh = slot >= 0 && slot < posts.size() ? posts.get(slot) : null;
            if (fresh != null && fresh.equals(postRaw) && shift == postShift) return;
            postRaw = fresh;
            postShift = shift;
            myPost = fresh;
            // Пост на землі (біля складу, на околиці) ставимо на справжню поверхню.
            if (myPost != null && (!level().getBlockState(myPost.below()).isSolid() || level().getBlockState(myPost).isSolid())) myPost = Settlement.surface(level(), myPost);
            // Пост над драбиною — вартовий ковзав би вниз-угору: ставимо його на сусідню підлогу.
            if (myPost != null && (level().getBlockState(myPost).is(Blocks.LADDER) || level().getBlockState(myPost.below()).is(Blocks.LADDER))) {
                BlockPos best = null;
                for (int dx = -2; dx <= 2 && best == null; dx++) for (int dz = -2; dz <= 2 && best == null; dz++) {
                    BlockPos q = myPost.offset(dx, 0, dz);
                    var below = level().getBlockState(q.below());
                    if (level().getBlockState(q).isAir() && level().getBlockState(q.above()).isAir() && below.isSolid() && !below.is(Blocks.LADDER)) best = q;
                }
                if (best != null) myPost = best;
            }
            c.guardPost = myPost;
        }
        // Спершу закінчити підйом чи спуск драбиною.
        if (climb()) return;
        if (myPost != null) {
            BlockPos at = myPost;
            double dy = at.getY() - c.getY();
            if (Math.abs(dy) > 2) {
                // Пост на башті або вартовий нагорі: шлях іде драбиною, як у людини.
                BlockPos[] col = ladder(dy > 0 ? at : c.blockPosition());
                if (col == null) {
                    myPost = null;
                    return;
                }
                if (dy > 0) {
                    if (go(col[0], 0.7, 0.8)) startClimb(col, 1, at);
                } else if (go(col[1].above(), 0.8, 0.6)) startClimb(col, -1, null);
                return;
            }
            if (!go(at, 1.2, 0.8)) return;
            if (c.tickCount % 80 == 0) look(at.offset(c.getRandom().nextInt(17) - 8, 0, c.getRandom().nextInt(17) - 8));
            return;
        }
        // Без поста, але нагорі башти: спершу злізти.
        BlockPos[] down = ladder(c.blockPosition());
        if (down != null && c.getY() - down[0].getY() > 2) {
            if (go(down[1].above(), 0.8, 0.6)) startClimb(down, -1, null);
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

    private boolean produce() {
        boolean ok = c.settlement.economy.liveCycle(c.data.res);
        if (ok) worked();
        return ok;
    }

    /** Робота видно: замах рукою та іскри / тріски біля робочого місця. */
    private void worked() {
        c.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        if (level() instanceof net.minecraft.server.level.ServerLevel sl) {
            var look = c.getLookAngle();
            sl.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT, c.getX() + look.x * 0.8, c.getEyeY() - 0.4, c.getZ() + look.z * 0.8, 5, 0.2, 0.2, 0.2, 0.05);
        }
    }

    private void work() {
        Building b = c.settlement.building(c.data.job);
        if (b == null) {
            // Безробітних немає: вільний житель стає підсобником на будові або носієм між ринком і майстернями.
            if (c.data.child()) wander(c.settlement.buildings.getFirst().entrance());
            else build(true);
            return;
        }
        switch (b.type) {
            case TOWN_HALL, BUILDER_YARD -> build();
            case FARM -> farm(b);
            case LUMBER_CAMP -> chop(b);
            case MINE -> dig(b);
            case HUNTER_LODGE -> hunt(b);
            case FISHERY -> fish(b);
            case TAVERN -> bartender(b);
            case TEMPLE, SHIPYARD, SCHOOL, INFIRMARY, STABLE -> wander(post(b));
            case BREWERY -> station(b, SoundEvents.BREWING_STAND_BREW, false);
            case APIARY -> station(b, SoundEvents.BEEHIVE_WORK, false);
            case SHEEPFOLD -> station(b, SoundEvents.SHEEP_SHEAR, false);
            case WEAVERY -> station(b, SoundEvents.WOOL_PLACE, false);
            case POTTERY -> station(b, SoundEvents.DECORATED_POT_INSERT, false);
            case CHARCOAL -> station(b, SoundEvents.FIRE_AMBIENT, true);
            case TANNERY -> station(b, SoundEvents.ARMOR_EQUIP_LEATHER.value(), false);
            case SMITHY -> station(b, SoundEvents.ANVIL_PLACE, false);
            case SAWMILL -> station(b, SoundEvents.AXE_STRIP, false);
            case STONEMASON -> station(b, SoundEvents.STONE_HIT, false);
            case BAKERY -> station(b, SoundEvents.FIRE_EXTINGUISH, false);
            default -> station(b, SoundEvents.WOOD_HIT, false);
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
            else if (b.type == BuildingType.BREWERY) brew();
            else produce();
            cooldown = pace();
        }
    }

    /** Пивовар: ель, а коли елю вдосталь і є мед — медовуха. */
    private void brew() {
        var e = c.settlement.economy;
        if (e.market.stock("ale") > 30 && e.market.stock("honey") >= 3 && e.liveCycle(c.data.res, Goods.PROFESSIONS.get(Goods.MEAD_BREWER))) return;
        produce();
    }

    /** Корчмар: удень прибирає й носить бочки, увечері стоїть за стійкою й наливає. */
    private void bartender(Building b) {
        BlockPos at = post(b);
        if (!go(at, 1.2, 0.9)) return;
        look(at.relative(b.front).above());
        if (!Tavern.evening(level()) || --cooldown > 0) return;
        cooldown = 50 + c.getRandom().nextInt(40);
        c.swing(InteractionHand.MAIN_HAND);
        c.setItemInHand(InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(ua.simolab.aok.registry.ModContent.ALE.get()));
        level().playSound(null, c.blockPosition(), SoundEvents.BOTTLE_FILL, SoundSource.NEUTRAL, 0.6f, 0.8f + c.getRandom().nextFloat() * 0.3f);
        if (level() instanceof net.minecraft.server.level.ServerLevel sl)
            sl.sendParticles(net.minecraft.core.particles.ParticleTypes.SPLASH, c.getX(), c.getEyeY() - 0.3, c.getZ(), 6, 0.2, 0.1, 0.2, 0.05);
        if (c.getRandom().nextInt(5) == 0) c.say(net.minecraft.network.chat.Component.translatable("talk.age_of_kingdoms.bar" + c.getRandom().nextInt(6)));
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

    /** Іти строєм за ватажком: на корабель із ним, бити його кривдників, не відставати. */
    private void follow(net.minecraft.server.level.ServerPlayer leader) {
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
        // Далеко відстав: біжить бігом (без телепортів).
        if (c.distanceToSqr(leader) > 40 * 40) {
            go(leader.blockPosition(), 3, 1.45);
            return;
        }
        // Місце в строю перераховується раз на пів секунди: для великої дружини це помітно дешевше.
        if (formAt == null || (c.tickCount + c.getId()) % 10 == 0) formAt = Settlement.surface(level(), slot(leader.blockPosition(), leader.getDirection()));
        go(formAt, 1.5, c.distanceToSqr(leader) > 100 ? 1.3 : 1.0);
    }

    private void army(boolean day) {
        var a = c.settlement.army;
        // Розрахунок облогового знаряддя: стоїть на своєму місці біля нього й котить/заряджає.
        SiegeEntity engine = c.crewOf;
        if (engine != null && engine.isAlive() && engine.level() == level()) {
            if (c.getTarget() != null && c.getTarget().distanceToSqr(engine) < 64) return;
            int i = Math.max(0, engine.crewIndex(c.data.id));
            var slot = engine.crewSlot(i);
            if (c.distanceToSqr(slot) > 2.2) {
                if ((c.tickCount + c.getId()) % 10 == 0 || c.getNavigation().isDone()) c.getNavigation().moveTo(slot.x, slot.y, slot.z, c.distanceToSqr(slot) > 64 ? 1.3 : 1.0);
            }
            else {
                c.getNavigation().stop();
                look(engine.blockPosition().above());
            }
            return;
        }
        if (engine != null) c.crewOf = null;
        // Воїни окремих загонів чекають наказу свого полководця в таборі, а не йдуть за гравцем.
        var squad = c.settlement.squadOf(c.data.id);
        if (squad != null) {
            // Загін, який гравець веде сам, іде за ним так само, як дружина.
            var lead = squad.led == null ? null : level().getServer().getPlayerList().getPlayer(squad.led);
            if (lead != null && lead.level() == level()) follow(lead);
            else train(day);
            return;
        }
        net.minecraft.server.level.ServerPlayer leader = a.player == null ? null : level().getServer().getPlayerList().getPlayer(a.player);
        if (leader != null && leader.level() != level()) leader = null;
        switch (a.mode) {
            case FOLLOW -> {
                if (leader == null) { train(day); return; }
                follow(leader);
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
                // Далеко, і ніхто з гравців не бачить: дружина вже на місці (дорога між містами не вантажить світ).
                if (c.blockPosition().distSqr(hall) > 120 * 120 && level().getNearestPlayer(c, 48) == null) {
                    BlockPos at = Settlement.surface(level(), slot(hall, Direction.NORTH));
                    if (level().isLoaded(at)) {
                        c.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
                        return;
                    }
                }
                if (c.blockPosition().distSqr(hall) > 40 * 40) {
                    // Іде до іншого свого села пішки, крок за кроком.
                    BlockPos step = c.blockPosition().offset(Mth.clamp(hall.getX() - c.getBlockX(), -16, 16), 0, Mth.clamp(hall.getZ() - c.getBlockZ(), -16, 16));
                    go(Settlement.surface(level(), step), 2, 1.1);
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
        // Набіг веде ватажок: дружина йде за ним строєм, а за 60 блоків від ворожої ратуші кидається на штурм.
        if (leader != null && leader.blockPosition().distSqr(hall) > 60 * 60) {
            if (c.distanceToSqr(leader) > 40 * 40) go(leader.blockPosition(), 3, 1.45);
            else {
                if (formAt == null || (c.tickCount + c.getId()) % 10 == 0) formAt = Settlement.surface(level(), slot(leader.blockPosition(), leader.getDirection()));
                go(formAt, 1.5, c.distanceToSqr(leader) > 100 ? 1.3 : 1.0);
            }
            return;
        }
        if (c.blockPosition().distSqr(hall) > 40 * 40) {
            BlockPos step = c.blockPosition().offset(Mth.clamp(hall.getX() - c.getBlockX(), -16, 16), 0, Mth.clamp(hall.getZ() - c.getBlockZ(), -16, 16));
            go(Settlement.surface(level(), step), 2, 1.2);
            return;
        }
        go(Settlement.surface(level(), slot(hall, Direction.NORTH)), 2, 1.15);
        // Біля ратуші й нікого, хто боронить: поселення взяте.
        if (c.tickCount % 40 == 0 && c.blockPosition().distSqr(hall) < 12 * 12) {
            boolean defended = level().getEntitiesOfClass(CitizenEntity.class, new net.minecraft.world.phys.AABB(hall).inflate(48, 16, 48), o -> o.settlement == enemy && o.isGuard() && o.isAlive()).size() > 0;
            // Місто не падає за мить: треба 60 секунд утримати ратушу, поки не лишилось жодного оборонця.
            long now = level().getGameTime();
            if (defended) enemy.captureHold = 0;
            else if (enemy.holdTick != now) {
                enemy.holdTick = now;
                enemy.captureHold += 40;
                if (enemy.captureHold >= 1200) {
                    enemy.captureHold = 0;
                    c.settlement.plunder(level(), enemy);
                }
            }
        }
    }

    private Settlement byId(java.util.UUID id) {
        if (id == null) return null;
        for (Settlement s : ua.simolab.aok.world.WorldState.get(level().getServer()).settlements) if (s.id.equals(id)) return s;
        return null;
    }

    /** Удень дружина вчиться біля казарми, увечері відпочиває. */
    private void train(boolean day) {
        // Після набігу чи захисту воїн застряг далеко від дому, і гравця поруч немає — вертається одразу.
        BlockPos homeHall = c.settlement.buildings.getFirst().entrance();
        if (c.blockPosition().distSqr(homeHall) > 150 * 150 && level().getNearestPlayer(c, 48) == null) {
            BlockPos at = Settlement.surface(level(), near(homeHall, c.getRandom().nextInt(9) - 4, -3 - c.getRandom().nextInt(4)));
            if (level().isLoaded(at)) c.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
            else {
                // Дім не завантажений: воїн з'явиться там, щойно хтось туди прийде.
                c.data.last = null;
                c.discard();
            }
            return;
        }
        Building b = c.settlement.buildings.stream().filter(x -> x.type == BuildingType.BARRACKS && x.done()).findFirst().orElse(null);
        if (b == null) {
            leisure();
            return;
        }
        // Місце в строю на плацу: першим стоїть десятник (найдосвідченіший), решта — рядами перед опудалами.
        List<ua.simolab.aok.world.CitizenData> drill = new ArrayList<>();
        for (ua.simolab.aok.world.CitizenData o : c.settlement.citizens) if (o.warrior() && !o.away && !c.settlement.inSquad(o.id)) drill.add(o);
        drill.sort((x, y) -> y.xp - x.xp);
        int i = drill.indexOf(c.data);
        if (!day) {
            // Увечері — біля казарми, а не по всьому місту.
            if (go(near(b.entrance(), (i % 7) - 3, -2 - i % 3), 2, 0.8) && c.tickCount % 120 == 0) look(b.entrance());
            return;
        }
        int far = -9 - b.level;
        boolean sergeant = i == 0;
        BlockPos local = sergeant ? new BlockPos(-6, 0, -5) : new BlockPos(-4 + ((i - 1) % 5) * 2, 0, far + 2 + ((i - 1) / 5) % 4 * 2);
        BlockPos at = b.toWorld(local);
        if (!go(at, 1.2, 0.9)) return;
        if (--cooldown > 0) return;
        cooldown = 25 + c.getRandom().nextInt(15);
        if (sergeant) {
            // Десятник дивиться на стрій і подає команди.
            look(b.toWorld(new BlockPos(0, 1, far + 4)));
            if (c.getRandom().nextInt(6) == 0) c.say(net.minecraft.network.chat.Component.translatable("talk.age_of_kingdoms.drill" + c.getRandom().nextInt(5)));
            return;
        }
        look(b.toWorld(new BlockPos(local.getX(), 1, far)));
        c.swing(InteractionHand.MAIN_HAND);
        // Удар по опудалу — глухий звук сіна й дерева, а не бою.
        level().playSound(null, c.blockPosition(), SoundEvents.WOOD_HIT, SoundSource.NEUTRAL, 0.25f, 0.8f + c.getRandom().nextFloat() * 0.3f);
        c.data.res.cyclesToday++;
    }

    private void build() { build(false); }

    /** @param helper підсобник: без професії, носить і кладе повільніше за будівельника */
    private void build(boolean helper) {
        Building b = c.settlement.unfinishedFor(c.data);
        if (b == null) {
            if (helper) carry();
            else wander(c.settlement.buildings.getFirst().entrance());
            return;
        }
        // Мур довгий: будівельник іде вздовж нього до наступного блока, а куди не пройти (вода, урвище), туди перебирається.
        if (b.type == BuildingType.WALL) {
            BlockPos np = b.nextPos();
            if (c.blockPosition().distSqr(np) > 100) {
                BlockPos e = Settlement.surface(level(), np);
                // Куди не дійти (вода, урвище): довго не може підійти — кладе з того місця, де стоїть
                // (як з риштувань), а не телепортується й не зупиняє все будівництво.
                if (!go(e, 6, 1.0) && stuck < 300) return;
            }
        } else if (!go(Settlement.surface(level(), b.entrance()), 5, 1.0) && stuck < 400) return;
        if (--cooldown > 0) return;
        cooldown = helper ? 14 : 5;
        if (!b.pay(c.settlement.economy.market)) {
            // Чекає на матеріал біля будови, поки його хтось не привезе.
            cooldown = 60;
            return;
        }
        BlockPos placed = b.buildNext(level());
        // На мурі кладе по кілька блоків за раз, інакше кільце будувалося б тижнями.
        if (b.type == BuildingType.WALL) for (int k = 0; k < 10 && placed != null && !b.done() && (stuck >= 300 || b.nextPos().closerThan(c.blockPosition(), 10)); k++) {
            if (!b.pay(c.settlement.economy.market)) break;
            b.buildNext(level());
        }
        if (placed != null) act(placed, level().getBlockState(placed).getSoundType().getPlaceSound(), true);
        if (b.done()) c.settlement.finished(level(), b);
    }

    private BlockPos carryTo;
    private boolean carrying;

    /** Носій: бере ношу на ринку чи складі й несе до майстерні, потім назад. */
    private void carry() {
        var s = c.settlement;
        if (carryTo == null) {
            List<Building> spots = new ArrayList<>();
            for (Building o : s.buildings) if (o.done() && (carrying ? o.type.jobs > 0 && o.type != BuildingType.MARKET : o.type == BuildingType.MARKET || o.type == BuildingType.WAREHOUSE || o.type == BuildingType.GRANARY)) spots.add(o);
            if (spots.isEmpty()) {
                wander(s.buildings.getFirst().entrance());
                return;
            }
            carryTo = Settlement.surface(level(), spots.get(c.getRandom().nextInt(spots.size())).entrance());
        }
        if (!go(carryTo, 2, carrying ? 0.8 : 1.0)) return;
        carrying = !carrying;
        c.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, carrying ? new net.minecraft.world.item.ItemStack(Blocks.BARREL) : net.minecraft.world.item.ItemStack.EMPTY);
        c.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        carryTo = null;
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
            if (c.settlement.economy.gather(c.data.res, "wheat", 1 + c.getRandom().nextInt(2)) > 0) {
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
        if (c.settlement.economy.gather(c.data.res, "log", logs) > 0) { c.data.res.cyclesToday++; worked(); }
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
        if (c.settlement.economy.gather(c.data.res, "meat", meat) > 0) { c.data.res.cyclesToday++; worked(); }
        if (hide) c.settlement.economy.gather(c.data.res, "leather", 1);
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
        if (c.settlement.economy.gather(c.data.res, "fish", 1) > 0) { c.data.res.cyclesToday++; worked(); }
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
        if (good != null) c.settlement.economy.gather(c.data.res, good, n);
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
