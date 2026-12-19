package ua.simolab.aok.registry;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import ua.simolab.aok.AgeOfKingdoms;
import ua.simolab.aok.network.Net;
import ua.simolab.aok.world.Settlement;
import ua.simolab.aok.world.WorldState;

public final class SettlementTableBlock extends Block {
    public SettlementTableBlock(Properties p) { super(p); }

    /** Смарагд у руці й клік по грамоті — смарагди йдуть у скарбницю поселення. */
    @Override protected InteractionResult useItemOn(net.minecraft.world.item.ItemStack stack, BlockState s, Level level, BlockPos pos, Player player,
            net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(ModContent.ROYAL_EMERALD.get())) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (level instanceof ServerLevel sl && player instanceof ServerPlayer sp) {
            Settlement found = WorldState.get(sl.getServer()).nearest(sl, pos, 48);
            if (found == null || !found.isMember(sp)) return InteractionResult.SUCCESS;
            int fit = Math.min(stack.getCount(), found.emeraldCap() - found.emeralds());
            if (fit <= 0) sp.displayClientMessage(Component.translatable("msg." + AgeOfKingdoms.ID + ".gems_full", found.emeraldCap()), true);
            else {
                found.addEmeralds(fit);
                stack.shrink(fit);
                sp.displayClientMessage(Component.translatable("msg." + AgeOfKingdoms.ID + ".gems_in", fit, found.emeralds()), true);
                WorldState.get(sl.getServer()).setDirty();
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel sl && player instanceof ServerPlayer sp) {
            Settlement found = WorldState.get(sl.getServer()).nearest(sl, pos, 48);
            if (found == null) sp.displayClientMessage(Component.translatable("msg." + AgeOfKingdoms.ID + ".no_settlement"), true);
            // Чуже поселення — чужі справи: меню відкривають лише господар і його люди.
            else if (!found.isMember(sp)) sp.displayClientMessage(Component.translatable("msg." + AgeOfKingdoms.ID + ".foreign"), true);
            else Net.open(sp, found);
        }
        return InteractionResult.SUCCESS;
    }
}
