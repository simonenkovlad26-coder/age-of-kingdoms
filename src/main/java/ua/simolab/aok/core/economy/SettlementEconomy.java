package ua.simolab.aok.core.economy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Добова симуляція. Той самий розрахунок обслуговує поселення, чанки якого вивантажені. */
public final class SettlementEconomy {
    public static final int CARAVAN_PERIOD = 3;
    public static final int CARAVAN_CAPACITY = 64;
    public static final double EXPORT_RATE = 0.8;
    public static final double IMPORT_RATE = 1.25;

    public final Market market;
    public final List<Resident> residents = new ArrayList<>();
    private final String food;
    private final String fuel;
    /** Товар -> скільки штук зовнішній ринок купує за один караван. */
    private final Map<String, Integer> exports;
    public long treasury;
    public int wage;
    public int taxPercent;
    public double happiness = 60;
    /** Сальдо торгівлі з зовнішнім світом — єдине джерело зміни грошової маси. */
    public long tradeBalance;
    /** Рух казни: за поточний і за вчорашній день. Ключ: стаття (wages, food, build...), знак: прихід чи витрата. */
    public final java.util.TreeMap<String, Long> today = new java.util.TreeMap<>(), yesterday = new java.util.TreeMap<>();

    public void ledger(String key, long delta) {
        if (delta != 0) today.merge(key, delta, Long::sum);
    }

    /** Витрата з казни, якщо грошей вистачає. */
    public boolean spend(String key, long amount) {
        if (amount <= 0) return true;
        if (treasury < amount) return false;
        treasury -= amount;
        ledger(key, -amount);
        return true;
    }

    public void earn(String key, long amount) {
        treasury += amount;
        ledger(key, amount);
    }
    private int day;
    private int unpaid;
    private int unfed;

    public SettlementEconomy(Market market, String food, String fuel, Map<String, Integer> exports, long treasury, int wage, int taxPercent) {
        this.market = market;
        this.food = food;
        this.fuel = fuel;
        this.exports = Map.copyOf(exports);
        this.treasury = treasury;
        this.wage = wage;
        this.taxPercent = taxPercent;
    }

    public static final int SAVE_VERSION = 1;

    public record ResidentState(String name, String profession, long wallet, int hungryDays, double workCarry) {}

    public record State(int version, int day, long treasury, int wage, int taxPercent, double happiness, long tradeBalance,
                        Map<String, Integer> stock, Map<String, Double> demand, List<ResidentState> residents) {}

    public State save() {
        return new State(SAVE_VERSION, day, treasury, wage, taxPercent, happiness, tradeBalance, market.stockCopy(), market.demandCopy(),
                residents.stream().map(r -> new ResidentState(r.name, r.profession.id(), r.wallet, r.hungryDays, r.workCarry)).toList());
    }

    public void load(State s, Map<String, Profession> professions) {
        if (s.version() != SAVE_VERSION) throw new IllegalArgumentException("unsupported save version " + s.version());
        List<Resident> loaded = new ArrayList<>();
        for (ResidentState r : s.residents()) {
            Profession p = professions.get(r.profession());
            if (p == null) throw new IllegalArgumentException("unknown profession " + r.profession());
            Resident x = new Resident(r.name(), p, r.wallet());
            x.hungryDays = r.hungryDays();
            x.workCarry = r.workCarry();
            loaded.add(x);
        }
        market.restore(s.stock(), s.demand());
        residents.clear();
        residents.addAll(loaded);
        day = s.day();
        treasury = s.treasury();
        wage = s.wage();
        taxPercent = s.taxPercent();
        happiness = s.happiness();
        tradeBalance = s.tradeBalance();
    }

    public int day() { return day; }
    public int unfed() { return unfed; }
    public int unpaid() { return unpaid; }

    public long moneySupply() {
        return treasury + residents.stream().mapToLong(r -> r.wallet).sum();
    }

    public double productivity() { return 0.5 + happiness / 120.0; }

    /** Караван ходить лише тоді, коли в поселенні працює ринок. */
    public boolean hasMarket = true;

    /** У грі вимкнено: добувні товари з'являються лише з реальних блоків світу. */
    public boolean simulateWork = true;

    /** Реальна здобич (зрубане дерево, викопаний блок). @return скільки прийняв склад */
    public int gather(String good, int n) {
        int room = Math.max(0, productionCap(good) - market.stock(good));
        int got = Math.min(n, room);
        if (got > 0) market.add(good, got);
        return got;
    }

    /** Хто що зробив: для звіту «за сьогодні». */
    public interface Made { void made(Resident r, String good, int n); }
    public transient Made onMade;

    public int gather(Resident r, String good, int n) {
        int got = gather(good, n);
        if (onMade != null && r != null) onMade.made(r, good, got);
        return got;
    }

    public boolean full(String good) { return market.stock(good) >= productionCap(good); }

    /** Цикл за іншим рецептом тієї ж майстерні (кам'яні сокири, поки немає заліза). */
    public boolean liveCycle(Resident r, Profession recipe) {
        Profession was = r.profession;
        r.profession = recipe;
        try {
            return liveCycle(r);
        } finally {
            r.profession = was;
        }
    }

    public void tickDay() { tickDay(1.0); }

    /** @param offline частка дня, коли поселення було вивантажене й жителі не працювали у світі */
    public void tickDay(double offline) {
        day++;
        yesterday.clear();
        yesterday.putAll(today);
        today.clear();
        for (Resident r : residents) {
            if (simulateWork) work(r, offline);
            r.cyclesToday = 0;
        }
        payWages();
        feed();
        buyFuel();
        if (hasMarket && day % CARAVAN_PERIOD == 0) caravan();
        updateHappiness();
        market.endDay();
    }

    public double dailyLimit(Resident r) {
        return r.employed ? r.profession.cyclesPerDay() * productivity() * (r.hungryDays == 0 ? 1 : 0.5) : 0;
    }

    private void work(Resident r, double offline) {
        double limit = dailyLimit(r);
        double capacity = Math.min(limit * offline, Math.max(0, limit - r.cyclesToday)) + r.workCarry;
        int cycles = (int) capacity;
        r.workCarry = capacity - cycles;
        for (int i = 0; i < cycles; i++) if (!cycle(r)) break;
    }

    /** Один робочий цикл, виконаний жителем у світі. */
    public boolean liveCycle(Resident r) {
        if (r.cyclesToday + 1 > dailyLimit(r) + 0.5 || !cycle(r)) return false;
        r.cyclesToday++;
        return true;
    }

    private boolean cycle(Resident r) {
        Map<String, Integer> out = r.profession.outputs();
        if (out.isEmpty() || out.keySet().stream().allMatch(g -> market.stock(g) >= productionCap(g))) return false;
        boolean ready = true;
        for (Map.Entry<String, Integer> in : r.profession.inputs().entrySet())
            ready &= market.stock(in.getKey()) >= in.getValue();
        if (!ready) {
            r.profession.inputs().forEach(market::request);
            return false;
        }
        r.profession.inputs().forEach(market::take);
        // Супутній товар понад місткість складу лишається в шахті.
        out.forEach((g, n) -> {
            int got = Math.max(0, Math.min(n, productionCap(g) - market.stock(g)));
            market.add(g, got);
            if (onMade != null) onMade.made(r, g, got);
        });
        return true;
    }

    /** Працівник зупиняється, коли склад повний: нескінченного надвиробництва немає. */
    /** Склади й комора збільшують місткість. */
    public double capFactor = 1, foodCapFactor = 1;
    public java.util.Set<String> foodGoods = java.util.Set.of();
    /** Затишок від колодязів, таверни, храму, лазні: додається до бажаного щастя. */
    public double comfort;
    /** Надбавка караванам від союзів. */
    public double exportBonus;

    public int productionCap(String good) {
        double f = foodGoods.contains(good) ? foodCapFactor : capFactor;
        return (int) (f * Math.max(3 * market.targetStock(good), 2 * exports.getOrDefault(good, 16)));
    }

    private void payWages() {
        unpaid = 0;
        for (Resident r : residents) {
            int net = wage - wage * taxPercent / 100;
            if (treasury >= net) {
                treasury -= net;
                ledger("wages", -net);
                ledger("tax", (long) wage * taxPercent / 100);
                r.wallet += net;
            } else unpaid++;
        }
    }

    private void feed() {
        unfed = 0;
        for (Resident r : residents) {
            int price = market.price(food);
            if (r.wallet >= price && market.take(food, 1)) {
                r.wallet -= price;
                treasury += price;
                ledger("food", price);
                r.hungryDays = 0;
            } else {
                if (r.wallet < price) market.request(food, 1);
                r.hungryDays++;
                unfed++;
            }
        }
    }

    /** Дрова раз на два дні: повертають частину зарплат у казну. */
    private void buyFuel() {
        if (day % 2 != 0) return;
        for (Resident r : residents) {
            int price = market.price(fuel);
            if (r.wallet >= price + 2L * market.price(food) && market.take(fuel, 1)) {
                r.wallet -= price;
                treasury += price;
                ledger("fuel", price);
            }
        }
    }

    private void caravan() {
        int space = CARAVAN_CAPACITY;
        List<String> byValue = exports.keySet().stream()
                .sorted(Comparator.comparingInt(market::basePrice).reversed().thenComparing(g -> g)).toList();
        for (String g : byValue) {
            int n = Math.min(Math.min(space, exports.get(g)), market.stock(g) - market.targetStock(g));
            if (n <= 0) continue;
            long sum = Math.round(n * market.basePrice(g) * EXPORT_RATE * (1 + exportBonus));
            market.export(g, n);
            treasury += sum;
            ledger("export", sum);
            tradeBalance += sum;
            space -= n;
        }
        int lack = residents.size() * CARAVAN_PERIOD - market.stock(food);
        int unit = (int) Math.ceil(market.basePrice(food) * IMPORT_RATE);
        int n = (int) Math.min(Math.min(lack, CARAVAN_CAPACITY), treasury / unit);
        if (n > 0) {
            market.add(food, n);
            treasury -= (long) n * unit;
            ledger("import", -(long) n * unit);
            tradeBalance -= (long) n * unit;
        }
    }

    private void updateHappiness() {
        if (residents.isEmpty()) return;
        double n = residents.size();
        double goal = 75 + comfort - 60 * unfed / n - 25 * unpaid / n - Math.max(0, taxPercent - 10) * 1.2;
        happiness += (Math.max(0, Math.min(100, goal)) - happiness) * 0.2;
    }
}
