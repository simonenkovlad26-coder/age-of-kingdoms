package ua.simolab.aok.client;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.ResourceLocation;
import ua.simolab.aok.entity.VisitorEntity;

/** Гість-покупець у вбранні іншої культури. */
public final class VisitorRenderer extends HumanoidMobRenderer<VisitorEntity, VisitorRenderer.State, HumanoidModel<VisitorRenderer.State>> {
    public static final class State extends HumanoidRenderState {
        ResourceLocation texture;
    }

    public VisitorRenderer(EntityRendererProvider.Context c) { super(c, new HumanoidModel<>(c.bakeLayer(ModelLayers.ZOMBIE)), 0.5f); }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(VisitorEntity e, State s, float partial) {
        super.extractRenderState(e, s, partial);
        s.texture = CitizenRenderer.skin(e.skin());
    }

    @Override public ResourceLocation getTextureLocation(State s) { return s.texture; }
}
