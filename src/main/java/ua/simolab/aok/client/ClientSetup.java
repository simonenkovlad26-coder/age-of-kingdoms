package ua.simolab.aok.client;

import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import ua.simolab.aok.registry.ModContent;
import ua.simolab.aok.test.ClientSelfTest;

public final class ClientSetup {
    public static final net.minecraft.client.KeyMapping REALM = new net.minecraft.client.KeyMapping("key.age_of_kingdoms.realm", org.lwjgl.glfw.GLFW.GLFW_KEY_K,
            net.minecraft.client.KeyMapping.Category.MISC);

    public static void init(BusGroup bus) {
        EntityRenderersEvent.RegisterRenderers.getBus(bus).addListener(e -> {
            e.registerEntityRenderer(ModContent.CITIZEN.get(), CitizenRenderer::new);
            e.registerEntityRenderer(ModContent.BANDIT.get(), BanditRenderer::new);
            e.registerEntityRenderer(ModContent.SHIP.get(), ShipRenderer::new);
            e.registerEntityRenderer(ModContent.VISITOR.get(), VisitorRenderer::new);
            e.registerEntityRenderer(ModContent.RAM.get(), c -> new SiegeRenderer(c, SiegeRenderer.RAM));
            e.registerEntityRenderer(ModContent.CATAPULT.get(), c -> new SiegeRenderer(c, SiegeRenderer.CATAPULT));
            e.registerEntityRenderer(ModContent.TREBUCHET.get(), c -> new SiegeRenderer(c, SiegeRenderer.TREBUCHET));
            e.registerEntityRenderer(ModContent.SIEGE_STONE.get(), c -> new net.minecraft.client.renderer.entity.ThrownItemRenderer<>(c, 2.5f, true));
        });
        EntityRenderersEvent.RegisterLayerDefinitions.getBus(bus).addListener(e -> {
            for (GearModels.Gear g : GearModels.Gear.values()) e.registerLayerDefinition(g.layer, g::bake);
            e.registerLayerDefinition(ShipRenderer.LAYER, ShipRenderer.Model::layer);
            e.registerLayerDefinition(SiegeRenderer.RAM, SiegeRenderer.Model::ram);
            e.registerLayerDefinition(SiegeRenderer.CATAPULT, SiegeRenderer.Model::catapult);
            e.registerLayerDefinition(SiegeRenderer.TREBUCHET, SiegeRenderer.Model::trebuchet);
        });
        // Клавіша K — панель королівства: усі міста, держави, телепорт і стежка без жодних команд.
        net.minecraftforge.client.event.RegisterKeyMappingsEvent.getBus(bus).addListener(e -> e.register(REALM));
        TickEvent.ClientTickEvent.Post.BUS.addListener(e -> {
            var mc = net.minecraft.client.Minecraft.getInstance();
            while (REALM.consumeClick()) {
                if (mc.player == null) continue;
                if (mc.screen instanceof SettlementScreen open) open.realm();
                else {
                    ClientHooks.wantRealm = true;
                    mc.player.connection.sendCommand("aok menu");
                }
            }
        });
        if (ClientSelfTest.ON) TickEvent.ClientTickEvent.Post.BUS.addListener(e -> ClientSelfTest.tick());
    }

    private ClientSetup() {}
}
