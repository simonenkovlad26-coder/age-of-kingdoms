package ua.simolab.aok.world;

import net.minecraft.network.chat.Component;
import ua.simolab.aok.AgeOfKingdoms;

public enum BuildingType {
    TOWN_HALL("town_hall", 0, 0, 1, 4, "builder", 1),
    HOUSE("house", 24, 16, 1, 4, "", 0),
    FARM("farm", 8, 0, 1, 0, "farmer", 2),
    BAKERY("bakery", 24, 32, 1, 0, "baker", 2),
    LUMBER_CAMP("lumber_camp", 12, 0, 1, 0, "lumberjack", 2),
    MINE("mine", 24, 8, 1, 0, "miner", 2),
    SMITHY("smithy", 24, 40, 1, 0, "blacksmith", 1),
    MARKET("market", 24, 0, 1, 0, "trader", 1),
    BARRACKS("barracks", 40, 48, 1, 3, "guard", 3);

    public final String id;
    public final int logs;
    public final int cobble;
    public final int stage;
    public final int beds;
    public final String profession;
    public final int jobs;

    BuildingType(String id, int logs, int cobble, int stage, int beds, String profession, int jobs) {
        this.id = id;
        this.logs = logs;
        this.cobble = cobble;
        this.stage = stage;
        this.beds = beds;
        this.profession = profession;
        this.jobs = jobs;
    }

    public Component title() { return Component.translatable("building." + AgeOfKingdoms.ID + "." + id); }

    public static BuildingType byId(String id) {
        for (BuildingType t : values()) if (t.id.equals(id)) return t;
        return HOUSE;
    }
}
