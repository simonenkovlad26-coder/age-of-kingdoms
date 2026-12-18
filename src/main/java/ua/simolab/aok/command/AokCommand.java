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
                .then(Commands.literal("raid").requires(s -> s.hasPermission(2)).executes(c -> {
                    Settlement s = own(c);
                    return s == null ? 0 : s.raid(c.getSource().getServer().overworld());
                })));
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
