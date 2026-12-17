package ua.simolab.aok.world;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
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

    /** Розчищає об'єм і робить рівну основу. */
    public void prepareGround(ServerLevel level) {
        BoundingBox b = bounds();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = b.minX() - 1; x <= b.maxX() + 1; x++) for (int z = b.minZ() - 1; z <= b.maxZ() + 1; z++) {
            for (int y = origin.getY() + 24; y >= origin.getY(); y--) {
                p.set(x, y, z);
                if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
            for (int y = origin.getY() - 1; y > origin.getY() - 9; y--) {
                p.set(x, y, z);
                BlockState s = level.getBlockState(p);
                if (s.isSolidRender() && y < origin.getY() - 1) break;
                if (!s.isSolidRender()) level.setBlock(p, (y == origin.getY() - 1 ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), Block.UPDATE_ALL);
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
