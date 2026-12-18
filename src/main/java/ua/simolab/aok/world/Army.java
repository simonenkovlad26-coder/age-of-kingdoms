package ua.simolab.aok.world;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

/** Наказ дружині. Один на все поселення: дружина діє разом. */
public final class Army {
    public enum Mode { HOME, FOLLOW, HOLD, ATTACK, DEFEND, RAID }

    public Mode mode = Mode.HOME;
    /** Гравець, за яким іде дружина (FOLLOW, а також хто віддав наказ). */
    public UUID player;
    /** Точка, де стояти (HOLD). */
    public BlockPos point;
    /** Ціль: істота (ATTACK) або поселення (DEFEND, RAID). */
    public UUID target;

    public void set(Mode m, UUID player, BlockPos point, UUID target) {
        this.mode = m;
        if (player != null) this.player = player;
        this.point = point;
        this.target = target;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putString("mode", mode.name());
        if (player != null) t.putString("player", player.toString());
        if (point != null) t.putLong("point", point.asLong());
        if (target != null) t.putString("target", target.toString());
        return t;
    }

    public static Army load(CompoundTag t) {
        Army a = new Army();
        try {
            a.mode = Mode.valueOf(t.getStringOr("mode", "HOME"));
        } catch (IllegalArgumentException e) {
            a.mode = Mode.HOME;
        }
        t.getString("player").ifPresent(s -> a.player = UUID.fromString(s));
        t.getLong("point").ifPresent(l -> a.point = BlockPos.of(l));
        t.getString("target").ifPresent(s -> a.target = UUID.fromString(s));
        // Атака на конкретну істоту після перезапуску не має сенсу.
        if (a.mode == Mode.ATTACK) a.mode = a.player != null ? Mode.FOLLOW : Mode.HOME;
        return a;
    }
}
