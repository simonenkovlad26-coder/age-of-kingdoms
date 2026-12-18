package ua.simolab.aok.world;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import ua.simolab.aok.core.economy.Market;
import ua.simolab.aok.core.economy.Money;
import ua.simolab.aok.core.economy.Profession;
import ua.simolab.aok.registry.ModContent;

/** Товари та професії гри. Числа ті самі, що перевіряє tests/core. */
public final class Goods {
    public static final Map<String, Integer> PRICES = Map.of("wheat", 2, "bread", 8, "log", 3, "cobblestone", 1, "raw_iron", 10, "coal", 4, "stone_axe", 12, "iron_axe", 50);
    public static final List<String> ORDER = List.of("bread", "wheat", "log", "cobblestone", "raw_iron", "coal", "stone_axe", "iron_axe");
    public static final Map<String, Integer> EXPORTS = Map.of("iron_axe", 6, "stone_axe", 8, "log", 32, "cobblestone", 32);
    public static final Map<String, Profession> PROFESSIONS = new LinkedHashMap<>();
    public static final String NONE = "none";
    /** Запасний рецепт кузні: кам'яні сокири, поки немає заліза. */
    public static final String STONE_SMITH = "stone_smith";

    static {
        job("builder", Map.of(), Map.of(), 0);
        job("farmer", Map.of(), Map.of("wheat", 1), 20);
        job("baker", Map.of("wheat", 3), Map.of("bread", 1), 14);
        job("lumberjack", Map.of(), Map.of("log", 1), 16);
        job("miner", Map.of(), Map.of("raw_iron", 2, "coal", 1, "cobblestone", 6), 4);
        job("blacksmith", Map.of("raw_iron", 3, "coal", 1, "log", 1), Map.of("iron_axe", 1), 4);
        job(STONE_SMITH, Map.of("cobblestone", 3, "log", 1), Map.of("stone_axe", 1), 6);
        job("trader", Map.of(), Map.of(), 0);
        job("guard", Map.of(), Map.of(), 0);
        job(NONE, Map.of(), Map.of(), 0);
    }

    private static void job(String id, Map<String, Integer> in, Map<String, Integer> out, int cycles) {
        PROFESSIONS.put(id, new Profession(id, in, out, cycles));
    }

    public static Market newMarket() { return new Market(PRICES); }

    public static Item item(String good) {
        return switch (good) {
            case "wheat" -> Items.WHEAT;
            case "bread" -> Items.BREAD;
            case "log" -> Items.OAK_LOG;
            case "cobblestone" -> Items.COBBLESTONE;
            case "raw_iron" -> Items.RAW_IRON;
            case "coal" -> Items.COAL;
            case "stone_axe" -> Items.STONE_AXE;
            default -> Items.IRON_AXE;
        };
    }

    private static boolean matches(String good, ItemStack s) {
        if (s.isEmpty()) return false;
        if (good.equals("log")) return s.is(ItemTags.LOGS);
        return s.is(item(good)) && !s.isDamaged();
    }

    /** Забирає товар з інвентаря гравця і повертає, скільки вдалося взяти. */
    public static int takeFrom(Player p, String good, int max) {
        Inventory inv = p.getInventory();
        int got = 0;
        for (int i = 0; i < 36 && got < max; i++) {
            ItemStack s = inv.getItem(i);
            if (!matches(good, s)) continue;
            int n = Math.min(s.getCount(), max - got);
            s.shrink(n);
            got += n;
        }
        inv.setChanged();
        return got;
    }

    public static void give(Player p, Item item, int count) {
        int max = new ItemStack(item).getMaxStackSize();
        while (count > 0) {
            int n = Math.min(max, count);
            ItemStack s = new ItemStack(item, n);
            if (!p.getInventory().add(s)) p.drop(s, false);
            count -= n;
        }
    }

    public static long countCoins(Player p) {
        long sum = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.getInventory().getItem(i);
            sum += (long) value(s) * s.getCount();
        }
        return sum;
    }

    private static int value(ItemStack s) {
        if (s.is(ModContent.COPPER_COIN.get())) return 1;
        if (s.is(ModContent.SILVER_COIN.get())) return Money.SILVER;
        return s.is(ModContent.GOLD_COIN.get()) ? Money.GOLD : 0;
    }

    /** Списує суму з монет гравця і повертає решту. */
    public static boolean pay(Player p, long sum) {
        if (sum <= 0) return true;
        long have = countCoins(p);
        if (have < sum) return false;
        for (int i = 0; i < 36; i++) if (value(p.getInventory().getItem(i)) > 0) p.getInventory().setItem(i, ItemStack.EMPTY);
        giveCoins(p, have - sum);
        return true;
    }

    public static void giveCoins(Player p, long sum) {
        give(p, ModContent.GOLD_COIN.get(), (int) (sum / Money.GOLD));
        give(p, ModContent.SILVER_COIN.get(), (int) (sum % Money.GOLD / Money.SILVER));
        give(p, ModContent.COPPER_COIN.get(), (int) (sum % Money.SILVER));
    }

    private Goods() {}
}
