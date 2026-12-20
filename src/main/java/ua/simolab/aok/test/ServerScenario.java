package ua.simolab.aok.test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import ua.simolab.aok.AgeOfKingdoms;
import ua.simolab.aok.culture.Culture;
import ua.simolab.aok.entity.BanditEntity;
import ua.simolab.aok.entity.CitizenEntity;
import ua.simolab.aok.world.Building;
import ua.simolab.aok.world.BuildingType;
import ua.simolab.aok.world.CitizenData;
import ua.simolab.aok.world.Goods;
import ua.simolab.aok.registry.ModContent;
import ua.simolab.aok.world.Settlement;
import ua.simolab.aok.world.States;
import ua.simolab.aok.world.Walls;
import ua.simolab.aok.world.WorldState;

/** Чотири поселення, усі будівлі, кілька діб, збереження та набіг. Помилка завершує процес кодом 1. */
final class ServerScenario {
    private static int ticks;
    private static int phase;
    private static final List<CitizenData> BIG = new ArrayList<>();
    private static long START;
    private static final java.util.Map<java.util.UUID, Integer> DAYS = new java.util.HashMap<>(), POP = new java.util.HashMap<>();
    private static int until;
    private static final List<BuildingType> QUEUE = new ArrayList<>();
    private static final List<String> FAILED = new ArrayList<>();

    private static void log(String s, Object... a) { AgeOfKingdoms.LOG.info("[selftest] " + s, a); }

    private static void check(boolean ok, String what) {
        log("{} {}", ok ? "OK  " : "FAIL", what);
        if (!ok) FAILED.add(what);
    }

    static void tick(MinecraftServer server) {
        try {
            step(server);
        } catch (Throwable t) {
            AgeOfKingdoms.LOG.error("[selftest] crashed", t);
            Runtime.getRuntime().halt(1);
        }
    }

    private static void step(MinecraftServer server) {
        ticks++;
        ServerLevel level = server.overworld();
        WorldState w = WorldState.get(server);
        if (phase == 0 && ticks > 40) {
            level.setDayTime(1000);
            int i = 0;
            for (Culture c : Culture.values()) check(found(level, w, c, i++ * 420), "found " + c.id);
            for (Settlement s : w.settlements) {
                int cx = s.center.getX() >> 4, cz = s.center.getZ() >> 4;
                for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) level.setChunkForced(cx + x, cz + z, true);
            }
            // Нові ремесла 0.12 перевіряються кресленнями (фаза 70), а будувати їх тут — задовго для одного прогону.
            java.util.Set<BuildingType> later = java.util.EnumSet.of(BuildingType.SAWMILL, BuildingType.STONEMASON, BuildingType.TANNERY, BuildingType.SIEGE_YARD, BuildingType.TREASURY, BuildingType.BUILDER_YARD,
                    BuildingType.APIARY, BuildingType.SHEEPFOLD, BuildingType.WEAVERY, BuildingType.POTTERY, BuildingType.CHARCOAL, BuildingType.STABLE, BuildingType.SCHOOL, BuildingType.INFIRMARY);
            for (BuildingType t : BuildingType.values()) if (t != BuildingType.TOWN_HALL && t != BuildingType.WALL && !later.contains(t)) QUEUE.add(t);
            QUEUE.add(BuildingType.HOUSE);
            QUEUE.add(BuildingType.HOUSE);
            server.tickRateManager().requestGameToSprint(200000);
            if (w.settlements.isEmpty()) Runtime.getRuntime().halt(1);
            next(1, 800);
        } else if (phase == 1 && ticks > until) {
            for (Settlement s : w.settlements) {
                check(s.buildings.getFirst().done(), s.culture.id + " town hall built");
                long live = s.citizens.stream().filter(c -> CitizenEntity.isLive(c.id)).count();
                check(live == 4, s.culture.id + " citizens in world " + live);
                s.economy.market.add("log", 600);
                s.economy.market.add("cobblestone", 600);
                s.economy.market.add("bread", 300);
                s.economy.treasury += 3000;
                for (BuildingType t : QUEUE) check(place(level, w, s, t), s.culture.id + " place " + t.id);
            }
            next(2, 40000);
        } else if (phase == 2) {
            long t = level.getDayTime() % 24000;
            boolean all = true;
            for (Settlement s : w.settlements) all &= s.unfinished() == null;
            if (t > 10500 && !all && t < 11000) level.setDayTime(level.getDayTime() - 6000);
            if (all || ticks > until) {
                for (Settlement s : w.settlements) {
                    Building u = s.unfinished();
                    check(u == null, s.culture.id + " all built " + (u == null ? "" : u.type.id + " " + u.progress + "/" + u.total()));
                    for (int i = s.citizens.size(); i < 14; i++) s.addCitizen(level.random);
                    s.assign();
                    for (String g : Goods.ORDER) s.economy.market.export(g, s.economy.market.stock(g));
                    s.economy.market.add("bread", 12);
                    // Ковалю потрібна сировина з першого ж циклу: інакше перевірка залежить від того, хто першим приніс камінь.
                    s.economy.market.add("cobblestone", 6);
                    s.economy.market.add("log", 2);
                }
                level.setDayTime((level.getDayTime() / 24000 + 1) * 24000 + 200);
                next(3, 10500);
            }
        } else if (phase == 3 && ticks > until) {
            for (Settlement s : w.settlements) {
                StringBuilder b = new StringBuilder();
                for (CitizenData c : s.citizens) b.append(c.res.profession.id()).append(':').append((int) c.res.cyclesToday).append(' ');
                log("{} day {} stock {} | {}", s.culture.id, s.economy.day(), s.economy.market.stockCopy(), b);
                for (String p : List.of("farmer", "lumberjack", "miner", "baker", "blacksmith"))
                    if (!p.equals("blacksmith") && !p.equals("lumberjack") || s.culture == Culture.NORD) check(s.citizens.stream().anyMatch(c -> c.res.profession.id().equals(p) && c.res.cyclesToday > 0), s.culture.id + " works: " + p);
            }
            next(4, 8200); // після гулянки в таверні (до 17500)
        } else if (phase == 4 && ticks > until) {
            for (Settlement s : w.settlements) {
                long asleep = s.citizens.stream().filter(c -> CitizenEntity.live(c.id) != null && CitizenEntity.live(c.id).isSleeping()).count();
                long owners = s.citizens.stream().filter(c -> c.home != null && !c.res.profession.id().equals("guard")).count();
                check(asleep >= owners - 2, s.culture.id + " asleep " + asleep + "/" + owners);
                check(Settlement.load(s.save()).save().equals(s.save()), s.culture.id + " save and load are equal");
                s.raid(level);
            }
            next(5, 2400);
        } else if (phase == 5 && ticks > until) {
            for (Settlement s : w.settlements) {
                int left = level.getEntitiesOfClass(BanditEntity.class, new net.minecraft.world.phys.AABB(s.center).inflate(90)).size();
                log("{} after raid: bandits {} citizens {} treasury {}", s.culture.id, left, s.citizens.size(), s.economy.treasury);
                check(s.citizens.size() >= 9, s.culture.id + " survived the raid");
            }
            // Минає ще кілька діб у прискореному режимі.
            next(6, 72000);
        } else if (phase == 6 && ticks > until) {
            for (Settlement s : w.settlements) {
                log("{} day {} stage {} pop {} treasury {} happiness {} stock {}", s.culture.id, s.economy.day(), s.stage, s.citizens.size(), s.economy.treasury, s.economy.happiness, s.economy.market.stockCopy());
                check(s.economy.market.stock("bread") > 0, s.culture.id + " has bread");
                double chopped = s.citizens.stream().filter(c -> c.res.profession.id().equals("lumberjack")).mapToDouble(c -> c.res.cyclesToday).sum();
                check(chopped > 0 || s.economy.full("log") || s.economy.market.stock("log") > 100, s.culture.id + " lumberjacks work or the log store is full");
                log("{} logs {} chopped today {}", s.culture.id, s.economy.market.stock("log"), chopped);
                check(s.economy.treasury >= 0, s.culture.id + " treasury is not negative");
            }
            for (Settlement s : w.settlements) {
                // 0.3: поліпшення ратуші та мур. Матеріал підкладаємо потроху, як привозив би гравець.
                s.economy.treasury += 2000;
                check(s.upgradeNearest(level, s.center, BuildingType.TOWN_HALL) == null, s.culture.id + " town hall upgrade ordered");
                check(Walls.order(level, s) == null, s.culture.id + " wall ordered r" + Walls.current(s).wallRadius);
            }
            level.setDayTime((level.getDayTime() / 24000 + 1) * 24000 + 300);
            next(7, 45000);
        } else if (phase == 7) {
            boolean all = true;
            for (Settlement s : w.settlements) {
                all &= s.unfinished() == null;
                if (ticks % 200 == 0) {
                    if (s.economy.market.stock("log") < 60) s.economy.market.add("log", 60);
                    if (s.economy.market.stock("cobblestone") < 60) s.economy.market.add("cobblestone", 60);
                    if (s.economy.market.stock("bread") < 40) s.economy.market.add("bread", 40);
                }
            }
            long t = level.getDayTime() % 24000;
            if (t > 10500 && !all && t < 11000) level.setDayTime(level.getDayTime() - 6000);
            if (!all && ticks <= until) return;
            next(65, 0);
        } else if (phase == 65) {
            // Навантаження: 200 дружинників стоять строєм біля ратуші норд.
            Settlement s = w.settlements.getFirst();
            for (int i = 0; i < 200; i++) {
                CitizenData c = s.addCitizen(level.random);
                c.res.profession = Goods.PROFESSIONS.get("warrior");
                c.res.employed = true;
                c.armed = true;
                BIG.add(c);
            }
            s.army.set(ua.simolab.aok.world.Army.Mode.HOLD, null, s.buildings.getFirst().entrance().relative(s.buildings.getFirst().front, 20), null);
            next(66, 600);
        } else if (phase == 66 && ticks > until) {
            START = server.getAverageTickTimeNanos();
            next(67, 400);
        } else if (phase == 67 && ticks > until) {
            Settlement s = w.settlements.getFirst();
            long live = BIG.stream().filter(c -> CitizenEntity.isLive(c.id)).count();
            double ms = server.getAverageTickTimeNanos() / 1e6;
            log("army 200: live {} mspt {} (before {})", live, ms, START / 1e6);
            check(live >= 190, "200 warriors spawned: " + live);
            check(ms < 50, "200 warriors keep the server under 50 ms per tick: " + ms);
            for (CitizenData c : BIG) {
                CitizenEntity e = CitizenEntity.live(c.id);
                if (e != null) e.discard();
                s.removeCitizen(c);
            }
            s.army.set(ua.simolab.aok.world.Army.Mode.HOME, null, null, null);
            next(70, 0);
        } else if (phase == 70) {
            // 0.9: усі креслення (культура × тип × рівень × вид) будуються без помилок, мур із головними воротами має пости ззовні.
            int prints = 0;
            String bad = "";
            for (ua.simolab.aok.culture.Culture cu : ua.simolab.aok.culture.Culture.values()) for (BuildingType t : BuildingType.values()) {
                if (t == BuildingType.WALL) continue;
                for (int lv = 1; lv <= 3; lv++) for (int v = 0; v < 4; v++) {
                    try {
                        var bp = ua.simolab.aok.build.Blueprint.of(cu, t, lv, v);
                        if (t.beds > 0 && bp.beds.isEmpty() && t != BuildingType.TOWN_HALL) bad += t.id + " ";
                        prints++;
                    } catch (RuntimeException ex) {
                        bad += cu.id + "/" + t.id + "/" + lv + "/" + v + ":" + ex + " ";
                    }
                }
            }
            check(bad.isEmpty(), "all blueprints build (" + prints + ") " + bad);
            // 0.11: смарагди — без скарбниці вміщається 10, решта обмінюється на монети.
            Settlement g0 = w.settlements.getFirst();
            long coins0 = g0.economy.treasury;
            int em0 = g0.emeralds();
            g0.addEmeralds(g0.emeraldCap() - em0 + 3);
            check(g0.emeralds() == g0.emeraldCap() && g0.economy.treasury == coins0 + 450, "emerald cap " + g0.emeralds() + "/" + g0.emeraldCap() + " overflow to coins " + (g0.economy.treasury - coins0));
            check(g0.spendEmeralds(2) && g0.emeralds() == g0.emeraldCap() - 2, "emeralds can be spent");
            check(ModContent.LEGENDARY.size() == 4 && ModContent.ROYAL_EMERALD.isPresent(), "legendary weapons registered");
            // 0.12: набіг хвилями стартує й показує смугу; мур із одними головними воротами.
            g0.startAssault(level);
            check(g0.assaultActive(), "wave raid started");
            check(Settlement.jobs(g0.buildings.getFirst()) >= 2, "town hall gives several builder jobs");
            // 0.13: пивоварня варить ель, таверна п'є його вранці.
            check(Goods.PROFESSIONS.containsKey("brewer") && Goods.item("ale") == ModContent.ALE.get(), "ale is a real good");
            g0.economy.market.add("ale", 50);
            int ale0 = g0.economy.market.stock("ale");
            ua.simolab.aok.entity.Tavern.morning(g0);
            check(ua.simolab.aok.entity.Tavern.of(g0) == null || g0.economy.market.stock("ale") < ale0, "tavern guests drank ale " + ale0 + " -> " + g0.economy.market.stock("ale"));
            int r0 = 30;
            var cells0 = Walls.cells(r0);
            int[] fl = new int[cells0.size()], tp = new int[cells0.size()];
            var gate = ua.simolab.aok.build.Blueprint.wall(ua.simolab.aok.culture.Culture.NORD, r0, fl, tp, 2);
            check(gate.posts.stream().anyMatch(p -> p.getZ() < -r0), "main gate guards stand outside " + gate.posts.size());
            // 0.4: дружина, здобич, нові жителі.
            for (Settlement s : w.settlements) {
                s.economy.treasury += 500;
                s.economy.market.add("weapon", 2);
                s.economy.market.add("armor", 1);
                for (int i = 0; i < 3; i++) {
                    Component e = s.recruit();
                    if (e != null) log("{} recruit: {}", s.culture.id, e.getString());
                }
                check(s.warriors() == 3, s.culture.id + " recruited " + s.warriors() + " of max " + s.maxWarriors());
                s.economy.happiness = 85;
                s.economy.market.add("bread", 400);
                POP.put(s.id, s.citizens.size());
            }
            Settlement a = w.settlements.get(0), b = w.settlements.get(1);
            long before = a.economy.treasury, theirs = b.economy.treasury;
            a.plunder(level, b);
            check(a.economy.treasury > before && b.economy.treasury < theirs, "plunder moves treasury " + (a.economy.treasury - before));
            for (Settlement s : w.settlements) {
                Building wall = Walls.current(s);
                check(s.buildings.getFirst().level == 2 && s.buildings.getFirst().done(), s.culture.id + " town hall level 2 built");
                // Один будівельник зводить кілька тисяч блоків; у горах це довше, тож вимагаємо щонайменше половину.
                check(wall != null && wall.progress * 2 >= wall.total(), s.culture.id + " wall going up " + (wall == null ? "" : wall.progress + "/" + wall.total()));
                if (wall != null && wall.done()) check(s.guardPosts().size() >= 10, s.culture.id + " guard posts " + s.guardPosts().size());
                log("{} ledger {} comfort {} cap {}", s.culture.id, s.economy.yesterday, s.economy.comfort, s.economy.capFactor);
            }
            // Перевірка лічильника днів: вечір, а потім /time set day.
            for (Settlement s : w.settlements) DAYS.put(s.id, s.economy.day());
            level.setDayTime(level.getDayTime() / 24000 * 24000 + 20000);
            next(8, 40);
        } else if (phase == 8 && ticks > until) {
            level.setDayTime(1000);
            next(9, 40);
        } else if (phase == 9 && ticks > until) {
            for (Settlement s : w.settlements) {
                check(s.citizens.size() > POP.get(s.id) || s.citizens.size() >= Math.min(s.beds(), s.maxPopulation()), s.culture.id + " population grew or beds are full " + POP.get(s.id) + " -> " + s.citizens.size() + " children " + s.citizens.stream().filter(c -> c.child()).count());
                check(s.warriors() == 3 && s.citizens.stream().filter(c -> c.warrior()).allMatch(c -> CitizenEntity.isLive(c.id)), s.culture.id + " warriors alive");
            }
            check(w.settlements.stream().mapToLong(s -> s.citizens.stream().filter(c -> c.child()).count()).sum() > 0, "children were born");
            for (Settlement s : w.settlements) check(s.economy.day() == DAYS.get(s.id) + 1, s.culture.id + " day counted after time set day: " + DAYS.get(s.id) + " -> " + s.economy.day());
            // 0.5: держави. Намічаємо місця й ставимо одну столицю вручну.
            long t0 = System.nanoTime();
            w.states.plan(level);
            log("states planned: {} sites in {} ms, border {}", w.states.sites.size(), (System.nanoTime() - t0) / 1_000_000, level.getWorldBorder().getSize());
            check(w.states.sites.size() >= 12, "state sites planned " + w.states.sites.size());
            States.Site cap = w.states.sites.stream().filter(x -> x.capital).findFirst().orElse(null);
            if (cap != null) {
                for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) level.setChunkForced((cap.pos.getX() >> 4) + x, (cap.pos.getZ() >> 4) + z, true);
                w.states.foundNow(level, w, cap);
                CAPITAL = w.byId(cap.settlement);
            }
            check(CAPITAL != null, "capital founded");
            next(11, 2000);
        } else if (phase == 11 && ticks > until) {
            if (CAPITAL != null) {
                long done = CAPITAL.buildings.stream().filter(Building::done).count();
                log("capital {} buildings {}/{} hall level {} wall {} people {} warriors {}", CAPITAL.name, done, CAPITAL.buildings.size(), CAPITAL.buildings.getFirst().level,
                        Walls.current(CAPITAL) != null, CAPITAL.citizens.size(), CAPITAL.warriors());
                check(done >= 18 && !CAPITAL.instant, "capital built instantly " + done);
                check(CAPITAL.warriors() >= 30, "capital has a retinue " + CAPITAL.warriors());
                // 0.6: дипломатія.
                Settlement a = w.settlements.getFirst();
                var dip = w.diplomacy;
                dip.act(level, w, a, CAPITAL.culture, "gift");
                check(dip.get(a.owner, CAPITAL.culture).attitude == 15, "gift raises mood " + dip.get(a.owner, CAPITAL.culture).attitude);
                dip.act(level, w, a, CAPITAL.culture, "tribute");
                check(dip.status(a.owner, CAPITAL.culture) != ua.simolab.aok.world.Diplomacy.Status.TRIBUTE, "weak realm gets no tribute");
                dip.act(level, w, a, CAPITAL.culture, "war");
                check(dip.status(a.owner, CAPITAL.culture) == ua.simolab.aok.world.Diplomacy.Status.WAR, "war declared");
                check(dip.campaignNow(level, w, a.owner, CAPITAL.culture) == 1, "state campaign launched");
            }
            next(12, 600);
        } else if (phase == 12 && ticks > until) {
            if (CAPITAL != null) {
                Settlement a = w.settlements.getFirst();
                CAPITAL.citizens.stream().filter(d -> d.warrior() && CitizenEntity.live(d.id) != null).limit(12).forEach(d -> log("raider {} at {}", d.res.name, CitizenEntity.live(d.id).blockPosition()));
                long near = CAPITAL.citizens.stream().filter(d -> d.warrior() && CitizenEntity.live(d.id) != null
                        && w.settlements.stream().anyMatch(x -> a.owner.equals(x.owner) && x != CAPITAL && CitizenEntity.live(d.id).blockPosition().distSqr(x.center) < 150 * 150)).count();
                log("campaign: {} raiders near {}, {} warriors left in the capital, {} treasury", near, a.name, CAPITAL.warriors(), a.economy.treasury);
                check(near > 0 || CAPITAL.warriors() < 80, "raiders reached the realm or fell fighting");
                var dip = w.diplomacy;
                dip.get(a.owner, CAPITAL.culture).attitude = 0;
                dip.act(level, w, a, CAPITAL.culture, "peace");
                check(dip.status(a.owner, CAPITAL.culture) == ua.simolab.aok.world.Diplomacy.Status.PEACE, "peace made");
                a.plunder(level, CAPITAL);
                check(a.owner.equals(CAPITAL.owner), "capital captured");
                // 0.9: намісник із трьох кандидатів, кожен зі своїм умінням; провінція платить данину.
                check(CAPITAL.candidates.size() == 3 && CAPITAL.provinceOf != null, "governor candidates offered " + CAPITAL.candidates);
                ua.simolab.aok.world.Governor.appoint(level, CAPITAL, null, null, 1);
                check("npc".equals(CAPITAL.governor) && !CAPITAL.governorPerk.isEmpty(), "governor appointed: " + CAPITAL.governorName + " / " + CAPITAL.governorPerk);
                java.util.Set<String> names = new java.util.HashSet<>();
                for (var c : CAPITAL.citizens) names.add(c.res.name);
                check(names.size() == CAPITAL.citizens.size(), "names unique " + names.size() + "/" + CAPITAL.citizens.size());
                // 0.12: захоплене місто під гербом переможця; столиця держави — велика.
                check(CAPITAL.arms() == a.culture, "captured town flies the winner's arms: " + CAPITAL.arms());
                check(CAPITAL.stage >= 3 && CAPITAL.buildings.size() >= 25, "state capital is large: " + CAPITAL.buildings.size() + " buildings");
            }
            // 0.7: похід.
            Settlement e = w.settlements.get(1);
            e.economy.market.add("bread", 500);
            e.expedition.size = 10;
            Component err = e.expedition.send(level, e);
            long gone = e.citizens.stream().filter(c -> c.away).count();
            check(err == null && gone >= 5, "expedition sent " + gone + (err == null ? "" : " " + err.getString()));
            int before = e.economy.market.stockCopy().values().stream().mapToInt(Integer::intValue).sum();
            e.expedition.returnDay = e.economy.day();
            e.expedition.dayPassed(level, e);
            int after = e.economy.market.stockCopy().values().stream().mapToInt(Integer::intValue).sum();
            check(!e.expedition.active() && e.citizens.stream().noneMatch(c -> c.away) && after > before, "expedition came back with loot " + (after - before));
            // 0.8: корабель на найближчій воді біля котрогось поселення.
            for (Settlement x : w.settlements) {
                if (SHIP != null) break;
                for (BlockPos q : BlockPos.betweenClosed(x.center.offset(-70, -12, -70), x.center.offset(70, 8, 70))) {
                    if (!level.getFluidState(q).is(net.minecraft.tags.FluidTags.WATER) || !level.getBlockState(q.above()).isAir() || !level.getFluidState(q.below()).is(net.minecraft.tags.FluidTags.WATER)) continue;
                    ua.simolab.aok.entity.ShipEntity sh = ModContent.SHIP.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                    sh.setup(x.culture, x.owner);
                    sh.snapTo(q.getX() + 0.5, q.getY() + 0.5, q.getZ() + 0.5, 0, 0);
                    if (!level.noCollision(sh, sh.getBoundingBox())) continue;
                    level.addFreshEntity(sh);
                    SHIP = sh;
                    SHIP_Y = q.getY();
                    for (CitizenData c : x.citizens) {
                        CitizenEntity ce = CitizenEntity.live(c.id);
                        if (ce != null && SHIP.getPassengers().size() < 3) {
                            ce.teleportTo(sh.getX(), sh.getY() + 1, sh.getZ());
                            ce.startRiding(sh);
                        }
                    }
                    break;
                }
            }
            log("ship launched: {}", SHIP == null ? "no water found" : SHIP.culture().id + " at " + SHIP.blockPosition());
            // 0.10: катапульта біля живого воїна — розрахунок збирається сам; зомбі в межах пострілу — знаряддя стріляє.
            for (Settlement x : w.settlements) {
                if (ENGINE != null) break;
                CitizenEntity wr = x.citizens.stream().filter(d -> d.warrior() && !d.away).map(d -> CitizenEntity.live(d.id)).filter(java.util.Objects::nonNull).findFirst().orElse(null);
                if (wr == null || States.CROWN.equals(x.owner)) continue;
                ENGINE = ModContent.CATAPULT.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                ENGINE.setup(x);
                ENGINE.order = ua.simolab.aok.entity.SiegeEntity.Order.HOLD;
                ENGINE.snapTo(wr.getX(), wr.getY(), wr.getZ(), 0, 0);
                level.addFreshEntity(ENGINE);
                var z = net.minecraft.world.entity.EntityType.ZOMBIE.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                BlockPos zp = Settlement.surface(level, wr.blockPosition().offset(24, 0, 0));
                z.snapTo(zp.getX() + 0.5, zp.getY(), zp.getZ() + 0.5, 0, 0);
                z.setPersistenceRequired();
                z.setNoAi(true);
                z.setInvulnerable(true);
                level.addFreshEntity(z);
                log("catapult placed for {} at {}", x.name, ENGINE.blockPosition());
            }
            next(14, 400);
        } else if (phase == 14 && ticks > until) {
            if (SHIP != null) {
                log("ship after 200 ticks: alive {} in water {} y {} (water {}) passengers {}", SHIP.isAlive(), SHIP.isInWater(), SHIP.getY(), SHIP_Y, SHIP.getPassengers().size());
                check(SHIP.isAlive() && Math.abs(SHIP.getY() - SHIP_Y) < 1.5, "ship floats");
                check(SHIP.getPassengers().size() >= 1, "ship carries passengers");
            }
            if (ENGINE != null) {
                log("catapult: crew {} shot {} ticks ago", ENGINE.crew.size(), ENGINE.shotAgo());
                check(ENGINE.crew.size() >= 2, "siege engine gathers a crew " + ENGINE.crew.size());
                check(ENGINE.shotAgo() < 400, "siege engine fires at a monster in range");
            }
            log("RESULT {} failed: {}", FAILED.size(), FAILED);
            phase = 15;
            server.halt(false);
        }
    }

    private static Settlement CAPITAL;
    private static ua.simolab.aok.entity.ShipEntity SHIP;
    private static ua.simolab.aok.entity.SiegeEntity ENGINE;
    private static int SHIP_Y;

    private static void next(int p, int wait) {
        phase = p;
        until = ticks + wait;
        log("phase {} at tick {}", p, ticks);
    }

    private static boolean found(ServerLevel level, WorldState w, Culture c, int x0) {
        for (int r = 0; r < 14; r++) for (int a = 0; a < 8; a++) {
            BlockPos at = new BlockPos(x0 + (int) (Math.cos(a * 0.785) * r * 16), 0, (int) (Math.sin(a * 0.785) * r * 16));
            for (int cx = -2; cx <= 2; cx++) for (int cz = -2; cz <= 2; cz++) level.getChunk((at.getX() >> 4) + cx, (at.getZ() >> 4) + cz);
            BlockPos g = Settlement.surface(level, at).below();
            if (!level.getBlockState(g).is(Blocks.GRASS_BLOCK)) continue;
            if (w.found(level, g, Direction.SOUTH, c, UUIDUtil.createOfflinePlayerUUID("Dev")) == null) return true;
        }
        return false;
    }

    private static boolean place(ServerLevel level, WorldState w, Settlement s, BuildingType t) {
        String why = "";
        for (int r = 18; r < 92; r += 4) for (int a = 0; a < 16; a++) {
            BlockPos g = Settlement.surface(level, s.center.offset((int) (Math.cos(a * 0.3927) * r), 0, (int) (Math.sin(a * 0.3927) * r))).below();
            if (!level.isLoaded(g) || !level.getBlockState(g).is(Blocks.GRASS_BLOCK)) continue;
            Direction look = Direction.getApproximateNearest(g.getX() - s.center.getX(), 0, g.getZ() - s.center.getZ());
            Component e = w.placeBuilding(level, g, look, t, null, true);
            if (e == null) return true;
            why = e.toString();
        }
        log("{} {} no place: {}", s.culture.id, t.id, why);
        return false;
    }

    private ServerScenario() {}
}
