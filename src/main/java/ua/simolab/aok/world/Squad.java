package ua.simolab.aok.world;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import ua.simolab.aok.AgeOfKingdoms;
import ua.simolab.aok.entity.CitizenEntity;

/**
 * Окремий загін під проводом полководця: поки гравець веде свою дружину, загони самі йдуть у похід
 * суходолом або морем, б'ються й вертаються зі здобиччю. Бій розраховується, а не ходить світом:
 * сотні воїнів далеко від гравця не навантажують сервер.
 */
public final class Squad {
    public enum State { HOME, MARCH, BACK }

    /** Уміння полководців. */
    public static final String[] PERKS = {"tactician", "seafarer", "swift", "iron", "plunderer"};

    public final int index;
    public String commander, perk = "";
    public final List<UUID> men = new ArrayList<>();
    public final List<String> candidates = new ArrayList<>();
    public State state = State.HOME;
    public UUID target;
    public boolean bySea;
    public int arriveDay = -1, returnDay = -1;
    /** Воїн загону, що «грає» полководця: має його ім'я, ходить зі ★ над головою. */
    public UUID body;

    /** Полководець — живий воїн загону: перший у строю отримує його ім'я. */
    public void ensureBody(Settlement s) {
        if (commander == null || men.isEmpty()) {
            body = null;
            return;
        }
        if (body != null && men.contains(body)) return;
        body = men.getFirst();
        CitizenData c = s.citizen(body);
        if (c != null) {
            c.res.name = commander;
            ua.simolab.aok.entity.CitizenEntity e = ua.simolab.aok.entity.CitizenEntity.live(body);
            if (e != null) e.bind(s, c);
        }
    }

    /** Гравець, що сам веде загін (воїни йдуть за ним наживо, як дружина). */
    public UUID led;

    public Component lead(net.minecraft.server.level.ServerPlayer p) {
        if (state != State.HOME) return msg("squad_busy", title());
        if (led != null) {
            led = null;
            return msg("squad_unled", title());
        }
        if (men.isEmpty()) return msg("squad_small", title());
        led = p.getUUID();
        return msg("squad_led", title(), commander == null ? msg("squad_no_cmd") : Component.literal(commander), men.size());
    }

    public Squad(int index) { this.index = index; }

    private static MutableComponent msg(String k, Object... a) { return Component.translatable("msg." + AgeOfKingdoms.ID + "." + k, a); }

    private static MutableComponent button(Component text, String command, int color) {
        return text.copy().withStyle(s -> s.withColor(color).withUnderlined(true).withClickEvent(new ClickEvent.RunCommand(command)));
    }

    /** Уміння полководця (у прославленого їх два: «tactician+iron»). */
    public static MutableComponent perkText(String perk) {
        MutableComponent out = Component.empty();
        String[] all = perk.split("\\+");
        for (int i = 0; i < all.length; i++) {
            if (i > 0) out.append(Component.literal(" + "));
            out.append(msg("cperk." + all[i]));
        }
        return out;
    }

    /** Прославлений полководець за смарагди: два різні вміння одразу. */
    public void famous(ServerLevel level, Settlement s) {
        List<String> perks = new ArrayList<>(List.of(PERKS));
        java.util.Collections.shuffle(perks, new java.util.Random(level.random.nextLong()));
        commander = s.uniqueName(level.random, false);
        perk = perks.get(0) + "+" + perks.get(1);
        candidates.clear();
        body = null;
        ensureBody(s);
    }

    public String title() { return msg("squad_n", index + 1).getString(); }

    /** Троє кандидатів у полководці, кожен зі своїм умінням. */
    public void offer(ServerLevel level, Settlement s) {
        candidates.clear();
        List<String> perks = new ArrayList<>(List.of(PERKS));
        java.util.Collections.shuffle(perks, new java.util.Random(level.random.nextLong()));
        for (int i = 0; i < 3; i++) candidates.add(s.uniqueName(level.random, false) + "|" + perks.get(i));
        s.tell(level, msg("cmd_choose", title()).withStyle(ChatFormatting.GOLD));
        for (int i = 0; i < 3; i++) {
            String[] c = candidates.get(i).split("\\|");
            s.tell(level, Component.literal("  ").append(button(msg("gov_pick"), "/aok squad " + index + " commander " + i, 0x7EC850))
                    .append(Component.literal(" " + c[0] + " — ")).append(perkText(c[1]).withStyle(ChatFormatting.GRAY)));
        }
    }

    public Component appoint(ServerLevel level, Settlement s, int pick) {
        if (candidates.isEmpty()) {
            offer(level, s);
            return null;
        }
        String[] c = candidates.get(Math.floorMod(pick, candidates.size())).split("\\|");
        commander = c[0];
        perk = c[1];
        candidates.clear();
        body = null;
        ensureBody(s);
        return msg("cmd_appointed", commander, title(), perkText(perk));
    }

    /** Переводить вільних воїнів дружини до загону (або назад, якщо n від'ємне). */
    public Component assign(Settlement s, int n) {
        if (state != State.HOME) return msg("squad_busy", title());
        if (n < 0) {
            for (int i = 0; i < -n && men.size() > 1; i++) men.removeLast();
            return msg("squad_size", title(), men.size());
        }
        java.util.Set<UUID> taken = new java.util.HashSet<>();
        for (Squad o : s.squads) taken.addAll(o.men);
        for (CitizenData c : s.citizens) {
            if (n <= 0) break;
            if (c.warrior() && !c.away && !taken.contains(c.id)) {
                men.add(c.id);
                n--;
            }
        }
        ensureBody(s);
        return msg("squad_size", title(), men.size());
    }

    public static double distance(Settlement a, Settlement b) { return Math.sqrt(a.center.distSqr(b.center)); }

    /** Скільки днів іти: морем удвічі швидше (потрібна верф), швидкий полководець — ще на третину. */
    public int days(Settlement s, Settlement enemy, boolean sea) {
        double perDay = sea ? 1300 : 650;
        if (perk.contains("seafarer") && sea) perDay *= 1.5;
        if (perk.contains("swift") && !sea) perDay *= 1.4;
        // Стайня: дружина має коней і йде суходолом швидше.
        if (!sea && s.count(BuildingType.STABLE) > 0) perDay *= 1.25;
        return Math.max(1, (int) Math.ceil(distance(s, enemy) / perDay));
    }

    public Component send(ServerLevel level, Settlement s, Settlement enemy, boolean sea) {
        if (commander == null) {
            offer(level, s);
            return msg("squad_need_cmd", title());
        }
        men.removeIf(id -> s.citizen(id) == null || !s.citizen(id).warrior());
        if (men.size() < 5) return msg("squad_small", title());
        if (state != State.HOME) return msg("squad_busy", title());
        if (sea && s.count(BuildingType.SHIPYARD) == 0) return msg("squad_need_ship");
        led = null;
        int bread = men.size() * 2;
        if (s.economy.market.stock("bread") < bread) return msg("exp_no_bread", bread);
        s.economy.market.take("bread", bread);
        for (UUID id : men) {
            CitizenData c = s.citizen(id);
            c.away = true;
            CitizenEntity e = CitizenEntity.live(id);
            if (e != null) e.discard();
        }
        target = enemy.id;
        bySea = sea;
        state = State.MARCH;
        arriveDay = s.economy.day() + days(s, enemy, sea);
        s.tell(level, msg(sea ? "squad_sail" : "squad_march", title(), commander, men.size(), enemy.name, arriveDay - s.economy.day()).withStyle(ChatFormatting.GOLD));
        return null;
    }

    private double power(Settlement s) {
        double p = 0;
        for (UUID id : men) {
            CitizenData c = s.citizen(id);
            if (c != null) p += (c.armed ? 1.4 : 1) * (c.armored ? 1.3 : 1) * (1 + 0.15 * c.rank());
        }
        if (perk.contains("tactician")) p *= 1.25;
        return p;
    }

    private static double defence(Settlement e) {
        double p = 0;
        for (CitizenData c : e.citizens) {
            if (c.warrior()) p += (c.armed ? 1.4 : 1) * (c.armored ? 1.3 : 1) * (1 + 0.15 * c.rank());
            else if (c.res.profession.id().equals("guard")) p += 1.5;
        }
        Building wall = Walls.current(e);
        if (wall != null && wall.done()) p *= 1.35;
        return p + 2;
    }

    /** Щоранку: загін доходить, б'ється або повертається. */
    public void dayPassed(ServerLevel level, Settlement s) {
        int day = s.economy.day();
        if (state == State.MARCH && day >= arriveDay) {
            Settlement enemy = WorldState.get(level.getServer()).byId(target);
            if (enemy == null || enemy.owner.equals(s.owner)) {
                state = State.BACK;
                returnDay = day + 1;
                return;
            }
            double mine = power(s), theirs = defence(enemy);
            double chance = mine / (mine + theirs);
            boolean win = level.random.nextDouble() < chance;
            // Втрати: переможений втрачає більше; «залізний» полководець береже людей.
            double lossShare = (win ? 0.25 : 0.55) * theirs / (mine + theirs) * (perk.contains("iron") ? 0.6 : 1);
            int lost = 0;
            for (UUID id : new ArrayList<>(men)) if (level.random.nextDouble() < lossShare) {
                CitizenData c = s.citizen(id);
                if (c != null) s.removeCitizen(c);
                men.remove(id);
                lost++;
            }
            int killed = 0;
            double theirLoss = (win ? 0.7 : 0.3) * mine / (mine + theirs);
            for (CitizenData c : new ArrayList<>(enemy.citizens)) if ((c.warrior() || c.res.profession.id().equals("guard")) && level.random.nextDouble() < theirLoss) {
                enemy.removeCitizen(c);
                CitizenEntity e = CitizenEntity.live(c.id);
                if (e != null) e.discard();
                killed++;
            }
            for (UUID id : men) {
                CitizenData c = s.citizen(id);
                if (c != null) c.xp += win ? 3 : 1;
            }
            if (win) {
                long loot = enemy.economy.treasury * (perk.contains("plunderer") ? 45 : 30) / 100;
                enemy.economy.spend("plunder", loot);
                s.economy.earn("plunder", loot);
                int gems = enemy.emeralds() * (perk.contains("plunderer") ? 45 : 30) / 100;
                if (gems > 0 && enemy.spendEmeralds(gems)) {
                    s.addEmeralds(gems);
                    s.tell(level, msg("gems_plundered", gems, enemy.name));
                }
                s.tell(level, msg("squad_won", title(), commander, enemy.name, loot, lost, killed).withStyle(ChatFormatting.GREEN));
                enemy.tell(level, msg("was_plundered", enemy.name, s.name, loot));
                // Місто держави, у якому не лишилось оборонців, переходить до переможця.
                boolean empty = enemy.citizens.stream().noneMatch(c -> c.warrior() || c.res.profession.id().equals("guard"));
                if (empty && States.CROWN.equals(enemy.owner)) WorldState.get(level.getServer()).states.captured(level, enemy, s);
            } else s.tell(level, msg("squad_lost", title(), commander, enemy.name, lost, killed).withStyle(ChatFormatting.RED));
            state = State.BACK;
            returnDay = day + days(s, enemy, bySea);
            if (men.isEmpty()) {
                commander = null;
                state = State.HOME;
                s.tell(level, msg("squad_fallen", title()));
            }
            return;
        }
        if (state == State.BACK && day >= returnDay) {
            for (UUID id : men) {
                CitizenData c = s.citizen(id);
                if (c != null) c.away = false;
            }
            state = State.HOME;
            target = null;
            s.tell(level, msg("squad_home", title(), commander, men.size()));
        }
    }

    public MutableComponent status(Settlement s) {
        MutableComponent line = Component.literal("⚔ " + title() + ": ");
        line.append(commander == null ? msg("squad_no_cmd") : Component.literal(commander + " (").append(perkText(perk)).append(")"));
        line.append(Component.literal(", " + men.size() + " "));
        line.append(msg("squad_state." + state.name().toLowerCase(java.util.Locale.ROOT)));
        return line;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        if (commander != null) t.putString("commander", commander);
        if (body != null) t.putString("body", body.toString());
        t.putString("perk", perk);
        t.putString("state", state.name());
        if (target != null) t.putString("target", target.toString());
        t.putBoolean("sea", bySea);
        t.putInt("arrive", arriveDay);
        t.putInt("return", returnDay);
        ListTag l = new ListTag();
        for (UUID u : men) {
            CompoundTag e = new CompoundTag();
            e.putString("id", u.toString());
            l.add(e);
        }
        t.put("men", l);
        return t;
    }

    public static Squad load(int index, CompoundTag t) {
        Squad q = new Squad(index);
        q.commander = t.getString("commander").orElse(null);
        q.body = t.getString("body").map(UUID::fromString).orElse(null);
        q.perk = t.getStringOr("perk", "");
        try {
            q.state = State.valueOf(t.getStringOr("state", "HOME"));
        } catch (IllegalArgumentException e) {
            q.state = State.HOME;
        }
        q.target = t.getString("target").map(UUID::fromString).orElse(null);
        q.bySea = t.getBooleanOr("sea", false);
        q.arriveDay = t.getIntOr("arrive", -1);
        q.returnDay = t.getIntOr("return", -1);
        ListTag l = t.getListOrEmpty("men");
        for (int i = 0; i < l.size(); i++) l.getCompound(i).flatMap(e -> e.getString("id")).ifPresent(u -> q.men.add(UUID.fromString(u)));
        return q;
    }
}
