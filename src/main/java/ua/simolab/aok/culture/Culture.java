package ua.simolab.aok.culture;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import ua.simolab.aok.AgeOfKingdoms;

/** Чотири культури. Імена та бонуси беруться з файлів data/age_of_kingdoms/aok_culture. */
public enum Culture {
    NORD("nord", "Вороний Фьорд", "Волчья Бухта", "Янтарный Берег", "Железный Мыс", "Сосновая Гавань", "Хьяльмстад", "Ульвхейм", "Скагенвик", "Тролльхольм", "Драккаров Причал", "Снежная Скала", "Асгардвик"),
    ENGLISH("english", "Дубовый Брод", "Белый Камень", "Терновая Долина", "Старый Мост", "Овечий Холм", "Эшфорд", "Кингсбридж", "Уиллоубрук", "Рэйвенсхолл", "Норвуд", "Честерфилд", "Блэкмур"),
    ROMAN("roman", "Аквилея Нова", "Порта Магна", "Вилла Аурея", "Каструм Альба", "Форум Солис", "Колония Виктрикс", "Аугуста Нова", "Валентия", "Медиоланум", "Сирмиум", "Конкордия", "Фламиния"),
    JAPANESE("japanese", "Умэяма", "Сироива", "Мацукава", "Хосино", "Такэмура", "Кагэяма", "Исикава", "Хинода", "Цукимура", "Ханадзоно", "Кирисима", "Аокидзу");

    public final String id;
    private final String[] towns;
    private final List<String> male = new ArrayList<>();
    private final List<String> female = new ArrayList<>();
    private JsonObject modifiers;

    Culture(String id, String... towns) {
        this.id = id;
        this.towns = towns;
    }

    private void load() {
        if (modifiers != null) return;
        try (InputStream in = Culture.class.getResourceAsStream("/data/age_of_kingdoms/aok_culture/" + id + ".json")) {
            if (in == null) throw new IllegalStateException("culture file is missing: " + id);
            JsonObject o = new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), JsonObject.class);
            read(o.getAsJsonObject("names").getAsJsonArray("male"), male);
            read(o.getAsJsonObject("names").getAsJsonArray("female"), female);
            modifiers = o.getAsJsonObject("modifiers");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void read(JsonArray from, List<String> to) {
        for (JsonElement e : from) to.add(e.getAsString());
    }

    public String randomName(RandomSource random, boolean isFemale) {
        load();
        List<String> l = isFemale ? female : male;
        return l.get(random.nextInt(l.size()));
    }

    /** Множник із файла культури, наприклад 1.15 для +15%. */
    public double factor(String key) {
        load();
        return 1 + (modifiers.has(key) ? modifiers.get(key).getAsInt() : 0) / 100.0;
    }

    public String townName(RandomSource random) { return towns[random.nextInt(towns.length)]; }

    public Component title() { return Component.translatable("culture." + AgeOfKingdoms.ID + "." + id); }

    public static Culture byId(String id) {
        for (Culture c : values()) if (c.id.equals(id)) return c;
        return NORD;
    }
}
