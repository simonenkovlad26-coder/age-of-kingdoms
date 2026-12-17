package ua.simolab.aok.core.faction;

import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Єдине джерело гербів. Знамено, щит, вітрило чи вивіска зберігають лише id фракції,
 * тому зміна герба або власника поселення оновлює все одразу.
 */
public final class Heraldry {
    private final Map<UUID, Emblem> emblems = new TreeMap<>();
    private final Map<UUID, UUID> settlementOwner = new TreeMap<>();
    private int revision;

    public void setEmblem(UUID faction, Emblem emblem) {
        for (Map.Entry<UUID, Emblem> e : emblems.entrySet())
            if (!e.getKey().equals(faction) && e.getValue().equals(emblem)) throw new IllegalArgumentException("emblem already used");
        if (!emblem.equals(emblems.put(faction, emblem))) revision++;
    }

    public void setOwner(UUID settlement, UUID faction) {
        if (!emblems.containsKey(faction)) throw new IllegalArgumentException("unknown faction");
        if (!faction.equals(settlementOwner.put(settlement, faction))) revision++;
    }

    public Optional<Emblem> ofFaction(UUID faction) { return Optional.ofNullable(emblems.get(faction)); }

    public Optional<Emblem> ofSettlement(UUID settlement) {
        return Optional.ofNullable(settlementOwner.get(settlement)).map(emblems::get);
    }

    /** Клієнт перемальовує знамена лише тоді, коли номер змінився. */
    public int revision() { return revision; }
}
