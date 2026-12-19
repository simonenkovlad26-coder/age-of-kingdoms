package ua.simolab.aok.world;

import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import ua.simolab.aok.AgeOfKingdoms;

/**
 * Намісник (у захопленому місті) або староста (у новому поселенні гравця): керує містом сам.
 * Щодня додає «день праці»; коли поселення завантажене, витрачає накопичене на будівлі й поліпшення,
 * тому, приїхавши, гравець бачить, що місто виросло. Бракує грошей — пише володарю, і той може допомогти.
 */
public final class Governor {
    /** Що будувати далі: спершу їжа й житло, потім ремесла, потім оборона й затишок. */
    private static final BuildingType[] PLAN = {BuildingType.HOUSE, BuildingType.FARM, BuildingType.BAKERY, BuildingType.LUMBER_CAMP, BuildingType.HOUSE,
            BuildingType.WELL, BuildingType.MARKET, BuildingType.HOUSE, BuildingType.MINE, BuildingType.SMITHY, BuildingType.WAREHOUSE, BuildingType.GRANARY,
            BuildingType.HOUSE, BuildingType.BARRACKS, BuildingType.TAVERN, BuildingType.HUNTER_LODGE, BuildingType.HOUSE, BuildingType.WATCHTOWER,
            BuildingType.TEMPLE, BuildingType.HOUSE, BuildingType.BATHHOUSE, BuildingType.FISHERY, BuildingType.HOUSE, BuildingType.HOUSE};

    private static MutableComponent msg(String k, Object... a) { return Component.translatable("msg." + AgeOfKingdoms.ID + "." + k, a); }

    private static MutableComponent button(String key, String command, int color) {
        return msg(key).withStyle(s -> s.withColor(color).withUnderlined(true).withClickEvent(new ClickEvent.RunCommand(command)));
    }

    /** Уміння кандидатів: кожен править по-своєму. */
    public static final String[] PERKS = {"architect", "treasurer", "beloved", "merchant", "collector"};

    /** Власник обирає з трьох шляхетних кандидатів (у кожного своє вміння) або призначає гравця. */
    public static void offer(ServerLevel level, Settlement s) { offer(level, s, false); }

    public static void offer(ServerLevel level, Settlement s, boolean elder) {
        s.candidates.clear();
        List<String> perks = new java.util.ArrayList<>(List.of(PERKS));
        java.util.Collections.shuffle(perks, new java.util.Random(level.random.nextLong()));
        for (int i = 0; i < 3; i++) s.candidates.add(s.uniqueName(level.random, level.random.nextInt(4) == 0) + "|" + perks.get(i));
        s.tell(level, msg(elder ? "elder_choose" : "gov_choose", s.name).withStyle(ChatFormatting.GOLD));
        for (int i = 0; i < s.candidates.size(); i++) {
            String[] c = s.candidates.get(i).split("\\|");
            s.tell(level, Component.literal("  ").append(button("gov_pick", "/aok governor " + s.id + " npc " + i, 0x7EC850)).append(Component.literal(" " + c[0] + " — "))
                    .append(msg("perk." + c[1]).withStyle(ChatFormatting.GRAY)));
        }
        s.tell(level, msg("gov_player_hint", "/aok governor " + s.id + " player <ник>").withStyle(ChatFormatting.GRAY));
    }

    public static Component appoint(ServerLevel level, Settlement s, ServerPlayer by, ServerPlayer player, int pick) {
        if (by != null && !by.getUUID().equals(s.owner)) return msg("no_rights");
        if (player != null) {
            s.governor = player.getUUID().toString();
            s.governorName = player.getName().getString();
            s.governorPerk = "";
            if (!s.members.contains(player.getUUID())) s.members.add(player.getUUID());
        } else {
            if (s.candidates.isEmpty() || pick < 0) {
                offer(level, s);
                return null;
            }
            String[] c = s.candidates.get(Math.floorMod(pick, s.candidates.size())).split("\\|");
            s.governor = "npc";
            s.governorName = c[0];
            s.governorPerk = c[1];
            s.candidates.clear();
        }
        s.instant = false;
        if (s.govDays < 3) s.govDays = 3;
        Component m = msg("gov_appointed", s.governorName, s.name).withStyle(ChatFormatting.GOLD)
                .append(s.governorPerk.isEmpty() ? Component.empty() : Component.literal(" (").append(msg("perk." + s.governorPerk)).append(")"));
        s.tell(level, m);
        if (player != null) player.sendSystemMessage(m);
        return null;
    }

    /** Ранок у місті з намісником: податки, варта й новий день праці. */
    static void day(ServerLevel level, Settlement s) {
        if (s.governor == null) return;
        String perk = s.governorPerk == null ? "" : s.governorPerk;
        // Зодчий будує вдвічі швидше, казначей наповнює скарбницю, улюбленець народу тримає людей щасливими,
        // купець возить каравани вигідніше, збирач данини платить володарю більше.
        s.govDays = Math.min(30, s.govDays + (perk.equals("architect") ? 2 : 1));
        if (perk.equals("treasurer")) s.economy.earn("governor", 20 + 3L * s.civilians());
        if (perk.equals("beloved")) s.economy.happiness = Math.min(95, s.economy.happiness + 4);
        s.economy.exportBonus = Math.max(s.economy.exportBonus, perk.equals("merchant") ? 0.3 : 0);
        // Намісник тримає помірні податки й платню, щоб люди не розбігалися.
        if (s.economy.happiness < 45) s.economy.taxPercent = Math.max(5, s.economy.taxPercent - 2);
        else if (s.economy.happiness > 70) s.economy.taxPercent = Math.min(18, s.economy.taxPercent + 1);
        // Іноді просить допомоги, якщо справді нема грошей на наступну будову.
        BuildingType next = next(s);
        if (next != null && s.economy.treasury < next.coins(1) + 50 && level.random.nextInt(3) == 0) {
            long need = next.coins(1) + 100 - s.economy.treasury;
            Settlement lord = s.provinceOf == null ? null : WorldState.get(level.getServer()).byId(s.provinceOf);
            Component ask = msg("gov_asks", s.governorName, s.name, need, next.title()).withStyle(ChatFormatting.YELLOW).append(Component.literal("  "))
                    .append(button("gov_aid", "/aok aid " + s.id + " " + need, 0xE8C25A));
            (lord != null ? lord : s).tell(level, ask);
        }
    }

    /** Поки місто завантажене: накопичені дні праці перетворюються на будівлі. */
    static void tick(ServerLevel level, Settlement s, int liveTicks) {
        if (s.governor == null || liveTicks % 100 != 50) return;
        Building open = s.unfinished();
        if (open != null) {
            // Наздоганяємо дні, коли тут нікого не було: робота за минулі дні йде одразу.
            if (s.govDays > 1 && open.type != BuildingType.WALL) {
                for (int i = 0; i < 300 && !open.done(); i++) {
                    if (!open.pay(s.economy.market)) {
                        s.economy.market.add("log", 4);
                        s.economy.market.add("cobblestone", 4);
                    }
                    open.buildNext(level);
                }
                if (open.done()) {
                    s.govDays--;
                    s.finished(level, open);
                }
            }
            return;
        }
        if (s.govDays <= 0) return;
        // Спершу поліпшення ратуші, коли місто до неї доросло.
        Building hall = s.buildings.getFirst();
        if (hall.level < BuildingType.MAX_LEVEL && s.civilians() >= hall.level * 14 && s.economy.treasury >= BuildingType.TOWN_HALL.coins(hall.level + 1)) {
            s.economy.spend("upgrade", BuildingType.TOWN_HALL.coins(hall.level + 1));
            hall.upgrade();
            hall.prepareGround(level, List.copyOf(s.buildings));
            s.govDays--;
            s.tell(level, msg("gov_built", s.governorName, s.name, BuildingType.TOWN_HALL.title()));
            return;
        }
        BuildingType t = next(s);
        if (t == null || s.economy.treasury < t.coins(1)) return;
        if (WorldState.get(level.getServer()).autoPlace(level, s, t)) {
            s.govDays--;
            s.tell(level, msg("gov_built", s.governorName, s.name, t.title()));
        }
    }

    private static BuildingType next(Settlement s) {
        int[] seen = new int[BuildingType.values().length];
        for (BuildingType t : PLAN) {
            seen[t.ordinal()]++;
            int have = (int) s.buildings.stream().filter(b -> b.type == t).count();
            if (t.stage <= s.stage && have < seen[t.ordinal()]) return t;
        }
        return s.beds() <= s.civilians() + 2 ? BuildingType.HOUSE : null;
    }

    /** Допомога від володаря: монети з найближчого його поселення. */
    public static Component aid(ServerLevel level, ServerPlayer p, Settlement to, long amount) {
        Settlement from = null;
        for (Settlement o : WorldState.get(level.getServer()).settlements)
            if (o != to && o.isMember(p) && (from == null || o.economy.treasury > from.economy.treasury)) from = o;
        if (from == null || amount <= 0) return msg("no_settlement");
        if (!from.economy.spend("aid", amount)) return msg("no_money", amount);
        to.economy.earn("aid", amount);
        to.govDays = Math.max(to.govDays, 2);
        return msg("aid_sent", amount, to.name);
    }

    public static UUID parse(String s) {
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private Governor() {}
}
