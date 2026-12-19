package ua.simolab.aok.world;

import net.minecraft.network.chat.Component;
import ua.simolab.aok.AgeOfKingdoms;

public enum BuildingType {
    TOWN_HALL("town_hall", 0, 0, 1, 4, "builder", 1),
    HOUSE("house", 24, 16, 1, 4, "", 0),
    /** Двір будівельників: кожен рівень — ще двоє майстрів, які беруть окремі будови. */
    BUILDER_YARD("builder_yard", 20, 12, 1, 2, "builder", 2),
    FARM("farm", 8, 0, 1, 0, "farmer", 2),
    BAKERY("bakery", 24, 32, 1, 0, "baker", 2),
    LUMBER_CAMP("lumber_camp", 12, 0, 1, 0, "lumberjack", 2),
    MINE("mine", 24, 8, 1, 0, "miner", 2),
    SMITHY("smithy", 24, 40, 1, 0, "blacksmith", 1),
    MARKET("market", 24, 0, 1, 0, "trader", 1),
    BARRACKS("barracks", 40, 48, 1, 3, "guard", 3),
    WELL("well", 4, 20, 1, 0, "", 0),
    SAWMILL("sawmill", 28, 12, 1, 0, "sawyer", 2),
    BREWERY("brewery", 30, 16, 1, 0, "brewer", 2),
    APIARY("apiary", 16, 4, 1, 0, "beekeeper", 1),
    SHEEPFOLD("sheepfold", 24, 4, 1, 0, "shepherd", 2),
    WEAVERY("weavery", 28, 8, 2, 0, "weaver", 2),
    POTTERY("pottery", 16, 20, 1, 0, "potter", 2),
    CHARCOAL("charcoal", 12, 20, 1, 0, "collier", 2),
    STABLE("stable", 36, 8, 2, 0, "groom", 2),
    SCHOOL("school", 30, 24, 2, 0, "teacher", 1),
    INFIRMARY("infirmary", 26, 30, 2, 2, "healer", 2),
    STONEMASON("stonemason", 16, 24, 1, 0, "stonemason", 2),
    TANNERY("tannery", 20, 16, 1, 0, "tanner", 2),
    /** Осадний двір: тут стоять облогові знаряддя, кожне на своєму місці, а не катаються вулицями. */
    SIEGE_YARD("siege_yard", 40, 24, 1, 0, "", 0),
    WAREHOUSE("warehouse", 36, 16, 1, 0, "", 0),
    /** Скарбниця: зберігає королівські смарагди, дає дохід і гордість городян; біля дверей завжди варта. */
    TREASURY("treasury", 24, 72, 2, 0, "", 0),
    GRANARY("granary", 28, 8, 1, 0, "", 0),
    HUNTER_LODGE("hunter_lodge", 16, 4, 1, 0, "hunter", 2),
    FISHERY("fishery", 20, 0, 1, 0, "fisher", 2),
    WATCHTOWER("watchtower", 16, 32, 1, 0, "guard", 1),
    TAVERN("tavern", 36, 24, 2, 2, "innkeeper", 1),
    TEMPLE("temple", 32, 64, 2, 0, "priest", 1),
    BATHHOUSE("bathhouse", 24, 40, 2, 0, "", 0),
    SHIPYARD("shipyard", 40, 24, 2, 0, "shipwright", 1),
    /** Мур навколо поселення. Вартість рахується від довжини, див. Walls. */
    WALL("wall", 0, 0, 1, 0, "", 0);

    public static final int MAX_LEVEL = 3;

    /** Чи можна поліпшувати. Мур розширюють новим кільцем, а не рівнем. */
    public boolean upgradable() { return this != WALL; }

    /** Монети майстрам за роботу, крім матеріалу. */
    public int coins(int level) { return level <= 1 ? 10 + (logs + cobble) / 2 : 30 * level + (logs + cobble) / 2; }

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
