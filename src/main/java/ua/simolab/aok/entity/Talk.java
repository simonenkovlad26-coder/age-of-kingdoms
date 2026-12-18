package ua.simolab.aok.entity;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import ua.simolab.aok.AgeOfKingdoms;
import ua.simolab.aok.world.Settlement;

/** Що жителі кажуть одне одному. Теми беруться з того, що справді відбувається в поселенні та світі. */
final class Talk {
    private static final String K = "talk." + AgeOfKingdoms.ID + ".";

    private static Component t(String key, Object... args) { return Component.translatable(K + key, args); }

    static Component topic(CitizenEntity c) {
        Settlement s = c.settlement;
        RandomSource r = c.getRandom();
        List<Component> options = new ArrayList<>();
        if (!s.news.isEmpty()) {
            Component n = s.news.stream().skip(r.nextInt(Math.min(3, s.news.size()))).findFirst().orElse(s.news.getFirst());
            options.add(t("heard", n));
            options.add(t("heard", n));
        }
        if (c.level().isThundering()) options.add(t("storm"));
        else if (c.level().isRaining()) options.add(t("rain"));
        else options.add(t("sun" + r.nextInt(2)));
        if (s.economy.unfed() > 0) options.add(t("hungry"));
        if (s.economy.happiness < 40) options.add(t("unhappy"));
        else if (s.economy.happiness > 70) options.add(t("happy"));
        if (s.economy.taxPercent > 20) options.add(t("taxes"));
        if (s.unfinished() != null && s.unfinished().waiting != null) options.add(t("no_materials"));
        options.add(t("idle" + r.nextInt(5)));
        options.add(t("more" + r.nextInt(12)));
        // Кожна культура говорить про своє: саги, гільдії, легіони, сезони й предків.
        options.add(t("c." + s.culture.id + r.nextInt(6)));
        options.add(t("c." + s.culture.id + r.nextInt(6)));
        if (s.army.mode != ua.simolab.aok.world.Army.Mode.HOME) options.add(t("army_away"));
        if (s.provinceOf != null) options.add(t("province"));
        if (s.economy.tradeBalance > 0 && r.nextInt(2) == 0) options.add(t("trade"));
        return options.get(r.nextInt(options.size()));
    }

    static Component reply(RandomSource r) { return t(r.nextInt(3) == 0 ? "reply" + r.nextInt(6) : "rep" + r.nextInt(10)); }

    static Component job(CitizenEntity c) { return t("job." + c.job()); }

    static Component danger(RandomSource r) { return t("danger" + r.nextInt(3)); }

    static Component greet(CitizenEntity c) {
        long day = Math.floorMod(c.level().getDayTime(), 24000L);
        String part = day < 5000 ? "morning" : day < 11500 ? "day" : day < 13500 ? "evening" : "night";
        Component title = t("title." + c.settlement.culture.id + (c.settlement.stage >= 3 ? "_king" : ""));
        return t((c.isGuard() ? "guard_" : "greet_") + part, title);
    }

    private Talk() {}
}
