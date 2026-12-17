package ua.simolab.aok.registry;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Знамено на держаку або щит на стіні. */
public final class DecorBlock extends HorizontalDirectionalBlock {
    public enum Kind { BANNER, WALL }

    private final Kind kind;

    public DecorBlock(Kind kind, Properties p) {
        super(p);
        this.kind = kind;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return simpleCodec(p -> new DecorBlock(kind, p)); }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }

    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        Direction d = c.getClickedFace();
        if (kind == Kind.WALL && d.getAxis().isHorizontal()) return defaultBlockState().setValue(FACING, d);
        return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite());
    }

    @Override protected boolean canSurvive(BlockState s, LevelReader level, BlockPos pos) {
        if (kind == Kind.WALL) return !level.getBlockState(pos.relative(s.getValue(FACING).getOpposite())).isAir();
        return Block.canSupportCenter(level, pos.below(), Direction.UP);
    }

    @Override protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext c) {
        if (kind == Kind.BANNER) return Block.box(6, 0, 6, 10, 16, 10);
        return switch (s.getValue(FACING)) {
            case SOUTH -> Block.box(0, 0, 0, 16, 16, 2);
            case EAST -> Block.box(0, 0, 0, 2, 16, 16);
            case WEST -> Block.box(14, 0, 0, 16, 16, 16);
            default -> Block.box(0, 0, 14, 16, 16, 16);
        };
    }
}
