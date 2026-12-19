package ua.simolab.aok.world;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import ua.simolab.aok.core.economy.Market;

/**
 * Склад, комора й ратуша тримають запаси в справжніх скринях і бочках.
 * Що гравець забрав зі скрині — зникає з запасів; що доклав — додається. Потім скрині знову показують запаси.
 */
public final class Stores {
    /** Скільки кожного товару ми поклали минулого разу в скрині кожної будівлі. */
    private static final Map<String, Map<String, Integer>> LAST = new HashMap<>();

    private static boolean stores(Building b, String good) {
        boolean food = Goods.FOOD.contains(good);
        if (good.equals("treasure")) return b.type == BuildingType.TREASURY;
        return switch (b.type) {
            case GRANARY -> food;
            case WAREHOUSE -> !food;
            case TOWN_HALL -> true;
            default -> false;
        };
    }

    static void sync(ServerLevel level, Settlement s) {
        Market m = s.economy.market;
        // Ратуша показує запаси лише доти, доки немає окремих складів.
        boolean hasStores = s.count(BuildingType.WAREHOUSE) + s.count(BuildingType.GRANARY) > 0;
        for (Building b : s.buildings) {
            if (!b.done() || !(b.type == BuildingType.WAREHOUSE || b.type == BuildingType.GRANARY || b.type == BuildingType.TREASURY || b.type == BuildingType.TOWN_HALL && !hasStores)) continue;
            List<Container> boxes = containers(level, b);
            if (boxes.isEmpty()) continue;
            String key = s.id + "/" + b.id;
            Map<String, Integer> now = count(boxes, b), last = LAST.get(key);
            if (last != null) for (String g : Goods.ORDER) {
                if (!stores(b, g)) continue;
                int d = now.getOrDefault(g, 0) - last.getOrDefault(g, 0);
                if (d > 0) m.add(g, d);
                else if (d < 0) m.take(g, Math.min(-d, m.stock(g)));
            }
            LAST.put(key, fill(boxes, b, m));
        }
    }

    /** Де стоять скрині будівлі: шукаємо раз на рівень, далі беремо з пам'яті. */
    private static final Map<String, List<BlockPos>> SPOTS = new HashMap<>();

    private static List<Container> containers(ServerLevel level, Building b) {
        String key = b.id + "@" + b.level;
        List<BlockPos> spots = SPOTS.get(key);
        if (spots == null) {
            spots = new ArrayList<>();
            var box = b.bounds();
            // Скрині стоять на підлозі й трохи вище: верх будівлі (дах) не перебираємо.
            for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), Math.min(box.maxY(), box.minY() + 4), box.maxZ()))
                if (level.isLoaded(p) && level.getBlockEntity(p) instanceof net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity) spots.add(p.immutable());
            if (!spots.isEmpty()) SPOTS.put(key, spots);
        }
        List<Container> out = new ArrayList<>();
        for (BlockPos p : spots) if (level.isLoaded(p) && level.getBlockEntity(p) instanceof Container c) out.add(c);
        return out;
    }

    private static Map<String, Integer> count(List<Container> boxes, Building b) {
        Map<String, Integer> n = new HashMap<>();
        for (Container c : boxes) for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack st = c.getItem(i);
            if (st.isEmpty()) continue;
            for (String g : Goods.ORDER) if (stores(b, g) && Goods.matches(g, st)) {
                n.merge(g, st.getCount(), Integer::sum);
                break;
            }
        }
        return n;
    }

    /** Розкладає запаси по скринях: кожному товару його частка місць. */
    private static Map<String, Integer> fill(List<Container> boxes, Building b, Market m) {
        List<String> goods = new ArrayList<>();
        for (String g : Goods.ORDER) if (stores(b, g) && m.stock(g) > 0) goods.add(g);
        int slots = 0;
        for (Container c : boxes) slots += c.getContainerSize();
        Map<String, Integer> put = new HashMap<>();
        int share = goods.isEmpty() ? 0 : Math.max(1, slots / goods.size());
        List<ItemStack> stacks = new ArrayList<>();
        for (String g : goods) {
            ItemStack one = new ItemStack(Goods.item(g));
            int max = one.getMaxStackSize(), left = Math.min(m.stock(g), share * max);
            put.put(g, left);
            while (left > 0) {
                int k = Math.min(max, left);
                stacks.add(one.copyWithCount(k));
                left -= k;
            }
        }
        int at = 0;
        for (Container c : boxes) {
            for (int i = 0; i < c.getContainerSize(); i++) c.setItem(i, at < stacks.size() ? stacks.get(at++) : ItemStack.EMPTY);
            c.setChanged();
        }
        return put;
    }

    public static void forget(Settlement s) { LAST.keySet().removeIf(k -> k.startsWith(s.id + "/")); }

    private Stores() {}
}
