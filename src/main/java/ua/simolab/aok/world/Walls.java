package ua.simolab.aok.world;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import ua.simolab.aok.build.Blueprint;
import ua.simolab.aok.culture.Culture;

/** Мур навколо поселення: розмір від території, рельєф міряється один раз під час замовлення. */
public final class Walls {
    /** Клітинки кільця по колу (8r штук), а за ними квадрати 5×5 під кутові башти. */
    public static List<int[]> cells(int r) {
        List<int[]> out = new ArrayList<>();
        for (int x = -r; x < r; x++) out.add(new int[] {x, -r});
        for (int z = -r; z < r; z++) out.add(new int[] {r, z});
        for (int x = r; x > -r; x--) out.add(new int[] {x, r});
        for (int z = r; z > -r; z--) out.add(new int[] {-r, z});
        for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2)
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) out.add(new int[] {sx * r + x, sz * r + z});
        return out;
    }

    public static Building current(Settlement s) {
        Building best = null;
        for (Building b : s.buildings) if (b.type == BuildingType.WALL && (best == null || b.wallRadius > best.wallRadius)) best = b;
        return best;
    }

    /** Півширина нового кільця: територія росте зі ступенем і рівнем ратуші, а всі будівлі мають бути всередині. */
    public static int radiusFor(Settlement s) {
        Building hall = s.buildings.getFirst();
        BlockPos c = hall.center();
        int r = 22 + 8 * s.stage + 6 * hall.level;
        for (Building b : s.buildings) {
            if (b.type == BuildingType.WALL) continue;
            BoundingBox q = b.bounds();
            r = Math.max(r, Math.max(Math.max(Math.abs(q.minX() - c.getX()), Math.abs(q.maxX() - c.getX())), Math.max(Math.abs(q.minZ() - c.getZ()), Math.abs(q.maxZ() - c.getZ()))) + 4);
        }
        Building w = current(s);
        if (w != null && r <= w.wallRadius) r = w.wallRadius + 12;
        return Math.min(r, Settlement.RADIUS - 4);
    }

    public static int estimateBlocks(int r) { return 8 * r * 5 + 4 * 25 * 9; }

    public static int[] cost(Culture culture, int r) {
        int n = estimateBlocks(r);
        int coins = r * 3;
        return culture == Culture.NORD ? new int[] {n / 2, n / 12, coins} : new int[] {n / 10, n / 2, coins};
    }

    /** Створює будову муру. Матеріал береться поступово, монети одразу. @return помилка або null */
    public static Component order(ServerLevel level, Settlement s) {
        int r = radiusFor(s);
        Building w = current(s);
        if (w != null && !w.done()) return Settlement.msg("wall_building");
        if (w != null && r <= w.wallRadius) return Settlement.msg("wall_max");
        int[] cost = cost(s.culture, r);
        if (!s.economy.spend("build", cost[2])) return Settlement.msg("no_money", cost[2]);
        Building hall = s.buildings.getFirst();
        BlockPos c = hall.center();
        BlockPos origin = new BlockPos(c.getX(), hall.origin.getY(), c.getZ());
        Building b = new Building(UUID.randomUUID(), BuildingType.WALL, s.culture, origin, Direction.NORTH);
        b.wallRadius = r;
        b.gateSide = hall.front.get2DDataValue();
        List<int[]> cells = cells(r);
        b.wallFloor = new int[cells.size()];
        b.wallTop = new int[cells.size()];
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int i = 0; i < cells.size(); i++) {
            int x = origin.getX() + cells.get(i)[0], z = origin.getZ() + cells.get(i)[1];
            level.getChunk(x >> 4, z >> 4);
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
            int water = Integer.MIN_VALUE;
            // Униз крізь повітря, листя, стовбури, траву та воду до справжньої землі.
            while (y > level.getMinY() + 1) {
                BlockState st = level.getBlockState(p.set(x, y - 1, z));
                if (!st.getFluidState().isEmpty()) {
                    if (water == Integer.MIN_VALUE) water = y;
                } else if (!(st.isAir() || st.is(BlockTags.LEAVES) || st.is(BlockTags.LOGS) || st.canBeReplaced() || st.is(Blocks.SNOW))) break;
                y--;
            }
            int top = Math.max(y, water);
            if (top - y > 8) {
                b.wallFloor[i] = Integer.MIN_VALUE;
                continue;
            }
            b.wallFloor[i] = y - origin.getY();
            b.wallTop[i] = top - origin.getY();
        }
        b.costLogs = cost[0];
        b.costCobble = cost[1];
        // Будують після вже початих будов.
        s.buildings.add(b);
        return null;
    }

    /** Нове кільце готове: старе розбирають, частина матеріалу повертається. */
    public static void finished(ServerLevel level, Settlement s, Building done) {
        for (Building old : new ArrayList<>(s.buildings)) {
            if (old.type != BuildingType.WALL || old == done || old.wallRadius >= done.wallRadius) continue;
            int quiet = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
            java.util.Map<Long, Integer> floor = new java.util.HashMap<>();
            List<int[]> cells = cells(old.wallRadius);
            for (int i = 0; i < cells.size() && i < old.wallFloor.length; i++) floor.put(((long) cells.get(i)[0] << 32) ^ (cells.get(i)[1] & 0xffffffffL), old.wallFloor[i]);
            for (Blueprint.Step st : old.print().steps()) {
                BlockPos at = old.toWorld(st.pos());
                Integer f = floor.get(((long) st.pos().getX() << 32) ^ (st.pos().getZ() & 0xffffffffL));
                // Нижній ряд у землі лишається, щоб не було рову.
                if (!level.isLoaded(at) || st.state().isAir() || f == null || st.pos().getY() < f) continue;
                if (level.getBlockState(at).equals(st.state())) level.setBlock(at, Blocks.AIR.defaultBlockState(), quiet);
            }
            s.economy.market.add("log", old.costLogs * 2 / 5);
            s.economy.market.add("cobblestone", old.costCobble * 2 / 5);
            s.buildings.remove(old);
        }
    }

    /** Чи перетинає ділянка смугу муру. */
    public static boolean crosses(Settlement s, BoundingBox box) {
        for (Building w : s.buildings) {
            if (w.type != BuildingType.WALL) continue;
            int r = w.wallRadius, cx = w.origin.getX(), cz = w.origin.getZ();
            int x0 = box.minX() - cx, x1 = box.maxX() - cx, z0 = box.minZ() - cz, z1 = box.maxZ() - cz;
            boolean inside = x0 > -r + 2 && x1 < r - 2 && z0 > -r + 2 && z1 < r - 2;
            boolean outside = x1 < -r - 3 || x0 > r + 3 || z1 < -r - 3 || z0 > r + 3;
            if (!inside && !outside) return true;
        }
        return false;
    }

    private Walls() {}
}
