package ua.simolab.aok.core.economy;

/** Усі суми зберігаються в мідних монетах: 1 золота = 10 срібних = 100 мідних. */
public final class Money {
    public static final int SILVER = 10;
    public static final int GOLD = 100;

    private Money() {}

    public static String format(long copper) {
        long a = Math.abs(copper);
        return (copper < 0 ? "-" : "") + a / GOLD + "з " + a % GOLD / SILVER + "с " + a % SILVER + "м";
    }
}
