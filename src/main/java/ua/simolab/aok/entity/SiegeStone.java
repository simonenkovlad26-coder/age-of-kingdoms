package ua.simolab.aok.entity;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import ua.simolab.aok.registry.ModContent;

/** Камінь катапульти чи требушета: летить дугою, при падінні вибухає й трощить мур. */
public final class SiegeStone extends ThrowableItemProjectile {
    public static final double GRAVITY = 0.05;
    private float power = 2.2f;
    private boolean harmless;

    public SiegeStone(EntityType<? extends SiegeStone> type, Level level) { super(type, level); }

    public SiegeStone(Level level, LivingEntity owner, float power, boolean harmless) {
        super(ModContent.SIEGE_STONE.get(), owner, level, new net.minecraft.world.item.ItemStack(Items.COBBLESTONE));
        this.power = power;
        this.harmless = harmless;
    }

    @Override protected Item getDefaultItem() { return Items.COBBLESTONE; }

    @Override protected double getDefaultGravity() { return GRAVITY; }

    @Override public void tick() {
        super.tick();
        if (level() instanceof ServerLevel sl && tickCount % 2 == 0) sl.sendParticles(ParticleTypes.SMOKE, getX(), getY(), getZ(), 1, 0, 0, 0, 0);
        if (tickCount > 400) discard();
    }

    @Override protected void onHitEntity(EntityHitResult hit) {
        // Знаряддя, що його випустило, камінь не зачіпає.
        if (hit.getEntity() == getOwner()) return;
        super.onHitEntity(hit);
    }

    @Override protected void onHit(HitResult hit) {
        if (hit instanceof EntityHitResult e && e.getEntity() == getOwner()) return;
        super.onHit(hit);
        if (level() instanceof ServerLevel sl) {
            sl.explode(this, getX(), getY(), getZ(), power, harmless ? Level.ExplosionInteraction.NONE : Level.ExplosionInteraction.TNT);
            discard();
        }
    }
}
