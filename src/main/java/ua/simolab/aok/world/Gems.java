package ua.simolab.aok.world;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import ua.simolab.aok.AgeOfKingdoms;
import ua.simolab.aok.culture.Culture;
import ua.simolab.aok.registry.ModContent;

/** На що королівство витрачає смарагди: прискорення, найманці, легендарна зброя, дипломатія й свята. */
public final class Gems {
    public enum Deal {
        FINISH(2), MERCS(3), VETERANS(1), LEGEND(5), FEAST(2), PEACE(4), ALLY(8), FAMOUS(3), TAKE(1);

        public final int price;

        Deal(int price) { this.price = price; }

        public String id() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    private static MutableComponent msg(String k, Object... a) { return Component.translatable("msg." + AgeOfKingdoms.ID + "." + k, a); }

    private static MutableComponent button(Component text, String cmd, int color) {
        return text.copy().withStyle(s -> s.withColor(color).withUnderlined(true).withClickEvent(new ClickEvent.RunCommand(cmd)));
    }

    /** Меню в чаті: скільки смарагдів, і кнопка на кожну угоду. */
    public static void menu(ServerLevel level, ServerPlayer p, Settlement s) {
        p.sendSystemMessage(msg("gems_title", s.name, s.emeralds(), s.emeraldCap()).withStyle(ChatFormatting.GREEN));
        for (Deal d : Deal.values()) {
            if (d == Deal.PEACE || d == Deal.ALLY || d == Deal.FAMOUS) continue;
            int color = s.emeralds() >= d.price ? 0x7EC850 : 0x808080;
            p.sendSystemMessage(Component.literal("  ").append(button(msg("gem." + d.id()), "/aok emerald " + d.id(), color))
                    .append(Component.literal(" " + d.price + "💎 — ")).append(msg("gem." + d.id() + ".tip").withStyle(ChatFormatting.GRAY)));
        }
        // Мир і союз — з кожною відомою державою окремо.
        WorldState w = WorldState.get(level.getServer());
        for (Culture c : Culture.values()) {
            if (c == s.culture || !Diplomacy.known(w, c)) continue;
            var st = w.diplomacy.status(s.owner, c);
            MutableComponent line = Component.literal("  " + c.title().getString() + ": ");
            if (st == Diplomacy.Status.WAR) line.append(button(msg("gem.peace"), "/aok emerald peace " + c.id, 0xE8C25A)).append(Component.literal(" " + Deal.PEACE.price + "💎  "));
            if (st != Diplomacy.Status.ALLY) line.append(button(msg("gem.ally"), "/aok emerald ally " + c.id, 0x7AB8E8)).append(Component.literal(" " + Deal.ALLY.price + "💎"));
            else line.append(msg("gem.allied"));
            p.sendSystemMessage(line);
        }
        for (Squad q : s.squads) if (q.state == Squad.State.HOME)
            p.sendSystemMessage(Component.literal("  ").append(button(msg("gem.famous", q.title()), "/aok emerald famous " + q.index, 0xD9A0FF))
                    .append(Component.literal(" " + Deal.FAMOUS.price + "💎 — ")).append(msg("gem.famous.tip").withStyle(ChatFormatting.GRAY)));
    }

    public static Component deal(ServerLevel level, ServerPlayer p, Settlement s, Deal d, String arg) {
        if (!s.isMember(p)) return msg("no_rights");
        if (s.emeralds() < d.price) return msg("gems_lack", d.price, s.emeralds());
        WorldState w = WorldState.get(level.getServer());
        switch (d) {
            case FINISH -> {
                Building b = s.unfinished();
                if (b == null) return msg("gem.finish.none");
                for (int i = 0; i < 20000 && !b.done(); i++) {
                    if (!b.pay(s.economy.market)) {
                        s.economy.market.add("log", 8);
                        s.economy.market.add("cobblestone", 8);
                    }
                    b.buildNext(level);
                }
                s.finished(level, b);
                s.spendEmeralds(d.price);
                return msg("gem.finish.done", b.type.title());
            }
            case MERCS -> {
                if (s.warriors() + 6 > Math.max(s.maxWarriors(), 6)) return msg("army_full", s.maxWarriors());
                for (int i = 0; i < 6; i++) {
                    CitizenData c = s.addCitizen(level.random);
                    c.res.profession = Goods.PROFESSIONS.get("warrior");
                    c.res.employed = true;
                    c.armed = true;
                    c.armored = true;
                    c.xp = 12 + level.random.nextInt(6);
                    c.home = null;
                }
                s.assign();
                s.spendEmeralds(d.price);
                return msg("gem.mercs.done");
            }
            case VETERANS -> {
                java.util.List<CitizenData> ws = new java.util.ArrayList<>(s.citizens.stream().filter(CitizenData::warrior).toList());
                if (ws.isEmpty()) return msg("squad_small", "");
                ws.sort((a, b) -> a.xp - b.xp);
                for (int i = 0; i < Math.min(10, ws.size()); i++) ws.get(i).xp += 6;
                s.spendEmeralds(d.price);
                return msg("gem.veterans.done", Math.min(10, ws.size()));
            }
            case LEGEND -> {
                ItemStack it = new ItemStack(ModContent.LEGENDARY.get(s.culture).get());
                if (!p.getInventory().add(it)) p.drop(it, false);
                s.spendEmeralds(d.price);
                s.tell(level, msg("gem.legend.done", p.getName(), it.getHoverName()).withStyle(ChatFormatting.GOLD));
                return null;
            }
            case FEAST -> {
                s.economy.happiness = Math.min(100, s.economy.happiness + 20);
                s.spendEmeralds(d.price);
                s.news(msg("gem.feast.news", s.name));
                s.tell(level, msg("gem.feast.done", s.name).withStyle(ChatFormatting.AQUA));
                return null;
            }
            case PEACE, ALLY -> {
                Culture c = Culture.byId(arg == null ? "" : arg);
                if (c == s.culture) return msg("no_rights");
                var r = w.diplomacy.get(s.owner, c);
                if (d == Deal.PEACE && r.status != Diplomacy.Status.WAR) return msg("gem.peace.none");
                r.status = d == Deal.PEACE ? Diplomacy.Status.PEACE : Diplomacy.Status.ALLY;
                r.warDays = 0;
                r.attitude = Math.max(r.attitude, d == Deal.ALLY ? 60 : 20);
                w.diplomacy.endCampaign(level, w, c);
                s.spendEmeralds(d.price);
                level.getServer().getPlayerList().broadcastSystemMessage(msg(d == Deal.PEACE ? "gem.peace.done" : "gem.ally.done", s.name, c.title()).withStyle(ChatFormatting.GOLD), false);
                return null;
            }
            case FAMOUS -> {
                int n = arg == null ? 1 : Integer.parseInt(arg);
                Squad q = s.squads.get(Math.max(1, Math.min(2, n)) - 1);
                if (q.state != Squad.State.HOME) return msg("squad_busy", q.title());
                q.famous(level, s);
                s.spendEmeralds(d.price);
                return msg("cmd_appointed", q.commander, q.title(), Squad.perkText(q.perk));
            }
            case TAKE -> {
                // Забрати смарагд у руки (для торгівлі з друзями чи щоб покласти в іншому місті).
                s.spendEmeralds(1);
                ItemStack it = new ItemStack(ModContent.ROYAL_EMERALD.get());
                if (!p.getInventory().add(it)) p.drop(it, false);
                return null;
            }
        }
        return null;
    }

    /** Легендарна зброя в руці: секира ярла — сила, меч Альбіону — швидкість, гладіус — опір, катана — спритність. */
    public static void tick(net.minecraft.server.MinecraftServer server) {
        if (server.getTickCount() % 40 != 0) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            for (Culture c : Culture.values()) {
                if (!p.getMainHandItem().is(ModContent.LEGENDARY.get(c).get())) continue;
                var eff = switch (c) {
                    case NORD -> net.minecraft.world.effect.MobEffects.STRENGTH;
                    case ENGLISH -> net.minecraft.world.effect.MobEffects.SPEED;
                    case ROMAN -> net.minecraft.world.effect.MobEffects.RESISTANCE;
                    case JAPANESE -> net.minecraft.world.effect.MobEffects.HASTE;
                };
                p.addEffect(new net.minecraft.world.effect.MobEffectInstance(eff, 80, 0, true, false, true));
                if (c == Culture.JAPANESE) p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SPEED, 80, 0, true, false, true));
            }
        }
    }

    private Gems() {}
}
