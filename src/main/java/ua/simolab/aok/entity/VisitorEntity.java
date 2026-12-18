package ua.simolab.aok.entity;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.Level;
import ua.simolab.aok.world.Settlement;
import ua.simolab.aok.world.WorldState;

/**
 * Покупець із чужих земель: заходить у поселення, іде на ринок, купує надлишок і йде геть.
 * У збереження не потрапляє: це гість на кілька хвилин.
 */
public final class VisitorEntity extends PathfinderMob {
    private static final EntityDataAccessor<String> SKIN = SynchedEntityData.defineId(VisitorEntity.class, EntityDataSerializers.STRING);
    public UUID settlement;
    public BlockPos market, gate;
    private int phase, wait, life;

    public VisitorEntity(EntityType<? extends VisitorEntity> type, Level level) { super(type, level); }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 16).add(Attributes.MOVEMENT_SPEED, 0.27);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(SKIN, "english/civil_0");
    }

    public String skin() { return entityData.get(SKIN); }

    public void setup(Settlement s, BlockPos gate, BlockPos market, String skin) {
        this.settlement = s.id;
        this.gate = gate;
        this.market = market;
        entityData.set(SKIN, skin);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, true));
        goalSelector.addGoal(2, new Goal() {
            @Override public boolean canUse() { return market != null; }

            @Override public void tick() { step(); }
        });
    }

    private void step() {
        if (++life > 6000 || gate == null) {
            discard();
            return;
        }
        BlockPos to = phase == 0 ? market : gate;
        if (distanceToSqr(to.getX() + 0.5, to.getY(), to.getZ() + 0.5) > 6) {
            if (tickCount % 20 == 0 || getNavigation().isDone()) getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 0.9);
            return;
        }
        getNavigation().stop();
        if (phase == 0) {
            if (++wait < 120) {
                if (wait % 30 == 0) swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                return;
            }
            // Купівля: монети в казну за те, чого в поселенні вдосталь.
            if (level() instanceof net.minecraft.server.level.ServerLevel sl) {
                Settlement s = WorldState.get(sl.getServer()).byId(settlement);
                if (s != null) s.sellToVisitor(sl, getRandom());
            }
            phase = 1;
        } else discard();
    }

    @Override public boolean removeWhenFarAway(double d) { return false; }

}
