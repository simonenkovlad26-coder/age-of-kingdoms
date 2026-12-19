package ua.simolab.aok.entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import ua.simolab.aok.AgeOfKingdoms;
import ua.simolab.aok.culture.Culture;
import ua.simolab.aok.world.Building;
import ua.simolab.aok.world.BuildingType;
import ua.simolab.aok.world.CitizenData;
import ua.simolab.aok.world.Settlement;

/** Нічне життя таверни: хто приходить, де стоїть, що п'є й каже, і музика, що грає до опівночі. */
public final class Tavern {
    /** Гулянка триває від заходу сонця до цього часу доби (≈ опівніч). */
    public static final int CLOSE = 17500;

    public static boolean evening(Level level) {
        long t = Math.floorMod(level.getDayTime(), 24000L);
        return t >= 11800 && t < CLOSE;
    }

    public static Building of(Settlement s) {
        for (Building b : s.buildings) if (b.type == BuildingType.TAVERN && b.done()) return b;
        return null;
    }

    /** Двоє з трьох дорослих городян ходять увечері до таверни (одні й ті самі, щоб були «завсідники»). */
    public static boolean goer(CitizenData c) { return Math.floorMod(c.id.hashCode(), 3) != 0; }

    public static boolean hasAle(Settlement s) { return s.economy.market.stock("ale") + s.economy.market.stock("mead") > 0; }

    /** Місце всередині таверни (на підлозі, де вільно) або в натовпі біля входу. */
    public static BlockPos spot(Level level, Building b, RandomSource r) {
        var box = b.bounds();
        for (int i = 0; i < 12; i++) {
            BlockPos p = new BlockPos(box.minX() + 1 + r.nextInt(Math.max(1, box.getXSpan() - 2)), box.minY(), box.minZ() + 1 + r.nextInt(Math.max(1, box.getZSpan() - 2)));
            for (int dy = 0; dy < 3; dy++) {
                BlockPos q = p.above(dy);
                if (level.getBlockState(q).isAir() && level.getBlockState(q.above()).isAir() && level.getBlockState(q.below()).isSolid()) return q;
            }
        }
        BlockPos e = b.entrance().relative(b.front, 2 + r.nextInt(4));
        return Settlement.surface((ServerLevel) level, e.relative(b.front.getClockWise(), r.nextInt(9) - 4));
    }

    private static final String[] TOAST = {"drunk", "drunk", "drunk", "toast", "song"};

    /** Що каже гість: тверезий — новини й тости, захмелілий — п'яні балачки, без елю — сумує. */
    public static Component line(Settlement s, RandomSource r, int sips, boolean drinking) {
        String ns = "talk." + AgeOfKingdoms.ID + ".";
        if (!drinking) return Component.translatable(ns + "dry" + r.nextInt(4));
        if (sips < 3) return Component.translatable(ns + "toast" + r.nextInt(6));
        int k = r.nextInt(10);
        if (k < 3) return Component.translatable(ns + "drunk." + s.culture.id + r.nextInt(4));
        if (k < 5) return Component.translatable(ns + "song." + s.culture.id + r.nextInt(3));
        return Component.translatable(ns + "drunk" + r.nextInt(14));
    }

    // ---- музика

    /** Мелодії для кожної культури: висота нот (0..24, як у нотного блоку), 0 — пауза. */
    private static final Map<Culture, int[]> TUNES = Map.of(
            Culture.NORD, new int[] {6, 0, 6, 9, 11, 0, 9, 6, 4, 0, 6, 0, 1, 4, 6, 0, 6, 9, 13, 11, 9, 0, 6, 0},
            Culture.ENGLISH, new int[] {13, 15, 18, 0, 18, 20, 18, 15, 13, 0, 11, 13, 15, 0, 13, 11, 8, 0, 11, 13, 15, 13, 11, 0},
            Culture.ROMAN, new int[] {10, 12, 13, 15, 0, 17, 15, 13, 0, 12, 10, 0, 8, 10, 12, 0, 13, 12, 10, 8, 0, 10, 0, 0},
            Culture.JAPANESE, new int[] {12, 0, 15, 17, 0, 19, 17, 15, 0, 12, 0, 10, 12, 0, 15, 0, 17, 0, 15, 12, 0, 10, 0, 0});
    private static final Map<UUID, Integer> NOTE = new HashMap<>();

    /** Кожні 4 тіки — наступна нота; бас на сильну долю. Грає, коли в таверні є гості. */
    public static void music(ServerLevel level, Settlement s) {
        if (!evening(level) || level.getGameTime() % 4 != 0) return;
        Building b = of(s);
        if (b == null) return;
        BlockPos at = b.center();
        if (level.getNearestPlayer(at.getX(), at.getY(), at.getZ(), 48, false) == null) return;
        int[] tune = TUNES.get(s.culture);
        int i = NOTE.merge(s.id, 1, Integer::sum) % tune.length;
        SoundEvent lead = switch (s.culture) {
            case NORD -> SoundEvents.NOTE_BLOCK_DIDGERIDOO.value();
            case ENGLISH -> SoundEvents.NOTE_BLOCK_FLUTE.value();
            case ROMAN -> SoundEvents.NOTE_BLOCK_HARP.value();
            case JAPANESE -> SoundEvents.NOTE_BLOCK_BANJO.value();
        };
        if (tune[i] > 0) level.playSound(null, at, lead, SoundSource.RECORDS, 1.2f, pitch(tune[i]));
        if (i % 4 == 0) level.playSound(null, at, SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.RECORDS, 1.0f, pitch(tune[i] > 0 ? tune[i] - 12 + 12 : 6));
        if (i % 8 == 4) level.playSound(null, at, SoundEvents.NOTE_BLOCK_BASEDRUM.value(), SoundSource.RECORDS, 0.8f, 1f);
        // Сміх і гамір натовпу.
        if (level.random.nextInt(40) == 0) level.playSound(null, at, SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 0.8f, 0.8f + level.random.nextFloat() * 0.4f);
    }

    private static float pitch(int note) { return (float) Math.pow(2.0, (note - 12) / 12.0); }

    /** Ранок після гулянки: випито елю за кількістю гостей, щастя від доброго вечора або сум без елю. */
    public static void morning(Settlement s) {
        if (of(s) == null) return;
        int guests = 0;
        for (CitizenData c : s.citizens) if (!c.warrior() && !c.child() && goer(c)) guests++;
        int want = Math.max(1, guests / 2);
        var m = s.economy.market;
        int ale = Math.min(m.stock("ale"), want), mead = Math.min(m.stock("mead"), Math.max(0, want - ale) / 2 + (want > 10 ? 1 : 0));
        m.take("ale", ale);
        m.take("mead", mead);
        if (ale + mead >= want / 2) {
            s.economy.happiness = Math.min(100, s.economy.happiness + 3 + (mead > 0 ? 2 : 0));
            s.economy.earn("tavern", (long) ale * 2 + mead * 4L);
        } else s.economy.happiness = Math.max(0, s.economy.happiness - 2);
    }

    private Tavern() {}

    static List<String> unused() { return new ArrayList<>(List.of(TOAST)); }
}
