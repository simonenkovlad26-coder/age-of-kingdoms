package ua.simolab.aok.registry;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import ua.simolab.aok.culture.Culture;
import ua.simolab.aok.entity.ShipEntity;

/** Спускає корабель на воду, куди дивиться гравець. */
public final class ShipItem extends Item {
    private final Culture culture;

    public ShipItem(Culture culture, Properties p) {
        super(p);
        this.culture = culture;
    }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.ANY);
        if (hit.getType() != HitResult.Type.BLOCK || level.getFluidState(hit.getBlockPos()).isEmpty()) return InteractionResult.PASS;
        if (level instanceof ServerLevel sl) {
            ShipEntity ship = ModContent.SHIP.get().create(sl, EntitySpawnReason.SPAWN_ITEM_USE);
            if (ship == null) return InteractionResult.FAIL;
            ship.setup(culture, player.getUUID());
            ship.snapTo(hit.getLocation().x, hit.getBlockPos().getY() + 0.5, hit.getLocation().z, player.getYRot(), 0);
            if (!sl.noCollision(ship, ship.getBoundingBox())) return InteractionResult.FAIL;
            sl.addFreshEntity(ship);
            if (!player.getAbilities().instabuild) player.getItemInHand(hand).shrink(1);
        }
        return InteractionResult.SUCCESS;
    }
}
