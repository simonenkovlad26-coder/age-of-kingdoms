package ua.simolab.aok.registry;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import ua.simolab.aok.entity.CitizenEntity;
import ua.simolab.aok.world.Army;
import ua.simolab.aok.world.Settlement;
import ua.simolab.aok.world.WorldState;

/**
 * Бойовий ріг: наказ дружині. У повітря: «за мною», з Shift: «додому»,
 * по блоку: «стояти тут», по істоті: «атакувати».
 */
public final class WarHornItem extends Item {
    public WarHornItem(Properties p) { super(p); }

    private static Settlement own(ServerPlayer p) {
        Settlement best = null;
        for (Settlement s : WorldState.get(p.level().getServer()).settlements)
            if (p.getUUID().equals(s.owner) && (best == null || s.center.distSqr(p.blockPosition()) < best.center.distSqr(p.blockPosition()))) best = s;
        return best;
    }

    private static boolean order(ServerPlayer p, Army.Mode mode, net.minecraft.core.BlockPos point, java.util.UUID target, String key) {
        Settlement s = own(p);
        if (s == null) {
            p.displayClientMessage(Settlement.text("no_army"), true);
            return false;
        }
        s.army.set(mode, p.getUUID(), point, target);
        WorldState.get(p.level().getServer()).setDirty();
        p.level().playSound(null, p.blockPosition(), SoundEvents.RAID_HORN.value(), SoundSource.PLAYERS, 0.7f, 1.3f);
        p.displayClientMessage(Settlement.text(key, s.warriors()), true);
        p.getCooldowns().addCooldown(p.getMainHandItem(), 20);
        return true;
    }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (level instanceof ServerLevel && player instanceof ServerPlayer p) {
            if (p.isShiftKeyDown()) order(p, Army.Mode.HOME, null, null, "order_home");
            else order(p, Army.Mode.FOLLOW, null, null, "order_follow");
        }
        return InteractionResult.SUCCESS;
    }

    @Override public InteractionResult useOn(UseOnContext c) {
        if (c.getLevel() instanceof ServerLevel && c.getPlayer() instanceof ServerPlayer p) {
            if (p.isShiftKeyDown()) order(p, Army.Mode.HOME, null, null, "order_home");
            else order(p, Army.Mode.HOLD, c.getClickedPos().above(), null, "order_hold");
        }
        return InteractionResult.SUCCESS;
    }

    @Override public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (player instanceof ServerPlayer p) {
            if (target instanceof CitizenEntity ce && ce.settlement != null && p.getUUID().equals(ce.settlement.owner)) return InteractionResult.PASS;
            order(p, Army.Mode.ATTACK, null, target.getUUID(), "order_attack");
        }
        return InteractionResult.SUCCESS;
    }
}
