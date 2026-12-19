package ua.simolab.aok.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import ua.simolab.aok.AgeOfKingdoms;
import ua.simolab.aok.culture.Culture;
import ua.simolab.aok.entity.CitizenEntity;

public final class CitizenRenderer extends HumanoidMobRenderer<CitizenEntity, CitizenRenderer.State, HumanoidModel<CitizenRenderer.State>> {
    public static final class State extends HumanoidRenderState {
        ResourceLocation texture = skin("nord/civil_0");
        Culture culture = Culture.NORD;
        boolean guard, child;
    }

    public CitizenRenderer(EntityRendererProvider.Context c) {
        super(c, new HumanoidModel<>(c.bakeLayer(ModelLayers.ZOMBIE)), 0.5f);
        addLayer(new Gear(this, c));
    }

    static ResourceLocation skin(String path) { return AgeOfKingdoms.id("textures/entity/" + path + ".png"); }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(CitizenEntity e, State s, float partial) {
        super.extractRenderState(e, s, partial);
        s.guard = e.isGuard();
        // Мирні — у вбранні свого народу, варта й дружина — у кольорах і гербі володаря.
        s.culture = s.guard ? e.arms() : e.culture();
        s.child = e.isChildCitizen();
        s.texture = skin(s.culture.id + (s.guard ? "/guard" : "/civil_" + e.skin()));
    }

    @Override public ResourceLocation getTextureLocation(State s) { return s.texture; }

    /** Діти менші за дорослих. */
    @Override protected void scale(State s, PoseStack pose) {
        if (s.child) pose.scale(0.6f, 0.6f, 0.6f);
    }

    /** Шолом, щит або прапорець на спині варти. */
    private static final class Gear extends RenderLayer<State, HumanoidModel<State>> {
        private final ModelPart[] helms = new ModelPart[4];

        Gear(RenderLayerParent<State, HumanoidModel<State>> parent, EntityRendererProvider.Context c) {
            super(parent);
            GearModels.Gear[] g = {GearModels.Gear.NORD_HELM, GearModels.Gear.ENGLISH_HELM, GearModels.Gear.ROMAN_HELM, GearModels.Gear.JAPANESE_HELM};
            for (int i = 0; i < 4; i++) helms[i] = c.bakeLayer(g[i].layer);
        }

        @Override public void submit(PoseStack pose, SubmitNodeCollector out, int light, State s, float yaw, float pitch) {
            if (!s.guard || s.isInvisible) return;
            HumanoidModel<State> m = getParentModel();
            pose.pushPose();
            m.head.translateAndRotate(pose);
            out.submitModelPart(helms[s.culture.ordinal()], pose, RenderType.entityCutoutNoCull(AgeOfKingdoms.id("textures/gear/" + s.culture.id + ".png")), light, OverlayTexture.NO_OVERLAY, null);
            pose.popPose();
            pose.pushPose();
            if (s.culture == Culture.JAPANESE) {
                m.body.translateAndRotate(pose);
                sheet(pose, out, light, "japanese_flag", 0, -13, 2.6f, 11);
            } else {
                m.leftArm.translateAndRotate(pose);
                float r = s.culture == Culture.ROMAN ? 9.5f : 7.5f;
                sheet(pose, out, light, s.culture.id + "_shield", 2, 7, -3.4f, r);
            }
            pose.popPose();
        }

        private static void sheet(PoseStack pose, SubmitNodeCollector out, int light, String texture, float cx, float cy, float z, float r) {
            out.submitCustomGeometry(pose, RenderType.entityCutoutNoCull(AgeOfKingdoms.id("textures/gear/" + texture + ".png")), (p, v) -> {
                point(p, v, cx - r, cy - r, z, 0, 0, light);
                point(p, v, cx - r, cy + r, z, 0, 1, light);
                point(p, v, cx + r, cy + r, z, 1, 1, light);
                point(p, v, cx + r, cy - r, z, 1, 0, light);
            });
        }

        private static void point(PoseStack.Pose p, VertexConsumer v, float x, float y, float z, float u, float w, int light) {
            v.addVertex(p, x / 16f, y / 16f, z / 16f).setColor(-1).setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, 0, 0, -1);
        }
    }
}
