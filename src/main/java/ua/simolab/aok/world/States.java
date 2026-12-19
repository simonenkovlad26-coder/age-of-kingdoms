package ua.simolab.aok.world;

import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;
import ua.simolab.aok.AgeOfKingdoms;
import ua.simolab.aok.culture.Culture;

/**
 * Держави на карті: обмежений світ, у кожної культури столиця й кілька міст у відповідних біомах.
 * Місця намічаються один раз, а саме поселення з'являється, коли поруч уперше опиняється гравець.
 * Хто візьме всі столиці, той переміг.
 */
public final class States {
    /** Власник державних поселень, поки їх ніхто не захопив. */
    public static final UUID CROWN = new UUID(0x416f4b, 0xC0);
    public static final int MAP_SIZE = 6000;
    public static final int TOWNS = 4;

    public static final class Site {
        public final Culture culture;
        public final BlockPos pos;
        public final boolean capital;
        /** 0 — село, 1 — місто, 2 — столиця. */
        public final int tier;
        public UUID settlement;

        Site(Culture culture, BlockPos pos, boolean capital) { this(culture, pos, capital ? 2 : 1); }

        Site(Culture culture, BlockPos pos, int tier) {
            this.culture = culture;
            this.pos = pos;
            this.tier = tier;
            this.capital = tier == 2;
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("culture", culture.id);
            t.putLong("pos", pos.asLong());
            t.putBoolean("capital", capital);
            t.putInt("tier", tier);
            if (settlement != null) t.putString("settlement", settlement.toString());
            return t;
        }

        static Site load(CompoundTag t) {
            boolean cap = t.getBooleanOr("capital", false);
            Site s = new Site(Culture.byId(t.getStringOr("culture", "nord")), BlockPos.of(t.getLongOr("pos", 0)), t.getIntOr("tier", cap ? 2 : 1));
            t.getString("settlement").ifPresent(u -> s.settlement = UUID.fromString(u));
            return s;
        }
    }

    public final List<Site> sites = new ArrayList<>();
    public boolean planned, victory;

    private static List<ResourceKey<Biome>> biomes(Culture c) {
        return switch (c) {
            case NORD -> List.of(Biomes.TAIGA, Biomes.SNOWY_TAIGA, Biomes.OLD_GROWTH_PINE_TAIGA, Biomes.OLD_GROWTH_SPRUCE_TAIGA, Biomes.SNOWY_PLAINS);
            case ENGLISH -> List.of(Biomes.PLAINS, Biomes.FOREST, Biomes.BIRCH_FOREST, Biomes.FLOWER_FOREST, Biomes.MEADOW);
            case ROMAN -> List.of(Biomes.SAVANNA, Biomes.SAVANNA_PLATEAU, Biomes.SUNFLOWER_PLAINS, Biomes.DESERT);
            case JAPANESE -> List.of(Biomes.CHERRY_GROVE, Biomes.BAMBOO_JUNGLE, Biomes.SPARSE_JUNGLE, Biomes.JUNGLE);
        };
    }

    /** Напрямок від центру карти, де культура шукає свої землі: так держави не злипаються. */
    private static Direction side(Culture c) {
        return switch (c) {
            case NORD -> Direction.NORTH;
            case ENGLISH -> Direction.WEST;
            case ROMAN -> Direction.SOUTH;
            case JAPANESE -> Direction.EAST;
        };
    }

    /** Межа світу й місця держав. Кожен пошук біому обмежений, тож це секунди, а не хвилини. */
    public void plan(ServerLevel level) {
        planned = true;
        BlockPos spawn = BlockPos.ZERO;
        var border = level.getWorldBorder();
        if (border.getSize() > 1_000_000) {
            border.setCenter(spawn.getX() + 0.5, spawn.getZ() + 0.5);
            border.setSize(MAP_SIZE);
        }
        int half = (int) (border.getSize() / 2) - 250;
        BlockPos c = new BlockPos((int) border.getCenterX(), 64, (int) border.getCenterZ());
        for (Culture culture : Culture.values()) {
            List<ResourceKey<Biome>> keys = biomes(culture);
            Predicate<Holder<Biome>> fits = h -> keys.stream().anyMatch(h::is);
            BlockPos guess = c.relative(side(culture), half * 2 / 5);
            BlockPos capital = find(level, fits, guess, 1400, c, half);
            if (capital == null) capital = clamp(guess, c, half);
            add(new Site(culture, capital, true));
            for (int i = 0; i < TOWNS; i++) {
                double a = Math.PI * 2 * i / TOWNS + culture.ordinal();
                BlockPos g = capital.offset((int) (Math.cos(a) * 420), 0, (int) (Math.sin(a) * 420));
                BlockPos town = find(level, fits, clamp(g, c, half), 320, c, half);
                BlockPos at = town == null ? clamp(g, c, half) : town;
                add(new Site(culture, at, false));
                // Біля кожного міста — по два села: держава — це столиця, міста й села навколо, в одному краю.
                for (int k = 0; k < 2; k++) {
                    double b = a + (k == 0 ? 1.1 : -1.1);
                    BlockPos v = clamp(at.offset((int) (Math.cos(b) * 230), 0, (int) (Math.sin(b) * 230)), c, half);
                    add(new Site(culture, v, 0));
                }
            }
            // І село під самою столицею.
            add(new Site(culture, clamp(capital.offset(260, 0, -260), c, half), 0));
        }
        AgeOfKingdoms.LOG.info("Age of Kingdoms: {} state sites planned within a {} block map", sites.size(), (int) border.getSize());
    }

    /** Світ із давнішої версії: держави вже є, а сіл навколо міст ще немає — додаємо їх, нічого не чіпаючи. */
    private void villages(ServerLevel level) {
        var border = level.getWorldBorder();
        int half = (int) (border.getSize() / 2) - 250;
        BlockPos c = new BlockPos((int) border.getCenterX(), 64, (int) border.getCenterZ());
        for (Site town : new ArrayList<>(sites)) {
            int n = town.capital ? 2 : 2;
            for (int k = 0; k < n; k++) {
                double b = town.pos.hashCode() + k * 2.4;
                add(new Site(town.culture, clamp(town.pos.offset((int) (Math.cos(b) * 280), 0, (int) (Math.sin(b) * 280)), c, half), 0));
            }
        }
        // Навіть якщо місця не знайшлося, більше не пробуємо щотіку.
        if (sites.stream().noneMatch(x -> x.tier == 0)) sites.add(new Site(Culture.NORD, c.offset(half, 0, half), 0));
        AgeOfKingdoms.LOG.info("Age of Kingdoms: villages added to an older world, {} sites now", sites.size());
    }

    private void add(Site s) {
        // Не ближче 300 блоків до іншого міста (села — не ближче 220).
        int gap = s.tier == 0 ? 180 : 280;
        for (Site o : sites) if (o.pos.distSqr(s.pos) < (long) gap * gap) return;
        sites.add(s);
    }

    private static BlockPos clamp(BlockPos p, BlockPos c, int half) {
        return new BlockPos(Math.max(c.getX() - half, Math.min(c.getX() + half, p.getX())), p.getY(), Math.max(c.getZ() - half, Math.min(c.getZ() + half, p.getZ())));
    }

    private static BlockPos find(ServerLevel level, Predicate<Holder<Biome>> fits, BlockPos from, int radius, BlockPos c, int half) {
        Pair<BlockPos, Holder<Biome>> r = level.findClosestBiome3d(fits, from, radius, 48, 64);
        if (r == null) return null;
        BlockPos p = r.getFirst();
        if (Math.abs(p.getX() - c.getX()) > half || Math.abs(p.getZ() - c.getZ()) > half) return null;
        return p;
    }

    /** Коли гравець поруч і земля завантажена, на місці з'являється готове поселення. */
    public void tick(ServerLevel level, WorldState world) {
        if (!planned) plan(level);
        else if (sites.stream().noneMatch(x -> x.tier == 0)) villages(level);
        if (level.getGameTime() % 100 != 0) return;
        for (Site site : sites) {
            if (site.settlement != null) {
                // Міста держав зі старих світів доростають один раз.
                Settlement s = world.byId(site.settlement);
                if (s != null && CROWN.equals(s.owner) && s.grown < GROW && s.isLive(level)) regrow(level, site, s);
                continue;
            }
            boolean near = false;
            for (ServerPlayer p : level.players()) if (p.blockPosition().distSqr(site.pos) < 320 * 320) near = true;
            if (!near || !level.isLoaded(site.pos.offset(48, 0, 48)) || !level.isLoaded(site.pos.offset(-48, 0, -48))) continue;
            found(level, world, site);
            return;
        }
    }

    /** Для самоперевірки: поставити поселення одразу, без гравця поруч. */
    public void foundNow(ServerLevel level, WorldState world, Site site) { found(level, world, site); }

    /** Скільки воїнів тримає місто держави: місто так просто не взяти, столицю — тим паче. */
    public static int garrison(Site site) { return site.capital ? 80 : site.tier == 1 ? 30 : 6; }

    /** Версія «росту» міст держав: старі світи один раз доростають до нових розмірів. */
    public static final int GROW = 2;

    private void regrow(ServerLevel level, Site site, Settlement s) {
        s.grown = GROW;
        s.stage = Math.max(s.stage, site.tier == 0 ? 2 : 3);
        s.crownPlan = Math.max(s.crownPlan, site.capital ? 3 : site.tier == 1 ? 2 : 1);
        s.economy.treasury += 4000;
        s.economy.market.add("log", 400);
        s.economy.market.add("cobblestone", 400);
        WorldState w = WorldState.get(level.getServer());
        if (site.tier >= 1) for (BuildingType t : List.of(BuildingType.HOUSE, BuildingType.HOUSE, BuildingType.WAREHOUSE, BuildingType.WATCHTOWER, BuildingType.SMITHY, BuildingType.TREASURY)) w.autoPlace(level, s, t);
        s.instant = true;
        s.reinforce(level.random, garrison(site));
        AgeOfKingdoms.LOG.info("Age of Kingdoms: {} grows to stage {}", s.name, s.stage);
    }

    private void found(ServerLevel level, WorldState world, Site site) {
        BlockPos ground = flat(level, site.pos);
        Settlement s = null;
        // Шукаємо рівне місце по спіралі навколо наміченого: гори, вода й ліс не мають зривати державу.
        for (int tries = 0; tries < 14 && s == null; tries++) {
            int before = world.settlements.size();
            Component e = world.found(level, ground, Direction.from2DDataValue(tries % 4), site.culture, CROWN);
            if (e == null && world.settlements.size() > before) s = world.settlements.getLast();
            else {
                double a = tries * 2.4;
                int r = 40 + tries * 14;
                ground = flat(level, site.pos.offset((int) (Math.cos(a) * r), 0, (int) (Math.sin(a) * r)));
            }
        }
        site.settlement = s == null ? new UUID(0, 0) : s.id;
        world.setDirty();
        if (s == null) {
            AgeOfKingdoms.LOG.warn("Age of Kingdoms: no room for a {} settlement at {}", site.culture.id, site.pos);
            return;
        }
        s.capital = site.capital;
        // Село держави — «село», місто й столиця — «місто»; столиця ще й найбільша.
        s.stage = site.tier == 0 ? 2 : 3;
        s.grown = GROW;
        s.economy.treasury = site.capital ? 3000 : 900;
        // Державні скарби: столиця найбагатша, і саме за ними варто йти в набіг.
        s.economy.market.add("treasure", site.capital ? 30 : site.tier == 1 ? 8 : 2);
        s.economy.market.add("bread", 200);
        s.economy.market.add("log", 300);
        s.economy.market.add("cobblestone", 300);
        List<BuildingType> plan = site.tier == 0
                // Село: кілька хат, поле, лісоруби й криниця.
                ? new ArrayList<>(List.of(BuildingType.HOUSE, BuildingType.FARM, BuildingType.HOUSE, BuildingType.LUMBER_CAMP, BuildingType.WELL, BuildingType.HOUSE))
                : new ArrayList<>(List.of(BuildingType.HOUSE, BuildingType.HOUSE, BuildingType.FARM, BuildingType.BAKERY, BuildingType.HOUSE,
                BuildingType.LUMBER_CAMP, BuildingType.MARKET, BuildingType.BARRACKS, BuildingType.WELL, BuildingType.MINE));
        // Столиця — найбільше місто держави: удвічі більше дворів, храм, лазня, склади, вежі, мур.
        if (site.capital) plan.addAll(List.of(BuildingType.HOUSE, BuildingType.HOUSE, BuildingType.SMITHY, BuildingType.FARM, BuildingType.BARRACKS, BuildingType.WAREHOUSE,
                BuildingType.TAVERN, BuildingType.TEMPLE, BuildingType.WATCHTOWER, BuildingType.HOUSE, BuildingType.HOUSE, BuildingType.GRANARY, BuildingType.BATHHOUSE, BuildingType.TREASURY,
                BuildingType.HOUSE, BuildingType.HOUSE, BuildingType.MARKET, BuildingType.WATCHTOWER, BuildingType.HOUSE, BuildingType.HOUSE, BuildingType.WELL,
                BuildingType.FARM, BuildingType.BAKERY, BuildingType.HOUSE, BuildingType.HOUSE, BuildingType.WATCHTOWER, BuildingType.HOUSE));
        s.economy.treasury += 5000;
        for (BuildingType t : plan) world.autoPlace(level, s, t);
        s.instant = true;
        s.crownPlan = site.capital ? 3 : site.tier == 1 ? 2 : 1;
        for (int i = s.citizens.size(); i < (site.capital ? 60 : site.tier == 1 ? 24 : 10); i++) s.addCitizen(level.random);
        for (int i = 0; i < garrison(site); i++) {
            CitizenData c = s.addCitizen(level.random);
            c.res.profession = Goods.PROFESSIONS.get("warrior");
            c.res.employed = true;
            c.armed = true;
            c.armored = site.capital;
            c.xp = site.capital ? 6 : 3;
        }
        s.economy.treasury = site.capital ? 3000 : 900;
        // Державні скарби: столиця найбагатша, і саме за ними варто йти в набіг.
        s.economy.market.add("treasure", site.capital ? 30 : site.tier == 1 ? 8 : 2);
        s.assign();
        for (ServerPlayer p : level.players()) if (p.blockPosition().distSqr(site.pos) < 400 * 400)
            p.sendSystemMessage(Settlement.msg(site.capital ? "capital_found" : site.tier == 0 ? "village_found" : "town_found", s.name, stateName(s)).withStyle(net.minecraft.ChatFormatting.GOLD));
    }

    /** Рівна суха ділянка поблизу. */
    private static BlockPos flat(ServerLevel level, BlockPos at) {
        BlockPos best = Settlement.surface(level, at).below();
        int bestScore = Integer.MAX_VALUE;
        for (int r = 0; r <= 48; r += 8) for (int a = 0; a < Math.max(1, r); a += 4) {
            double ang = a * Math.PI * 2 / Math.max(1, r);
            BlockPos p = at.offset((int) (Math.cos(ang) * r), 0, (int) (Math.sin(ang) * r));
            if (!level.isLoaded(p)) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ());
            if (!level.getFluidState(new BlockPos(p.getX(), y - 1, p.getZ())).isEmpty()) continue;
            // Лише відкрите небо: не під скелею, не в печері, не під густим лісом.
            int sky = level.getHeight(Heightmap.Types.WORLD_SURFACE, p.getX(), p.getZ());
            if (sky - y > 12 || y < level.getSeaLevel() - 2) continue;
            int lo = y, hi = y;
            for (int dx = -12; dx <= 12; dx += 6) for (int dz = -12; dz <= 12; dz += 6) {
                int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX() + dx, p.getZ() + dz);
                lo = Math.min(lo, h);
                hi = Math.max(hi, h);
            }
            int score = (hi - lo) * 10 + r / 8 + (sky - y > 3 ? 40 : 0);
            if (score < bestScore) {
                bestScore = score;
                best = new BlockPos(p.getX(), y - 1, p.getZ());
            }
        }
        return best;
    }

    public static Component stateName(Settlement s) {
        return Component.translatable("state." + AgeOfKingdoms.ID + "." + s.culture.id, s.name);
    }

    /** Поселення держави взяте: переходить до переможця. Якщо всі столиці взяті, гра пройдена. */
    public void captured(ServerLevel level, Settlement s, Settlement by) {
        s.owner = by.owner;
        s.provinceOf = by.id;
        s.instant = false;
        // Прапори, герби, щити й однострій варти — нового володаря.
        s.armsCulture = by.arms();
        for (Building b : s.buildings) b.repaint(level, s.armsCulture);
        for (CitizenData d : s.citizens) {
            ua.simolab.aok.entity.CitizenEntity e = ua.simolab.aok.entity.CitizenEntity.live(d.id);
            if (e != null) e.bind(s, d);
        }
        s.members.clear();
        s.members.addAll(by.members);
        s.army.set(Army.Mode.HOME, null, null, null);
        // Дружина переможених розходиться.
        for (CitizenData c : s.citizens) if (c.warrior()) {
            c.res.profession = Goods.PROFESSIONS.get(Goods.NONE);
            c.res.employed = false;
        }
        s.assign();
        Component m = Settlement.msg(s.capital ? "capital_taken" : "town_taken", s.name, by.name).withStyle(net.minecraft.ChatFormatting.GOLD);
        level.getServer().getPlayerList().broadcastSystemMessage(m, false);
        // Далеке місто не треба водити за руку: власник призначає намісника.
        Governor.offer(level, s);
        if (victory) return;
        boolean all = true;
        int capitals = 0;
        for (Site site : sites) if (site.capital) {
            capitals++;
            Settlement c = WorldState.get(level.getServer()).byId(site.settlement);
            if (c == null || CROWN.equals(c.owner)) all = false;
        }
        if (all && capitals > 0) {
            victory = true;
            Component v = Settlement.msg("victory", by.name).withStyle(net.minecraft.ChatFormatting.GOLD, net.minecraft.ChatFormatting.BOLD);
            for (ServerPlayer p : level.players()) {
                p.sendSystemMessage(v);
                p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket(Settlement.msg("victory_title")));
                p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket(v));
                level.playSound(null, p.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, 1f);
            }
        }
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putBoolean("planned", planned);
        t.putBoolean("victory", victory);
        ListTag l = new ListTag();
        for (Site s : sites) l.add(s.save());
        t.put("sites", l);
        return t;
    }

    public static States load(CompoundTag t) {
        States s = new States();
        s.planned = t.getBooleanOr("planned", false);
        s.victory = t.getBooleanOr("victory", false);
        ListTag l = t.getListOrEmpty("sites");
        for (int i = 0; i < l.size(); i++) s.sites.add(Site.load(l.getCompoundOrEmpty(i)));
        return s;
    }
}
