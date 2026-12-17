package ua.simolab.aok.world;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import ua.simolab.aok.build.Blueprint;
import ua.simolab.aok.culture.Culture;

public final class Building {
    public final UUID id;
    public final BuildingType type;
    public final BlockPos origin;
    public final Direction front;
    public int progress;
    private final Culture culture;
    private Blueprint print;
    private List<Blueprint.Step> steps;

    public Building(UUID id, BuildingType type, Culture culture, BlockPos origin, Direction front) {
        this.id = id;
        this.type = type;
        this.culture = culture;
        this.origin = origin.immutable();
        this.front = front;
    }

    public Blueprint print() {
        if (print == null) print = Blueprint.of(culture, type);
        return print;
    }

    private List<Blueprint.Step> steps() {
        if (steps == null) steps = print().steps();
        return steps;
    }

    public int total() { return steps().size(); }

    public boolean done() { return progress >= total(); }

    public BlockPos toWorld(BlockPos local) { return origin.offset(local.rotate(Blueprint.facing(front))); }

    public List<BlockPos> toWorld(List<BlockPos> local) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p : local) out.add(toWorld(p));
        return out;
    }

    public BoundingBox bounds() { return BoundingBox.fromCorners(toWorld(print().min), toWorld(print().max)); }

    public BlockPos center() {
        Blueprint b = print();
        return toWorld(new BlockPos((b.min.getX() + b.max.getX()) / 2, 0, (b.min.getZ() + b.max.getZ()) / 2));
    }

    /** Точка перед входом, куди можна дійти за будь-якого стану будівництва. */
    public BlockPos entrance() { return toWorld(new BlockPos(0, 0, print().min.getZ() - 1)); }

    private static boolean isTree(BlockState s) {
        return s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES) || s.is(Blocks.RED_MUSHROOM_BLOCK) || s.is(Blocks.BROWN_MUSHROOM_BLOCK) || s.is(Blocks.MUSHROOM_STEM);
    }

    private static boolean isEarth(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY) || s.is(Blocks.SANDSTONE);
    }

    private static boolean covered(int x, int z, List<Building> others, int grow) {
        for (Building o : others) {
            BoundingBox b = o.bounds();
            if (x >= b.minX() - grow && x <= b.maxX() + grow && z >= b.minZ() - grow && z <= b.maxZ() + grow) return true;
        }
        return false;
    }

    /** Розчищає місце: вирубує дерева поруч, рівняє основу та робить пологі схили замість обривів. */
    public void prepareGround(ServerLevel level, List<Building> others) {
        BoundingBox b = bounds();
        int ground = origin.getY() - 1, quiet = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        BlockState air = Blocks.AIR.defaultBlockState();
        fellTrees(level, b, type == BuildingType.TOWN_HALL ? 10 : 5, others);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int slope = 6;
        for (int x = b.minX() - 1 - slope; x <= b.maxX() + 1 + slope; x++) for (int z = b.minZ() - 1 - slope; z <= b.maxZ() + 1 + slope; z++) {
            int dx = Math.max(0, Math.max(b.minX() - 1 - x, x - b.maxX() - 1)), dz = Math.max(0, Math.max(b.minZ() - 1 - z, z - b.maxZ() - 1));
            int far = Math.max(dx, dz);
            if (!level.isLoaded(p.set(x, ground, z)) || covered(x, z, others, 1)) continue;
            int low = ground - far, high = ground + far;
            int top = ground + 24;
            while (top > ground - 12 && !level.getBlockState(p.set(x, top, z)).isSolidRender()) top--;
            if (far > 0 && !isEarth(level.getBlockState(p.set(x, top, z)))) continue;
            for (int y = ground + 24; y > high; y--) {
                p.set(x, y, z);
                if (!level.getBlockState(p).isAir()) level.setBlock(p, air, quiet);
            }
            if (top < low) {
                if (far > 0 && top < low - 8) continue;
                for (int y = top + 1; y <= low; y++) level.setBlock(p.set(x, y, z), (y == low ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), Block.UPDATE_ALL);
                for (int y = top; y > top - 2; y--) if (level.getBlockState(p.set(x, y, z)).is(Blocks.GRASS_BLOCK)) level.setBlock(p, Blocks.DIRT.defaultBlockState(), quiet);
            } else if (top > high && isEarth(level.getBlockState(p.set(x, high, z))) && !level.getBlockState(p).is(BlockTags.SAND))
                level.setBlock(p, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    private void fellTrees(ServerLevel level, BoundingBox b, int grow, List<Building> others) {
        BlockState air = Blocks.AIR.defaultBlockState();
        int quiet = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        ArrayDeque<BlockPos> open = new ArrayDeque<>();
        for (BlockPos q : BlockPos.betweenClosed(b.minX() - grow, origin.getY() - 4, b.minZ() - grow, b.maxX() + grow, origin.getY() + 30, b.maxZ() + grow)) {
            if (!level.isLoaded(q) || covered(q.getX(), q.getZ(), others, 1)) continue;
            BlockState s = level.getBlockState(q);
            if (!isTree(s)) continue;
            if (s.is(BlockTags.LOGS) || s.is(Blocks.MUSHROOM_STEM)) open.add(q.immutable());
            else level.setBlock(q, air, quiet);
        }
        int limit = 6000;
        while (!open.isEmpty() && limit-- > 0) {
            BlockPos q = open.poll();
            if (!level.isLoaded(q) || covered(q.getX(), q.getZ(), others, 1)) continue;
            BlockState s = level.getBlockState(q);
            if (!isTree(s) || q.distManhattan(origin) > 90) continue;
            boolean trunk = s.is(BlockTags.LOGS) || s.is(Blocks.MUSHROOM_STEM);
            level.setBlock(q, air, quiet);
            if (!trunk) continue;
            for (BlockPos n : BlockPos.betweenClosed(q.offset(-3, -1, -3), q.offset(3, 2, 3))) {
                BlockState t = level.getBlockState(n);
                boolean next = n.distManhattan(q) <= 3 && (t.is(BlockTags.LOGS) || t.is(Blocks.MUSHROOM_STEM)) && Math.abs(n.getX() - q.getX()) <= 1 && Math.abs(n.getZ() - q.getZ()) <= 1;
                if (next || isTree(t) && !t.is(BlockTags.LOGS)) open.add(n.immutable());
            }
        }
    }

    /** Ставить наступний блок. Порожні кроки не витрачають часу будівельника. */
    public BlockPos buildNext(ServerLevel level) {
        Rotation r = Blueprint.facing(front);
        while (!done()) {
            Blueprint.Step st = steps().get(progress);
            BlockPos pos = toWorld(st.pos());
            if (!level.isLoaded(pos)) return null;
            progress++;
            BlockState want = st.state().rotate(r);
            if (level.getBlockState(pos).equals(want)) continue;
            want = Block.updateFromNeighbourShapes(want, level, pos);
            // Двері та ліжка складаються з двох половин: перша половина ще не бачить другої.
            if (want.isAir() && !st.state().isAir()) want = st.state().rotate(r);
            level.setBlock(pos, want, st.state().hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF)
                    || st.state().hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.BED_PART) ? Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE : Block.UPDATE_ALL);
            return pos;
        }
        return null;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putString("id", id.toString());
        t.putString("type", type.id);
        t.putLong("origin", origin.asLong());
        t.putInt("front", front.get2DDataValue());
        t.putInt("progress", progress);
        return t;
    }

    public static Building load(CompoundTag t, Culture culture) {
        Building b = new Building(UUID.fromString(t.getStringOr("id", "")), BuildingType.byId(t.getStringOr("type", "")), culture,
                BlockPos.of(t.getLongOr("origin", 0)), Direction.from2DDataValue(t.getIntOr("front", 0)));
        b.progress = t.getIntOr("progress", 0);
        return b;
    }
}
