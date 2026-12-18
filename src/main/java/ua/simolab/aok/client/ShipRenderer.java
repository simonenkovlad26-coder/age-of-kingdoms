package ua.simolab.aok.client;

import com.mojang.blaze3d.vertex.PoseStack;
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
import ua.simolab.aok.AgeOfKingdoms;
import ua.simolab.aok.culture.Culture;
import ua.simolab.aok.entity.ShipEntity;

/** Корабель: корпус, щогла, вітрило з гербом культури та деталі за культурою. */
public final class ShipRenderer extends LivingEntityRenderer<ShipEntity, ShipRenderer.State, ShipRenderer.Model> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(AgeOfKingdoms.id("ship"), "main");

    public static final class State extends LivingEntityRenderState {
        Culture culture = Culture.NORD;
    }

    public ShipRenderer(EntityRendererProvider.Context c) { super(c, new Model(c.bakeLayer(LAYER)), 2.2f); }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(ShipEntity e, State s, float partial) {
        super.extractRenderState(e, s, partial);
        s.culture = e.culture();
    }

    @Override public ResourceLocation getTextureLocation(State s) { return AgeOfKingdoms.id("textures/entity/ship/" + s.culture.id + ".png"); }

    @Override protected boolean shouldShowName(ShipEntity e, double d) { return false; }

    /** Корабель трохи сидить у воді. */
    @Override protected void scale(State s, PoseStack pose) { pose.translate(0, 0.35, 0); }

    public static final class Model extends EntityModel<State> {
        private final ModelPart nord, english, roman, japanese, sail;

        public Model(ModelPart root) {
            super(root);
            nord = root.getChild("nord");
            english = root.getChild("english");
            roman = root.getChild("roman");
            japanese = root.getChild("japanese");
            sail = root.getChild("sail");
        }

        @Override public void setupAnim(State s) {
            super.setupAnim(s);
            nord.visible = s.culture == Culture.NORD;
            english.visible = s.culture == Culture.ENGLISH;
            roman.visible = s.culture == Culture.ROMAN;
            japanese.visible = s.culture == Culture.JAPANESE;
            // Вітрило ледь хитається.
            sail.xRot = (float) Math.sin(s.ageInTicks * 0.05) * 0.04f;
        }

        private static CubeListBuilder wood() { return CubeListBuilder.create().texOffs(0, 0); }

        public static LayerDefinition layer() {
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition root = mesh.getRoot();
            // Корпус: дно, борти, корма й ніс. Ніс у бік -Z.
            root.addOrReplaceChild("hull", wood()
                    .addBox(-18, 20, -72, 36, 4, 144)
                    .texOffs(0, 160).addBox(-21, 8, -76, 3, 14, 152)
                    .texOffs(0, 160).addBox(18, 8, -76, 3, 14, 152)
                    .texOffs(0, 200).addBox(-18, 8, 72, 36, 14, 4)
                    .texOffs(0, 200).addBox(-12, 10, -82, 24, 12, 8)
                    .texOffs(100, 200).addBox(-6, 12, -90, 12, 10, 8)
                    .texOffs(0, 240).addBox(-17, 17, -70, 34, 1, 140), PartPose.ZERO);
            root.addOrReplaceChild("mast", CubeListBuilder.create().texOffs(400, 0).addBox(-1.5f, -88, -1.5f, 3, 108, 3)
                    .texOffs(0, 490).addBox(-36, -84, -1.5f, 72, 3, 3), PartPose.ZERO);
            root.addOrReplaceChild("sail", CubeListBuilder.create().texOffs(0, 384).addBox(-32, -81, 1.6f, 64, 56, 1), PartPose.offset(0, 0, 0));
            // Норди: голова дракона на носі й щити вздовж бортів.
            CubeListBuilder n = CubeListBuilder.create().texOffs(300, 160).addBox(-3, -14, -94, 6, 26, 6).texOffs(300, 200).addBox(-4, -22, -100, 8, 8, 12)
                    .texOffs(300, 160).addBox(-2, -6, 78, 4, 18, 4);
            for (int i = 0; i < 9; i++) {
                n.texOffs(360, 320).addBox(-22.5f, 6, -60 + i * 15, 1, 10, 10);
                n.texOffs(360, 320).addBox(21.5f, 6, -60 + i * 15, 1, 10, 10);
            }
            root.addOrReplaceChild("nord", n, PartPose.ZERO);
            // Англійці: замки на кормі й носі.
            root.addOrReplaceChild("english", CubeListBuilder.create().texOffs(300, 400).addBox(-20, -8, 50, 40, 16, 26).texOffs(300, 450).addBox(-14, -2, -84, 28, 12, 18), PartPose.ZERO);
            // Римляни: таран і весла.
            CubeListBuilder r = CubeListBuilder.create().texOffs(360, 260).addBox(-3, 16, -100, 6, 6, 20);
            for (int i = 0; i < 8; i++) {
                r.texOffs(360, 300).addBox(-40, 18, -52 + i * 14, 19, 2, 2);
                r.texOffs(360, 300).addBox(21, 18, -52 + i * 14, 19, 2, 2);
            }
            root.addOrReplaceChild("roman", r, PartPose.ZERO);
            // Японці: каюта-ягура на кормі з дахом.
            root.addOrReplaceChild("japanese", CubeListBuilder.create().texOffs(300, 400).addBox(-15, -10, 24, 30, 18, 40).texOffs(300, 460).addBox(-19, -14, 20, 38, 4, 48), PartPose.ZERO);
            return LayerDefinition.create(mesh, 512, 512);
        }
    }
}
