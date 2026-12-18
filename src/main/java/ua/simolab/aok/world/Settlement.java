package ua.simolab.aok.world;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.levelgen.Heightmap;
import ua.simolab.aok.AgeOfKingdoms;
import ua.simolab.aok.core.economy.SettlementEconomy;
import ua.simolab.aok.culture.Culture;
import ua.simolab.aok.entity.BanditEntity;
import ua.simolab.aok.entity.CitizenEntity;
import ua.simolab.aok.registry.ModContent;
import ua.simolab.aok.test.SelfTest;

public final class Settlement {
    public static final int MAX_POPULATION = 32;
    public static final int RADIUS = 96;

    public final UUID id;
    public final Culture culture;
    public final BlockPos center;
    public String name;
    public UUID owner;
    public final Set<UUID> members = new HashSet<>();
    public final SettlementEconomy economy;
    public final List<Building> buildings = new ArrayList<>();
    public final List<CitizenData> citizens = new ArrayList<>();
    public int stage = 1;
    private long lastDay = -1;
    private long lastTime = -1;
    /** Свіжі події, про які жителі розмовляють між собою. */
    public final java.util.ArrayDeque<Component> news = new java.util.ArrayDeque<>();
    private int liveTicks;
    private int newcomerDays;
    private int daysSinceRaid;
    private boolean raidToday;

    public Settlement(UUID id, Culture culture, BlockPos center, String name, UUID owner) {
        this.id = id;
        this.culture = culture;
        this.center = center.immutable();
        this.name = name;
        this.owner = owner;
        this.economy = new SettlementEconomy(Goods.newMarket(), "bread", "log", Goods.EXPORTS, 500, 10, 10);
        this.economy.hasMarket = false;
        this.economy.simulateWork = false;
        this.economy.foodGoods = Goods.FOOD;
    }

    public void news(Component c) {
        news.addFirst(c);
        while (news.size() > 6) news.removeLast();
    }

    /** Стартові запаси та перші чотири жителі. */
    void start(RandomSource random) {
        // Невеликий запас з дому: хліб на кілька днів і трохи матеріалу. Далі все добувають самі.
        economy.market.add("bread", 16);
        economy.market.add("log", 32);
        economy.market.add("cobblestone", 16);
        for (int i = 0; i < 4; i++) addCitizen(random);
        assign();
    }

    public CitizenData addCitizen(RandomSource random) {
        int skin = random.nextInt(4);
        boolean female = skin == 3 || skin == 2;
        if (culture == Culture.ENGLISH) female = skin >= 2;
        CitizenData c = new CitizenData(UUID.randomUUID(), culture.randomName(random, female), skin, Goods.PROFESSIONS.get(Goods.NONE), 20);
        citizens.add(c);
        economy.residents.add(c.res);
        return c;
    }

    public void removeCitizen(CitizenData c) {
        citizens.remove(c);
        economy.residents.remove(c.res);
        assign();
    }

    public CitizenData citizen(UUID cid) {
        for (CitizenData c : citizens) if (c.id.equals(cid)) return c;
        return null;
    }

    public Building building(UUID bid) {
        if (bid != null) for (Building b : buildings) if (b.id.equals(bid)) return b;
        return null;
    }

    public Building unfinished() {
        for (Building b : buildings) if (!b.done()) return b;
        return null;
    }

    public int count(BuildingType t) { return (int) buildings.stream().filter(b -> b.type == t && b.done()).count(); }

    public int beds() { return buildings.stream().filter(b -> b.done() || b.type == BuildingType.TOWN_HALL).mapToInt(Settlement::beds).sum(); }

    /** Ліжка рахуються з креслення: прибудови поліпшених будинків додають місця. */
    private static int beds(Building b) {
        if (b.type == BuildingType.TOWN_HALL || b.type == BuildingType.HOUSE || b.type == BuildingType.BARRACKS || b.type == BuildingType.TAVERN) return b.print().beds.size();
        return b.type.beds;
    }

    /** Робочі місця ростуть із рівнем будівлі. */
    public static int jobs(Building b) { return b.type.jobs == 0 ? 0 : b.type.jobs + b.level - 1; }

    /** Найвищий рівень будівлі цього типу, щоб показати в меню. */
    public int level(BuildingType t) { return buildings.stream().filter(b -> b.type == t && b.done()).mapToInt(b -> b.level).max().orElse(0); }

    /** Вплив будівель: склади, комора, затишок. Перераховується після кожної будови й щоранку. */
    public void effects() {
        int wells = 0;
        double comfort = 0, cap = 1 + 0.25 * (buildings.getFirst().level - 1), food = 0;
        for (Building b : buildings) {
            if (!b.done()) continue;
            switch (b.type) {
                case WELL -> wells++;
                case TAVERN -> comfort += 4 + 2 * b.level;
                case TEMPLE -> comfort += 5 + 3 * b.level;
                case BATHHOUSE -> comfort += 3 + 2 * b.level;
                case WAREHOUSE -> cap += 0.5 * b.level;
                case GRANARY -> food += 0.5 * b.level;
                default -> {}
            }
        }
        economy.comfort = Math.min(25, comfort + 3 * Math.min(2, wells));
        economy.capFactor = cap;
        economy.foodCapFactor = cap + food;
    }

    /** Поліпшує найближчу до гравця готову будівлю цього типу. @return помилка або null */
    public Component upgradeNearest(ServerLevel level, BlockPos near, BuildingType t) {
        if (!t.upgradable()) return msg("no_upgrade");
        if (unfinished() != null) return msg("busy");
        Building best = null;
        for (Building b : buildings) if (b.type == t && b.done() && b.level < BuildingType.MAX_LEVEL && (best == null || b.center().distSqr(near) < best.center().distSqr(near))) best = b;
        if (best == null) return msg("no_upgrade");
        if (best.level + 1 > stage + 1) return msg("upgrade_stage");
        if (!economy.spend("upgrade", t.coins(best.level + 1))) return msg("no_money", t.coins(best.level + 1));
        best.upgrade();
        best.prepareGround(level, List.copyOf(buildings));
        tell(level, msg("upgrading", t.title(), best.level));
        return null;
    }

    /** Де мають стояти вартові: біля ратуші, біля головних воріт, на баштах. Головні ворота першими. */
    public List<BlockPos> guardPosts() {
        List<BlockPos> out = new ArrayList<>();
        Building hall = buildings.getFirst();
        if (hall.done()) out.addAll(hall.toWorld(hall.print().posts));
        Building wall = Walls.current(this);
        if (wall != null && wall.done()) {
            List<BlockPos> w = new ArrayList<>(wall.toWorld(wall.print().posts));
            BlockPos main = hall.center().relative(hall.front, wall.wallRadius);
            w.sort(java.util.Comparator.comparingDouble(p -> p.distSqr(main)));
            out.addAll(w);
        }
        for (Building b : buildings) if (b.type == BuildingType.WATCHTOWER && b.done()) out.addAll(b.toWorld(b.print().posts));
        return out;
    }

    private long workers(Building b) { return citizens.stream().filter(c -> b.id.equals(c.job)).count(); }

    /** Роздає вільні ліжка та роботу. Перший завжди будівельник, далі їжа, потім решта. */
    public void assign() {
        for (CitizenData c : citizens) {
            if (building(c.home) == null) c.home = null;
            if (building(c.job) == null) setJob(c, null);
            if (c.home == null) for (Building b : buildings) {
                if ((b.done() || b.type == BuildingType.TOWN_HALL) && citizens.stream().filter(o -> b.id.equals(o.home)).count() < beds(b)) {
                    c.home = b.id;
                    break;
                }
            }
        }
        BuildingType[] order = {BuildingType.TOWN_HALL, BuildingType.FARM, BuildingType.BAKERY, BuildingType.LUMBER_CAMP, BuildingType.MARKET,
                BuildingType.MINE, BuildingType.SMITHY, BuildingType.HUNTER_LODGE, BuildingType.FISHERY, BuildingType.BARRACKS, BuildingType.WATCHTOWER,
                BuildingType.TAVERN, BuildingType.TEMPLE};
        for (int round = 0; round < 5; round++) for (BuildingType t : order) for (Building b : buildings) {
            if (b.type != t || !(b.done() || t == BuildingType.TOWN_HALL) || workers(b) >= Math.min(jobs(b), round + 1)) continue;
            for (CitizenData c : citizens) if (c.job == null) {
                setJob(c, b);
                break;
            }
        }
        economy.hasMarket = citizens.stream().anyMatch(c -> c.res.profession.id().equals("trader"));
    }

    public void setJob(CitizenData c, Building b) {
        c.job = b == null ? null : b.id;
        c.res.employed = b != null;
        c.res.profession = Goods.PROFESSIONS.get(b == null ? Goods.NONE : b.type.profession);
    }

    /** Наступна професія, для якої є вільне місце. */
    public void cycleJob(CitizenData c) {
        List<Building> free = new ArrayList<>();
        for (Building b : buildings) if (b.type.jobs > 0 && (b.done() || b.type == BuildingType.TOWN_HALL) && (b.id.equals(c.job) || workers(b) < jobs(b))) free.add(b);
        int at = -1;
        for (int i = 0; i < free.size(); i++) if (free.get(i).id.equals(c.job)) at = i;
        setJob(c, at + 1 < free.size() ? free.get(at + 1) : null);
        economy.hasMarket = citizens.stream().anyMatch(o -> o.res.profession.id().equals("trader"));
    }

    public boolean mayManage(ServerPlayer p) { return p.getUUID().equals(owner) || members.contains(p.getUUID()) || p.hasPermissions(2); }

    public boolean isLive(ServerLevel level) {
        if (!level.isLoaded(center)) return false;
        if (SelfTest.MODE.equals("server")) return true;
        for (ServerPlayer p : level.players()) if (p.blockPosition().closerThan(center, RADIUS + 32)) return true;
        return false;
    }

    public void tell(ServerLevel level, Component message) {
        for (ServerPlayer p : level.getServer().getPlayerList().getPlayers())
            if (p.getUUID().equals(owner) || members.contains(p.getUUID())) p.sendSystemMessage(message);
    }

    static net.minecraft.network.chat.MutableComponent msg(String key, Object... args) { return Component.translatable("msg." + AgeOfKingdoms.ID + "." + key, args); }

    /** @return true, якщо стан змінився і його треба зберегти */
    boolean tick(ServerLevel level) {
        long time = level.getDayTime();
        long day = Math.floorDiv(time, 24000L);
        boolean live = isLive(level);
        boolean dirty = false;
        if (live) liveTicks++;
        if (lastDay < 0) lastDay = day;
        if (lastTime < 0) lastTime = time;
        // Новий ранок: годинник перейшов на наступну добу, гравці проспали ніч
        // або хтось перевів час назад на ранок (/time set day).
        int days = 0;
        if (day > lastDay) days = (int) Math.min(30, day - lastDay);
        else if (time < lastTime - 1000 && Math.floorMod(time, 24000L) < 3000) days = 1;
        lastDay = day;
        lastTime = time;
        if (days > 0) {
            double offline = Mth.clamp(1 - liveTicks / 20000.0, 0, 1);
            for (int i = 0; i < days; i++) newDay(level, i == 0 ? offline : 1);
            liveTicks = 0;
            dirty = true;
        }
        if (!live) return dirty;

        // Ратуша зводиться сама: засновники прийшли з готовим планом.
        Building hall = buildings.getFirst();
        if (!hall.done() && hall.level == 1) {
            for (int i = 0; i < 4 && !hall.done(); i++) hall.buildNext(level);
            if (hall.done()) finished(level, hall);
            dirty = true;
        }
        long t = time % 24000;
        if (t > 13500 && t < 14500 && raidToday) {
            raidToday = false;
            raid(level);
        }
        if (level.getGameTime() % 40 == 0) {
            for (CitizenData c : citizens) {
                if (c.respawnDelay > 0) c.respawnDelay--;
                else if (!CitizenEntity.isLive(c.id)) spawn(level, c);
            }
            dirty = true;
        }
        return dirty;
    }

    private void spawn(ServerLevel level, CitizenData c) {
        BlockPos at = c.last;
        if (at == null || !at.closerThan(center, RADIUS + 40) || !level.isLoaded(at) || !free(level, at)) at = surface(level, buildings.getFirst().entrance());
        if (!level.isLoaded(at)) return;
        CitizenEntity e = new CitizenEntity(ModContent.CITIZEN.get(), level);
        e.bind(this, c);
        e.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.random.nextFloat() * 360, 0);
        level.addFreshEntity(e);
    }

    private static boolean free(ServerLevel level, BlockPos p) {
        return level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
                && !level.getBlockState(p.below()).getCollisionShape(level, p.below()).isEmpty();
    }

    public static BlockPos surface(ServerLevel level, BlockPos p) { return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p); }

    public void finished(ServerLevel level, Building b) {
        if (b.type == BuildingType.WALL) Walls.finished(level, this, b);
        effects();
        assign();
        tell(level, msg("finished", b.type.title()));
        news(Component.translatable("talk.age_of_kingdoms.built", b.type.title()));
        if (b.type != BuildingType.TOWN_HALL && b.type != BuildingType.WALL && b.level == 1) Roads.pave(level, this, b);
        level.playSound(null, b.center(), SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 0.8f, 1f);
    }

    private void newDay(ServerLevel level, double offline) {
        effects();
        economy.tickDay(offline);
        // Платня варті понад звичайну зарплату: військо коштує грошей.
        for (CitizenData c : citizens) if (c.res.profession.id().equals("guard") && !economy.spend("guards", Math.max(1, economy.wage / 2))) break;
        int n = citizens.size();
        if (n < Math.min(beds(), MAX_POPULATION) && economy.happiness >= 45 && economy.market.stock("bread") >= n) {
            if (++newcomerDays >= 1) {
                newcomerDays = 0;
                int come = economy.happiness > 70 && n + 2 <= beds() ? 2 : 1;
                for (int i = 0; i < come; i++) {
                    String who = addCitizen(level.random).res.name;
                    tell(level, msg("arrived", who, name));
                    news(Component.translatable("talk.age_of_kingdoms.arrived", who));
                }
                assign();
            }
        } else if (economy.happiness < 35 && n > 2) {
            CitizenData gone = citizens.get(level.random.nextInt(n));
            tell(level, msg("left", gone.res.name));
            removeCitizen(gone);
        }
        updateStage(level);
        daysSinceRaid++;
        if (citizens.size() >= 8 && daysSinceRaid >= 5 && level.random.nextInt(4) == 0 && level.getDifficulty() != Difficulty.PEACEFUL) {
            daysSinceRaid = 0;
            raidToday = true;
        }
    }

    private void updateStage(ServerLevel level) {
        int s = 1;
        if (citizens.size() >= 10 && count(BuildingType.BAKERY) > 0 && count(BuildingType.SMITHY) > 0 && count(BuildingType.MARKET) > 0 && economy.happiness >= 55) s = 2;
        if (s == 2 && citizens.size() >= 24 && count(BuildingType.BARRACKS) >= 2 && economy.happiness >= 60) s = 3;
        if (s > stage) {
            stage = s;
            tell(level, msg("stage", name, Component.translatable("stage." + AgeOfKingdoms.ID + "." + s)));
            news(Component.translatable("talk.age_of_kingdoms.stage", Component.translatable("stage." + AgeOfKingdoms.ID + "." + s)));
        }
    }

    public int raid(ServerLevel level) {
        double a = level.random.nextDouble() * Math.PI * 2;
        BlockPos from = surface(level, center.offset((int) (Math.cos(a) * 48), 0, (int) (Math.sin(a) * 48)));
        int n = Mth.clamp(citizens.size() / 5, 2, 5);
        for (int i = 0; i < n; i++) {
            BlockPos at = surface(level, from.offset(level.random.nextInt(5) - 2, 0, level.random.nextInt(5) - 2));
            if (!level.isLoaded(at)) continue;
            BanditEntity b = new BanditEntity(ModContent.BANDIT.get(), level);
            b.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
            b.raid(this);
            level.addFreshEntity(b);
        }
        tell(level, msg("raid", name));
        news(Component.translatable("talk.age_of_kingdoms.raid"));
        level.playSound(null, center, SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 8f, 1f);
        return n;
    }

    public void died(ServerLevel level, CitizenData c) {
        tell(level, msg("died", c.res.name));
        news(Component.translatable("talk.age_of_kingdoms.died", c.res.name));
        economy.happiness = Math.max(0, economy.happiness - 6);
        removeCitizen(c);
    }

    // ---- збереження

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putString("id", id.toString());
        t.putString("culture", culture.id);
        t.putLong("center", center.asLong());
        t.putString("name", name);
        t.putString("owner", owner.toString());
        ListTag m = new ListTag();
        for (UUID u : members) {
            CompoundTag e = new CompoundTag();
            e.putString("id", u.toString());
            m.add(e);
        }
        t.put("members", m);
        t.putInt("stage", stage);
        t.putLong("last_day", lastDay);
        t.putLong("last_time", lastTime);
        t.putInt("live_ticks", liveTicks);
        t.putInt("raid_days", daysSinceRaid);
        t.putBoolean("raid_today", raidToday);
        SettlementEconomy.State s = economy.save();
        CompoundTag e = new CompoundTag();
        e.putInt("version", s.version());
        e.putInt("day", s.day());
        e.putLong("treasury", s.treasury());
        e.putInt("wage", s.wage());
        e.putInt("tax", s.taxPercent());
        e.putDouble("happiness", s.happiness());
        e.putLong("trade", s.tradeBalance());
        CompoundTag stock = new CompoundTag(), demand = new CompoundTag();
        s.stock().forEach(stock::putInt);
        s.demand().forEach(demand::putDouble);
        e.put("stock", stock);
        e.put("demand", demand);
        t.put("economy", e);
        ListTag bs = new ListTag(), cs = new ListTag();
        for (Building b : buildings) bs.add(b.save());
        for (CitizenData c : citizens) cs.add(c.save());
        t.put("buildings", bs);
        t.put("citizens", cs);
        return t;
    }

    public static Settlement load(CompoundTag t) {
        Culture culture = Culture.byId(t.getStringOr("culture", "nord"));
        Settlement s = new Settlement(UUID.fromString(t.getStringOr("id", "")), culture, BlockPos.of(t.getLongOr("center", 0)),
                t.getStringOr("name", "?"), UUID.fromString(t.getStringOr("owner", "")));
        ListTag m = t.getListOrEmpty("members");
        for (int i = 0; i < m.size(); i++) s.members.add(UUID.fromString(m.getCompoundOrEmpty(i).getStringOr("id", "")));
        s.stage = t.getIntOr("stage", 1);
        s.lastDay = t.getLongOr("last_day", -1);
        s.lastTime = t.getLongOr("last_time", -1);
        s.liveTicks = t.getIntOr("live_ticks", 0);
        s.daysSinceRaid = t.getIntOr("raid_days", 0);
        s.raidToday = t.getBooleanOr("raid_today", false);
        CompoundTag e = t.getCompoundOrEmpty("economy");
        Map<String, Integer> stock = new TreeMap<>();
        Map<String, Double> demand = new TreeMap<>();
        CompoundTag st = e.getCompoundOrEmpty("stock"), de = e.getCompoundOrEmpty("demand");
        for (String g : Goods.ORDER) {
            stock.put(g, st.getIntOr(g, 0));
            demand.put(g, de.getDoubleOr(g, 0));
        }
        s.economy.load(new SettlementEconomy.State(e.getIntOr("version", SettlementEconomy.SAVE_VERSION), e.getIntOr("day", 0), e.getLongOr("treasury", 0),
                e.getIntOr("wage", 10), e.getIntOr("tax", 10), e.getDoubleOr("happiness", 60), e.getLongOr("trade", 0), stock, demand, List.of()), Goods.PROFESSIONS);
        ListTag bs = t.getListOrEmpty("buildings"), cs = t.getListOrEmpty("citizens");
        for (int i = 0; i < bs.size(); i++) s.buildings.add(Building.load(bs.getCompoundOrEmpty(i), culture));
        for (int i = 0; i < cs.size(); i++) {
            CitizenData c = CitizenData.load(cs.getCompoundOrEmpty(i));
            s.citizens.add(c);
            s.economy.residents.add(c.res);
        }
        s.assign();
        s.effects();
        return s;
    }

    /** Знімок для меню. */
    public CompoundTag snapshot(ServerPlayer viewer) {
        CompoundTag t = new CompoundTag();
        t.putString("id", id.toString());
        t.putString("name", name);
        t.putString("culture", culture.id);
        t.putInt("stage", stage);
        t.putInt("day", economy.day() + 1);
        t.putLong("treasury", economy.treasury);
        t.putDouble("happiness", economy.happiness);
        t.putInt("beds", Math.min(beds(), MAX_POPULATION));
        t.putInt("wage", economy.wage);
        t.putInt("tax", economy.taxPercent);
        t.putLong("trade", economy.tradeBalance);
        t.putBoolean("manage", mayManage(viewer));
        ListTag goods = new ListTag();
        for (String g : Goods.ORDER) {
            CompoundTag e = new CompoundTag();
            e.putString("id", g);
            e.putInt("stock", economy.market.stock(g));
            e.putInt("price", economy.market.price(g));
            e.putInt("base", economy.market.basePrice(g));
            goods.add(e);
        }
        t.put("goods", goods);
        ListTag cs = new ListTag();
        for (CitizenData c : citizens) {
            CompoundTag e = new CompoundTag();
            e.putString("id", c.id.toString());
            e.putString("name", c.res.name);
            e.putString("job", c.res.profession.id());
            e.putLong("wallet", c.res.wallet);
            e.putBoolean("hungry", c.res.hungryDays > 0);
            e.putBoolean("home", c.home != null);
            cs.add(e);
        }
        t.put("citizens", cs);
        CompoundTag built = new CompoundTag();
        for (BuildingType b : BuildingType.values()) built.putInt(b.id, count(b));
        t.put("built", built);
        // Ціни замовлення й поліпшення: колоди, кругляк, монети.
        CompoundTag costs = new CompoundTag(), levels = new CompoundTag();
        for (BuildingType b : BuildingType.values()) {
            int[] c = b == BuildingType.WALL ? Walls.cost(culture, Walls.radiusFor(this)) : new int[] {b.logs, b.cobble, b.coins(1)};
            costs.putIntArray(b.id, c);
            levels.putInt(b.id, level(b));
        }
        t.put("costs", costs);
        t.put("levels", levels);
        Building w = Walls.current(this);
        t.putInt("wall_r", w == null ? 0 : w.wallRadius);
        t.putInt("wall_next", Walls.radiusFor(this));
        CompoundTag ledger = new CompoundTag();
        economy.yesterday.forEach(ledger::putLong);
        t.put("ledger", ledger);
        Building u = unfinished();
        if (u != null) {
            if (u.waiting != null) t.putString("waiting", u.waiting);
            t.putString("now", u.type.id);
            t.putInt("now_percent", u.progress * 100 / u.total());
        }
        ListTag notes = new ListTag();
        note(notes, u != null && u.waiting != null, u != null && "cobblestone".equals(u.waiting) ? "wait_cobble" : "wait_logs", 0);
        note(notes, economy.unfed() > 0, "hungry", economy.unfed());
        note(notes, economy.market.stock("bread") < citizens.size() * 3, "food", 0);
        note(notes, economy.unpaid() > 0, "unpaid", 0);
        note(notes, citizens.size() >= beds(), "homeless", 0);
        long jobless = citizens.stream().filter(c -> c.job == null).count();
        note(notes, jobless > 0, "jobless", (int) jobless);
        note(notes, citizens.stream().noneMatch(c -> c.res.profession.id().equals("builder")), "no_builder", 0);
        note(notes, citizens.size() >= 7 && citizens.stream().noneMatch(c -> c.res.profession.id().equals("guard")), "no_guard", 0);
        note(notes, notes.isEmpty(), "ok", 0);
        t.put("notes", notes);
        return t;
    }

    private static void note(ListTag to, boolean when, String key, int arg) {
        if (!when) return;
        CompoundTag e = new CompoundTag();
        e.putString("key", key);
        e.putInt("arg", arg);
        to.add(e);
    }
}
