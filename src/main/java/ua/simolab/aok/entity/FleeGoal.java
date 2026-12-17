package ua.simolab.aok.entity;

import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Monster;

/** Беззбройні тікають до ратуші, коли поруч ворог. */
final class FleeGoal extends Goal {
    private final CitizenEntity c;
    private int check;
    private int left;

    FleeGoal(CitizenEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    private boolean danger() {
        List<Monster> near = c.level().getEntitiesOfClass(Monster.class, c.getBoundingBox().inflate(9, 4, 9), m -> m.isAlive() && c.hasLineOfSight(m));
        return !near.isEmpty();
    }

    @Override public boolean canUse() {
        if (c.settlement == null || c.isGuard() || c.isSleeping() || --check > 0) return false;
        check = 10;
        return danger();
    }

    @Override public void start() { left = 120; }

    @Override public boolean canContinueToUse() { return left > 0; }

    @Override public void tick() {
        if (--left % 20 != 0) return;
        if (danger()) left = 100;
        BlockPos p = c.settlement.buildings.getFirst().center();
        if (!c.blockPosition().closerThan(p, 4)) c.getNavigation().moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 1.45);
    }

    @Override public void stop() { c.getNavigation().stop(); }
}
