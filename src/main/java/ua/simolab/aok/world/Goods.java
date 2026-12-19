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
    public static final Map<String, Integer> PRICES = Map.ofEntries(Map.entry("wheat", 2), Map.entry("bread", 8), Map.entry("log", 3), Map.entry("cobblestone", 1),
            Map.entry("raw_iron", 10), Map.entry("coal", 4), Map.entry("stone_axe", 12), Map.entry("iron_axe", 50),
            Map.entry("meat", 5), Map.entry("fish", 4), Map.entry("leather", 7), Map.entry("weapon", 60), Map.entry("armor", 80), Map.entry("treasure", 150),
            Map.entry("ale", 6), Map.entry("mead", 10), Map.entry("honey", 5), Map.entry("wool", 3), Map.entry("cloth", 12), Map.entry("pottery", 9));
    public static final List<String> ORDER = List.of("bread", "wheat", "meat", "fish", "ale", "mead", "honey", "log", "cobblestone", "raw_iron", "coal", "leather", "wool", "cloth",
            "pottery", "stone_axe", "iron_axe", "weapon", "armor", "treasure");
    /** Що купують каравани: головне джерело монет ззовні. */
    public static final Map<String, Integer> EXPORTS = Map.ofEntries(Map.entry("iron_axe", 6), Map.entry("stone_axe", 8), Map.entry("log", 32), Map.entry("cobblestone", 32),
            Map.entry("meat", 24), Map.entry("fish", 24), Map.entry("leather", 16), Map.entry("cloth", 12), Map.entry("pottery", 12), Map.entry("mead", 8), Map.entry("ale", 16));
    /** Харчі, на які діє комора. */
    public static final java.util.Set<String> FOOD = java.util.Set.of("bread", "wheat", "meat", "fish");
    public static final Map<String, Profession> PROFESSIONS = new LinkedHashMap<>();
    public static final String NONE = "none";
    /** Запасний рецепт кузні: кам'яні сокири, поки немає заліза. */
    public static final String STONE_SMITH = "stone_smith", WEAPON_SMITH = "weapon_smith", ARMOR_SMITH = "armor_smith", MEAD_BREWER = "mead_brewer";

    static {
        job("builder", Map.of(), Map.of(), 0);
        job("farmer", Map.of(), Map.of("wheat", 1), 20);
        job("baker", Map.of("wheat", 3), Map.of("bread", 1), 14);
        job("lumberjack", Map.of(), Map.of("log", 1), 16);
        job("miner", Map.of(), Map.of("raw_iron", 2, "coal", 1, "cobblestone", 6), 4);
        job("blacksmith", Map.of("raw_iron", 3, "coal", 1, "log", 1), Map.of("iron_axe", 1), 4);
        job(STONE_SMITH, Map.of("cobblestone", 3, "log", 1), Map.of("stone_axe", 1), 6);
        job("trader", Map.of(), Map.of(), 0);
        job("warrior", Map.of(), Map.of(), 0);
        job("child", Map.of(), Map.of(), 0);
        // Кузня для дружини: зброя й обладунок культури.
        job(WEAPON_SMITH, Map.of("raw_iron", 2, "coal", 1, "log", 1), Map.of("weapon", 1), 3);
        job(ARMOR_SMITH, Map.of("raw_iron", 3, "coal", 1, "leather", 2), Map.of("armor", 1), 2);
        job("hunter", Map.of(), Map.of(), 0);
        job("fisher", Map.of(), Map.of(), 0);
        job("innkeeper", Map.of(), Map.of(), 0);
        job("priest", Map.of(), Map.of(), 0);
        job("shipwright", Map.of(), Map.of(), 0);
        job("guard", Map.of(), Map.of(), 0);
        // 0.12: більше ремесел, щоб після поліпшень нікому не бракувало роботи.
        job("sawyer", Map.of(), Map.of("log", 2), 18);
        job("stonemason", Map.of(), Map.of("cobblestone", 4), 14);
        job("tanner", Map.of("meat", 2), Map.of("leather", 2), 6);
        // 0.13: пивоварня, пасіка, вівчарня, ткацька, гончарня, вуглярня, стайня, школа, лікарня.
        job("brewer", Map.of("wheat", 4), Map.of("ale", 2), 6);
        job(MEAD_BREWER, Map.of("honey", 3), Map.of("mead", 1), 4);
        job("beekeeper", Map.of(), Map.of("honey", 2), 14);
        job("shepherd", Map.of(), Map.of("wool", 2), 14);
        job("weaver", Map.of("wool", 3), Map.of("cloth", 1), 6);
        job("potter", Map.of(), Map.of("pottery", 1), 12);
        job("collier", Map.of("log", 3), Map.of("coal", 2), 6);
        job("groom", Map.of(), Map.of(), 0);
        job("teacher", Map.of(), Map.of(), 0);
        job("healer", Map.of(), Map.of(), 0);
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
            case "meat" -> Items.BEEF;
            case "fish" -> Items.COD;
            case "leather" -> Items.LEATHER;
            case "weapon" -> Items.IRON_SWORD;
            case "treasure" -> ua.simolab.aok.registry.ModContent.ROYAL_EMERALD.get();
            case "armor" -> Items.IRON_CHESTPLATE;
            case "ale" -> ModContent.ALE.get();
            case "mead" -> ModContent.MEAD.get();
            case "honey" -> Items.HONEY_BOTTLE;
            case "wool" -> Items.WHITE_WOOL;
            case "cloth" -> ModContent.CLOTH.get();
            case "pottery" -> ModContent.POTTERY.get();
            default -> Items.IRON_AXE;
        };
    }

    static boolean matches(String good, ItemStack s) {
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
