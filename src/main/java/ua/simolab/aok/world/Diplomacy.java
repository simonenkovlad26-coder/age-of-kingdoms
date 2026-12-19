package ua.simolab.aok.world;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import ua.simolab.aok.culture.Culture;
import ua.simolab.aok.entity.CitizenEntity;
import ua.simolab.aok.registry.ModContent;

/**
 * Відносини королівства гравця (усі поселення одного власника) з державами культур.
 * Мир, війна, союз, данина; настрій від -100 до 100.
 */
public final class Diplomacy {
    public enum Status { PEACE, WAR, ALLY, TRIBUTE }

    public static final class Relation {
        public Status status = Status.PEACE;
        public int attitude;
        public int warDays, lastRaid = -100, tributeDays;

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("status", status.name());
            t.putInt("attitude", attitude);
            t.putInt("war_days", warDays);
            t.putInt("last_raid", lastRaid);
            t.putInt("tribute_days", tributeDays);
            return t;
        }

        static Relation load(CompoundTag t) {
            Relation r = new Relation();
            try {
                r.status = Status.valueOf(t.getStringOr("status", "PEACE"));
            } catch (IllegalArgumentException e) {
                r.status = Status.PEACE;
            }
            r.attitude = t.getIntOr("attitude", 0);
            r.warDays = t.getIntOr("war_days", 0);
            r.lastRaid = t.getIntOr("last_raid", -100);
            r.tributeDays = t.getIntOr("tribute_days", 0);
            return r;
        }
    }

    private final Map<String, Relation> relations = new HashMap<>();
    private long day = -1;
    private int dayCount;
    /** Похід держави, що зараз іде: культура → (ціль, тік кінця). */
    private final Map<Culture, long[]> campaign = new HashMap<>();

    private static String key(UUID realm, Culture c) { return realm + "|" + c.id; }

    public Relation get(UUID realm, Culture c) { return relations.computeIfAbsent(key(realm, c), k -> new Relation()); }

    public Status status(UUID realm, Culture c) {
        Relation r = relations.get(key(realm, c));
        return r == null ? Status.PEACE : r.status;
    }

    /** Королівство гравця: власник поселення, де він господар чи учасник; інакше сам гравець. */
    public static UUID realm(WorldState w, Player p) {
        for (Settlement s : w.settlements) if (!States.CROWN.equals(s.owner) && (p.getUUID().equals(s.owner) || s.members.contains(p.getUUID()))) return s.owner;
        return p.getUUID();
    }

    public static int strength(WorldState w, UUID realm) {
        return w.settlements.stream().filter(s -> realm.equals(s.owner)).mapToInt(Settlement::warriors).sum();
    }

    public static int strength(WorldState w, Culture c) {
        return w.settlements.stream().filter(s -> States.CROWN.equals(s.owner) && s.culture == c).mapToInt(Settlement::warriors).sum();
    }

    public static boolean known(WorldState w, Culture c) {
        return w.settlements.stream().anyMatch(s -> States.CROWN.equals(s.owner) && s.culture == c);
    }

    public static Settlement seat(WorldState w, Culture c) {
        Settlement best = null;
        for (Settlement s : w.settlements) if (States.CROWN.equals(s.owner) && s.culture == c && (best == null || s.capital && !best.capital)) best = s;
        return best;
    }

    private static void tellRealm(ServerLevel level, WorldState w, UUID realm, Component m) {
        for (ServerPlayer p : level.players()) if (realm(w, p).equals(realm)) p.sendSystemMessage(m);
    }

    /** Дія гравця з вкладки «Дипломатія». @return відповідь держави */
    public Component act(ServerLevel level, WorldState w, Settlement own, Culture c, String what) {
        UUID realm = own.owner;
        Relation r = get(realm, c);
        Settlement seat = seat(w, c);
        if (seat == null) return Settlement.text("diplo_unknown");
        Component state = States.stateName(seat);
        int mine = strength(w, realm), theirs = strength(w, c);
        switch (what) {
            case "gift" -> {
                if (!own.economy.spend("gifts", 200)) return Settlement.text("no_money", 200);
                seat.economy.earn("gifts", 200);
                r.attitude = Math.min(100, r.attitude + 15);
                return Settlement.text("diplo_gift", state, r.attitude);
            }
            case "peace" -> {
                if (r.status != Status.WAR) return Settlement.text("diplo_already_peace", state);
                if (r.attitude >= -20 || mine >= theirs * 1.2 || r.warDays >= 6) {
                    r.status = Status.PEACE;
                    r.attitude = Math.max(r.attitude, -10);
                    r.warDays = 0;
                    endCampaign(level, w, c);
                    return Settlement.text("diplo_peace_yes", state);
                }
                return Settlement.text("diplo_peace_no", state);
            }
            case "war" -> {
                if (r.status == Status.WAR) return Settlement.text("diplo_already_war", state);
                declare(level, w, realm, c, false);
                return null;
            }
            case "ally" -> {
                if (r.status == Status.WAR) return Settlement.text("diplo_ally_war", state);
                if (r.attitude < 60) return Settlement.text("diplo_ally_no", state, r.attitude);
                r.status = Status.ALLY;
                return Settlement.text("diplo_ally_yes", state);
            }
            case "tribute" -> {
                if (r.status == Status.TRIBUTE) return Settlement.text("diplo_already_tribute", state);
                if (mine >= Math.max(10, theirs * 1.5)) {
                    r.status = Status.TRIBUTE;
                    r.attitude = Math.max(-100, r.attitude - 30);
                    r.tributeDays = 0;
                    return Settlement.text("diplo_tribute_yes", state);
                }
                r.attitude = Math.max(-100, r.attitude - 20);
                if (level.random.nextInt(10) < 3 && r.status != Status.ALLY) {
                    declare(level, w, realm, c, true);
                    return null;
                }
                return Settlement.text("diplo_tribute_no", state, mine, theirs);
            }
            default -> {
                return null;
            }
        }
    }

    /** Війна: оголошена гравцем, набігом чи самою державою. */
    /** Держави воюють і між собою: щодня з шансом 1/3 місто однієї розоряє село чи місто іншої. */
    private void statesFeud(ServerLevel level, WorldState w) {
        if (level.random.nextInt(3) != 0) return;
        List<Settlement> crown = new ArrayList<>();
        for (Settlement s : w.settlements) if (States.CROWN.equals(s.owner)) crown.add(s);
        if (crown.size() < 2) return;
        Settlement a = crown.get(level.random.nextInt(crown.size())), b = crown.get(level.random.nextInt(crown.size()));
        if (a.culture == b.culture || b.capital) return;
        long loot = b.economy.treasury / 5;
        b.economy.spend("plunder", loot);
        a.economy.earn("plunder", loot);
        int lost = Math.min(b.warriors(), 1 + level.random.nextInt(4));
        for (CitizenData c : new ArrayList<>(b.citizens)) if (lost > 0 && c.warrior()) {
            b.removeCitizen(c);
            lost--;
        }
        level.getServer().getPlayerList().broadcastSystemMessage(Component.translatable("msg." + ua.simolab.aok.AgeOfKingdoms.ID + ".states_feud", States.stateName(a), b.name, loot)
                .withStyle(net.minecraft.ChatFormatting.GRAY), false);
    }

    public void declare(ServerLevel level, WorldState w, UUID realm, Culture c, boolean byState) {
        Relation r = get(realm, c);
        if (r.status == Status.WAR) return;
        r.status = Status.WAR;
        r.attitude = Math.min(r.attitude, -50);
        r.warDays = 0;
        r.lastRaid = dayCount;
        Settlement seat = seat(w, c);
        Component name = seat == null ? c.title() : States.stateName(seat);
        tellRealm(level, w, realm, Settlement.text(byState ? "diplo_war_on_you" : "diplo_war", name).withStyle(net.minecraft.ChatFormatting.RED));
    }

    /** Наприкінці доби: настрій, данина, війни й походи. */
    public void tick(ServerLevel level, WorldState w) {
        long d = level.getGameTime() / 24000;
        if (day < 0) day = d;
        if (level.getGameTime() % 200 == 0) watchCampaigns(level, w);
        if (d == day) return;
        day = d;
        dayCount++;
        statesFeud(level, w);
        for (Map.Entry<String, Relation> e : relations.entrySet()) {
            String[] k = e.getKey().split("\\|");
            UUID realm = UUID.fromString(k[0]);
            Culture c = Culture.byId(k[1]);
            Relation r = e.getValue();
            Settlement seat = seat(w, c);
            if (seat == null) continue;
            if (r.status == Status.WAR) {
                r.warDays++;
                r.attitude = Math.max(-100, r.attitude - 1);
                if (dayCount - r.lastRaid >= 3 && level.random.nextInt(3) != 0) campaignAgainst(level, w, realm, c, r);
            } else r.attitude += Integer.signum(-r.attitude) * Math.min(2, Math.abs(r.attitude));
            if (r.status == Status.TRIBUTE && ++r.tributeDays % 3 == 0) {
                long pay = Math.max(50, seat.economy.treasury / 10);
                seat.economy.spend("tribute", pay);
                Settlement home = w.settlements.stream().filter(s -> realm.equals(s.owner)).findFirst().orElse(null);
                if (home != null) {
                    home.economy.earn("tribute", pay);
                    tellRealm(level, w, realm, Settlement.text("diplo_tribute_paid", States.stateName(seat), pay));
                }
            }
            // Держава, яку довели до краю, сама починає війну, якщо почувається сильнішою.
            if (r.status == Status.PEACE && r.attitude <= -60 && strength(w, c) > strength(w, realm)) declare(level, w, realm, c, true);
        }
        // Бонус караванам від союзів.
        for (Settlement s : w.settlements) {
            if (States.CROWN.equals(s.owner)) continue;
            long allies = relations.entrySet().stream().filter(e -> e.getKey().startsWith(s.owner + "|") && e.getValue().status == Status.ALLY).count();
            s.economy.exportBonus = 0.15 * allies;
        }
    }

    /** Похід: кращі вояки держави з'являються біля того поселення гравця, де він зараз, і йдуть набігом. */
    private void campaignAgainst(ServerLevel level, WorldState w, UUID realm, Culture c, Relation r) {
        if (campaign.containsKey(c)) return;
        Settlement target = null;
        for (Settlement s : w.settlements) {
            if (!realm.equals(s.owner) || !level.isLoaded(s.center)) continue;
            for (ServerPlayer p : level.players()) if (p.blockPosition().distSqr(s.center) < 160 * 160) target = s;
            if (ua.simolab.aok.test.SelfTest.MODE.equals("server")) target = s;
        }
        if (target == null) return;
        Settlement from = seat(w, c);
        if (from == null) return;
        int size = Math.min(30, 8 + r.warDays);
        double a = level.random.nextDouble() * Math.PI * 2;
        BlockPos camp = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, target.center.offset((int) (Math.cos(a) * 70), 0, (int) (Math.sin(a) * 70)));
        if (!level.isLoaded(camp)) return;
        int n = 0;
        for (CitizenData d : from.citizens) {
            if (n >= size) break;
            if (!d.warrior() || CitizenEntity.isLive(d.id)) continue;
            CitizenEntity e = new CitizenEntity(ModContent.CITIZEN.get(), level);
            e.bind(from, d);
            BlockPos at = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, camp.offset(level.random.nextInt(9) - 4, 0, level.random.nextInt(9) - 4));
            e.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.random.nextFloat() * 360, 0);
            level.addFreshEntity(e);
            n++;
        }
        if (!ua.simolab.aok.test.SelfTest.MODE.isEmpty()) ua.simolab.aok.AgeOfKingdoms.LOG.info("[selftest] campaign spawned {} at {} towards {}", n, camp, target.name);
        if (n == 0) return;
        r.lastRaid = dayCount;
        from.army.set(Army.Mode.RAID, null, null, target.id);
        campaign.put(c, new long[] {target.id.getMostSignificantBits(), target.id.getLeastSignificantBits(), level.getGameTime() + 12000});
        tellRealm(level, w, realm, Settlement.text("diplo_campaign", States.stateName(from), n, target.name).withStyle(net.minecraft.ChatFormatting.RED));
    }

    private void watchCampaigns(ServerLevel level, WorldState w) {
        for (Culture c : new ArrayList<>(campaign.keySet())) {
            Settlement from = seat(w, c);
            long[] v = campaign.get(c);
            boolean over = from == null || from.army.mode != Army.Mode.RAID || level.getGameTime() > v[2];
            if (from != null && !over) over = from.citizens.stream().noneMatch(d -> d.warrior() && CitizenEntity.isLive(d.id));
            if (over) endCampaign(level, w, c);
        }
    }

    /** Похід закінчився: уцілілі повертаються додому (зникають з поля). */
    void endCampaign(ServerLevel level, WorldState w, Culture c) {
        if (!ua.simolab.aok.test.SelfTest.MODE.isEmpty()) ua.simolab.aok.AgeOfKingdoms.LOG.info("[selftest] campaign of {} ended, army {}", c.id, seat(w, c) == null ? "?" : seat(w, c).army.mode);
        campaign.remove(c);
        Settlement from = seat(w, c);
        if (from == null) return;
        from.army.set(Army.Mode.HOME, null, null, null);
        for (CitizenData d : from.citizens) {
            CitizenEntity e = CitizenEntity.live(d.id);
            if (e != null && d.warrior() && e.blockPosition().distSqr(from.center) > 200 * 200) e.discard();
        }
    }

    /** Для самоперевірки: похід негайно. */
    public int campaignNow(ServerLevel level, WorldState w, UUID realm, Culture c) {
        Relation r = get(realm, c);
        campaignAgainst(level, w, realm, c, r);
        return campaign.containsKey(c) ? 1 : 0;
    }

    public List<Culture> cultures() { return List.of(Culture.values()); }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        ListTag l = new ListTag();
        relations.forEach((k, r) -> {
            CompoundTag e = r.save();
            e.putString("key", k);
            l.add(e);
        });
        t.put("relations", l);
        t.putInt("days", dayCount);
        return t;
    }

    public static Diplomacy load(CompoundTag t) {
        Diplomacy d = new Diplomacy();
        ListTag l = t.getListOrEmpty("relations");
        for (int i = 0; i < l.size(); i++) {
            CompoundTag e = l.getCompoundOrEmpty(i);
            d.relations.put(e.getStringOr("key", ""), Relation.load(e));
        }
        d.dayCount = t.getIntOr("days", 0);
        return d;
    }
}
