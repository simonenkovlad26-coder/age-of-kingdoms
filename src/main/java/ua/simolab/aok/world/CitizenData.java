package ua.simolab.aok.world;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import ua.simolab.aok.core.economy.Profession;
import ua.simolab.aok.core.economy.Resident;

/** Житель як запис у збереженні світу. Фігура в грі лише показує цей запис. */
public final class CitizenData {
    public final UUID id;
    public final Resident res;
    public final int skin;
    public UUID home;
    public UUID job;
    public BlockPos last;
    public int respawnDelay;
    /** Дитина: скільки днів ще рости (-1 дорослий). Діти не працюють і не отримують платні. */
    public int childDays = -1;
    /** Досвід дружинника: тренування та перемоги. */
    public int xp;
    /** Отримав зі складу зброю та обладунок. */
    public boolean armed, armored;
    /** У поході: у світі не з'являється, не працює. */
    public boolean away;

    public boolean child() { return childDays >= 0; }

    public boolean warrior() { return res.profession.id().equals("warrior"); }

    /** Звання 1..5. */
    public int rank() { return Math.min(5, 1 + xp / 3); }

    public CitizenData(UUID id, String name, int skin, Profession profession, long wallet) {
        this.id = id;
        this.skin = skin;
        this.res = new Resident(name, profession, wallet);
        this.res.employed = false;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putString("id", id.toString());
        t.putString("name", res.name);
        t.putInt("skin", skin);
        t.putString("profession", res.profession.id());
        t.putLong("wallet", res.wallet);
        t.putInt("hungry", res.hungryDays);
        t.putDouble("today", res.cyclesToday);
        if (home != null) t.putString("home", home.toString());
        if (job != null) t.putString("job", job.toString());
        if (last != null) t.putLong("last", last.asLong());
        t.putInt("child", childDays);
        t.putInt("xp", xp);
        t.putBoolean("armed", armed);
        t.putBoolean("armored", armored);
        t.putBoolean("away", away);
        return t;
    }

    public static CitizenData load(CompoundTag t) {
        CitizenData c = new CitizenData(UUID.fromString(t.getStringOr("id", "")), t.getStringOr("name", "?"), t.getIntOr("skin", 0),
                Goods.PROFESSIONS.getOrDefault(t.getStringOr("profession", Goods.NONE), Goods.PROFESSIONS.get(Goods.NONE)), t.getLongOr("wallet", 0));
        c.res.hungryDays = t.getIntOr("hungry", 0);
        c.res.cyclesToday = t.getDoubleOr("today", 0);
        t.getString("home").ifPresent(s -> c.home = UUID.fromString(s));
        t.getString("job").ifPresent(s -> c.job = UUID.fromString(s));
        t.getLong("last").ifPresent(l -> c.last = BlockPos.of(l));
        c.res.employed = c.job != null;
        c.childDays = t.getIntOr("child", -1);
        c.xp = t.getIntOr("xp", 0);
        c.armed = t.getBooleanOr("armed", false);
        c.armored = t.getBooleanOr("armored", false);
        c.away = t.getBooleanOr("away", false);
        return c;
    }
}
