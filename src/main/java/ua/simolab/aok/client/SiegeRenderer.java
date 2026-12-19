package ua.simolab.aok.client;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import ua.simolab.aok.AgeOfKingdoms;
import ua.simolab.aok.culture.Culture;
import ua.simolab.aok.entity.SiegeEntity;

/** Таран, катапульта й требушет: дерево культури, залізні оковки, кольорові щити й дахи. */
public final class SiegeRenderer extends LivingEntityRenderer<SiegeEntity, SiegeRenderer.State, SiegeRenderer.Model> {
    public static final ModelLayerLocation RAM = new ModelLayerLocation(AgeOfKingdoms.id("ram"), "main");
    public static final ModelLayerLocation CATAPULT = new ModelLayerLocation(AgeOfKingdoms.id("catapult"), "main");
    public static final ModelLayerLocation TREBUCHET = new ModelLayerLocation(AgeOfKingdoms.id("trebuchet"), "main");

    public static final class State extends LivingEntityRenderState {
        Culture culture = Culture.NORD;
        int shot = 1000;
        float partial;
    }

    public SiegeRenderer(EntityRendererProvider.Context c, ModelLayerLocation layer) { super(c, new Model(c.bakeLayer(layer)), 1.6f); }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(SiegeEntity e, State s, float partial) {
        super.extractRenderState(e, s, partial);
        s.culture = e.culture();
        s.shot = e.shotAgo();
        s.partial = partial;
    }

    @Override public ResourceLocation getTextureLocation(State s) { return AgeOfKingdoms.id("textures/entity/siege/" + s.culture.id + ".png"); }

    @Override protected boolean shouldShowName(SiegeEntity e, double d) { return false; }

    public static final class Model extends EntityModel<State> {
        private final ModelPart arm, beam;

        public Model(ModelPart root) {
            super(root);
            arm = root.hasChild("arm") ? root.getChild("arm") : null;
            beam = root.hasChild("beam") ? root.getChild("beam") : null;
        }

        @Override public void setupAnim(State s) {
            super.setupAnim(s);
            float t = s.shot + s.partial;
            // Після пострілу важіль різко злітає вперед і поволі вертається назад (зведення).
            float fired = t < 6 ? t / 6f : t < 70 ? 1 - (t - 6) / 64f : 0;
            if (arm != null) {
                boolean treb = arm.hasChild("weight");
                float rest = treb ? -0.55f : -1.2f, top = treb ? 1.0f : 0.15f;
                arm.xRot = Mth.lerp(fired, rest, top);
            }
            if (beam != null) beam.z = t < 8 ? -8 * Mth.sin(t / 8f * Mth.PI) : 0;
        }

        private static CubeListBuilder wood() { return CubeListBuilder.create().texOffs(0, 0); }

        private static void wheels(PartDefinition root, float x, float z1, float z2) {
            CubeListBuilder w = CubeListBuilder.create();
            for (float z : new float[] {z1, z2}) for (float sx : new float[] {-x - 3, x}) w.texOffs(0, 300).addBox(sx, 12, z - 6, 3, 12, 12);
            root.addOrReplaceChild("wheels", w, PartPose.ZERO);
        }

        public static LayerDefinition ram() {
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition root = mesh.getRoot();
            root.addOrReplaceChild("frame", wood().addBox(-18, 14, -36, 36, 4, 72)
                    .texOffs(0, 100).addBox(-18, -14, -34, 4, 28, 4).addBox(14, -14, -34, 4, 28, 4).addBox(-18, -14, 30, 4, 28, 4).addBox(14, -14, 30, 4, 28, 4), PartPose.ZERO);
            // Двосхилий дах зі шкір/дощок кольору культури — від стріл і каміння.
            root.addOrReplaceChild("roof_l", CubeListBuilder.create().texOffs(256, 400).addBox(-1, -1, -38, 26, 2, 76), PartPose.offsetAndRotation(-22, -4, 0, 0, 0, -0.75f));
            root.addOrReplaceChild("roof_r", CubeListBuilder.create().texOffs(256, 400).addBox(-25, -1, -38, 26, 2, 76), PartPose.offsetAndRotation(22, -4, 0, 0, 0, 0.75f));
            // Колода тарана на ланцюгах з окутою головою.
            root.addOrReplaceChild("beam", wood().texOffs(0, 200).addBox(-4, -4, -46, 8, 8, 84).texOffs(0, 400).addBox(-6, -6, -54, 12, 12, 10), PartPose.offset(0, 2, 0));
            wheels(root, 18, -24, 24);
            return LayerDefinition.create(mesh, 512, 512);
        }

        public static LayerDefinition catapult() {
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition root = mesh.getRoot();
            root.addOrReplaceChild("frame", wood().addBox(-15, 14, -30, 30, 4, 60)
                    .texOffs(0, 100).addBox(-15, -12, -4, 4, 26, 4).addBox(11, -12, -4, 4, 26, 4)
                    .texOffs(0, 140).addBox(-15, -14, -4, 30, 3, 4)
                    .texOffs(0, 400).addBox(-12, 8, 4, 24, 6, 6), PartPose.ZERO);
            // Важіль з ковшем: у спокої відкинутий назад, при пострілі б'є в поперечку.
            root.addOrReplaceChild("arm", wood().texOffs(0, 200).addBox(-2, -44, -2, 4, 44, 4).texOffs(256, 400).addBox(-6, -50, -6, 12, 6, 12),
                    PartPose.offset(0, 11, 7));
            wheels(root, 15, -20, 20);
            return LayerDefinition.create(mesh, 512, 512);
        }

        public static LayerDefinition trebuchet() {
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition root = mesh.getRoot();
            root.addOrReplaceChild("frame", wood().addBox(-24, 16, -44, 48, 6, 88)
                    .texOffs(0, 100).addBox(-24, -56, -4, 6, 72, 8).addBox(18, -56, -4, 6, 72, 8)
                    .texOffs(0, 120).addBox(-24, -20, -30, 6, 6, 60).addBox(18, -20, -30, 6, 6, 60)
                    .texOffs(0, 400).addBox(-18, -58, -2, 36, 4, 4), PartPose.ZERO);
            // Довге плече на осі: короткий кінець з противагою, довгий — із пращею.
            PartDefinition arm = root.addOrReplaceChild("arm", wood().texOffs(0, 200).addBox(-2, -2, -22, 4, 4, 100), PartPose.offset(0, -56, 0));
            arm.addOrReplaceChild("weight", CubeListBuilder.create().texOffs(0, 400).addBox(-10, 2, -32, 20, 20, 16).texOffs(256, 400).addBox(-11, 0, -33, 22, 3, 18), PartPose.ZERO);
            wheels(root, 24, -34, 34);
            return LayerDefinition.create(mesh, 512, 512);
        }
    }
}
