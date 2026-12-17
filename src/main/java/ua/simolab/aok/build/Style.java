package ua.simolab.aok.build;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import ua.simolab.aok.culture.Culture;
import ua.simolab.aok.registry.ModContent;

/** Матеріали, з яких будує культура. */
public record Style(Block foundation, Block floor, Block post, Block wall, Block upper, ModContent.RoofSet roof,
                    Block door, Block window, Block planks, Block wool, Block path, Block bed, Block fence, Block slab) {
    public static Style of(Culture c) {
        return switch (c) {
            case NORD -> new Style(Blocks.COBBLESTONE, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_LOG, Blocks.SPRUCE_PLANKS, Blocks.STRIPPED_SPRUCE_LOG,
                    ModContent.NORD_SHINGLES, Blocks.SPRUCE_DOOR, Blocks.GLASS_PANE, Blocks.SPRUCE_PLANKS, Blocks.BLUE_WOOL, Blocks.DIRT_PATH, Blocks.BLUE_BED, Blocks.SPRUCE_FENCE, Blocks.SPRUCE_SLAB);
            case ENGLISH -> new Style(Blocks.COBBLESTONE, Blocks.OAK_PLANKS, Blocks.DARK_OAK_LOG, Blocks.STONE_BRICKS, ModContent.TIMBER_FRAME.get(),
                    ModContent.CLAY_TILES, Blocks.DARK_OAK_DOOR, Blocks.GLASS_PANE, Blocks.DARK_OAK_PLANKS, Blocks.GREEN_WOOL, Blocks.COBBLESTONE, Blocks.GREEN_BED, Blocks.DARK_OAK_FENCE, Blocks.DARK_OAK_SLAB);
            case ROMAN -> new Style(ModContent.MARBLE.full().get(), Blocks.SMOOTH_STONE, ModContent.MARBLE_PILLAR.get(), ModContent.MARBLE.full().get(), ModContent.MARBLE.full().get(),
                    ModContent.ROMAN_TILES, Blocks.ACACIA_DOOR, Blocks.GLASS_PANE, Blocks.SPRUCE_PLANKS, Blocks.RED_WOOL, Blocks.SMOOTH_STONE, Blocks.RED_BED, Blocks.SPRUCE_FENCE, ModContent.MARBLE.slab().get());
            case JAPANESE -> new Style(Blocks.COBBLESTONE, Blocks.BAMBOO_PLANKS, Blocks.STRIPPED_DARK_OAK_LOG, ModContent.PLASTER.get(), ModContent.PLASTER.get(),
                    ModContent.KAWARA_TILES, Blocks.CHERRY_DOOR, ModContent.SHOJI.get(), Blocks.DARK_OAK_PLANKS, Blocks.WHITE_WOOL, Blocks.GRAVEL, Blocks.WHITE_BED, Blocks.DARK_OAK_FENCE, Blocks.DARK_OAK_SLAB);
        };
    }
}
