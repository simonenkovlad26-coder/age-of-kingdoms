package ua.simolab.aok.core.economy;

public final class Resident {
    public final String name;
    public Profession profession;
    /** Чи має житель робоче місце. Без нього він нічого не виробляє. */
    public boolean employed = true;
    /** Цикли, вже виконані сьогодні у світі на очах у гравця. */
    public double cyclesToday;
    public long wallet;
    public int hungryDays;
    double workCarry;

    public Resident(String name, Profession profession, long wallet) {
        this.name = name;
        this.profession = profession;
        this.wallet = wallet;
    }
}
