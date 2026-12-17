package ua.simolab.aok.client;

import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import ua.simolab.aok.AgeOfKingdoms;

/** Об'ємне спорядження варти: шоломи. Текстура: верх метал, середина оздоба, низ колір культури. */
public final class GearModels {
    private static final int METAL = 0;
    private static final int TRIM = 32;
    private static final int ACCENT = 48;

    public enum Gear {
        NORD_HELM, ENGLISH_HELM, ROMAN_HELM, JAPANESE_HELM;

        public final ModelLayerLocation layer = new ModelLayerLocation(AgeOfKingdoms.id("gear_" + name().toLowerCase(java.util.Locale.ROOT)), "main");

        public LayerDefinition bake() {
            MeshDefinition mesh = new MeshDefinition();
            CubeListBuilder b = CubeListBuilder.create();
            switch (this) {
                case NORD_HELM -> {
                    box(b, METAL, -4.6f, -8.4f, -4.6f, 9.2f, 3.4f, 9.2f);
                    box(b, TRIM, -4.8f, -5.6f, -4.8f, 9.6f, 0.9f, 9.6f);
                    box(b, METAL, -3.4f, -9.8f, -3.4f, 6.8f, 1.6f, 6.8f);
                    box(b, METAL, -1.8f, -11f, -1.8f, 3.6f, 1.4f, 3.6f);
                    box(b, METAL, -0.6f, -5f, -5f, 1.2f, 3.2f, 0.6f);
                }
                case ENGLISH_HELM -> {
                    box(b, METAL, -6.6f, -6.4f, -6.6f, 13.2f, 0.7f, 13.2f);
                    box(b, METAL, -4.5f, -9f, -4.5f, 9, 2.8f, 9);
                    box(b, METAL, -3, -9.8f, -3, 6, 1, 6);
                }
                case ROMAN_HELM -> {
                    box(b, METAL, -4.6f, -8.8f, -4.6f, 9.2f, 3.8f, 9.2f);
                    box(b, TRIM, -4.8f, -5.8f, -5.2f, 9.6f, 0.9f, 1.4f);
                    box(b, METAL, -4.8f, -5.2f, -2.4f, 0.6f, 5f, 3f);
                    box(b, METAL, 4.2f, -5.2f, -2.4f, 0.6f, 5f, 3f);
                    box(b, METAL, -4.8f, -2.2f, 4, 9.6f, 0.6f, 2.6f);
                    box(b, ACCENT, -0.8f, -12f, -5f, 1.6f, 3.4f, 10f);
                }
                case JAPANESE_HELM -> {
                    for (int i = 0; i < 5; i++) {
                        float r = 7.4f - i * 1.5f;
                        box(b, i == 1 ? TRIM : METAL, -r, -7f - i * 0.8f, -r, r * 2, 0.8f, r * 2);
                    }
                }
            }
            mesh.getRoot().addOrReplaceChild("gear", b, PartPose.ZERO);
            return LayerDefinition.create(mesh, 64, 64);
        }

        private static void box(CubeListBuilder b, int v, float x, float y, float z, float w, float h, float d) {
            b.texOffs(0, v).addBox(x, y, z, w, h, d, new CubeDeformation(0), 0.6f, 0.2f);
        }
    }

    private GearModels() {}
}
