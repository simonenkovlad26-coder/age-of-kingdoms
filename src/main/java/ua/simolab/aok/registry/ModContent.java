package ua.simolab.aok.registry;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;
import ua.simolab.aok.AgeOfKingdoms;
import ua.simolab.aok.culture.Culture;
import ua.simolab.aok.entity.BanditEntity;
import ua.simolab.aok.entity.CitizenEntity;
import ua.simolab.aok.world.BuildingType;

public final class ModContent {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, AgeOfKingdoms.ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, AgeOfKingdoms.ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, AgeOfKingdoms.ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, AgeOfKingdoms.ID);
    private static final Map<String, RegistryObject<? extends Item>> ALL_ITEMS = new LinkedHashMap<>();

    public static final Map<Culture, RegistryObject<Item>> CHARTERS = new EnumMap<>(Culture.class);
    public static final Map<BuildingType, RegistryObject<Item>> BLUEPRINTS = new EnumMap<>(BuildingType.class);
    static {
        for (Culture c : Culture.values()) CHARTERS.put(c, item("charter_" + c.id, p -> new CharterItem(c, p.stacksTo(1))));
        for (BuildingType t : BuildingType.values())
            if (t != BuildingType.TOWN_HALL && t != BuildingType.WALL) BLUEPRINTS.put(t, item("blueprint_" + t.id, p -> new BlueprintItem(t, p.stacksTo(16))));
    }
    public static final RegistryObject<Item> COPPER_COIN = item("copper_coin", Item::new);
    public static final RegistryObject<Item> SILVER_COIN = item("silver_coin", Item::new);
    public static final RegistryObject<Item> GOLD_COIN = item("gold_coin", Item::new);
    /** Королівський смарагд: найцінніше в королівстві, за нього — найманці, легендарна зброя, мир і свята. */
    public static final RegistryObject<Item> ROYAL_EMERALD = item("royal_emerald", p -> new Item(p.rarity(net.minecraft.world.item.Rarity.RARE)));
    /** Кухоль елю й медовухи з пивоварні: можна випити (ситість, тепло й легке запаморочення). */
    public static final RegistryObject<Item> ALE = item("ale", p -> new Item(p.stacksTo(16).food(new net.minecraft.world.food.FoodProperties(2, 0.3f, true),
            net.minecraft.world.item.component.Consumables.defaultDrink().onConsume(new net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect(
                    java.util.List.of(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NAUSEA, 160), new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.RESISTANCE, 600)))).build())));
    public static final RegistryObject<Item> MEAD = item("mead", p -> new Item(p.stacksTo(16).food(new net.minecraft.world.food.FoodProperties(4, 0.6f, true),
            net.minecraft.world.item.component.Consumables.defaultDrink().onConsume(new net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect(
                    java.util.List.of(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NAUSEA, 240), new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.REGENERATION, 200)))).build())));
    public static final RegistryObject<Item> CLOTH = item("cloth", Item::new);
    public static final RegistryObject<Item> POTTERY = item("pottery", Item::new);

    public static final RegistryObject<Block> TABLE = block("settlement_table", p -> new SettlementTableBlock(p.strength(2.5f).sound(SoundType.WOOD).mapColor(MapColor.WOOD)));
    public static final Map<Culture, RegistryObject<Block>> BANNERS = new EnumMap<>(Culture.class);
    public static final Map<Culture, RegistryObject<Block>> SHIELDS = new EnumMap<>(Culture.class);
    public static final Map<Culture, RegistryObject<Block>> CRESTS = new EnumMap<>(Culture.class);
    /** Зброя дружини: у кожної культури своя. Англійці мають ще й довгий лук. */
    public static final Map<Culture, RegistryObject<Item>> WEAPONS = new EnumMap<>(Culture.class);
    public static final Map<Culture, RegistryObject<Item>> HELMETS = new EnumMap<>(Culture.class);
    public static final Map<Culture, RegistryObject<Item>> ARMORS = new EnumMap<>(Culture.class);
    public static final RegistryObject<Item> LONGBOW = item("longbow", p -> new net.minecraft.world.item.BowItem(p.durability(520)));
    public static final RegistryObject<Item> WAR_HORN = item("war_horn", p -> new WarHornItem(p.stacksTo(1)));
    /** Легендарна зброя культури: купується за смарагди, не ламається й дає силу в руці. */
    public static final Map<Culture, RegistryObject<Item>> LEGENDARY = new EnumMap<>(Culture.class);
    static {
        for (Culture c : Culture.values()) {
            // Шкода й швидкість: секира важка, гладіус швидкий, катана посередині.
            float dmg = switch (c) { case NORD -> 7f; case ENGLISH -> 5.5f; case ROMAN -> 4.5f; case JAPANESE -> 5.5f; };
            float speed = switch (c) { case NORD -> -3.0f; case ENGLISH -> -2.4f; case ROMAN -> -1.9f; case JAPANESE -> -2.2f; };
            String w = switch (c) { case NORD -> "bearded_axe"; case ENGLISH -> "arming_sword"; case ROMAN -> "gladius"; case JAPANESE -> "katana"; };
            WEAPONS.put(c, item(w, p -> new Item(p.sword(net.minecraft.world.item.ToolMaterial.IRON, dmg, speed))));
            String lw = switch (c) { case NORD -> "jarl_axe"; case ENGLISH -> "albion_sword"; case ROMAN -> "legate_gladius"; case JAPANESE -> "shogun_katana"; };
            LEGENDARY.put(c, item(lw, p -> new Item(p.sword(net.minecraft.world.item.ToolMaterial.NETHERITE, dmg + 2, speed + 0.2f)
                    .rarity(net.minecraft.world.item.Rarity.EPIC).component(net.minecraft.core.component.DataComponents.UNBREAKABLE, net.minecraft.util.Unit.INSTANCE).fireResistant())));
            var mat = armor(c);
            HELMETS.put(c, item(c.id + "_helmet", p -> new Item(p.humanoidArmor(mat, net.minecraft.world.item.equipment.ArmorType.HELMET))));
            ARMORS.put(c, item(c.id + "_armor", p -> new Item(p.humanoidArmor(mat, net.minecraft.world.item.equipment.ArmorType.CHESTPLATE))));
        }
    }

    private static net.minecraft.world.item.equipment.ArmorMaterial armor(Culture c) {
        var def = new EnumMap<net.minecraft.world.item.equipment.ArmorType, Integer>(net.minecraft.world.item.equipment.ArmorType.class);
        boolean heavy = c == Culture.ROMAN || c == Culture.JAPANESE;
        def.put(net.minecraft.world.item.equipment.ArmorType.HELMET, heavy ? 3 : 2);
        def.put(net.minecraft.world.item.equipment.ArmorType.CHESTPLATE, heavy ? 7 : 6);
        def.put(net.minecraft.world.item.equipment.ArmorType.LEGGINGS, 5);
        def.put(net.minecraft.world.item.equipment.ArmorType.BOOTS, 2);
        def.put(net.minecraft.world.item.equipment.ArmorType.BODY, 6);
        return new net.minecraft.world.item.equipment.ArmorMaterial(heavy ? 18 : 16, def, 9, net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_IRON, heavy ? 0.5f : 0f, 0f,
                net.minecraft.tags.ItemTags.REPAIRS_IRON_ARMOR,
                net.minecraft.resources.ResourceKey.create(net.minecraft.world.item.equipment.EquipmentAssets.ROOT_ID, AgeOfKingdoms.id(c.id)));
    }

    /** Справжні щити з гербом культури: блокують удари так само, як звичайний щит. */
    public static final Map<Culture, RegistryObject<Item>> WAR_SHIELDS = new EnumMap<>(Culture.class);
    static {
        for (Culture c : Culture.values()) WAR_SHIELDS.put(c, item(c.id + "_war_shield", p -> new net.minecraft.world.item.ShieldItem(p.durability(c == Culture.ROMAN ? 420 : 336)
                .component(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS, net.minecraft.world.item.Items.SHIELD.components().get(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS))
                .repairable(net.minecraft.tags.ItemTags.PLANKS).equippableUnswappable(net.minecraft.world.entity.EquipmentSlot.OFFHAND))));
    }
    static {
        for (Culture c : Culture.values()) {
            BANNERS.put(c, block(c.id + "_banner", p -> new DecorBlock(DecorBlock.Kind.BANNER, deco(p))));
            SHIELDS.put(c, block(c.id + "_shield", p -> new DecorBlock(DecorBlock.Kind.WALL, deco(p))));
            CRESTS.put(c, block(c.id + "_crest", p -> new DecorBlock(DecorBlock.Kind.WALL, deco(p))));
        }
    }
    public static final RegistryObject<Block> CARVED_TIMBER = block("carved_timber", p -> new RotatedPillarBlock(wood(p)));
    public static final RoofSet NORD_SHINGLES = roof("nord_shingles", ModContent::wood);
    public static final RegistryObject<Block> TIMBER_FRAME = block("timber_frame", p -> new Block(wood(p)));
    public static final RegistryObject<Block> PLASTER = block("plaster", p -> new Block(stone(p)));
    public static final RoofSet CLAY_TILES = roof("clay_tiles", ModContent::stone);
    public static final RoofSet MARBLE = roof("marble", ModContent::stone);
    public static final RegistryObject<Block> MARBLE_PILLAR = block("marble_pillar", p -> new RotatedPillarBlock(stone(p)));
    public static final RoofSet ROMAN_TILES = roof("roman_tiles", ModContent::stone);
    public static final RoofSet KAWARA_TILES = roof("kawara_tiles", ModContent::stone);
    public static final RegistryObject<Block> SHOJI = block("shoji", p -> new Block(p.strength(0.6f).sound(SoundType.BAMBOO_WOOD).lightLevel(s -> 4)));

    public static final RegistryObject<EntityType<CitizenEntity>> CITIZEN = ENTITIES.register("citizen", () ->
            EntityType.Builder.<CitizenEntity>of(CitizenEntity::new, MobCategory.MISC).sized(0.6f, 1.9f).eyeHeight(1.65f)
                    .clientTrackingRange(8).noSave().noSummon().noLootTable().build(ENTITIES.key("citizen")));
    public static final RegistryObject<EntityType<ua.simolab.aok.entity.ShipEntity>> SHIP = ENTITIES.register("ship", () ->
            EntityType.Builder.<ua.simolab.aok.entity.ShipEntity>of(ua.simolab.aok.entity.ShipEntity::new, MobCategory.MISC).sized(3.5f, 1.2f).eyeHeight(1f)
                    .clientTrackingRange(10).noLootTable().build(ENTITIES.key("ship")));
    /** Облогові знаряддя: таран, катапульта, требушет; і камінь, яким вони стріляють. */
    public static final RegistryObject<EntityType<ua.simolab.aok.entity.SiegeEntity>> RAM = siege("ram", 2.6f, 2.4f);
    public static final RegistryObject<EntityType<ua.simolab.aok.entity.SiegeEntity>> CATAPULT = siege("catapult", 2.4f, 2.2f);
    public static final RegistryObject<EntityType<ua.simolab.aok.entity.SiegeEntity>> TREBUCHET = siege("trebuchet", 3.2f, 5.5f);
    public static final RegistryObject<EntityType<ua.simolab.aok.entity.SiegeStone>> SIEGE_STONE = ENTITIES.register("siege_stone", () ->
            EntityType.Builder.<ua.simolab.aok.entity.SiegeStone>of(ua.simolab.aok.entity.SiegeStone::new, MobCategory.MISC).sized(0.8f, 0.8f)
                    .clientTrackingRange(12).updateInterval(2).noSave().noLootTable().build(ENTITIES.key("siege_stone")));

    private static RegistryObject<EntityType<ua.simolab.aok.entity.SiegeEntity>> siege(String id, float w, float h) {
        return ENTITIES.register(id, () -> EntityType.Builder.<ua.simolab.aok.entity.SiegeEntity>of(ua.simolab.aok.entity.SiegeEntity::new, MobCategory.MISC)
                .sized(w, h).eyeHeight(h * 0.6f).clientTrackingRange(10).noLootTable().build(ENTITIES.key(id)));
    }

    /** Кораблі культур: довгий корабель, ког, галера, атакебуне. */
    public static final Map<Culture, RegistryObject<Item>> SHIPS = new EnumMap<>(Culture.class);
    static {
        for (Culture c : Culture.values()) SHIPS.put(c, item(c.id + "_ship", p -> new ShipItem(c, p.stacksTo(1))));
    }
    public static final RegistryObject<EntityType<ua.simolab.aok.entity.VisitorEntity>> VISITOR = ENTITIES.register("visitor", () ->
            EntityType.Builder.<ua.simolab.aok.entity.VisitorEntity>of(ua.simolab.aok.entity.VisitorEntity::new, MobCategory.MISC).sized(0.6f, 1.9f).eyeHeight(1.65f)
                    .clientTrackingRange(8).noSave().noSummon().noLootTable().build(ENTITIES.key("visitor")));
    public static final RegistryObject<EntityType<BanditEntity>> BANDIT = ENTITIES.register("bandit", () ->
            EntityType.Builder.<BanditEntity>of(BanditEntity::new, MobCategory.MONSTER).sized(0.6f, 1.9f).eyeHeight(1.65f)
                    .clientTrackingRange(8).noLootTable().build(ENTITIES.key("bandit")));

    static {
        TABS.register("main", () -> CreativeModeTab.builder().title(Component.translatable("itemGroup." + AgeOfKingdoms.ID))
                .icon(() -> CHARTERS.get(Culture.NORD).get().getDefaultInstance())
                .displayItems((params, out) -> ALL_ITEMS.values().forEach(i -> out.accept(i.get()))).build());
    }

    public record RoofSet(RegistryObject<Block> full, RegistryObject<Block> stairs, RegistryObject<Block> slab) {}

    private static final class Stairs extends StairBlock {
        Stairs(Block base, BlockBehaviour.Properties p) { super(base.defaultBlockState(), p); }
    }

    private static BlockBehaviour.Properties wood(BlockBehaviour.Properties p) { return p.strength(2f, 3f).sound(SoundType.WOOD).mapColor(MapColor.WOOD).ignitedByLava(); }
    private static BlockBehaviour.Properties stone(BlockBehaviour.Properties p) { return p.strength(1.5f, 6f).sound(SoundType.STONE).mapColor(MapColor.STONE); }
    private static BlockBehaviour.Properties deco(BlockBehaviour.Properties p) { return p.strength(0.8f).sound(SoundType.WOOD).noOcclusion().noCollision(); }

    private static RoofSet roof(String id, Function<BlockBehaviour.Properties, BlockBehaviour.Properties> props) {
        RegistryObject<Block> full = block(id, p -> new Block(props.apply(p)));
        return new RoofSet(full, block(id + "_stairs", p -> new Stairs(full.get(), props.apply(p))), block(id + "_slab", p -> new SlabBlock(props.apply(p))));
    }

    private static RegistryObject<Block> block(String id, Function<BlockBehaviour.Properties, Block> make) {
        RegistryObject<Block> b = BLOCKS.register(id, () -> make.apply(BlockBehaviour.Properties.of().setId(BLOCKS.key(id))));
        item(id, p -> new BlockItem(b.get(), p.useBlockDescriptionPrefix()));
        return b;
    }

    private static RegistryObject<Item> item(String id, Function<Item.Properties, Item> make) {
        RegistryObject<Item> i = ITEMS.register(id, () -> make.apply(new Item.Properties().setId(ITEMS.key(id))));
        ALL_ITEMS.put(id, i);
        return i;
    }

    public static void register(BusGroup bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        TABS.register(bus);
    }

    private ModContent() {}
}
