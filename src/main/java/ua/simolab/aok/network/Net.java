package ua.simolab.aok.network;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.SimpleChannel;
import ua.simolab.aok.AgeOfKingdoms;
import ua.simolab.aok.client.ClientHooks;
import ua.simolab.aok.registry.ModContent;
import ua.simolab.aok.world.BuildingType;
import ua.simolab.aok.world.CitizenData;
import ua.simolab.aok.world.Goods;
import ua.simolab.aok.world.Settlement;
import ua.simolab.aok.world.WorldState;

/** Клієнт лише просить, сервер перевіряє права, відстань і суми та надсилає свіжий знімок. */
public final class Net {
    public record Snapshot(CompoundTag data) {}

    public record Action(String settlement, String what, String arg, int amount) {}

    private static SimpleChannel channel;

    public static void init() {
        channel = ChannelBuilder.named(AgeOfKingdoms.id("main")).networkProtocolVersion(1).simpleChannel();
        channel.messageBuilder(Snapshot.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> b.writeNbt(m.data)).decoder(b -> new Snapshot(b.readNbt()))
                .consumerMainThread((m, c) -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHooks.show(m.data))).add();
        channel.messageBuilder(Action.class, 1, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Net::write).decoder(Net::read).consumerMainThread(Net::handle).add();
        channel.build();
    }

    private static void write(Action a, FriendlyByteBuf b) {
        b.writeUtf(a.settlement, 64);
        b.writeUtf(a.what, 32);
        b.writeUtf(a.arg, 64);
        b.writeVarInt(a.amount);
    }

    private static Action read(FriendlyByteBuf b) { return new Action(b.readUtf(64), b.readUtf(32), b.readUtf(64), b.readVarInt()); }

    public static void open(ServerPlayer p, Settlement s) { channel.send(new Snapshot(s.snapshot(p)), PacketDistributor.PLAYER.with(p)); }

    public static void ask(String settlement, String what, String arg, int amount) {
        channel.send(new Action(settlement, what, arg, amount), PacketDistributor.SERVER.noArg());
    }

    private static Component msg(String key) { return Component.translatable("msg." + AgeOfKingdoms.ID + "." + key); }

    private static void handle(Action a, CustomPayloadEvent.Context c) {
        ServerPlayer p = c.getSender();
        if (p != null) apply(p, a);
    }

    public static void apply(ServerPlayer p, Action a) {
        if (!(p.level() instanceof ServerLevel level) || level != level.getServer().overworld()) return;
        WorldState world = WorldState.get(level.getServer());
        UUID id;
        try {
            id = UUID.fromString(a.settlement);
        } catch (IllegalArgumentException e) {
            return;
        }
        Settlement s = world.byId(id);
        if (s == null || !p.blockPosition().closerThan(s.center, Settlement.RADIUS)) return;
        boolean manage = s.mayManage(p);
        int n = Math.max(0, Math.min(a.amount, 2304));
        Component error = null;
        switch (a.what) {
            case "refresh" -> {}
            case "tax" -> {
                if (manage) s.economy.taxPercent = Math.min(60, n);
            }
            case "wage" -> {
                if (manage) s.economy.wage = Math.max(1, Math.min(50, n));
            }
            case "job" -> {
                CitizenData d = find(s, a.arg);
                if (manage && d != null) s.cycleJob(d);
            }
            case "put" -> error = put(p, s, a.arg, n, manage);
            case "take" -> error = take(p, s, a.arg, n, manage);
            case "coins_in" -> {
                long sum = Math.min(n, Goods.countCoins(p));
                if (Goods.pay(p, sum)) s.economy.treasury += sum;
            }
            case "coins_out" -> {
                if (!manage) error = msg("no_rights");
                else {
                    long sum = Math.min(n, s.economy.treasury);
                    s.economy.treasury -= sum;
                    Goods.giveCoins(p, sum);
                }
            }
            case "order" -> {
                BuildingType t = BuildingType.byId(a.arg);
                if (!manage) error = msg("no_rights");
                else if (t == BuildingType.TOWN_HALL || t.stage > s.stage) return;
                else if (t == BuildingType.WALL) error = ua.simolab.aok.world.Walls.order(p.level(), s);
                // Матеріал списується під час будівництва, блок за блоком, а монети при закладці.
                else Goods.give(p, ModContent.BLUEPRINTS.get(t).get(), 1);
            }
            case "upgrade" -> {
                BuildingType t = BuildingType.byId(a.arg);
                if (!manage) error = msg("no_rights");
                else error = s.upgradeNearest(p.level(), p.blockPosition(), t);
            }
            default -> {
                return;
            }
        }
        if (error != null) p.displayClientMessage(error, true);
        world.setDirty();
        open(p, s);
    }

    private static CitizenData find(Settlement s, String id) {
        try {
            return s.citizen(UUID.fromString(id));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Свої складають безкоштовно, чужі продають за поточною ціною зі скарбниці. */
    private static Component put(ServerPlayer p, Settlement s, String good, int n, boolean manage) {
        if (!Goods.PRICES.containsKey(good)) return null;
        int price = s.economy.market.price(good);
        if (!manage) n = (int) Math.min(n, s.economy.treasury / price);
        int got = Goods.takeFrom(p, good, n);
        if (got == 0) return null;
        s.economy.market.add(good, got);
        if (!manage) {
            s.economy.treasury -= (long) got * price;
            Goods.giveCoins(p, (long) got * price);
        }
        return null;
    }

    private static Component take(ServerPlayer p, Settlement s, String good, int n, boolean manage) {
        if (!Goods.PRICES.containsKey(good)) return null;
        n = Math.min(n, s.economy.market.stock(good));
        if (n <= 0) return null;
        long cost = manage ? 0 : (long) n * s.economy.market.price(good);
        if (!Goods.pay(p, cost)) return msg("no_coins");
        s.economy.treasury += cost;
        s.economy.market.export(good, n);
        Goods.give(p, Goods.item(good), n);
        return null;
    }

    private Net() {}
}
