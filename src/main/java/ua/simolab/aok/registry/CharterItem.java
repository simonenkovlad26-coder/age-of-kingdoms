package ua.simolab.aok.registry;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import ua.simolab.aok.AgeOfKingdoms;
import ua.simolab.aok.culture.Culture;
import ua.simolab.aok.world.WorldState;

public final class CharterItem extends Item {
    private final Culture culture;

    public CharterItem(Culture culture, Properties p) {
        super(p);
        this.culture = culture;
    }

    @Override public InteractionResult useOn(UseOnContext c) {
        if (!(c.getLevel() instanceof ServerLevel level) || !(c.getPlayer() instanceof ServerPlayer player)) return InteractionResult.SUCCESS;
        Component error = WorldState.get(level.getServer()).found(level, c.getClickedPos(), c.getHorizontalDirection(), culture, player.getUUID());
        if (error != null) {
            player.displayClientMessage(error, true);
            return InteractionResult.FAIL;
        }
        c.getItemInHand().consume(1, player);
        return InteractionResult.SUCCESS_SERVER;
    }

    @SuppressWarnings("deprecation")
    @Override public void appendHoverText(ItemStack s, TooltipContext c, TooltipDisplay d, Consumer<Component> out, TooltipFlag f) {
        out.accept(Component.translatable("tooltip." + AgeOfKingdoms.ID + ".charter").withStyle(ChatFormatting.GRAY));
    }
}
