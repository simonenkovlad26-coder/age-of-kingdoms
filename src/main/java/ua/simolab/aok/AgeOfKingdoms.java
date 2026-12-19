package ua.simolab.aok;

import com.mojang.logging.LogUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.slf4j.Logger;
import ua.simolab.aok.client.ClientSetup;
import ua.simolab.aok.command.AokCommand;
import ua.simolab.aok.entity.BanditEntity;
import ua.simolab.aok.entity.CitizenEntity;
import ua.simolab.aok.network.Net;
import ua.simolab.aok.registry.ModContent;
import ua.simolab.aok.test.SelfTest;
import ua.simolab.aok.world.WorldState;

@Mod(AgeOfKingdoms.ID)
public final class AgeOfKingdoms {
    public static final String ID = "age_of_kingdoms";
    public static final Logger LOG = LogUtils.getLogger();

    public AgeOfKingdoms(FMLJavaModLoadingContext context) {
        var bus = context.getModBusGroup();
        ModContent.register(bus);
        FMLCommonSetupEvent.getBus(bus).addListener(e -> e.enqueueWork(Net::init));
        EntityAttributeCreationEvent.getBus(bus).addListener(e -> {
            e.put(ModContent.CITIZEN.get(), CitizenEntity.createAttributes().build());
            e.put(ModContent.BANDIT.get(), BanditEntity.createAttributes().build());
            e.put(ModContent.SHIP.get(), ua.simolab.aok.entity.ShipEntity.createAttributes().build());
            e.put(ModContent.RAM.get(), ua.simolab.aok.entity.SiegeEntity.createAttributes(ua.simolab.aok.entity.SiegeEntity.Kind.RAM.health).build());
            e.put(ModContent.CATAPULT.get(), ua.simolab.aok.entity.SiegeEntity.createAttributes(ua.simolab.aok.entity.SiegeEntity.Kind.CATAPULT.health).build());
            e.put(ModContent.TREBUCHET.get(), ua.simolab.aok.entity.SiegeEntity.createAttributes(ua.simolab.aok.entity.SiegeEntity.Kind.TREBUCHET.health).build());
            e.put(ModContent.VISITOR.get(), ua.simolab.aok.entity.VisitorEntity.createAttributes().build());
        });
        RegisterCommandsEvent.BUS.addListener(e -> AokCommand.register(e.getDispatcher()));
        TickEvent.ServerTickEvent.Post.BUS.addListener(e -> {
            WorldState.get(e.server()).tick(e.server());
            SelfTest.serverTick(e.server());
            ua.simolab.aok.command.Track.tick(e.server());
            ua.simolab.aok.world.Gems.tick(e.server());
        });
        PlayerEvent.PlayerLoggedInEvent.BUS.addListener(e -> {
            if (e.getEntity().addTag("aok_welcome")) e.getEntity().displayClientMessage(Component.translatable("msg." + ID + ".welcome"), false);
        });
        ServerStoppedEvent.BUS.addListener(e -> CitizenEntity.clearLive());
        if (FMLEnvironment.dist == Dist.CLIENT) ClientSetup.init(bus);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ID, path);
    }
}
