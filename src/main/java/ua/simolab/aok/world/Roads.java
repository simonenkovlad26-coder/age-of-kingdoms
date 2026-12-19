package ua.simolab.aok.world;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import ua.simolab.aok.build.Style;

/** Стежки від входу кожної будівлі до ратуші: поселення стає зв'язаним, а не набором коробок. */
public final class Roads {
    public static void pave(ServerLevel level, Settlement s, Building b) {
        BlockPos from = b.entrance(), to = s.buildings.getFirst().entrance();
        Block path = Style.of(s.culture).path();
        int x = from.getX(), z = from.getZ();
        // Спершу вздовж довшої осі, потім поворот: як ходять люди, а не по лінійці.
        boolean xFirst = Math.abs(to.getX() - x) >= Math.abs(to.getZ() - z);
        for (int leg = 0; leg < 2; leg++) {
            boolean alongX = leg == 0 == xFirst;
            int target = alongX ? to.getX() : to.getZ();
            int step = Integer.signum(target - (alongX ? x : z));
            while ((alongX ? x : z) != target) {
                lay(level, s, path, x, z, alongX);
                if (alongX) x += step;
                else z += step;
            }
        }
        lay(level, s, path, x, z, true);
    }

    private static void lay(ServerLevel level, Settlement s, Block path, int x, int z, boolean alongX) {
        for (int w = 0; w < 2; w++) {
            BlockPos top = Settlement.surface(level, new BlockPos(alongX ? x : x + w, 0, alongX ? z + w : z));
            BlockPos ground = top.below();
            if (!level.isLoaded(ground) || inside(s, ground)) continue;
            BlockState g = level.getBlockState(ground);
            if (!(g.is(Blocks.GRASS_BLOCK) || g.is(Blocks.DIRT) || g.is(Blocks.COARSE_DIRT) || g.is(Blocks.PODZOL) || g.is(Blocks.MYCELIUM) || g.is(Blocks.ROOTED_DIRT))) continue;
            // Рідкий камінь у стежці виглядає живіше за суцільну смугу.
            Block put = path;
            if (path == Blocks.DIRT_PATH && Math.floorMod(x * 31 + z * 17, 9) == 0) put = Blocks.COARSE_DIRT;
            else if (path == Blocks.GRAVEL && Math.floorMod(x * 13 + z * 7, 7) == 0) put = Blocks.COBBLESTONE;
            else if (path == Blocks.SMOOTH_STONE && Math.floorMod(x + z, 3) == 0) put = Blocks.STONE_BRICKS;
            else if (path == Blocks.COBBLESTONE && Math.floorMod(x * 5 + z * 11, 6) == 0) put = Blocks.MOSSY_COBBLESTONE;
            level.setBlock(ground, put.defaultBlockState(), Block.UPDATE_ALL);
            BlockState above = level.getBlockState(top);
            if (!above.isAir() && above.canBeReplaced() && !above.is(BlockTags.SNOW)) level.setBlock(top, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    /**
     * Освітлення: де на території темно (світло нижче 8), ставить ліхтарний стовп.
     * Так усередині поселення вночі не з'являються монстри, а вулиці видно здалеку.
     */
    public static int light(ServerLevel level, Settlement s, int radius) {
        int placed = 0;
        BlockPos c = s.buildings.getFirst().center();
        for (int dx = -radius; dx <= radius; dx += 7) for (int dz = -radius; dz <= radius; dz += 7) {
            if (dx * dx + dz * dz > radius * radius) continue;
            BlockPos top = Settlement.surface(level, c.offset(dx + Math.floorMod(dz, 3), 0, dz + Math.floorMod(dx, 3)));
            if (!level.isLoaded(top) || near(s, top)) continue;
            if (level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, top) >= 8) continue;
            BlockState g = level.getBlockState(top.below());
            if (!g.isSolid() || !level.getFluidState(top.below()).isEmpty() || !level.getBlockState(top).canBeReplaced()) continue;
            if (!level.getBlockState(top.above()).isAir() || !level.getBlockState(top.above(2)).isAir()) continue;
            // Стовп у стилі культури: дерево у півночі та Японії, камінь у римлян, ялина в англійців.
            BlockState post = switch (s.culture) {
                case ROMAN -> Blocks.STONE_BRICK_WALL.defaultBlockState();
                case ENGLISH -> Blocks.SPRUCE_FENCE.defaultBlockState();
                case JAPANESE -> Blocks.DARK_OAK_FENCE.defaultBlockState();
                default -> Blocks.SPRUCE_FENCE.defaultBlockState();
            };
            level.setBlock(top, post, Block.UPDATE_ALL);
            level.setBlock(top.above(), post, Block.UPDATE_ALL);
            level.setBlock(top.above(2), Blocks.LANTERN.defaultBlockState(), Block.UPDATE_ALL);
            placed++;
        }
        return placed;
    }

    /** Не впритул до будівлі, не на стежці й не на мурі. */
    private static boolean near(Settlement s, BlockPos p) {
        for (Building b : s.buildings) {
            if (b.type == BuildingType.WALL) continue;
            if (b.future().inflatedBy(2).isInside(p) || b.entrance().closerThan(p, 3)) return true;
        }
        return false;
    }

    private static boolean inside(Settlement s, BlockPos p) {
        for (Building b : s.buildings) if (b.type != BuildingType.WALL && b.bounds().isInside(p)) return true;
        return false;
    }

    private Roads() {}
}
