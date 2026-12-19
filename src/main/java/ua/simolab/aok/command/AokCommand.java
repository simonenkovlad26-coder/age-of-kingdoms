package ua.simolab.aok.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import ua.simolab.aok.AgeOfKingdoms;
import ua.simolab.aok.network.Net;
import ua.simolab.aok.world.Settlement;
import ua.simolab.aok.world.States;
import ua.simolab.aok.world.WorldState;

/** /aok menu, add, rename, list, raid */
public final class AokCommand {
    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("aok")
                .then(Commands.literal("menu").executes(c -> {
                    Settlement s = own(c);
                    if (s == null) return 0;
                    Net.open(c.getSource().getPlayerOrException(), s);
                    return 1;
                }))
                .then(Commands.literal("add").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
                    Settlement s = own(c);
                    if (s == null) return 0;
                    ServerPlayer p = EntityArgument.getPlayer(c, "player");
                    s.members.add(p.getUUID());
                    WorldState.get(c.getSource().getServer()).setDirty();
                    c.getSource().sendSuccess(() -> text("member", p.getGameProfile().name()), false);
                    return 1;
                })))
                .then(Commands.literal("rename").then(Commands.argument("name", StringArgumentType.greedyString()).executes(c -> {
                    Settlement s = own(c);
                    if (s == null) return 0;
                    String n = StringArgumentType.getString(c, "name").strip();
                    if (n.isEmpty() || n.length() > 24) return 0;
                    s.name = n;
                    WorldState.get(c.getSource().getServer()).setDirty();
                    c.getSource().sendSuccess(() -> text("renamed", n), false);
                    return 1;
                })))
                .then(Commands.literal("list").executes(c -> {
                    var all = WorldState.get(c.getSource().getServer()).settlements;
                    for (Settlement s : all) {
                        BlockPos p = s.center;
                        c.getSource().sendSuccess(() -> Component.literal(s.name + ": " + p.getX() + " " + p.getY() + " " + p.getZ() + ", " + s.citizens.size()), false);
                    }
                    return all.size();
                }))
                .then(Commands.literal("states").executes(c -> {
                    WorldState w = WorldState.get(c.getSource().getServer());
                    ServerPlayer me = c.getSource().getPlayer();
                    boolean tp = c.getSource().hasPermission(2);
                    int i = 0;
                    for (States.Site site : w.states.sites) {
                        Settlement s = w.byId(site.settlement);
                        BlockPos p = s != null ? s.center : site.pos;
                        Component who = s == null ? Settlement.text("state_unknown") : States.CROWN.equals(s.owner) ? States.stateName(s) : Settlement.text("state_taken", s.name);
                        net.minecraft.network.chat.MutableComponent line = Component.literal((site.capital ? "★ " : "• ") + site.culture.title().getString() + " ").append(who);
                        if (me != null) line.append(Component.literal(" — ")).append(Track.where(me.blockPosition(), p));
                        // Клацання: показати шлях стрілкою (і телепорт для оператора чи в творчому).
                        int idx = i;
                        line.append(Component.literal("  ")).append(Component.translatable("msg." + AgeOfKingdoms.ID + ".track_btn").withStyle(st -> st.withColor(0x7EC850).withUnderlined(true)
                                .withClickEvent(new net.minecraft.network.chat.ClickEvent.RunCommand("/aok track " + idx))));
                        if (tp) line.append(Component.literal(" ")).append(Component.translatable("msg." + AgeOfKingdoms.ID + ".tp_btn").withStyle(st -> st.withColor(0x7AB8E8).withUnderlined(true)
                                .withClickEvent(new net.minecraft.network.chat.ClickEvent.RunCommand("/tp @s " + p.getX() + " " + (p.getY() + 2) + " " + p.getZ()))));
                        c.getSource().sendSuccess(() -> line, false);
                        i++;
                    }
                    return w.states.sites.size();
                }))
                .then(Commands.literal("track").then(Commands.argument("n", com.mojang.brigadier.arguments.IntegerArgumentType.integer(-1)).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    WorldState w = WorldState.get(c.getSource().getServer());
                    int n = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "n");
                    if (n < 0 || n >= w.states.sites.size()) {
                        Track.stop(p);
                        return 0;
                    }
                    States.Site site = w.states.sites.get(n);
                    Settlement s = w.byId(site.settlement);
                    Track.start(p, s != null ? s.center : site.pos, s != null ? s.name : site.culture.title().getString());
                    return 1;
                })))
                .then(Commands.literal("governor").then(Commands.argument("town", StringArgumentType.word())
                        .then(Commands.literal("npc").executes(c -> governor(c, null, -1))
                                .then(Commands.argument("pick", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 2)).executes(c -> governor(c, null, com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "pick")))))
                        .then(Commands.literal("player").then(Commands.argument("player", EntityArgument.player()).executes(c -> governor(c, EntityArgument.getPlayer(c, "player"), 0))))))
                .then(Commands.literal("aid").then(Commands.argument("town", StringArgumentType.word()).then(Commands.argument("amount", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 100000)).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    Settlement to = WorldState.get(c.getSource().getServer()).byId(ua.simolab.aok.world.Governor.parse(StringArgumentType.getString(c, "town")));
                    if (to == null || !to.isMember(p)) {
                        c.getSource().sendFailure(text("no_settlement"));
                        return 0;
                    }
                    Component r = ua.simolab.aok.world.Governor.aid(c.getSource().getLevel(), p, to, com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "amount"));
                    c.getSource().sendSuccess(() -> r, false);
                    WorldState.get(c.getSource().getServer()).setDirty();
                    return 1;
                }))))
                .then(Commands.literal("travel").then(Commands.argument("town", StringArgumentType.word()).executes(c -> {
                    // Швидкий шлях між своїми містами: від ратуші до ратуші (як гінці королівства).
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    WorldState w = WorldState.get(c.getSource().getServer());
                    Settlement to = w.byId(ua.simolab.aok.world.Governor.parse(StringArgumentType.getString(c, "town")));
                    if (to == null || !to.isMember(p)) {
                        c.getSource().sendFailure(text("no_settlement"));
                        return 0;
                    }
                    boolean atHall = w.settlements.stream().anyMatch(s -> s.isMember(p) && s.buildings.getFirst().entrance().closerThan(p.blockPosition(), 40));
                    if (!atHall && !c.getSource().hasPermission(2)) {
                        c.getSource().sendFailure(text("travel_need_hall"));
                        return 0;
                    }
                    Long last = TRAVEL.get(p.getUUID());
                    long now = c.getSource().getServer().getTickCount();
                    if (last != null && now - last < 600 && !c.getSource().hasPermission(2)) {
                        c.getSource().sendFailure(text("travel_wait", (600 - (now - last)) / 20));
                        return 0;
                    }
                    TRAVEL.put(p.getUUID(), now);
                    var level = c.getSource().getLevel();
                    BlockPos at = to.buildings.getFirst().entrance().relative(to.buildings.getFirst().front, 3);
                    level.getChunk(at.getX() >> 4, at.getZ() >> 4);
                    at = Settlement.surface(level, at);
                    p.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), p.getYRot(), p.getXRot(), true);
                    p.displayClientMessage(text("travel_done", to.name), true);
                    return 1;
                })))
                .then(Commands.literal("towns").executes(c -> {
                    // Усі мої міста: де вони, хто ними править, скільки людей і грошей.
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    int n = 0;
                    for (Settlement s : WorldState.get(c.getSource().getServer()).settlements) {
                        if (!s.isMember(p)) continue;
                        net.minecraft.network.chat.MutableComponent line = Component.literal("• " + s.name + " — ").append(Track.where(p.blockPosition(), s.center))
                                .append(Component.literal(", " + s.civilians() + " ос., " + s.economy.treasury + " ¤"));
                        if (s.governorName != null && s.governor != null) line.append(Component.literal(", ")).append(text("gov_short", s.governorName));
                        else if (s.provinceOf != null) line.append(Component.literal(" ")).append(Settlement.text("gov_npc").withStyle(st -> st.withColor(0x7EC850).withUnderlined(true)
                                .withClickEvent(new net.minecraft.network.chat.ClickEvent.RunCommand("/aok governor " + s.id + " npc"))));
                        line.append(Component.literal(" ")).append(btn("travel_btn", "/aok travel " + s.id, 0x7AB8E8));
                        if (s.governor != null) line.append(Component.literal(" ")).append(Settlement.text("gov_aid").withStyle(st -> st.withColor(0xE8C25A).withUnderlined(true)
                                .withClickEvent(new net.minecraft.network.chat.ClickEvent.RunCommand("/aok aid " + s.id + " 200"))));
                        c.getSource().sendSuccess(() -> line, false);
                        n++;
                    }
                    return n;
                }))
                .then(Commands.literal("buildings").executes(c -> buildings(c, 0))
                        .then(Commands.argument("page", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 50)).executes(c -> buildings(c, com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "page")))))
                .then(Commands.literal("building").then(Commands.argument("id", StringArgumentType.word())
                        .then(Commands.literal("upgrade").executes(c -> building(c, "upgrade")))
                        .then(Commands.literal("demolish").executes(c -> building(c, "demolish")))
                        .then(Commands.literal("move").executes(c -> building(c, "move")))))
                .then(Commands.literal("emeralds").executes(c -> {
                    Settlement s = own(c);
                    if (s == null) return 0;
                    ua.simolab.aok.world.Gems.menu(c.getSource().getLevel(), c.getSource().getPlayerOrException(), s);
                    return 1;
                }))
                .then(Commands.literal("emerald").then(Commands.argument("deal", StringArgumentType.word()).executes(c -> gem(c, null))
                        .then(Commands.argument("arg", StringArgumentType.word()).executes(c -> gem(c, StringArgumentType.getString(c, "arg"))))))
                .then(Commands.literal("siege").executes(c -> siege(c, null))
                        .then(Commands.literal("build").then(Commands.argument("kind", StringArgumentType.word()).executes(c -> siege(c, StringArgumentType.getString(c, "kind"))))))
                .then(Commands.literal("squads").executes(c -> squads(c)))
                .then(Commands.literal("squad").then(Commands.argument("n", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 2))
                        .then(Commands.literal("commander").executes(c -> squad(c, "commander", -1, null, false))
                                .then(Commands.argument("pick", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 2)).executes(c -> squad(c, "commander", com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "pick"), null, false))))
                        .then(Commands.literal("add").then(Commands.argument("count", com.mojang.brigadier.arguments.IntegerArgumentType.integer(-200, 200)).executes(c -> squad(c, "add", com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "count"), null, false))))
                        .then(Commands.literal("targets").executes(c -> squad(c, "targets", 0, null, false)))
                        .then(Commands.literal("lead").executes(c -> squad(c, "lead", 0, null, false)))
                        .then(Commands.literal("land").then(Commands.argument("town", StringArgumentType.word()).executes(c -> squad(c, "send", 0, StringArgumentType.getString(c, "town"), false))))
                        .then(Commands.literal("sea").then(Commands.argument("town", StringArgumentType.word()).executes(c -> squad(c, "send", 0, StringArgumentType.getString(c, "town"), true))))))
                .then(Commands.literal("raid").requires(s -> s.hasPermission(2)).executes(c -> {
                    Settlement s = own(c);
                    return s == null ? 0 : s.raid(c.getSource().getServer().overworld());
                }).then(Commands.literal("waves").executes(c -> {
                    Settlement s = own(c);
                    if (s != null) s.startAssault(c.getSource().getLevel());
                    return 1;
                }))));
    }

    private static int governor(CommandContext<CommandSourceStack> c, ServerPlayer who, int pick) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        Settlement s = WorldState.get(c.getSource().getServer()).byId(ua.simolab.aok.world.Governor.parse(StringArgumentType.getString(c, "town")));
        if (s == null) {
            c.getSource().sendFailure(text("no_settlement"));
            return 0;
        }
        Component e = ua.simolab.aok.world.Governor.appoint(c.getSource().getLevel(), s, p, who, pick);
        if (e != null) c.getSource().sendFailure(e);
        WorldState.get(c.getSource().getServer()).setDirty();
        return e == null ? 1 : 0;
    }

    private static final java.util.Map<java.util.UUID, Long> TRAVEL = new java.util.HashMap<>();

    private static net.minecraft.network.chat.MutableComponent btn(String key, String cmd, int color) {
        return Settlement.text(key).withStyle(st -> st.withColor(color).withUnderlined(true).withClickEvent(new net.minecraft.network.chat.ClickEvent.RunCommand(cmd)));
    }

    /** «Мої будівлі»: кожна окремо — № за типом, рівень, хто працює чи живе, кнопки поліпшити, перенести, знести. */
    private static int buildings(CommandContext<CommandSourceStack> c, int page) throws CommandSyntaxException {
        Settlement s = own(c);
        if (s == null) return 0;
        java.util.Map<ua.simolab.aok.world.BuildingType, Integer> num = new java.util.HashMap<>();
        java.util.List<ua.simolab.aok.world.Building> list = new java.util.ArrayList<>(s.buildings);
        int per = 8, from = page * per;
        c.getSource().sendSuccess(() -> text("bl_title", s.name, page + 1, (list.size() + per - 1) / per), false);
        for (int i = 0; i < list.size(); i++) {
            ua.simolab.aok.world.Building b = list.get(i);
            int n = num.merge(b.type, 1, Integer::sum);
            if (i < from || i >= from + per) continue;
            long people = s.citizens.stream().filter(d -> b.id.equals(d.job) || b.id.equals(d.home)).count();
            net.minecraft.network.chat.MutableComponent line = Component.literal("• ").append(b.type.title()).append(Component.literal(" №" + n + "  ★" + b.level + "  "))
                    .append(b.done() ? text("bl_people", people) : text("bl_building", b.total() == 0 ? 0 : b.progress * 100 / b.total()));
            String id = b.id.toString();
            if (b.done() && b.type.upgradable() && b.level < ua.simolab.aok.world.BuildingType.MAX_LEVEL)
                line.append(Component.literal(" ")).append(btn("bl_up", "/aok building " + id + " upgrade", 0x7EC850));
            if (b != s.buildings.getFirst() && b.type != ua.simolab.aok.world.BuildingType.WALL) {
                line.append(Component.literal(" ")).append(btn("bl_move", "/aok building " + id + " move", 0x7AB8E8));
                line.append(Component.literal(" ")).append(btn("bl_demolish", "/aok building " + id + " demolish", 0xD06050));
            }
            c.getSource().sendSuccess(() -> line, false);
        }
        if (from + per < list.size()) c.getSource().sendSuccess(() -> btn("bl_next", "/aok buildings " + (page + 1), 0xE8C25A), false);
        return 1;
    }

    private static int building(CommandContext<CommandSourceStack> c, String what) throws CommandSyntaxException {
        Settlement s = own(c);
        if (s == null) return 0;
        java.util.UUID id = ua.simolab.aok.world.Governor.parse(StringArgumentType.getString(c, "id"));
        ua.simolab.aok.world.Building b = s.building(id);
        if (b == null) {
            c.getSource().sendFailure(text("no_settlement"));
            return 0;
        }
        var level = c.getSource().getLevel();
        Component r = switch (what) {
            case "upgrade" -> s.upgrade(level, b);
            case "move" -> s.demolish(level, b, true);
            default -> s.demolish(level, b, false);
        };
        if (r != null) c.getSource().sendSuccess(() -> r, false);
        else c.getSource().sendSuccess(() -> text("bl_upgrading"), false);
        WorldState.get(c.getSource().getServer()).setDirty();
        return 1;
    }

    private static int gem(CommandContext<CommandSourceStack> c, String arg) throws CommandSyntaxException {
        Settlement s = own(c);
        if (s == null) return 0;
        ua.simolab.aok.world.Gems.Deal d;
        try {
            d = ua.simolab.aok.world.Gems.Deal.valueOf(StringArgumentType.getString(c, "deal").toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return 0;
        }
        Component r = ua.simolab.aok.world.Gems.deal(c.getSource().getLevel(), c.getSource().getPlayerOrException(), s, d, arg);
        if (r != null) c.getSource().sendSuccess(() -> r, false);
        WorldState.get(c.getSource().getServer()).setDirty();
        return 1;
    }

    /** Облогові знаряддя: що є, що можна збудувати й за скільки. */
    private static int siege(CommandContext<CommandSourceStack> c, String kind) throws CommandSyntaxException {
        Settlement s = own(c);
        if (s == null) return 0;
        var level = c.getSource().getLevel();
        int barracks = s.buildings.stream().filter(b -> b.type == ua.simolab.aok.world.BuildingType.BARRACKS && b.done()).mapToInt(b -> b.level).max().orElse(0);
        java.util.List<ua.simolab.aok.entity.SiegeEntity> have = level.getEntitiesOfClass(ua.simolab.aok.entity.SiegeEntity.class,
                new net.minecraft.world.phys.AABB(s.center).inflate(3000, 300, 3000), e -> s.id.equals(e.home));
        int yard = s.buildings.stream().filter(b -> b.type == ua.simolab.aok.world.BuildingType.SIEGE_YARD && b.done()).mapToInt(b -> b.level).max().orElse(0);
        // Знаряддя стоять в осадному дворі: по два місця на його рівень.
        int max = yard * 2;
        if (kind != null) {
            ua.simolab.aok.entity.SiegeEntity.Kind k;
            try {
                k = ua.simolab.aok.entity.SiegeEntity.Kind.valueOf(kind.toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return 0;
            }
            int[] cost = ua.simolab.aok.entity.SiegeEntity.cost(k);
            var m = s.economy.market;
            Component err = yard == 0 ? text("siege_need_yard") : barracks < cost[4] ? text("siege_need_barracks", cost[4]) : have.size() >= max ? text("siege_max", max)
                    : m.stock("log") < cost[0] || m.stock("cobblestone") < cost[1] || m.stock("raw_iron") < cost[2] ? text("siege_need_goods", cost[0], cost[1], cost[2])
                    : s.economy.treasury < cost[3] ? text("no_money", cost[3]) : null;
            if (err != null) {
                c.getSource().sendFailure(err);
                return 0;
            }
            m.take("log", cost[0]);
            m.take("cobblestone", cost[1]);
            m.take("raw_iron", cost[2]);
            s.economy.spend("siege", cost[3]);
            var type = switch (k) {
                case RAM -> ua.simolab.aok.registry.ModContent.RAM.get();
                case CATAPULT -> ua.simolab.aok.registry.ModContent.CATAPULT.get();
                case TREBUCHET -> ua.simolab.aok.registry.ModContent.TREBUCHET.get();
            };
            var e = type.create(level, net.minecraft.world.entity.EntitySpawnReason.MOB_SUMMONED);
            java.util.Set<Integer> used = new java.util.HashSet<>();
            for (var o : have) used.add(o.slot);
            int slot = 0;
            while (used.contains(slot)) slot++;
            e.setup(s);
            e.slot = slot;
            BlockPos at = e.parking(s);
            e.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
            level.addFreshEntity(e);
            s.tell(level, text("siege_built", Component.translatable("entity." + AgeOfKingdoms.ID + "." + k.id()), k.crew));
            WorldState.get(c.getSource().getServer()).setDirty();
            return 1;
        }
        BlockPos me = c.getSource().getPlayerOrException().blockPosition();
        c.getSource().sendSuccess(() -> text("siege_title", have.size(), max), false);
        for (var e : have) c.getSource().sendSuccess(() -> Component.literal("  • ").append(Component.translatable("entity." + AgeOfKingdoms.ID + "." + e.kind().id()))
                .append(Component.literal(" — " + (int) e.getHealth() + "❤, ")).append(text("siege_crew", e.crew.size(), e.kind().crew))
                .append(Component.literal(", ")).append(Track.where(me, e.blockPosition())), false);
        for (var k : ua.simolab.aok.entity.SiegeEntity.Kind.values()) {
            int[] cost = ua.simolab.aok.entity.SiegeEntity.cost(k);
            c.getSource().sendSuccess(() -> Component.literal("  ").append(btn("siege_build_" + k.id(), "/aok siege build " + k.id(), barracks >= cost[4] ? 0x7EC850 : 0x808080))
                    .append(Component.literal(" ")).append(text("siege_cost", cost[0], cost[1], cost[2], cost[3], cost[4])), false);
        }
        c.getSource().sendSuccess(() -> text("siege_help"), false);
        return 1;
    }

    /** Список загонів із кнопками: полководець, +10 воїнів, −10, цілі. */
    private static int squads(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        Settlement s = own(c);
        if (s == null) return 0;
        for (ua.simolab.aok.world.Squad q : s.squads) {
            int n = q.index;
            c.getSource().sendSuccess(() -> q.status(s), false);
            if (q.state == ua.simolab.aok.world.Squad.State.HOME) c.getSource().sendSuccess(() -> Component.literal("   ")
                    .append(btn(q.commander == null ? "sq_cmd" : "sq_cmd_change", "/aok squad " + n + " commander", 0x7EC850)).append(Component.literal(" "))
                    .append(btn("sq_add", "/aok squad " + n + " add 10", 0x7AB8E8)).append(Component.literal(" "))
                    .append(btn("sq_remove", "/aok squad " + n + " add -10", 0xB0A080)).append(Component.literal(" "))
                    .append(btn("sq_targets", "/aok squad " + n + " targets", 0xE8C25A)).append(Component.literal(" "))
                    .append(btn(q.led == null ? "sq_lead" : "sq_unlead", "/aok squad " + n + " lead", 0xD9A0FF)), false);
        }
        int free = (int) s.citizens.stream().filter(d -> d.warrior() && !d.away && !s.inSquad(d.id)).count();
        c.getSource().sendSuccess(() -> text("sq_free", free), false);
        return 1;
    }

    private static int squad(CommandContext<CommandSourceStack> c, String what, int arg, String town, boolean sea) throws CommandSyntaxException {
        Settlement s = own(c);
        if (s == null) return 0;
        var level = c.getSource().getLevel();
        ua.simolab.aok.world.Squad q = s.squads.get(com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "n") - 1);
        WorldState w = WorldState.get(c.getSource().getServer());
        Component r = null;
        switch (what) {
            case "commander" -> {
                if (arg < 0) q.offer(level, s);
                else r = q.appoint(level, s, arg);
            }
            case "add" -> r = q.assign(s, arg);
            case "lead" -> r = q.lead(c.getSource().getPlayerOrException());
            case "targets" -> {
                // Цілі — знайдені міста держав: кнопки «суходолом» і «морем», з днями дороги.
                for (Settlement e : w.settlements) {
                    if (e.owner.equals(s.owner) || !States.CROWN.equals(e.owner)) continue;
                    int land = q.days(s, e, false), seaDays = q.days(s, e, true);
                    c.getSource().sendSuccess(() -> Component.literal("  • " + e.name + " (" + e.culture.title().getString() + ", " + (int) ua.simolab.aok.world.Squad.distance(s, e) + " м) ")
                            .append(btn("sq_land", "/aok squad " + q.index + " land " + e.id, 0xC8A060)).append(Component.literal(" " + land + "д. "))
                            .append(btn("sq_sea", "/aok squad " + q.index + " sea " + e.id, 0x7AB8E8)).append(Component.literal(" " + seaDays + "д.")), false);
                }
            }
            case "send" -> {
                Settlement e = w.byId(ua.simolab.aok.world.Governor.parse(town));
                r = e == null ? text("no_settlement") : q.send(level, s, e, sea);
            }
            default -> {}
        }
        if (r != null) {
            Component out = r;
            c.getSource().sendSuccess(() -> out, false);
        }
        w.setDirty();
        return 1;
    }

    private static Component text(String key, Object... args) { return Component.translatable("msg." + AgeOfKingdoms.ID + "." + key, args); }

    private static Settlement own(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        // Найближче своє поселення, а не будь-яке найближче.
        Settlement s = null;
        for (Settlement o : WorldState.get(c.getSource().getServer()).settlements)
            if (o.isMember(p) && (s == null || o.center.distSqr(p.blockPosition()) < s.center.distSqr(p.blockPosition()))) s = o;
        if (s == null) c.getSource().sendFailure(text("no_settlement"));
        return s;
    }

    private AokCommand() {}
}
