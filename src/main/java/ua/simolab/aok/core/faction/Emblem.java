package ua.simolab.aok.core.faction;

import java.util.regex.Pattern;

/** Герб фракції: колір поля, колір знака, візерунок і знак. Знаки та візерунки надходять із datapack за id. */
public record Emblem(int fieldColor, int chargeColor, int trimColor, String pattern, String symbol) {
    private static final Pattern ID = Pattern.compile("[a-z0-9_]{1,32}");
    public static final double MIN_CONTRAST = 2.0;

    public Emblem {
        for (int c : new int[] {fieldColor, chargeColor, trimColor})
            if (c < 0 || c > 0xFFFFFF) throw new IllegalArgumentException("bad color");
        if (!ID.matcher(pattern).matches() || !ID.matcher(symbol).matches()) throw new IllegalArgumentException("bad id");
        if (contrast(fieldColor, chargeColor) < MIN_CONTRAST) throw new IllegalArgumentException("symbol is not readable on field");
    }

    public static double contrast(int a, int b) {
        double x = luminance(a), y = luminance(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    private static double luminance(int c) {
        return 0.2126 * channel(c >> 16) + 0.7152 * channel(c >> 8) + 0.0722 * channel(c);
    }

    private static double channel(int v) {
        double s = (v & 255) / 255.0;
        return s <= 0.04045 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }

    public String encode() { return "%06x;%06x;%06x;%s;%s".formatted(fieldColor, chargeColor, trimColor, pattern, symbol); }

    public static Emblem decode(String s) {
        String[] p = s.split(";", -1);
        if (p.length != 5) throw new IllegalArgumentException("bad emblem");
        return new Emblem(Integer.parseInt(p[0], 16), Integer.parseInt(p[1], 16), Integer.parseInt(p[2], 16), p[3], p[4]);
    }
}
