package ua.simolab.aok.world;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.levelgen.Heightmap;
import ua.simolab.aok.AgeOfKingdoms;
import ua.simolab.aok.core.economy.SettlementEconomy;
import ua.simolab.aok.culture.Culture;
import ua.simolab.aok.entity.BanditEntity;
import ua.simolab.aok.entity.CitizenEntity;
import ua.simolab.aok.registry.ModContent;
import ua.simolab.aok.test.SelfTest;

public final class Settlement {
    public static final int MAX_POPULATION = 32;
    public static final int RADIUS = 96;

    public final UUID id;
    public final Culture culture;
    public final BlockPos center;
    public String name;
    public UUID owner;
    public final Set<UUID> members = new HashSet<>();
    public final SettlementEconomy economy;
    public final List<Building> buildings = new ArrayList<>();
    public final List<CitizenData> citizens = new ArrayList<>();
    public int stage = 1;
    private long lastDay = -1;
    private long lastTime = -1;
    /** Свіжі події, про які жителі розмовляють між собою. */
    public final java.util.ArrayDeque<Component> news = new java.util.ArrayDeque<>();
    private int liveTicks;
    private int newcomerDays;
    private int daysSinceRaid;
    private boolean raidToday;
    /** Наказ дружині. */
    public Army army = new Army();
    public Expedition expedition = new Expedition();
    /** Ще два загони з власними полководцями, окремо від дружини, яку веде гравець. */
    public final List<Squad> squads = new ArrayList<>(List.of(new Squad(1), new Squad(2)));

    /** Полководець загону (жива фігура)? */
    public Squad commanderOf(UUID id) {
        for (Squad q : squads) if (id.equals(q.body) && q.commander != null) return q;
        return null;
    }

    public Squad squadOf(UUID id) {
        for (Squad q : squads) if (q.men.contains(id)) return q;
        return null;
    }

    public boolean inSquad(UUID id) {
        for (Squad q : squads) if (q.men.contains(id)) return true;
        return false;
    }
    /** Що зроблено сьогодні: усім поселенням і кожним жителем. Скидається щоранку. */
    public final Map<String, Integer> madeToday = new TreeMap<>();
    /** Хто з шахтарів знайшов смарагд (повідомлення йде з наступним тіком, коли є рівень). */
    private String pendingGem;
    public final Map<UUID, Map<String, Integer>> madeBy = new java.util.HashMap<>();

    public void made(ua.simolab.aok.core.economy.Resident r, String good, int n) {
        if (n <= 0) return;
        // Шахтар зрідка натрапляє на жилу смарагду.
        if ((good.equals("raw_iron") || good.equals("coal")) && java.util.concurrent.ThreadLocalRandom.current().nextDouble() < 0.006 * n) {
            addEmeralds(1);
            pendingGem = r.name;
        }
        madeToday.merge(good, n, Integer::sum);
        for (CitizenData c : citizens) if (c.res == r) {
            madeBy.computeIfAbsent(c.id, k -> new TreeMap<>()).merge(good, n, Integer::sum);
            break;
        }
    }
    /** Столиця держави; поселення держави будується одразу (instant), рівень ратуші до crownPlan. */
    public boolean capital, instant;
    /** Захоплене місто — провінція: щодня платить данину поселенню-переможцю. */
    public UUID provinceOf;
    /** Хто править містом сам: "npc" (шляхетний житель) або UUID гравця; null — править власник. */
    public String governor, governorName;
    /** Накопичені «дні праці» намісника, які він витратить на будівлі, щойно місто завантажиться. */
    public int govDays;
    public String governorPerk = "";
    /** Герб міста: після захоплення — культура нового володаря. */
    public Culture armsCulture;
    /** Версія розміру міст держав (див. States.GROW). */
    public int grown;
    /** Скільки тіків нападники вже утримують ратушу без оборонців (60 с — місто взяте). */
    public int captureHold;
    public long holdTick;
    /** Смуга вгорі екрана для ватажка набігу. */
    private net.minecraft.server.level.ServerBossEvent raidBar;

    /** Набіг хвилями, що триває зараз (не зберігається: після перезаходу починається з нуля). */
    Assault assault;

    /** Почати набіг хвилями (команда для операторів і перевірки). */
    public boolean assaultActive() { return assault != null; }

    public void startAssault(ServerLevel level) {
        if (assault == null) assault = new Assault(level, this);
    }

    public Culture arms() { return armsCulture != null ? armsCulture : culture; }

    /** Держава поповнює гарнізон: кілька нових воїнів, доки не набереться потрібна кількість. */
    public void reinforce(RandomSource r, int target) {
        for (int i = warriors(); i < target; i++) {
            CitizenData c = addCitizen(r);
            c.res.profession = Goods.PROFESSIONS.get("warrior");
            c.res.employed = true;
            c.armed = true;
            c.armored = capital || r.nextBoolean();
            c.xp = capital ? 9 : 4;
        }
    }
    /** Кандидати в намісники: «ім'я|вміння», поки власник не вибрав. */
    public final List<String> candidates = new ArrayList<>();
    public int crownPlan;

    public Settlement(UUID id, Culture culture, BlockPos center, String name, UUID owner) {
        this.id = id;
        this.culture = culture;
        this.center = center.immutable();
        this.name = name;
        this.owner = owner;
        this.economy = new SettlementEconomy(Goods.newMarket(), "bread", "log", Goods.EXPORTS, 500, 10, 10);
        this.economy.onMade = this::made;
        this.economy.hasMarket = false;
        this.economy.simulateWork = false;
        this.economy.foodGoods = Goods.FOOD;
    }

    public void news(Component c) {
        news.addFirst(c);
        while (news.size() > 6) news.removeLast();
    }

    /** Стартові запаси та перші чотири жителі. */
    void start(RandomSource random) {
        // Невеликий запас з дому: хліб на кілька днів і трохи матеріалу. Далі все добувають самі.
        economy.market.add("bread", 16);
        economy.market.add("log", 32);
        economy.market.add("cobblestone", 16);
        for (int i = 0; i < 4; i++) addCitizen(random);
        assign();
    }

    private static final String[] EN_BY = {"Смит", "Миллер", "Купер", "Тейлор", "Флетчер", "Тёрнер", "Бейкер", "Тэтчер", "Карвер", "Фишер", "Вуд", "Хилл", "Брук",
            "Шеппард", "Мейсон", "Картер", "Райт", "Уокер", "Кук", "Чендлер", "Пайпер", "Хантер", "Ферриер", "Тэннер", "Бауэр", "Ли", "Грин", "Блэквуд", "Эшфорд", "Торнтон"};
    private static final String[] RO_BY = {"Максим", "Руф", "Север", "Галл", "Феликс", "Луп", "Сабин", "Красс", "Цинна", "Бальб", "Варрон", "Лентул", "Мурена", "Нерва",
            "Приск", "Агрикола", "Сципион", "Метелл", "Брут", "Катон", "Цицерон", "Фронтон", "Сенека", "Лонгин", "Паулин", "Корвин", "Флакк", "Регул", "Гемин", "Вер"};
    private static final String[] JA_BY = {"Ямада", "Танака", "Сато", "Кобаяси", "Мацумото", "Иноуэ", "Кимура", "Симидзу", "Хаяси", "Мурата", "Фудзита", "Икэда", "Ногути",
            "Сакаи", "Огава", "Такэда", "Уэсуги", "Ода", "Датэ", "Ходзё", "Мори", "Сайто", "Маэда", "Имагава", "Сумитомо", "Акэти", "Кикути", "Асано", "Хонда", "Ии"};
    private static final String[] NORD_NICK = {"Сильный", "Рыжий", "Смелый", "Тихий", "Высокий", "Мудрый", "Быстрый", "Железнобокий", "Белый", "Чёрный",
            "Медвежья Лапа", "Ворон", "Скальд", "Кузнец", "Морской", "Одноглазый", "Весёлый", "Седой", "Волчий", "Громкий"};

    /** Повне ім'я одразу й без повторів: ім'я + по батькові / прізвище / родове ім'я за звичаєм культури. */
    public String uniqueName(RandomSource random, boolean female) {
        java.util.Set<String> taken = new HashSet<>();
        for (CitizenData o : citizens) taken.add(o.res.name);
        String n = "";
        for (int i = 0; i < 40; i++) {
            String first = culture.randomName(random, female);
            n = switch (culture) {
                case NORD -> {
                    String father = culture.randomName(random, false);
                    // Чоловіки — «син Гуннара», жінки — «дочка»; інколи прізвисько замість цього.
                    if (!female && random.nextInt(4) == 0) yield first + " " + NORD_NICK[random.nextInt(NORD_NICK.length)];
                    yield first + " " + father + (female ? "сдоттир" : "сон");
                }
                case ENGLISH -> first + " " + EN_BY[random.nextInt(EN_BY.length)];
                case ROMAN -> first + " " + RO_BY[random.nextInt(RO_BY.length)];
                case JAPANESE -> JA_BY[random.nextInt(JA_BY.length)] + " " + first;
            };
            if (!taken.contains(n)) break;
        }
        return n;
    }

    public CitizenData addCitizen(RandomSource random) {
        int skin = random.nextInt(4);
        boolean female = skin == 3 || skin == 2;
        if (culture == Culture.ENGLISH) female = skin >= 2;
        CitizenData c = new CitizenData(UUID.randomUUID(), uniqueName(random, female), skin, Goods.PROFESSIONS.get(Goods.NONE), 20);
        citizens.add(c);
        economy.residents.add(c.res);
        return c;
    }

    /** Гість на ринку купує 1–3 товари, яких у поселенні вдосталь. */
    public void sellToVisitor(ServerLevel level, RandomSource r) {
        List<String> surplus = new ArrayList<>();
        for (String g : Goods.ORDER) if (economy.market.stock(g) > Math.max(6, economy.market.targetStock(g))) surplus.add(g);
        if (surplus.isEmpty()) return;
        long sum = 0;
        for (int i = 0; i < 1 + r.nextInt(3); i++) {
            String g = surplus.get(r.nextInt(surplus.size()));
            int n = Math.min(economy.market.stock(g) - economy.market.targetStock(g), 2 + r.nextInt(10));
            if (n <= 0) continue;
            economy.market.take(g, n);
            sum += (long) n * economy.market.price(g);
        }
        if (sum > 0) {
            economy.earn("market", sum);
            economy.tradeBalance += sum;
            // Багатий купець за велику покупку інколи платить смарагдом.
            if (sum >= 120 && r.nextInt(12) == 0) {
                addEmeralds(1);
                tell(level, msg("gem_trade", name));
            }
        }
    }

    private int visitorIn = 600;

    /** Удень з воріт приходять покупці на ринок, частіше в більшому й щасливішому поселенні. */
    private void visitors(ServerLevel level) {
        if (--visitorIn > 0) return;
        visitorIn = Math.max(300, 1600 - stage * 300 - (int) economy.happiness * 4);
        long tod = Math.floorMod(level.getDayTime(), 24000L);
        if (tod > 10000 || States.CROWN.equals(owner)) return;
        Building market = buildings.stream().filter(b -> b.type == BuildingType.MARKET && b.done()).findFirst().orElse(null);
        if (market == null) return;
        Building hall = buildings.getFirst(), wall = Walls.current(this);
        int r = wall != null && wall.done() ? wall.wallRadius + 4 : 44;
        BlockPos gate = surface(level, hall.center().relative(hall.front, r));
        if (!level.isLoaded(gate)) return;
        Culture[] all = Culture.values();
        Culture from = all[level.random.nextInt(all.length)];
        var v = ModContent.VISITOR.get().create(level, net.minecraft.world.entity.EntitySpawnReason.EVENT);
        if (v == null) return;
        v.setup(this, gate, surface(level, market.entrance()), from.id + "/civil_" + level.random.nextInt(4));
        v.snapTo(gate.getX() + 0.5, gate.getY(), gate.getZ() + 0.5, 0, 0);
        level.addFreshEntity(v);
    }

    /** Державне поселення з'являється готовим: кілька тисяч блоків за тік, потім поліпшена ратуша й мур. */
    private void buildInstantly(ServerLevel level) {
        int budget = 4000;
        for (Building b : buildings) {
            while (!b.done() && budget-- > 0) b.buildNext(level);
            if (b.done() && !builtOnce.contains(b.id)) {
                builtOnce.add(b.id);
                finished(level, b);
            }
            if (budget <= 0) return;
        }
        Building hall = buildings.getFirst();
        if (hall.level < crownPlan) {
            hall.upgrade();
            hall.prepareGround(level, List.copyOf(buildings));
            return;
        }
        if (stage >= 3 && Walls.current(this) == null) {
            economy.treasury += 2000;
            Walls.order(level, this);
            return;
        }
        // Столиця й міста ростуть угору: двори й майстерні одразу поліпшені, щоб столиця явно відрізнялась від сіл.
        int target = capital ? BuildingType.MAX_LEVEL : stage >= 2 ? 2 : 1;
        for (Building b : buildings) {
            if (!b.type.upgradable() || b.type == BuildingType.TOWN_HALL || b.level >= target) continue;
            if (!capital && Math.floorMod(b.id.hashCode(), 2) == 0) continue;
            b.upgrade();
            b.prepareGround(level, List.copyOf(buildings));
            return;
        }
        instant = false;
        builtOnce.clear();
    }

    private final Set<UUID> builtOnce = new HashSet<>();

    /** Повідомлення для гравця за ключем msg.*. */
    public static net.minecraft.network.chat.MutableComponent text(String key, Object... args) { return msg(key, args); }

    /** Скільки людей може жити: росте зі ступенем поселення. */
    public int maxPopulation() { return 24 * stage; }

    /** Скільки дружинників тренується у світі, коли дружина вдома. */
    public static final int GARRISON_OUT = 12;
    public static final int ARMY_CAP = 200;

    public int civilians() { return (int) citizens.stream().filter(c -> !c.warrior()).count(); }

    private java.util.Map<UUID, Integer> armyIndex = java.util.Map.of();
    private long armyIndexAt = -1;

    /** Місце бійця в строю. Рахується раз на секунду для всієї дружини, а не кожним бійцем щотіку. */
    public int armyIndex(UUID id, long now) {
        if (now - armyIndexAt > 20 || armyIndexAt < 0) {
            java.util.Map<UUID, Integer> m = new java.util.HashMap<>();
            citizens.stream().filter(CitizenData::warrior).map(c -> c.id).sorted().forEach(u -> m.put(u, m.size()));
            armyIndex = m;
            armyIndexAt = now;
        }
        return armyIndex.getOrDefault(id, 0);
    }

    public int warriors() { return (int) citizens.stream().filter(CitizenData::warrior).count(); }

    /** Шість дружинників на кожну казарму (і більше з її рівнем). */
    /** Казарма вміщує 10 бійців на рівень (до 30), уся дружина до 200. */
    public int maxWarriors() { return Math.min(ARMY_CAP, buildings.stream().filter(b -> b.type == BuildingType.BARRACKS && b.done()).mapToInt(b -> 10 * b.level).sum()); }

    /** Бере вільного дорослого в дружину. Зброя й обладунок зі складу, якщо є. @return помилка або null */
    public Component recruit() {
        if (warriors() >= maxWarriors()) return msg("army_full", maxWarriors());
        CitizenData pick = null;
        for (CitizenData c : citizens) if (!c.child() && !c.warrior() && !c.away && c.job == null) { pick = c; break; }
        if (pick == null) for (CitizenData c : citizens) {
            if (c.child() || c.warrior() || c.away) continue;
            String p = c.res.profession.id();
            // Будівельника, фермера й пекаря не забираємо, поки є інші.
            if (!p.equals("builder") && !p.equals("farmer") && !p.equals("baker") && !p.equals("guard")) { pick = c; break; }
        }
        if (pick == null) return msg("no_recruits");
        if (!economy.spend("army", 25)) return msg("no_money", 25);
        setJob(pick, null);
        pick.res.profession = Goods.PROFESSIONS.get("warrior");
        pick.res.employed = true;
        pick.armed = economy.market.take("weapon", 1);
        pick.armored = economy.market.take("armor", 1);
        Building barracks = buildings.stream().filter(b -> b.type == BuildingType.BARRACKS && b.done()).findFirst().orElse(null);
        if (barracks != null) pick.home = null;
        assign();
        CitizenEntity e = CitizenEntity.live(pick.id);
        if (e != null) e.bind(this, pick);
        return null;
    }

    public Component dismiss() {
        for (int i = citizens.size() - 1; i >= 0; i--) {
            CitizenData c = citizens.get(i);
            if (!c.warrior()) continue;
            c.res.profession = Goods.PROFESSIONS.get(Goods.NONE);
            c.res.employed = false;
            if (c.armed) economy.market.add("weapon", 1);
            if (c.armored) economy.market.add("armor", 1);
            c.armed = c.armored = false;
            assign();
            CitizenEntity e = CitizenEntity.live(c.id);
            if (e != null) e.bind(this, c);
            return null;
        }
        return msg("no_army");
    }

    /** Дружина дійшла до ратуші ворога й там нікому боронити: частина казни переходить переможцю. */
    public void plunder(ServerLevel level, Settlement enemy) {
        long take = enemy.economy.treasury * 3 / 10;
        enemy.economy.spend("plunder", take);
        economy.earn("plunder", take);
        int gems = enemy.emeralds() * 3 / 10;
        if (gems > 0 && enemy.spendEmeralds(gems)) {
            addEmeralds(gems);
            tell(level, msg("gems_plundered", gems, enemy.name));
        }
        enemy.economy.happiness = Math.max(0, enemy.economy.happiness - 15);
        tell(level, msg("plundered", name, enemy.name, take));
        enemy.tell(level, msg("was_plundered", enemy.name, name, take));
        news(Component.translatable("talk.age_of_kingdoms.victory", enemy.name));
        enemy.news(Component.translatable("talk.age_of_kingdoms.plundered", name));
        for (CitizenData c : citizens) if (c.warrior()) c.xp += 2;
        army.set(army.player != null ? Army.Mode.FOLLOW : Army.Mode.HOME, null, null, null);
        // Поселення держави без оборонців переходить до переможця.
        if (States.CROWN.equals(enemy.owner)) WorldState.get(level.getServer()).states.captured(level, enemy, this);
    }

    public void removeCitizen(CitizenData c) {
        citizens.remove(c);
        for (Squad q : squads) q.men.remove(c.id);
        economy.residents.remove(c.res);
        assign();
    }

    public CitizenData citizen(UUID cid) {
        for (CitizenData c : citizens) if (c.id.equals(cid)) return c;
        return null;
    }

    public Building building(UUID bid) {
        if (bid != null) for (Building b : buildings) if (b.id.equals(bid)) return b;
        return null;
    }

    public Building unfinished() {
        for (Building b : buildings) if (!b.done()) return b;
        return null;
    }

    /**
     * Будова для цього будівельника: кожен бере свою, щоб двоє не товклися на одній.
     * Підсобники (без роботи) допомагають на будові того будівельника, що має найменше рук.
     */
    public Building unfinishedFor(CitizenData who) {
        List<Building> open = new ArrayList<>();
        for (Building b : buildings) if (!b.done() && !(b.type == BuildingType.TOWN_HALL && b.level == 1)) open.add(b);
        if (open.isEmpty()) return null;
        List<CitizenData> crew = new ArrayList<>();
        for (CitizenData c : citizens) if (c.job != null && c.res.profession.id().equals("builder") && !c.warrior() && !c.child()) crew.add(c);
        int i = crew.indexOf(who);
        if (i < 0) i = Math.floorMod(who.id.hashCode(), Math.max(1, crew.size()));
        // Мур — одна велика будова: кожна інша будова має свого майстра, а всі решта йдуть на мур.
        Building wall = null;
        List<Building> others = new ArrayList<>();
        for (Building b : open) if (b.type == BuildingType.WALL) wall = b; else others.add(b);
        if (wall == null) return open.get(i % open.size());
        // Половина будівельників на мурі, решта — на інших будовах (один майстер спершу добудовує інше).
        int onWall = crew.size() / 2;
        if (i < onWall || others.isEmpty()) return wall;
        return others.get((i - onWall) % others.size());
    }

    public int count(BuildingType t) { return (int) buildings.stream().filter(b -> b.type == t && b.done()).count(); }

    public int beds() { return buildings.stream().filter(b -> b.done() || b.type == BuildingType.TOWN_HALL).mapToInt(Settlement::beds).sum(); }

    /** Ліжка рахуються з креслення: прибудови поліпшених будинків додають місця. */
    private static int beds(Building b) {
        if (b.type == BuildingType.TOWN_HALL || b.type == BuildingType.HOUSE || b.type == BuildingType.BARRACKS || b.type == BuildingType.TAVERN) return b.print().beds.size();
        return b.type.beds;
    }

    /** Робочі місця ростуть із рівнем будівлі. */
    /** Кожен рівень будівлі — повний набір робочих місць; у ратуші будівельників стає більше з ростом міста. */
    public static int jobs(Building b) {
        if (b.type.jobs == 0) return 0;
        if (b.type == BuildingType.TOWN_HALL) return 1 + b.level;
        return b.type.jobs * b.level;
    }

    /** Найвищий рівень будівлі цього типу, щоб показати в меню. */
    public int level(BuildingType t) { return buildings.stream().filter(b -> b.type == t && b.done()).mapToInt(b -> b.level).max().orElse(0); }

    /** Вплив будівель: склади, комора, затишок. Перераховується після кожної будови й щоранку. */
    public void effects() {
        int wells = 0;
        double comfort = 0, cap = 1 + 0.25 * (buildings.getFirst().level - 1), food = 0;
        for (Building b : buildings) {
            if (!b.done()) continue;
            switch (b.type) {
                case WELL -> wells++;
                case TAVERN -> comfort += 4 + 2 * b.level;
                case TEMPLE -> comfort += 5 + 3 * b.level;
                case SCHOOL -> comfort += 2 + 2 * b.level;
                case INFIRMARY -> comfort += 2 + b.level;
                case WEAVERY, POTTERY -> comfort += 1 + b.level;
                case BATHHOUSE -> comfort += 3 + 2 * b.level;
                case WAREHOUSE -> cap += 0.5 * b.level;
                case GRANARY -> food += 0.5 * b.level;
                default -> {}
            }
        }
        economy.comfort = Math.min(25, comfort + 3 * Math.min(2, wells));
        economy.capFactor = cap;
        economy.foodCapFactor = cap + food;
    }

    public int openWorks() {
        int n = 0;
        for (Building b : buildings) if (!b.done() && b.type != BuildingType.WALL) n++;
        return n;
    }

    /** Поліпшує найближчу до гравця готову будівлю цього типу. @return помилка або null */
    public Component upgradeNearest(ServerLevel level, BlockPos near, BuildingType t) {
        if (!t.upgradable()) return msg("no_upgrade");
        // Кілька будов одночасно: кожен будівельник іде на свою. Межа — щоб не розпорошуватись.
        if (openWorks() >= 6) return msg("busy");
        Building best = null;
        for (Building b : buildings) if (b.type == t && b.done() && b.level < BuildingType.MAX_LEVEL && (best == null || b.center().distSqr(near) < best.center().distSqr(near))) best = b;
        if (best == null) return msg("no_upgrade");
        if (best.level + 1 > stage + 1) return msg("upgrade_stage");
        if (!economy.spend("upgrade", t.coins(best.level + 1))) return msg("no_money", t.coins(best.level + 1));
        best.upgrade();
        best.prepareGround(level, List.copyOf(buildings));
        tell(level, msg("upgrading", t.title(), best.level));
        return null;
    }

    /** Поліпшити саме цю будівлю (а не найближчу такого типу). */
    public Component upgrade(ServerLevel level, Building best) {
        if (!best.type.upgradable() || !best.done() || best.level >= BuildingType.MAX_LEVEL) return msg("no_upgrade");
        if (openWorks() >= 6) return msg("busy");
        if (best.type != BuildingType.TOWN_HALL && best.level + 1 > stage + 1) return msg("upgrade_stage");
        if (!economy.spend("upgrade", best.type.coins(best.level + 1))) return msg("no_money", best.type.coins(best.level + 1));
        best.upgrade();
        best.prepareGround(level, List.copyOf(buildings));
        tell(level, msg("upgrading", best.type.title(), best.level));
        return null;
    }

    /** Що гравець переносить: тип і рівень. Наступна така будівля ставиться безкоштовно й одразу цього рівня. */
    public BuildingType moving;
    public int movingLevel;

    /** Знести (move = перенести): половина матеріалу вертається на склад, жителі звільняються. */
    public Component demolish(ServerLevel level, Building b, boolean move) {
        if (b == buildings.getFirst() || b.type == BuildingType.WALL) return msg("no_demolish");
        int blocks = b.demolish(level);
        if (!move) {
            economy.market.add("log", b.type.logs * b.level / 2);
            economy.market.add("cobblestone", b.type.cobble * b.level / 2);
        }
        buildings.remove(b);
        for (CitizenData c : citizens) {
            if (b.id.equals(c.job)) setJob(c, null);
            if (b.id.equals(c.home)) c.home = null;
        }
        if (move) {
            moving = b.type;
            movingLevel = b.level;
        }
        effects();
        assign();
        return msg(move ? "moving" : "demolished", b.type.title(), blocks);
    }

    /** Де мають стояти вартові: біля ратуші, біля головних воріт, на баштах. Головні ворота першими. */
    public List<BlockPos> guardPosts() {
        List<BlockPos> out = new ArrayList<>();
        Building hall = buildings.getFirst();
        if (hall.done()) out.addAll(hall.toWorld(hall.print().posts));
        // Скарбницю стережуть одразу після ратуші.
        for (Building b : buildings) if (b.type == BuildingType.TREASURY && b.done()) out.addAll(b.toWorld(b.print().posts));
        Building wall = Walls.current(this);
        if (wall != null && wall.done()) {
            List<BlockPos> w = new ArrayList<>(wall.toWorld(wall.print().posts));
            BlockPos main = hall.center().relative(hall.front, wall.wallRadius);
            w.sort(java.util.Comparator.comparingDouble(p -> p.distSqr(main)));
            out.addAll(w);
        }
        for (Building b : buildings) if (b.type == BuildingType.WATCHTOWER && b.done()) out.addAll(b.toWorld(b.print().posts));
        // Кожен вартовий має свою ділянку: склади й ринок, потім житлові квартали, потім чотири сторони світу.
        for (Building b : buildings) if (b.done() && (b.type == BuildingType.WAREHOUSE || b.type == BuildingType.GRANARY || b.type == BuildingType.MARKET)) out.add(b.entrance().relative(b.front, 2));
        for (Building b : buildings) if (b.done() && b.type == BuildingType.HOUSE && Math.floorMod(b.id.hashCode(), 3) == 0) out.add(b.entrance().relative(b.front, 3));
        if (wall == null || !wall.done()) for (Direction d : Direction.Plane.HORIZONTAL) out.add(hall.center().relative(d, 30));
        return out;
    }

    private long workers(Building b) { return citizens.stream().filter(c -> b.id.equals(c.job)).count(); }

    /** Роздає вільні ліжка та роботу. Перший завжди будівельник, далі їжа, потім решта. */
    public void assign() {
        for (CitizenData c : citizens) {
            if (building(c.home) == null) c.home = null;
            if (building(c.job) == null && !c.warrior() && !c.child()) setJob(c, null);
            // Дружина живе в казармах окремо від мирних і ліжок у домах не займає.
            if (c.warrior()) {
                c.home = null;
                continue;
            }
            if (c.home == null) for (Building b : buildings) {
                if ((b.done() || b.type == BuildingType.TOWN_HALL) && citizens.stream().filter(o -> b.id.equals(o.home)).count() < beds(b)) {
                    c.home = b.id;
                    break;
                }
            }
        }
        BuildingType[] order = {BuildingType.TOWN_HALL, BuildingType.FARM, BuildingType.BUILDER_YARD, BuildingType.SAWMILL, BuildingType.STONEMASON, BuildingType.TANNERY, BuildingType.BAKERY, BuildingType.LUMBER_CAMP, BuildingType.MARKET,
                BuildingType.MINE, BuildingType.SMITHY, BuildingType.HUNTER_LODGE, BuildingType.FISHERY, BuildingType.BARRACKS, BuildingType.WATCHTOWER,
                BuildingType.TAVERN, BuildingType.TEMPLE, BuildingType.SHIPYARD};
        for (int round = 0; round < 5; round++) for (BuildingType t : order) for (Building b : buildings) {
            if (b.type != t || !(b.done() || t == BuildingType.TOWN_HALL) || workers(b) >= Math.min(jobs(b), round + 1)) continue;
            for (CitizenData c : citizens) if (c.job == null && !c.warrior() && !c.child() && !c.away) {
                setJob(c, b);
                break;
            }
        }
        economy.hasMarket = buildings.stream().anyMatch(b -> b.type == BuildingType.MARKET && b.done());
    }

    public void setJob(CitizenData c, Building b) {
        c.job = b == null ? null : b.id;
        c.res.employed = b != null;
        c.res.profession = Goods.PROFESSIONS.get(b == null ? Goods.NONE : b.type.profession);
    }

    /** Наступна професія, для якої є вільне місце. */
    public void cycleJob(CitizenData c) {
        if (c.child()) return;
        List<Building> free = new ArrayList<>();
        for (Building b : buildings) if (b.type.jobs > 0 && (b.done() || b.type == BuildingType.TOWN_HALL) && (b.id.equals(c.job) || workers(b) < jobs(b))) free.add(b);
        int at = -1;
        for (int i = 0; i < free.size(); i++) if (free.get(i).id.equals(c.job)) at = i;
        setJob(c, at + 1 < free.size() ? free.get(at + 1) : null);
        economy.hasMarket = buildings.stream().anyMatch(b -> b.type == BuildingType.MARKET && b.done());
    }

    /** Господар чи його люди, без поблажки для операторів: чуже меню не відкривається нікому. */
    public boolean isMember(net.minecraft.world.entity.player.Player p) { return p.getUUID().equals(owner) || members.contains(p.getUUID()); }

    public boolean mayManage(ServerPlayer p) { return p.getUUID().equals(owner) || members.contains(p.getUUID()) || p.hasPermissions(2); }

    public boolean isLive(ServerLevel level) {
        if (!level.isLoaded(center)) return false;
        if (SelfTest.MODE.equals("server")) return true;
        for (ServerPlayer p : level.players()) if (p.blockPosition().closerThan(center, RADIUS + 32)) return true;
        return false;
    }

    public void tell(ServerLevel level, Component message) {
        for (ServerPlayer p : level.getServer().getPlayerList().getPlayers())
            if (p.getUUID().equals(owner) || members.contains(p.getUUID())) p.sendSystemMessage(message);
    }

    static net.minecraft.network.chat.MutableComponent msg(String key, Object... args) { return Component.translatable("msg." + AgeOfKingdoms.ID + "." + key, args); }

    /** @return true, якщо стан змінився і його треба зберегти */
    /** Світ зі старої версії: жителі дістають нові повні імена російською (одноразово). */
    private boolean rename;

    boolean tick(ServerLevel level) {
        if (rename) {
            rename = false;
            for (CitizenData c : citizens) c.res.name = "";
            for (CitizenData c : citizens) c.res.name = uniqueName(level.random, culture == Culture.ENGLISH ? c.skin >= 2 : c.skin == 3 || c.skin == 2);
            for (CitizenData c : citizens) {
                CitizenEntity e = CitizenEntity.live(c.id);
                if (e != null) e.bind(this, c);
            }
        }
        long time = level.getDayTime();
        long day = Math.floorDiv(time, 24000L);
        boolean live = isLive(level);
        boolean dirty = false;
        if (live) liveTicks++;
        if (lastDay < 0) lastDay = day;
        if (lastTime < 0) lastTime = time;
        // Новий ранок: годинник перейшов на наступну добу, гравці проспали ніч
        // або хтось перевів час назад на ранок (/time set day).
        int days = 0;
        if (day > lastDay) days = (int) Math.min(30, day - lastDay);
        else if (time < lastTime - 1000 && Math.floorMod(time, 24000L) < 3000) days = 1;
        lastDay = day;
        lastTime = time;
        if (days > 0) {
            double offline = Mth.clamp(1 - liveTicks / 20000.0, 0, 1);
            for (int i = 0; i < days; i++) newDay(level, i == 0 ? offline : 1);
            liveTicks = 0;
            dirty = true;
        }
        if (!live) return dirty;

        if (instant) buildInstantly(level);
        if (live) visitors(level);
        if (live && liveTicks % 100 == 0) Stores.sync(level, this);
        if (live && liveTicks % 1200 == 600) Roads.light(level, this, territory());
        if (live && liveTicks % 20 == 7) keepMonstersOut(level);
        if (live) Governor.tick(level, this, liveTicks);
        if (live) ua.simolab.aok.entity.Tavern.music(level, this);
        // Лікарня: поранені городяни й воїни в місті потроху одужують.
        if (live && liveTicks % 100 == 30 && count(BuildingType.INFIRMARY) > 0) for (CitizenData d : citizens) {
            CitizenEntity e = CitizenEntity.live(d.id);
            if (e != null && e.getHealth() < e.getMaxHealth() && e.blockPosition().closerThan(center, territory() + 10)) e.heal(2);
        }
        if (pendingGem != null) {
            tell(level, msg("gem_found", pendingGem, name).withStyle(net.minecraft.ChatFormatting.GREEN));
            news(msg("gem_found", pendingGem, name));
            pendingGem = null;
        }
        if (level.getGameTime() % 40 == 0) raidReport(level);
        // Ратуша зводиться сама: засновники прийшли з готовим планом.
        Building hall = buildings.getFirst();
        if (!hall.done() && hall.level == 1) {
            for (int i = 0; i < 4 && !hall.done(); i++) hall.buildNext(level);
            if (hall.done()) finished(level, hall);
            dirty = true;
        }
        long t = time % 24000;
        if (t > 13500 && t < 14500 && raidToday && live) {
            raidToday = false;
            // Набіг хвилями лише туди, де є гравець, щоб бачив і боронився; інакше — звичайна банда.
            if (assault == null && level.getNearestPlayer(center.getX(), center.getY(), center.getZ(), 160, false) != null) assault = new Assault(level, this);
            else raid(level);
        }
        if (assault != null && assault.tick(level, this)) assault = null;
        if (level.getGameTime() % 40 == 0) {
            // Дружина вдома здебільшого сидить у казармі: у світі лише загін на тренуванні, а вночі ніхто.
            // Так 200 бійців не навантажують сервер, поки не потрібні.
            long tod = Math.floorMod(level.getDayTime(), 24000L);
            boolean home = army.mode == Army.Mode.HOME, night = tod >= 13500 && tod < 23300;
            int spawned = 0, squad = 0;
            for (CitizenData c : citizens) {
                if (c.warrior() && home) {
                    boolean out = !night && squad++ < GARRISON_OUT;
                    CitizenEntity e = CitizenEntity.live(c.id);
                    if (!out) {
                        if (e != null) e.discard();
                        continue;
                    }
                }
                if (c.away) continue;
                // Похід держави виводить вояків біля цілі сам; решта лишається в казармах, а не йде пішки через пів карти.
                if (c.warrior() && army.mode == Army.Mode.RAID && States.CROWN.equals(owner) && !CitizenEntity.isLive(c.id)) continue;
                if (c.respawnDelay > 0) c.respawnDelay--;
                else if (!CitizenEntity.isLive(c.id) && spawned < 24) {
                    spawn(level, c);
                    spawned++;
                }
            }
            dirty = true;
        }
        return dirty;
    }

    private void spawn(ServerLevel level, CitizenData c) {
        BlockPos at = c.last;
        if (at == null || !at.closerThan(center, RADIUS + 40) || !level.isLoaded(at) || !free(level, at)) at = surface(level, buildings.getFirst().entrance());
        // Дружина, що йде за гравцем, з'являється біля нього, а не вдома.
        if (c.warrior() && army.mode == Army.Mode.FOLLOW && army.player != null) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(army.player);
            if (p != null && p.level() == level) at = surface(level, p.blockPosition().offset(level.random.nextInt(7) - 3, 0, level.random.nextInt(7) - 3));
        }
        if (!level.isLoaded(at)) return;
        CitizenEntity e = new CitizenEntity(ModContent.CITIZEN.get(), level);
        e.bind(this, c);
        e.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.random.nextFloat() * 360, 0);
        level.addFreshEntity(e);
    }

    private static boolean free(ServerLevel level, BlockPos p) {
        return level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
                && !level.getBlockState(p.below()).getCollisionShape(level, p.below()).isEmpty();
    }

    public static BlockPos surface(ServerLevel level, BlockPos p) { return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p); }

    public void finished(ServerLevel level, Building b) {
        if (b.type == BuildingType.WALL) Walls.finished(level, this, b);
        effects();
        assign();
        tell(level, msg("finished", b.type.title()));
        news(Component.translatable("talk.age_of_kingdoms.built", b.type.title()));
        if (b.type != BuildingType.TOWN_HALL && b.type != BuildingType.WALL && b.level == 1) Roads.pave(level, this, b);
        level.playSound(null, b.center(), SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 0.8f, 1f);
    }

    /** Скільки королівських смарагдів поміщається: без скарбниці 10, з нею — 50 на рівень. */
    public int emeraldCap() {
        int cap = 10;
        for (Building b : buildings) if (b.type == BuildingType.TREASURY && b.done()) cap += 50 * b.level;
        return cap;
    }

    public int emeralds() { return economy.market.stock("treasure"); }

    /** Додає смарагди; те, що не вміщається, обмінюється на монети. @return скільки лягло в скарбницю */
    public int addEmeralds(int n) {
        if (n <= 0) return 0;
        int fit = Math.max(0, Math.min(n, emeraldCap() - emeralds()));
        economy.market.add("treasure", fit);
        if (n > fit) economy.earn("treasure", (long) (n - fit) * 150);
        return fit;
    }

    public boolean spendEmeralds(int n) {
        if (emeralds() < n) return false;
        economy.market.take("treasure", n);
        return true;
    }

    /** Ватажку набігу щодві секунди: куди, скільки лишилось, скільки ворогів боронить і скільки своїх при ньому. */
    private void raidReport(ServerLevel level) {
        Settlement enemy = army.mode == Army.Mode.RAID ? WorldState.get(level.getServer()).byId(army.target) : null;
        ServerPlayer p = army.player == null ? null : level.getServer().getPlayerList().getPlayer(army.player);
        if (enemy == null || p == null) {
            if (raidBar != null) {
                raidBar.removeAllPlayers();
                raidBar = null;
            }
            return;
        }
        BlockPos hall = enemy.buildings.getFirst().entrance();
        int dist = (int) Math.sqrt(p.blockPosition().distSqr(hall));
        var box = new net.minecraft.world.phys.AABB(hall).inflate(48, 16, 48);
        int foes = level.getEntitiesOfClass(CitizenEntity.class, box, o -> o.settlement == enemy && o.isGuard() && o.isAlive()).size();
        int mine = level.getEntitiesOfClass(CitizenEntity.class, p.getBoundingBox().inflate(48), o -> o.settlement == this && o.isWarrior()).size();
        if (raidBar == null) raidBar = new net.minecraft.server.level.ServerBossEvent(Component.empty(), net.minecraft.world.BossEvent.BossBarColor.RED, net.minecraft.world.BossEvent.BossBarOverlay.NOTCHED_10);
        if (!raidBar.getPlayers().contains(p)) raidBar.addPlayer(p);
        int total = Math.max(1, enemy.warriors() + foes);
        if (dist > 60) {
            raidBar.setName(msg("raid_march", enemy.name, dist, enemy.warriors(), mine));
            raidBar.setColor(net.minecraft.world.BossEvent.BossBarColor.YELLOW);
            raidBar.setProgress(1f);
        } else if (foes > 0) {
            raidBar.setName(msg("raid_assault", enemy.name, dist, foes, mine));
            raidBar.setColor(net.minecraft.world.BossEvent.BossBarColor.RED);
            raidBar.setProgress(Math.min(1f, foes / (float) total));
        } else {
            raidBar.setName(msg("raid_hold", enemy.name, enemy.captureHold * 100 / 1200));
            raidBar.setColor(net.minecraft.world.BossEvent.BossBarColor.GREEN);
            raidBar.setProgress(Math.min(1f, enemy.captureHold / 1200f));
        }
    }

    /** Межа «своєї» землі: мур із запасом, а без муру — за розміром поселення. */
    public int territory() {
        Building wall = Walls.current(this);
        return wall != null && wall.done() ? wall.wallRadius - 2 : 28 + stage * 12;
    }

    /**
     * Усередині поселення монстри не народжуються: щойно поява в темному кутку — і її не стало.
     * Ті, що прийшли ззовні, лишаються вартовим.
     */
    private void keepMonstersOut(ServerLevel level) {
        int r = territory();
        BlockPos c = buildings.getFirst().center();
        var box = new net.minecraft.world.phys.AABB(c).inflate(r, 48, r);
        for (var m : level.getEntitiesOfClass(net.minecraft.world.entity.monster.Monster.class, box,
                m -> m.tickCount < 30 && !(m instanceof BanditEntity) && !m.isPersistenceRequired() && m.blockPosition().distSqr(c) < (long) r * r))
            m.discard();
    }

    private void newDay(ServerLevel level, double offline) {
        effects();
        economy.tickDay(offline);
        // Платня варті понад звичайну зарплату: військо коштує грошей.
        for (CitizenData c : citizens) if (c.res.profession.id().equals("guard") && !economy.spend("guards", Math.max(1, economy.wage / 2))) break;
        madeToday.clear();
        madeBy.clear();
        Governor.day(level, this);
        Events.day(level, this);
        ua.simolab.aok.entity.Tavern.morning(this);
        // Держава щодня поповнює гарнізон: по 3 воїни, доки не стане як було.
        if (States.CROWN.equals(owner)) {
            int target = capital ? 80 : stage >= 3 ? 30 : 6;
            if (warriors() < target) reinforce(level.random, Math.min(target, warriors() + 3));
        }
        // Скарбниця: кожен смарагд приносить трохи монет, а повна скарбниця — гордість міста.
        if (count(BuildingType.TREASURY) > 0) {
            int em = Math.min(emeralds(), emeraldCap());
            if (em > 0) economy.earn("treasure", 4L * em);
            if (em >= 10) economy.happiness = Math.min(100, economy.happiness + 3);
        } else if (emeralds() > emeraldCap() && !States.CROWN.equals(owner)) {
            int extra = emeralds() - emeraldCap();
            economy.market.take("treasure", extra);
            economy.earn("treasure", extra * 150L);
        }
        for (Squad q : squads) q.dayPassed(level, this);
        expedition.dayPassed(level, this);
        if (provinceOf != null) {
            Settlement lord = WorldState.get(level.getServer()).byId(provinceOf);
            if (lord == null || !lord.owner.equals(owner)) provinceOf = null;
            else {
                long pay = Math.min(economy.treasury, Math.max(20, economy.treasury * ("collector".equals(governorPerk) ? 25 : 15) / 100));
                if (pay > 0 && economy.spend("tribute", pay)) {
                    lord.economy.earn("tribute", pay);
                    lord.tell(level, msg("province_paid", name, pay));
                }
            }
        }
        growUp(level);
        // Межа й ліжка рахуються лише для мирних: дружина живе в казармах окремо.
        int n = civilians(), room = Math.min(beds(), maxPopulation()) - n;
        int taverns = count(BuildingType.TAVERN);
        if (room > 0 && economy.happiness >= 45 && economy.market.stock("bread") >= n / 2) {
            // Переселенці: чим щасливіше й більше поселення, тим охочіше йдуть. Таверна поширює славу.
            int come = 1 + (economy.happiness > 65 ? 1 : 0) + (taverns > 0 && stage >= 2 ? 1 : 0);
            if (economy.day() % SettlementEconomy.CARAVAN_PERIOD == 0 && economy.hasMarket) come++;
            for (int i = 0; i < Math.min(come, room); i++) {
                String who = addCitizen(level.random).res.name;
                tell(level, msg("arrived", who, name));
                news(Component.translatable("talk.age_of_kingdoms.arrived", who));
            }
            room -= come;
            assign();
        } else if (economy.happiness < 35 && n > 2) {
            CitizenData gone = citizens.get(level.random.nextInt(n));
            tell(level, msg("left", gone.res.name));
            removeCitizen(gone);
        }
        births(level, room);
        updateStage(level);
        daysSinceRaid++;
        if (!States.CROWN.equals(owner) && citizens.size() >= 8 && daysSinceRaid >= 3 && level.random.nextInt(3) == 0 && level.getDifficulty() != Difficulty.PEACEFUL) {
            daysSinceRaid = 0;
            raidToday = true;
        }
    }

    /** Народження: двоє дорослих у домі, вільне ліжко, хліб із запасом і щастя від 60. */
    private void births(ServerLevel level, int room) {
        if (room <= 0 || economy.happiness < 60 || economy.market.stock("bread") < civilians()) return;
        for (Building b : buildings) {
            if (room <= 0) return;
            if (b.type != BuildingType.HOUSE || !b.done()) continue;
            long adults = citizens.stream().filter(c -> b.id.equals(c.home) && !c.child()).count();
            long kids = citizens.stream().filter(c -> b.id.equals(c.home) && c.child()).count();
            if (adults < 2 || kids >= 2 || level.random.nextInt(3) != 0) continue;
            CitizenData baby = addCitizen(level.random);
            economy.residents.remove(baby.res);
            baby.childDays = 4;
            baby.res.profession = Goods.PROFESSIONS.get("child");
            baby.home = b.id;
            room--;
            tell(level, msg("born", baby.res.name, name));
            news(Component.translatable("talk.age_of_kingdoms.born", baby.res.name));
        }
    }

    /** Діти ростуть, дружинники вчаться. */
    private void growUp(ServerLevel level) {
        for (CitizenData c : citizens) {
            if (c.warrior() && c.res.cyclesToday > 0) c.xp++;
            if (!c.child()) continue;
            if (--c.childDays >= 0) continue;
            c.res.profession = Goods.PROFESSIONS.get(Goods.NONE);
            economy.residents.add(c.res);
            tell(level, msg("grown", c.res.name));
            CitizenEntity e = CitizenEntity.live(c.id);
            if (e != null) e.bind(this, c);
        }
        assign();
    }

    private void updateStage(ServerLevel level) {
        int s = 1;
        if (citizens.size() >= 10 && count(BuildingType.BAKERY) > 0 && count(BuildingType.SMITHY) > 0 && count(BuildingType.MARKET) > 0 && economy.happiness >= 55) s = 2;
        if (s == 2 && citizens.size() >= 24 && count(BuildingType.BARRACKS) >= 2 && economy.happiness >= 60) s = 3;
        if (s > stage) {
            stage = s;
            tell(level, msg("stage", name, Component.translatable("stage." + AgeOfKingdoms.ID + "." + s)));
            news(Component.translatable("talk.age_of_kingdoms.stage", Component.translatable("stage." + AgeOfKingdoms.ID + "." + s)));
        }        // Столиця королівства гравця: велике місто з муром, храмом, скарбницею й ратушею 3 рівня. Одна на королівство.
        if (!capital && stage >= 3 && !States.CROWN.equals(owner) && civilians() >= 50 && buildings.getFirst().level >= 3 && count(BuildingType.TEMPLE) > 0
                && count(BuildingType.TREASURY) > 0 && Walls.current(this) != null && Walls.current(this).done()
                && WorldState.get(level.getServer()).settlements.stream().noneMatch(o -> o != this && o.capital && o.owner.equals(owner))) {
            capital = true;
            level.getServer().getPlayerList().broadcastSystemMessage(msg("capital_proclaimed", name).withStyle(net.minecraft.ChatFormatting.GOLD), false);
            news(msg("capital_proclaimed", name));
        }
    }

    public int raid(ServerLevel level) {
        double a = level.random.nextDouble() * Math.PI * 2;
        BlockPos from = surface(level, center.offset((int) (Math.cos(a) * 48), 0, (int) (Math.sin(a) * 48)));
        int n = Mth.clamp(citizens.size() / 5, 2, 5);
        for (int i = 0; i < n; i++) {
            BlockPos at = surface(level, from.offset(level.random.nextInt(5) - 2, 0, level.random.nextInt(5) - 2));
            if (!level.isLoaded(at)) continue;
            BanditEntity b = new BanditEntity(ModContent.BANDIT.get(), level);
            b.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
            b.raid(this);
            level.addFreshEntity(b);
        }
        tell(level, msg("raid", name));
        news(Component.translatable("talk.age_of_kingdoms.raid"));
        level.playSound(null, center, SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 8f, 1f);
        return n;
    }

    public void died(ServerLevel level, CitizenData c) {
        tell(level, msg("died", c.res.name));
        news(Component.translatable("talk.age_of_kingdoms.died", c.res.name));
        economy.happiness = Math.max(0, economy.happiness - 6);
        removeCitizen(c);
    }

    // ---- збереження

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putString("id", id.toString());
        t.putString("culture", culture.id);
        t.putLong("center", center.asLong());
        t.putString("name", name);
        t.putString("owner", owner.toString());
        ListTag m = new ListTag();
        for (UUID u : members) {
            CompoundTag e = new CompoundTag();
            e.putString("id", u.toString());
            m.add(e);
        }
        t.put("members", m);
        t.putInt("stage", stage);
        t.putLong("last_day", lastDay);
        t.putLong("last_time", lastTime);
        t.putInt("live_ticks", liveTicks);
        t.putInt("raid_days", daysSinceRaid);
        t.putBoolean("raid_today", raidToday);
        t.put("army", army.save());
        t.put("expedition", expedition.save());
        ListTag sq = new ListTag();
        for (Squad q : squads) sq.add(q.save());
        t.put("squads", sq);
        t.putBoolean("capital", capital);
        if (provinceOf != null) t.putString("province_of", provinceOf.toString());
        t.putBoolean("names_ru", true);
        if (armsCulture != null) t.putString("arms", armsCulture.id);
        t.putInt("grown", grown);
        if (governor != null) {
            t.putString("governor", governor);
            t.putString("governor_name", governorName == null ? "" : governorName);
            t.putInt("gov_days", govDays);
            t.putString("gov_perk", governorPerk);
        }
        t.putBoolean("instant", instant);
        t.putInt("crown_plan", crownPlan);
        SettlementEconomy.State s = economy.save();
        CompoundTag e = new CompoundTag();
        e.putInt("version", s.version());
        e.putInt("day", s.day());
        e.putLong("treasury", s.treasury());
        e.putInt("wage", s.wage());
        e.putInt("tax", s.taxPercent());
        e.putDouble("happiness", s.happiness());
        e.putLong("trade", s.tradeBalance());
        CompoundTag stock = new CompoundTag(), demand = new CompoundTag();
        s.stock().forEach(stock::putInt);
        s.demand().forEach(demand::putDouble);
        e.put("stock", stock);
        e.put("demand", demand);
        t.put("economy", e);
        ListTag bs = new ListTag(), cs = new ListTag();
        for (Building b : buildings) bs.add(b.save());
        for (CitizenData c : citizens) cs.add(c.save());
        t.put("buildings", bs);
        t.put("citizens", cs);
        return t;
    }

    public static Settlement load(CompoundTag t) {
        Culture culture = Culture.byId(t.getStringOr("culture", "nord"));
        Settlement s = new Settlement(UUID.fromString(t.getStringOr("id", "")), culture, BlockPos.of(t.getLongOr("center", 0)),
                t.getStringOr("name", "?"), UUID.fromString(t.getStringOr("owner", "")));
        ListTag m = t.getListOrEmpty("members");
        for (int i = 0; i < m.size(); i++) s.members.add(UUID.fromString(m.getCompoundOrEmpty(i).getStringOr("id", "")));
        s.stage = t.getIntOr("stage", 1);
        s.lastDay = t.getLongOr("last_day", -1);
        s.lastTime = t.getLongOr("last_time", -1);
        s.liveTicks = t.getIntOr("live_ticks", 0);
        s.daysSinceRaid = t.getIntOr("raid_days", 0);
        s.raidToday = t.getBooleanOr("raid_today", false);
        s.army = Army.load(t.getCompoundOrEmpty("army"));
        s.expedition = Expedition.load(t.getCompoundOrEmpty("expedition"));
        ListTag sq = t.getListOrEmpty("squads");
        for (int i = 0; i < Math.min(2, sq.size()); i++) s.squads.set(i, Squad.load(i + 1, sq.getCompoundOrEmpty(i)));
        s.capital = t.getBooleanOr("capital", false);
        t.getString("province_of").ifPresent(u -> s.provinceOf = UUID.fromString(u));
        s.governor = t.getString("governor").orElse(null);
        s.governorName = t.getStringOr("governor_name", "");
        s.govDays = t.getIntOr("gov_days", 0);
        s.governorPerk = t.getStringOr("gov_perk", "");
        s.rename = !t.getBooleanOr("names_ru", false);
        s.armsCulture = t.getString("arms").map(Culture::byId).orElse(null);
        s.grown = t.getIntOr("grown", 0);
        s.instant = t.getBooleanOr("instant", false);
        s.crownPlan = t.getIntOr("crown_plan", 0);
        CompoundTag e = t.getCompoundOrEmpty("economy");
        Map<String, Integer> stock = new TreeMap<>();
        Map<String, Double> demand = new TreeMap<>();
        CompoundTag st = e.getCompoundOrEmpty("stock"), de = e.getCompoundOrEmpty("demand");
        for (String g : Goods.ORDER) {
            stock.put(g, st.getIntOr(g, 0));
            demand.put(g, de.getDoubleOr(g, 0));
        }
        s.economy.load(new SettlementEconomy.State(e.getIntOr("version", SettlementEconomy.SAVE_VERSION), e.getIntOr("day", 0), e.getLongOr("treasury", 0),
                e.getIntOr("wage", 10), e.getIntOr("tax", 10), e.getDoubleOr("happiness", 60), e.getLongOr("trade", 0), stock, demand, List.of()), Goods.PROFESSIONS);
        ListTag bs = t.getListOrEmpty("buildings"), cs = t.getListOrEmpty("citizens");
        for (int i = 0; i < bs.size(); i++) s.buildings.add(Building.load(bs.getCompoundOrEmpty(i), culture));
        for (int i = 0; i < cs.size(); i++) {
            CitizenData c = CitizenData.load(cs.getCompoundOrEmpty(i));
            s.citizens.add(c);
            if (!c.child() && !c.away) s.economy.residents.add(c.res);
        }
        s.assign();
        s.effects();
        return s;
    }

    /** Знімок для меню. */
    public CompoundTag snapshot(ServerPlayer viewer) {
        CompoundTag t = new CompoundTag();
        t.putString("id", id.toString());
        t.putString("name", name);
        t.putString("culture", culture.id);
        t.putInt("stage", stage);
        t.putInt("day", economy.day() + 1);
        t.putLong("treasury", economy.treasury);
        t.putDouble("happiness", economy.happiness);
        t.putInt("beds", Math.min(beds(), maxPopulation()));
        t.putInt("civilians", civilians());
        t.putInt("gems", emeralds());
        t.putBoolean("capital", capital);
        ListTag sqs = new ListTag();
        for (Squad q : squads) {
            CompoundTag e = new CompoundTag();
            e.putInt("index", q.index);
            e.putString("commander", q.commander == null ? "" : q.commander);
            e.putString("perk", q.perk);
            e.putInt("men", q.men.size());
            e.putString("state", q.state.name().toLowerCase(java.util.Locale.ROOT));
            e.putBoolean("led", q.led != null);
            int xp = 0;
            for (UUID id : q.men) { CitizenData d = citizen(id); if (d != null) xp += d.rank(); }
            e.putInt("rank", q.men.isEmpty() ? 0 : xp / q.men.size());
            sqs.add(e);
        }
        t.put("squads", sqs);
        t.putInt("free_warriors", (int) citizens.stream().filter(d -> d.warrior() && !d.away && !inSquad(d.id)).count());
        CompoundTag today = new CompoundTag();
        madeToday.forEach(today::putInt);
        t.put("today", today);
        t.putInt("wage", economy.wage);
        t.putInt("tax", economy.taxPercent);
        t.putLong("trade", economy.tradeBalance);
        t.putBoolean("manage", mayManage(viewer));
        ListTag goods = new ListTag();
        for (String g : Goods.ORDER) {
            CompoundTag e = new CompoundTag();
            e.putString("id", g);
            e.putInt("stock", economy.market.stock(g));
            e.putInt("price", economy.market.price(g));
            e.putInt("base", economy.market.basePrice(g));
            goods.add(e);
        }
        t.put("goods", goods);
        ListTag cs = new ListTag();
        for (CitizenData c : citizens) {
            CompoundTag e = new CompoundTag();
            e.putString("id", c.id.toString());
            e.putString("name", c.res.name);
            e.putString("job", c.res.profession.id());
            e.putLong("wallet", c.res.wallet);
            e.putBoolean("hungry", c.res.hungryDays > 0);
            e.putBoolean("home", c.home != null);
            // Що зробив за сьогодні, коротко: «12 колод, 3 хліба».
            Map<String, Integer> m = madeBy.get(c.id);
            if (m != null) {
                CompoundTag mt = new CompoundTag();
                m.forEach(mt::putInt);
                e.put("made", mt);
            }
            cs.add(e);
        }
        t.put("citizens", cs);
        CompoundTag built = new CompoundTag();
        for (BuildingType b : BuildingType.values()) built.putInt(b.id, count(b));
        t.put("built", built);
        // Ціни замовлення й поліпшення: колоди, кругляк, монети.
        CompoundTag costs = new CompoundTag(), levels = new CompoundTag();
        for (BuildingType b : BuildingType.values()) {
            int[] c = b == BuildingType.WALL ? Walls.cost(culture, Walls.radiusFor(this)) : new int[] {b.logs, b.cobble, b.coins(1)};
            costs.putIntArray(b.id, c);
            levels.putInt(b.id, level(b));
        }
        t.put("costs", costs);
        t.put("levels", levels);
        Building w = Walls.current(this);
        t.putInt("wall_r", w == null ? 0 : w.wallRadius);
        t.putInt("wall_next", Walls.radiusFor(this));
        t.putInt("warriors", warriors());
        t.putInt("exp_dir", expedition.dir);
        t.putInt("exp_size", expedition.size);
        t.putInt("exp_away", expedition.away.size());
        t.putInt("exp_left", expedition.active() ? Math.max(0, expedition.returnDay - economy.day()) : -1);
        t.putInt("max_warriors", maxWarriors());
        t.putString("army_mode", army.mode.name());
        t.putInt("army_rank", (int) Math.round(citizens.stream().filter(CitizenData::warrior).mapToInt(CitizenData::rank).average().orElse(0)));
        t.putInt("army_armed", (int) citizens.stream().filter(c -> c.warrior() && c.armed).count());
        t.putInt("children", (int) citizens.stream().filter(CitizenData::child).count());
        t.putInt("max_pop", maxPopulation());
        CompoundTag ledger = new CompoundTag();
        economy.yesterday.forEach(ledger::putLong);
        t.put("ledger", ledger);
        Building u = unfinished();
        if (u != null) {
            if (u.waiting != null) t.putString("waiting", u.waiting);
            t.putString("now", u.type.id);
            t.putInt("now_percent", u.progress * 100 / u.total());
        }
        ListTag notes = new ListTag();
        note(notes, u != null && u.waiting != null, u != null && "cobblestone".equals(u.waiting) ? "wait_cobble" : "wait_logs", 0);
        note(notes, economy.unfed() > 0, "hungry", economy.unfed());
        note(notes, economy.market.stock("bread") < citizens.size() * 3, "food", 0);
        note(notes, economy.unpaid() > 0, "unpaid", 0);
        note(notes, citizens.size() >= beds(), "homeless", 0);
        long jobless = citizens.stream().filter(c -> c.job == null).count();
        note(notes, jobless > 0, "jobless", (int) jobless);
        note(notes, citizens.stream().noneMatch(c -> c.res.profession.id().equals("builder")), "no_builder", 0);
        note(notes, citizens.size() >= 7 && citizens.stream().noneMatch(c -> c.res.profession.id().equals("guard")), "no_guard", 0);
        note(notes, notes.isEmpty(), "ok", 0);
        t.put("notes", notes);
        return t;
    }

    private static void note(ListTag to, boolean when, String key, int arg) {
        if (!when) return;
        CompoundTag e = new CompoundTag();
        e.putString("key", key);
        e.putInt("arg", arg);
        to.add(e);
    }
}
