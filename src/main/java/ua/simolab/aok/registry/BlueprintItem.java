package ua.simolab.aok.registry;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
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
import ua.simolab.aok.world.BuildingType;
import ua.simolab.aok.world.WorldState;

/** Перший клік показує контур будівлі, другий у те саме місце починає будівництво. */
public final class BlueprintItem extends Item {
    private static final Map<UUID, BlockPos> PREVIEW = new HashMap<>();
    private final BuildingType type;

    public BlueprintItem(BuildingType type, Properties p) {
        super(p);
        this.type = type;
    }

    @Override public InteractionResult useOn(UseOnContext c) {
        if (!(c.getLevel() instanceof ServerLevel level) || !(c.getPlayer() instanceof ServerPlayer player)) return InteractionResult.SUCCESS;
        BlockPos pos = c.getClickedPos();
        boolean confirm = pos.equals(PREVIEW.get(player.getUUID()));
        Component error = WorldState.get(level.getServer()).placeBuilding(level, pos, c.getHorizontalDirection(), type, player, confirm);
        if (error != null) {
            PREVIEW.remove(player.getUUID());
            player.displayClientMessage(error, true);
            return InteractionResult.FAIL;
        }
        if (confirm) {
            PREVIEW.remove(player.getUUID());
            // Чертіж іде в роботу навіть у творчому режимі, щоб не засмічувати інвентар.
            c.getItemInHand().shrink(1);
        } else {
            PREVIEW.put(player.getUUID(), pos);
            player.displayClientMessage(Component.translatable("msg." + AgeOfKingdoms.ID + ".confirm"), true);
        }
        return InteractionResult.SUCCESS_SERVER;
    }

    @SuppressWarnings("deprecation")
    @Override public void appendHoverText(ItemStack s, TooltipContext c, TooltipDisplay d, Consumer<Component> out, TooltipFlag f) {
        out.accept(Component.translatable("tooltip." + AgeOfKingdoms.ID + ".blueprint").withStyle(ChatFormatting.GRAY));
    }
}
