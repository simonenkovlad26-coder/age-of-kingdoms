package ua.simolab.aok.core.economy;

import java.util.Map;
import java.util.TreeMap;

/** Склад поселення та ціни, що залежать від запасу й попиту. Не залежить від Minecraft. */
public final class Market {
    public static final int RESERVE_DAYS = 5;
    public static final int MIN_TARGET = 8;
    public static final double MIN_FACTOR = 0.5;
    public static final double MAX_FACTOR = 2.5;

    private final Map<String, Integer> basePrices;
    private final Map<String, Integer> stock = new TreeMap<>();
    private final Map<String, Double> demand = new TreeMap<>();
    private final Map<String, Integer> requestedToday = new TreeMap<>();

    public Market(Map<String, Integer> basePrices) {
        this.basePrices = new TreeMap<>(basePrices);
    }

    public Iterable<String> goods() { return basePrices.keySet(); }

    public int stock(String good) { return stock.getOrDefault(good, 0); }

    public void add(String good, int amount) {
        if (amount < 0) throw new IllegalArgumentException("amount < 0");
        if (!basePrices.containsKey(good)) throw new IllegalArgumentException("unknown good " + good);
        stock.merge(good, amount, Integer::sum);
    }

    /** Забирає товар повністю або не забирає нічого. Незадоволений запит теж формує попит. */
    public boolean take(String good, int amount) {
        request(good, amount);
        if (stock(good) < amount) return false;
        stock.put(good, stock(good) - amount);
        return true;
    }

    public void request(String good, int amount) { requestedToday.merge(good, amount, Integer::sum); }

    /** Вивезення караваном: не є місцевим попитом. */
    public void export(String good, int amount) {
        if (stock(good) < amount) throw new IllegalStateException("not enough " + good);
        stock.put(good, stock(good) - amount);
    }

    public int targetStock(String good) {
        return Math.max(MIN_TARGET, (int) Math.ceil(demand.getOrDefault(good, 0.0) * RESERVE_DAYS));
    }

    public int price(String good) {
        Integer base = basePrices.get(good);
        if (base == null) throw new IllegalArgumentException("unknown good " + good);
        double f = Math.sqrt(targetStock(good) / (double) Math.max(1, stock(good)));
        return Math.max(1, (int) Math.round(base * Math.max(MIN_FACTOR, Math.min(MAX_FACTOR, f))));
    }

    public int basePrice(String good) { return basePrices.get(good); }

    public Map<String, Integer> stockCopy() { return Map.copyOf(stock); }

    public Map<String, Double> demandCopy() { return Map.copyOf(demand); }

    public void restore(Map<String, Integer> newStock, Map<String, Double> newDemand) {
        if (!basePrices.keySet().containsAll(newStock.keySet())) throw new IllegalArgumentException("unknown good in save");
        stock.clear();
        stock.putAll(newStock);
        demand.clear();
        demand.putAll(newDemand);
        requestedToday.clear();
    }

    /** Попит згладжується, щоб ціна не стрибала через один день. */
    public void endDay() {
        for (String g : basePrices.keySet()) {
            double today = requestedToday.getOrDefault(g, 0);
            demand.merge(g, today, (old, t) -> old * 0.75 + t * 0.25);
        }
        requestedToday.clear();
    }
}
