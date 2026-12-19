package ua.simolab.aok.world;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import ua.simolab.aok.AgeOfKingdoms;

/**
 * Події, що роблять життя поселення живим: ярмарок, свято врожаю, пожежа, хвороба, мандрівний майстер.
 * Кожна залежить від того, що збудовано: криниця береже від пожеж, лазня — від хвороб, ринок скликає ярмарок.
 */
final class Events {
    private static Component msg(String k, Object... a) { return Component.translatable("msg." + AgeOfKingdoms.ID + "." + k, a); }

    static void day(ServerLevel level, Settlement s) {
        if (States.CROWN.equals(s.owner) || s.civilians() < 6) return;
        var r = level.random;
        var e = s.economy;
        int day = e.day();
        // Ярмарок щосьомого дня: гості з усіх земель, продаж надлишків і веселощі.
        if (day % 7 == 0 && s.count(BuildingType.MARKET) > 0) {
            long before = e.treasury;
            for (int i = 0; i < 4 + s.stage * 2; i++) s.sellToVisitor(level, r);
            e.happiness = Math.min(100, e.happiness + 5);
            int gems = r.nextInt(3) == 0 ? 1 + r.nextInt(s.stage) : 0;
            s.addEmeralds(gems);
            say(level, s, gems > 0 ? "ev_fair_gems" : "ev_fair", s.name, e.treasury - before, gems);
            return;
        }
        // Свято врожаю: хліба вдосталь — люди радіють.
        if (day % 10 == 5 && e.market.stock("bread") > s.civilians() * 3) {
            e.happiness = Math.min(100, e.happiness + 6);
            e.market.take("bread", s.civilians() / 2);
            say(level, s, "ev_harvest", s.name);
            return;
        }
        // Пожежа: без криниці трапляється частіше; згорає частина дерева на складі.
        double fire = s.count(BuildingType.WELL) > 0 ? 0.01 : 0.05;
        if (r.nextDouble() < fire && e.market.stock("log") > 30) {
            int lost = e.market.stock("log") / 5;
            e.market.take("log", lost);
            e.happiness = Math.max(0, e.happiness - 4);
            say(level, s, s.count(BuildingType.WELL) > 0 ? "ev_fire_small" : "ev_fire", s.name, lost);
            return;
        }
        // Хвороба в тісному місті без лазні: день праці втрачено, люди сумні.
        if (s.civilians() > 25 && s.count(BuildingType.BATHHOUSE) == 0 && s.count(BuildingType.INFIRMARY) == 0 && r.nextDouble() < 0.04) {
            e.happiness = Math.max(0, e.happiness - 6);
            say(level, s, "ev_sick", s.name);
            return;
        }
        // Мандрівний майстер: дарує поліпшені знаряддя (сокири).
        if (r.nextDouble() < 0.03) {
            e.market.add("iron_axe", 2);
            say(level, s, "ev_master", s.name);
        }
    }

    private static void say(ServerLevel level, Settlement s, String key, Object... args) {
        s.tell(level, msg(key, args).copy().withStyle(ChatFormatting.AQUA));
        s.news(msg(key, args));
    }

    private Events() {}
}
