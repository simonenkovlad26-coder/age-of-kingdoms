package ua.simolab.aok.client;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.ResourceLocation;
import ua.simolab.aok.entity.BanditEntity;

public final class BanditRenderer extends HumanoidMobRenderer<BanditEntity, HumanoidRenderState, HumanoidModel<HumanoidRenderState>> {
    private static final ResourceLocation SKIN = CitizenRenderer.skin("bandit");

    public BanditRenderer(EntityRendererProvider.Context c) { super(c, new HumanoidModel<>(c.bakeLayer(ModelLayers.ZOMBIE)), 0.5f); }

    @Override public HumanoidRenderState createRenderState() { return new HumanoidRenderState(); }

    @Override public ResourceLocation getTextureLocation(HumanoidRenderState s) { return SKIN; }
}
