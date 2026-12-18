package ua.simolab.aok.client;

import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import ua.simolab.aok.registry.ModContent;
import ua.simolab.aok.test.ClientSelfTest;

public final class ClientSetup {
    public static void init(BusGroup bus) {
        EntityRenderersEvent.RegisterRenderers.getBus(bus).addListener(e -> {
            e.registerEntityRenderer(ModContent.CITIZEN.get(), CitizenRenderer::new);
            e.registerEntityRenderer(ModContent.BANDIT.get(), BanditRenderer::new);
            e.registerEntityRenderer(ModContent.SHIP.get(), ShipRenderer::new);
            e.registerEntityRenderer(ModContent.VISITOR.get(), VisitorRenderer::new);
        });
        EntityRenderersEvent.RegisterLayerDefinitions.getBus(bus).addListener(e -> {
            for (GearModels.Gear g : GearModels.Gear.values()) e.registerLayerDefinition(g.layer, g::bake);
            e.registerLayerDefinition(ShipRenderer.LAYER, ShipRenderer.Model::layer);
        });
        if (ClientSelfTest.ON) TickEvent.ClientTickEvent.Post.BUS.addListener(e -> ClientSelfTest.tick());
    }

    private ClientSetup() {}
}
