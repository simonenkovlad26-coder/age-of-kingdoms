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
import ua.simolab.aok.world.States;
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

    public static void open(ServerPlayer p, Settlement s) {
        net.minecraft.nbt.CompoundTag t = s.snapshot(p);
        // Куди можна повести дружину: свої поселення (захищати) й чужі (набіг).
        net.minecraft.nbt.ListTag targets = new net.minecraft.nbt.ListTag();
        for (Settlement o : WorldState.get(p.level().getServer()).settlements) {
            if (o == s || o.center.distSqr(s.center) > 3000L * 3000L) continue;
            net.minecraft.nbt.CompoundTag e = new net.minecraft.nbt.CompoundTag();
            e.putString("id", o.id.toString());
            e.putString("name", o.name);
            e.putString("culture", o.culture.id);
            e.putBoolean("own", o.owner.equals(s.owner));
            e.putInt("dist", (int) Math.sqrt(o.center.distSqr(s.center)));
            if (s.army.target != null && s.army.target.equals(o.id)) {
                t.putString("army_target", o.name);
                e.putBoolean("active", s.army.mode != ua.simolab.aok.world.Army.Mode.HOME);
            }
            targets.add(e);
        }
        t.put("targets", targets);
        // Панель королівства: усі мої міста (з відстанню від гравця) і всі держави на карті.
        net.minecraft.core.BlockPos me = p.blockPosition();
        net.minecraft.nbt.ListTag realm = new net.minecraft.nbt.ListTag();
        for (Settlement o : WorldState.get(p.level().getServer()).settlements) {
            if (!o.isMember(p)) continue;
            net.minecraft.nbt.CompoundTag e = new net.minecraft.nbt.CompoundTag();
            e.putString("id", o.id.toString());
            e.putString("name", o.name);
            e.putInt("dist", (int) Math.sqrt(o.center.distSqr(me)));
            e.putInt("side", ua.simolab.aok.command.Track.side(me, o.center));
            e.putInt("pop", o.civilians());
            e.putString("ruler", o.governorName != null && o.governor != null ? o.governorName : "");
            e.putBoolean("here", o.center.distSqr(me) < (long) (o.territory() + 20) * (o.territory() + 20));
            realm.add(e);
        }
        t.put("realm", realm);
        net.minecraft.nbt.ListTag sites = new net.minecraft.nbt.ListTag();
        var all = WorldState.get(p.level().getServer()).states.sites;
        for (int i = 0; i < all.size(); i++) {
            var site = all.get(i);
            Settlement o = site.settlement == null ? null : WorldState.get(p.level().getServer()).byId(site.settlement);
            net.minecraft.core.BlockPos at = o != null ? o.center : site.pos;
            net.minecraft.nbt.CompoundTag e = new net.minecraft.nbt.CompoundTag();
            e.putInt("index", i);
            e.putString("culture", site.culture.id);
            e.putInt("tier", site.tier);
            e.putString("name", o == null ? "" : o.name);
            e.putBoolean("mine", o != null && o.isMember(p));
            e.putInt("dist", (int) Math.sqrt(at.distSqr(me)));
            e.putInt("side", ua.simolab.aok.command.Track.side(me, at));
            e.putInt("x", at.getX());
            e.putInt("y", at.getY());
            e.putInt("z", at.getZ());
            sites.add(e);
        }
        // Найближчі спершу.
        java.util.List<net.minecraft.nbt.CompoundTag> sorted = new java.util.ArrayList<>();
        for (int i = 0; i < sites.size(); i++) sorted.add(sites.getCompoundOrEmpty(i));
        sorted.sort(java.util.Comparator.comparingInt(x -> x.getIntOr("dist", 0)));
        net.minecraft.nbt.ListTag near = new net.minecraft.nbt.ListTag();
        near.addAll(sorted);
        t.put("sites", near);
        t.putBoolean("op", p.createCommandSourceStack().hasPermission(2) || p.isCreative());
        // Дипломатія: усі держави, з якими можна мати справу.
        WorldState w = WorldState.get(p.level().getServer());
        net.minecraft.nbt.ListTag dip = new net.minecraft.nbt.ListTag();
        for (ua.simolab.aok.culture.Culture c : ua.simolab.aok.culture.Culture.values()) {
            Settlement seat = ua.simolab.aok.world.Diplomacy.seat(w, c);
            net.minecraft.nbt.CompoundTag e = new net.minecraft.nbt.CompoundTag();
            e.putString("culture", c.id);
            e.putBoolean("known", seat != null);
            if (seat != null) e.putString("name", States.stateName(seat).getString());
            var r = w.diplomacy.get(s.owner, c);
            e.putString("status", r.status.name());
            e.putInt("attitude", r.attitude);
            e.putInt("theirs", ua.simolab.aok.world.Diplomacy.strength(w, c));
            dip.add(e);
        }
        t.put("diplomacy", dip);
        t.putInt("strength", ua.simolab.aok.world.Diplomacy.strength(w, s.owner));
        channel.send(new Snapshot(t), PacketDistributor.PLAYER.with(p));
    }

    public static void ask(String settlement, String what, String arg, int amount) {
        channel.send(new Action(settlement, what, arg, amount), PacketDistributor.SERVER.noArg());
    }

    private static Component msg(String key, Object... args) { return Component.translatable("msg." + AgeOfKingdoms.ID + "." + key, args); }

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
        boolean manage = s.isMember(p);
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
            case "recruit" -> error = manage ? s.recruit() : msg("no_rights");
            case "dismiss" -> error = manage ? s.dismiss() : msg("no_rights");
            case "ship" -> {
                if (!manage) error = msg("no_rights");
                else if (s.count(BuildingType.SHIPYARD) == 0) error = msg("need_shipyard");
                else if (s.economy.market.stock("log") < 48 || s.economy.market.stock("leather") < 6 || s.economy.treasury < 120) error = msg("ship_cost", 48, 6, 120);
                else {
                    s.economy.market.take("log", 48);
                    s.economy.market.take("leather", 6);
                    s.economy.spend("build", 120);
                    Goods.give(p, ModContent.SHIPS.get(s.culture).get(), 1);
                    error = msg("ship_ready");
                }
            }
            case "horn" -> {
                if (manage) Goods.give(p, ModContent.WAR_HORN.get(), 1);
            }
            case "army" -> {
                if (!manage) error = msg("no_rights");
                else {
                    String[] part = a.arg.split(":", 2);
                    UUID target = null;
                    if (part.length > 1) try { target = UUID.fromString(part[1]); } catch (IllegalArgumentException e) { return; }
                    Settlement t = target == null ? null : world.byId(target);
                    switch (part[0]) {
                        case "follow" -> s.army.set(ua.simolab.aok.world.Army.Mode.FOLLOW, p.getUUID(), null, null);
                        case "home" -> s.army.set(ua.simolab.aok.world.Army.Mode.HOME, p.getUUID(), null, null);
                        case "defend" -> {
                            if (t != null && t.owner.equals(s.owner)) s.army.set(ua.simolab.aok.world.Army.Mode.DEFEND, p.getUUID(), null, t.id);
                        }
                        case "raid" -> {
                            if (t == null || t.owner.equals(s.owner)) error = msg("raid_own");
                            else if (States.CROWN.equals(t.owner) && world.diplomacy.status(s.owner, t.culture) == ua.simolab.aok.world.Diplomacy.Status.ALLY) error = msg("raid_ally");
                            else {
                                // Набіг на державу означає війну з нею.
                                if (States.CROWN.equals(t.owner)) world.diplomacy.declare(level, world, s.owner, t.culture, false);
                                s.army.set(ua.simolab.aok.world.Army.Mode.RAID, p.getUUID(), null, t.id);
                                t.tell(level, msg("raid_coming", s.name, t.name));
                            }
                        }
                        default -> {}
                    }
                    world.setDirty();
                }
            }
            case "exp_dir" -> {
                if (manage && !s.expedition.active()) s.expedition.dir = Math.floorMod(s.expedition.dir + 1, 4);
            }
            case "exp_size" -> {
                if (manage && !s.expedition.active()) {
                    int i = 0;
                    while (i < ua.simolab.aok.world.Expedition.SIZES.length && ua.simolab.aok.world.Expedition.SIZES[i] != s.expedition.size) i++;
                    s.expedition.size = ua.simolab.aok.world.Expedition.SIZES[(i + 1) % ua.simolab.aok.world.Expedition.SIZES.length];
                }
            }
            case "exp_go" -> error = manage ? s.expedition.send(level, s) : msg("no_rights");
            case "diplo" -> {
                String[] part = a.arg.split(":", 2);
                if (!manage || !p.getUUID().equals(s.owner) && !p.hasPermissions(2)) error = msg("diplo_owner");
                else if (part.length == 2) {
                    Component r = world.diplomacy.act(level, world, s, ua.simolab.aok.culture.Culture.byId(part[1]), part[0]);
                    if (r != null) p.sendSystemMessage(r);
                    world.setDirty();
                }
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
        // Смарагди: лише стільки, скільки вміщає скарбниця.
        if (good.equals("treasure")) {
            n = Math.min(n, s.emeraldCap() - s.emeralds());
            if (n <= 0) return msg("gems_full", s.emeraldCap());
        }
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
