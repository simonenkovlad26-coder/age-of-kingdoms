package ua.simolab.aok.world;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import ua.simolab.aok.entity.CitizenEntity;

/**
 * Похід за межі поселення: люди йдуть на кілька днів у бік, обраний гравцем, і приносять те, що дає тамтешній край.
 * Похід розраховується, а не ходить світом, тож 60 людей не навантажують сервер.
 */
public final class Expedition {
    public static final int[] SIZES = {10, 30, 60};
    public static final int DISTANCE = 600;

    public int dir, size = 30;
    public final List<UUID> away = new ArrayList<>();
    public int returnDay = -1;

    public boolean active() { return !away.isEmpty(); }

    public static Direction direction(int dir) { return Direction.from2DDataValue(Math.floorMod(dir + 2, 4)); }

    public int days() { return 2 + size / 30; }

    /** @return помилка або null */
    public Component send(ServerLevel level, Settlement s) {
        if (active()) return Settlement.text("exp_busy");
        int bread = size * days();
        if (s.economy.market.stock("bread") < bread) return Settlement.text("exp_no_bread", bread);
        // Спершу дружина як охорона (до третини), далі вільні, далі будь-хто, крім будівельника, фермерів і пекарів.
        List<CitizenData> pick = new ArrayList<>();
        for (CitizenData c : s.citizens) if (c.warrior() && pick.size() < size / 3) pick.add(c);
        for (CitizenData c : s.citizens) if (!c.child() && !c.warrior() && c.job == null && pick.size() < size) pick.add(c);
        for (CitizenData c : s.citizens) {
            if (pick.size() >= size) break;
            String p = c.res.profession.id();
            if (pick.contains(c) || c.child() || c.warrior() || p.equals("builder") || p.equals("farmer") || p.equals("baker")) continue;
            pick.add(c);
        }
        if (pick.size() < Math.min(size, 5)) return Settlement.text("exp_no_people");
        s.economy.market.take("bread", bread);
        for (CitizenData c : pick) {
            c.away = true;
            if (!c.warrior()) s.setJob(c, null);
            s.economy.residents.remove(c.res);
            CitizenEntity e = CitizenEntity.live(c.id);
            if (e != null) e.discard();
            away.add(c.id);
        }
        returnDay = s.economy.day() + days();
        s.assign();
        s.tell(level, Settlement.text("exp_left", pick.size(), Component.translatable("dir.age_of_kingdoms." + direction(dir).getName()), days()));
        return null;
    }

    private record Yield(Map<String, Double> perHead, double risk, double treasure, String land) {}

    private static Yield yieldOf(Holder<Biome> b) {
        if (b.is(BiomeTags.IS_OCEAN) || b.is(BiomeTags.IS_BEACH) || b.is(BiomeTags.IS_RIVER)) return new Yield(Map.of("fish", 3.0), 0.01, 0.01, "coast");
        if (b.is(BiomeTags.IS_JUNGLE)) return new Yield(Map.of("meat", 1.0, "fish", 0.5, "log", 4.0), 0.06, 0.06, "jungle");
        if (b.is(BiomeTags.IS_MOUNTAIN) || b.is(BiomeTags.IS_HILL)) return new Yield(Map.of("cobblestone", 8.0, "raw_iron", 1.2, "coal", 1.0), 0.05, 0.03, "mountains");
        if (b.is(BiomeTags.IS_SAVANNA) || b.is(BiomeTags.IS_BADLANDS) || b.is(Biomes.DESERT)) return new Yield(Map.of("leather", 0.6, "meat", 0.6), 0.05, 0.08, "dry");
        if (b.is(Biomes.SNOWY_PLAINS) || b.is(Biomes.SNOWY_TAIGA) || b.is(Biomes.ICE_SPIKES) || b.is(Biomes.FROZEN_PEAKS) || b.is(Biomes.SNOWY_SLOPES))
            return new Yield(Map.of("leather", 1.5, "meat", 1.0), 0.06, 0.02, "snow");
        if (b.is(BiomeTags.IS_FOREST) || b.is(BiomeTags.IS_TAIGA)) return new Yield(Map.of("log", 6.0, "meat", 1.0, "leather", 0.5), 0.02, 0.02, "forest");
        return new Yield(Map.of("meat", 1.2, "leather", 0.6, "wheat", 3.0), 0.02, 0.02, "plains");
    }

    /** Наприкінці дня: якщо час вийшов, похід повертається зі здобиччю й, можливо, втратами. */
    public void dayPassed(ServerLevel level, Settlement s) {
        if (!active() || s.economy.day() < returnDay) return;
        BlockPos at = s.center.relative(direction(dir), DISTANCE);
        var border = level.getWorldBorder();
        at = new BlockPos((int) Math.max(border.getMinX() + 32, Math.min(border.getMaxX() - 32, at.getX())), 64, (int) Math.max(border.getMinZ() + 32, Math.min(border.getMaxZ() - 32, at.getZ())));
        // Біом з генератора: без завантаження далеких чанків.
        var gen = level.getChunkSource().getGenerator();
        Holder<Biome> biome = gen.getBiomeSource().getNoiseBiome(at.getX() >> 2, 16, at.getZ() >> 2, level.getChunkSource().randomState().sampler());
        Yield y = yieldOf(biome);
        List<CitizenData> back = new ArrayList<>();
        for (UUID id : away) {
            CitizenData c = s.citizen(id);
            if (c != null) back.add(c);
        }
        long guards = back.stream().filter(CitizenData::warrior).count();
        double cover = Math.min(1, guards * 3.0 / Math.max(1, back.size()));
        int lost = 0;
        for (CitizenData c : new ArrayList<>(back)) {
            if (level.random.nextDouble() < y.risk * (1 - 0.7 * cover)) {
                back.remove(c);
                s.removeCitizen(c);
                lost++;
            }
        }
        Map<String, Integer> loot = new TreeMap<>();
        y.perHead.forEach((g, v) -> loot.put(g, (int) Math.round(v * back.size() * (0.8 + level.random.nextDouble() * 0.4))));
        int treasure = 0;
        for (int i = 0; i < back.size(); i++) if (level.random.nextDouble() < y.treasure) treasure++;
        if (treasure > 0) loot.put("treasure", treasure);
        loot.forEach((g, n) -> {
            if (g.equals("treasure")) s.addEmeralds(n);
            else s.economy.market.add(g, n);
        });
        for (CitizenData c : back) {
            c.away = false;
            if (!s.economy.residents.contains(c.res) && !c.child()) s.economy.residents.add(c.res);
            if (c.warrior()) c.xp++;
        }
        away.clear();
        returnDay = -1;
        s.assign();
        StringBuilder list = new StringBuilder();
        loot.forEach((g, n) -> { if (n > 0) list.append(list.isEmpty() ? "" : ", ").append(n).append(' ').append(Component.translatable("good.age_of_kingdoms." + g).getString()); });
        s.tell(level, Settlement.text("exp_back", back.size(), Component.translatable("land.age_of_kingdoms." + y.land), list.isEmpty() ? "—" : list.toString(), lost));
        s.news(Component.translatable("talk.age_of_kingdoms.expedition", Component.translatable("land.age_of_kingdoms." + y.land)));
        // Розвідка: про незнайдену державу неподалік від мети походу.
        States st = WorldState.get(level.getServer()).states;
        for (States.Site site : st.sites) if (site.settlement == null && site.pos.distSqr(at) < 500 * 500) {
            s.tell(level, Settlement.text("exp_scouted", site.culture.title(), site.pos.getX(), site.pos.getZ()));
            break;
        }
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putInt("dir", dir);
        t.putInt("size", size);
        t.putInt("return", returnDay);
        ListTag l = new ListTag();
        for (UUID u : away) {
            CompoundTag e = new CompoundTag();
            e.putString("id", u.toString());
            l.add(e);
        }
        t.put("away", l);
        return t;
    }

    public static Expedition load(CompoundTag t) {
        Expedition x = new Expedition();
        x.dir = t.getIntOr("dir", 0);
        x.size = t.getIntOr("size", 30);
        x.returnDay = t.getIntOr("return", -1);
        ListTag l = t.getListOrEmpty("away");
        for (int i = 0; i < l.size(); i++) x.away.add(UUID.fromString(l.getCompoundOrEmpty(i).getStringOr("id", "")));
        return x;
    }
}
