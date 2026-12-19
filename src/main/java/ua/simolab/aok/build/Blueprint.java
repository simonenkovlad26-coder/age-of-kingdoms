package ua.simolab.aok.build;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import ua.simolab.aok.culture.Culture;
import ua.simolab.aok.registry.ModContent;
import ua.simolab.aok.world.BuildingType;

/**
 * Креслення будівлі в місцевих координатах: фасад дивиться на північ (z = 0), x = 0 посередині, y = -1 рівень землі.
 * Те саме креслення завжди дає той самий порядок блоків, тому для збереження досить номера кроку.
 */
public final class Blueprint {
    public record Step(BlockPos pos, BlockState state) {}

    private final Map<BlockPos, BlockState> main = new LinkedHashMap<>();
    private final Map<BlockPos, BlockState> late = new LinkedHashMap<>();
    /** Робочі місця, ліжка та грядки. */
    public final List<BlockPos> work = new ArrayList<>();
    public final List<BlockPos> beds = new ArrayList<>();
    public final List<BlockPos> crops = new ArrayList<>();
    /** Пости варти: де стоять вартові (у місцевих координатах). */
    public final List<BlockPos> posts = new ArrayList<>();
    /** Вид будівлі (0..3): різні хати в одному селі. */
    private int variant;
    /** Мур кладуть стовпчик за стовпчиком уздовж кільця, а не шарами. */
    private boolean ordered;
    private int level = 1;
    /** Розмір основної коробки для прибудов під час поліпшення. */
    private int bw, bd;
    private final Culture culture;
    private final Style s;
    private int lift;
    public BlockPos min = BlockPos.ZERO;
    public BlockPos max = BlockPos.ZERO;

    /** Чий герб на прапорах, щитах і знаменах: культура будівель або нового володаря міста. */
    private Culture arms;

    private Blueprint(Culture culture) {
        this.culture = culture;
        this.arms = culture;
        this.s = Style.of(culture);
    }

    public static Blueprint of(Culture culture, BuildingType type) { return of(culture, type, 1); }

    public static Blueprint of(Culture culture, BuildingType type, int level) { return of(culture, type, level, 0); }

    public static Blueprint of(Culture culture, BuildingType type, int level, int variant) { return of(culture, type, level, variant, culture); }

    public static Blueprint of(Culture culture, BuildingType type, int level, int variant, Culture arms) {
        Blueprint b = new Blueprint(culture);
        b.arms = arms == null ? culture : arms;
        b.level = level;
        b.variant = variant;
        switch (type) {
            case TOWN_HALL -> b.townHall();
            case HOUSE -> b.house();
            case FARM -> b.farm();
            case BAKERY -> b.bakery();
            case LUMBER_CAMP -> b.lumberCamp();
            case MINE -> b.mine();
            case SMITHY -> b.smithy();
            case MARKET -> b.market();
            case BARRACKS -> b.barracks();
            case WELL -> b.well();
            case WAREHOUSE -> b.warehouse();
            case GRANARY -> b.granary();
            case HUNTER_LODGE -> b.hunterLodge();
            case BUILDER_YARD -> b.builderYard();
            case TREASURY -> b.treasury();
            case SAWMILL -> b.sawmill();
            case BREWERY -> b.brewery();
            case APIARY -> b.apiary();
            case SHEEPFOLD -> b.sheepfold();
            case WEAVERY -> b.weavery();
            case POTTERY -> b.pottery();
            case CHARCOAL -> b.charcoal();
            case STABLE -> b.stable();
            case SCHOOL -> b.school();
            case INFIRMARY -> b.infirmary();
            case STONEMASON -> b.stonemason();
            case TANNERY -> b.tannery();
            case SIEGE_YARD -> b.siegeYard();
            case FISHERY -> b.fishery();
            case WATCHTOWER -> b.watchtower();
            case TAVERN -> b.tavern();
            case TEMPLE -> b.temple();
            case BATHHOUSE -> b.bathhouse();
            case SHIPYARD -> b.shipyard();
            case WALL -> {}
        }
        if (type != BuildingType.TOWN_HALL && type != BuildingType.WALL) b.improve(type);
        b.bounds();
        return b;
    }

    private void bounds() {
        Blueprint b = this;
        int x0 = 0, y0 = 0, z0 = 0, x1 = 0, y1 = 0, z1 = 0;
        for (Step st : b.steps()) {
            x0 = Math.min(x0, st.pos.getX()); x1 = Math.max(x1, st.pos.getX());
            y0 = Math.min(y0, st.pos.getY()); y1 = Math.max(y1, st.pos.getY());
            z0 = Math.min(z0, st.pos.getZ()); z1 = Math.max(z1, st.pos.getZ());
        }
        b.min = new BlockPos(x0, y0, z0);
        b.max = new BlockPos(x1, y1, z1);
    }

    /** Знизу вгору, а двері, ліжка, світло та прикраси наприкінці. */
    public List<Step> steps() {
        List<Step> out = new ArrayList<>();
        main.forEach((p, st) -> out.add(new Step(p, st)));
        if (!ordered) out.sort(Comparator.comparingInt(st -> st.pos.getY()));
        late.forEach((p, st) -> out.add(new Step(p, st)));
        return out;
    }

    public static Rotation facing(Direction front) {
        return switch (front) {
            case EAST -> Rotation.CLOCKWISE_90;
            case SOUTH -> Rotation.CLOCKWISE_180;
            case WEST -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    // ---- прості дії

    private void put(int x, int y, int z, BlockState st) {
        BlockPos p = new BlockPos(x, y + lift, z);
        late.remove(p);
        main.put(p, st);
    }

    private void put(int x, int y, int z, Block b) { put(x, y, z, b.defaultBlockState()); }

    private void deco(int x, int y, int z, BlockState st) {
        BlockPos p = new BlockPos(x, y + lift, z);
        main.remove(p);
        late.remove(p);
        late.put(p, st);
    }

    private void fill(int x0, int y0, int z0, int x1, int y1, int z1, Block b) {
        for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) put(x, y, z, b);
    }

    private static BlockState stair(Block b, Direction up) { return b.defaultBlockState().setValue(StairBlock.FACING, up); }

    private static BlockState slab(Block b, boolean top) { return b.defaultBlockState().setValue(SlabBlock.TYPE, top ? SlabType.TOP : SlabType.BOTTOM); }

    private static BlockState wall(Block b, Direction out) { return b.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, out); }

    private void crest(int x, int y, int z) { deco(x, y, z, wall(ModContent.CRESTS.get(arms).get(), Direction.NORTH)); }

    private void shield(int x, int y, int z) { deco(x, y, z, wall(ModContent.SHIELDS.get(arms).get(), Direction.NORTH)); }

    private final List<BlockPos> banners = new ArrayList<>();

    private void banner(int x, int z) {
        // Два стяги впритул один до одного виглядають як подвоєний: другий не ставимо.
        for (BlockPos b : banners) if (Math.abs(b.getX() - x) <= 2 && Math.abs(b.getZ() - z) <= 2) return;
        banners.add(new BlockPos(x, 0, z));
        put(x, -1, z, s.foundation());
        put(x, 0, z, s.fence());
        put(x, 1, z, s.fence());
        deco(x, 2, z, wall(ModContent.BANNERS.get(arms).get(), Direction.NORTH));
    }

    /** Емблеми для великого стягу, 18×12: літера — колір вовни. */
    private static final java.util.Map<Culture, String[]> FLAGS = java.util.Map.of(
            Culture.NORD, new String[] {
                    "BBBBBBBBBBBBBBBBBB", "BBBBBBWWWWWWBBBBBB", "BBBBWWWWWWWWWWBBBB", "BBBWWWWWKKWWWWWBBB", "BBWWWKKKKKKKKWWWBB", "BBWWKKKKKKKKKKWWBB",
                    "BBWWWWWKKKKWWWWWBB", "BBWWWWKKWWKKWWWWBB", "BBBWWWKWWWWKWWWBBB", "BBBBWWWWWWWWWWBBBB", "BBBBBBWWWWWWBBBBBB", "BBBBBBBBBBBBBBBBBB"},
            Culture.ENGLISH, new String[] {
                    "WWWWWWWRRRRWWWWWWW", "WWWWWWWRRRRWWWWWWW", "WWWWWWWRRRRWWWWWWW", "WWWWWWWRRRRWWWWWWW", "RRRRRRRRRRRRRRRRRR", "RRRRRRRRRRRRRRRRRR",
                    "RRRRRRRRRRRRRRRRRR", "RRRRRRRRRRRRRRRRRR", "WWWWWWWRRRRWWWWWWW", "WWWWWWWRRRRWWWWWWW", "WWWWWWWRRRRWWWWWWW", "WWWWWWWRRRRWWWWWWW"},
            Culture.ROMAN, new String[] {
                    "RRRRRRRRRRRRRRRRRR", "RYRRRRRRYYRRRRRRYR", "RRRRRRRYYYYRRRRRRR", "RRYYYRRRYYRRRYYYRR", "RRRYYYYYYYYYYYYRRR", "RRRRYYYYYYYYYYRRRR",
                    "RRRRRRYYYYYYRRRRRR", "RRRRRRRYYYYRRRRRRR", "RRRRRRYYRRYYRRRRRR", "RRRRRRRRRRRRRRRRRR", "RYRRRRRRRRRRRRRRYR", "RRRRRRRRRRRRRRRRRR"},
            Culture.JAPANESE, new String[] {
                    "WWWWWWWWWWWWWWWWWW", "WWWWWWWWKKWWWWWWWW", "WWWWWWWKKKKWWWWWWW", "WWWWKKWWKKWWKKWWWW", "WWWKKKKWWWWKKKKWWW", "WWWWKKWWKKWWKKWWWW",
                    "WWWWWWWKKKKWWWWWWW", "WWWWKKWWKKWWKKWWWW", "WWWKKKKWWWWKKKKWWW", "WWWWKKWWWWWWKKWWWW", "WWWWWWWWWWWWWWWWWW", "WWWWWWWWWWWWWWWWWW"});

    /**
     * Великий стяг біля ратуші: щогла 44 блоки, полотнище 18×12 з гербом культури.
     * Полотнище хвилею виступає вперед-назад, тож видно об'єм і здалеку.
     */
    private void flag() {
        int px = -10, pz = -3, top = 44;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            put(px + dx, -1, pz + dz, s.foundation());
            if (dx != 0 || dz != 0) put(px + dx, 0, pz + dz, Blocks.STONE_BRICK_SLAB);
        }
        put(px, 0, pz, Blocks.STONE_BRICKS);
        for (int y = 1; y <= top; y++) put(px, y, pz, y % 2 == 0 ? Blocks.STRIPPED_SPRUCE_LOG : Blocks.SPRUCE_LOG);
        put(px, top + 1, pz, Blocks.GOLD_BLOCK);
        put(px, top + 2, pz, Blocks.LANTERN);
        String[] art = FLAGS.get(arms);
        for (int j = 0; j < art.length; j++) for (int i = 0; i < art[j].length(); i++) {
            Block w = switch (art[j].charAt(i)) {
                case 'B' -> Blocks.BLUE_WOOL;
                case 'W' -> Blocks.WHITE_WOOL;
                case 'K' -> Blocks.BLACK_WOOL;
                case 'R' -> Blocks.RED_WOOL;
                case 'Y' -> Blocks.YELLOW_WOOL;
                default -> Blocks.GRAY_WOOL;
            };
            int wave = (int) Math.round(Math.sin(i * 0.55) * 1.2);
            put(px + 1 + i, top - 1 - j, pz + wave, w);
        }
    }

    private void door(int x, int z) {
        BlockState d = s.door().defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH);
        deco(x, 0, z, d.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        deco(x, 1, z, d.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }

    private void bed(int x, int z) {
        BlockState b = s.bed().defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH);
        deco(x, 0, z, b.setValue(BedBlock.PART, BedPart.FOOT));
        deco(x, 0, z + 1, b.setValue(BedBlock.PART, BedPart.HEAD));
        beds.add(new BlockPos(x, lift, z + 1));
    }

    private void torch(int x, int y, int z, Direction out) { deco(x, y, z, Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, out)); }

    private void lantern(int x, int y, int z, boolean hanging) { deco(x, y, z, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, hanging)); }

    private void barrel(int x, int y, int z) { put(x, y, z, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP)); }

    private void work(int x, int z) { work.add(new BlockPos(x, lift, z)); }

    private void post(int x, int y, int z) { posts.add(new BlockPos(x, y + lift, z)); }

    // ---- частини будівель

    private void floor(int hw, int d) {
        for (int z = 0; z < d; z++) for (int x = -hw; x <= hw; x++)
            put(x, -1, z, Math.abs(x) == hw || z == 0 || z == d - 1 ? s.foundation() : s.floor());
    }

    private void walls(int hw, int d, int y0, int h, Block wall, boolean stoneFoot) {
        for (int y = y0; y < y0 + h; y++) for (int z = 0; z < d; z++) for (int x = -hw; x <= hw; x++) {
            boolean side = Math.abs(x) == hw, end = z == 0 || z == d - 1;
            if (!side && !end) continue;
            boolean post = side && end || (side ? z % 4 == 0 : (x + hw) % 4 == 0 && Math.abs(x) > 1);
            boolean bay = side ? z % 4 == 2 && z < d - 1 : z == d - 1 && (x + hw) % 4 == 2;
            boolean glass = bay && y - y0 == 1 && !post;
            put(x, y, z, post ? s.post() : glass ? s.window() : stoneFoot && y == 0 ? s.foundation() : wall);
        }
    }

    /** Двосхилий дах: базовий рівень y це верхній ряд стін. */
    private void gable(int hw, int d, int y, Block fill, int front, int back) {
        for (int i = 0; i <= hw + 1; i++) {
            int x = hw + 1 - i;
            for (int z = -front; z < d + back; z++) {
                if (x == 0) put(0, y + i, z, slab(s.roof().slab().get(), false));
                else {
                    put(-x, y + i, z, stair(s.roof().stairs().get(), Direction.EAST));
                    put(x, y + i, z, stair(s.roof().stairs().get(), Direction.WEST));
                }
            }
            if (i > 0) for (int a = -x + 1; a < x; a++) {
                put(a, y + i, 0, a == 0 ? s.post() : fill);
                put(a, y + i, d - 1, fill);
            }
        }
    }

    /** Перехрещені дошки на гребені, як у скандинавських довгих домів. */
    private void horns(int y, int z) {
        Block f = ModContent.CARVED_TIMBER.get();
        put(0, y, z, f);
        for (int k = 1; k <= 2; k++) {
            put(-k, y + k, z, stair(Blocks.SPRUCE_STAIRS, Direction.WEST));
            put(k, y + k, z, stair(Blocks.SPRUCE_STAIRS, Direction.EAST));
        }
    }

    /** Пологий римський дах із фронтоном. */
    private void lowRoof(int hw, int d, int y, int front) {
        for (int i = 0; i <= hw + 1; i++) {
            int x = hw + 1 - i, yy = y + i / 2;
            for (int z = -front; z <= d; z++) for (int sign = -1; sign <= 1; sign += 2) put(sign * x, yy, z, slab(s.roof().slab().get(), i % 2 == 1));
            if (yy > y || i % 2 == 1) for (int a = -x + 1; a < x; a++) for (int k = y; k <= yy; k++) {
                if (k == yy && i % 2 == 1 && Math.abs(a) >= x - 1) continue;
                BlockPos at = new BlockPos(a, k + lift, 1 - front);
                if (!main.containsKey(at)) put(a, k, 1 - front, s.wall());
                if (!main.containsKey(new BlockPos(a, k + lift, d - 1))) put(a, k, d - 1, s.wall());
            }
        }
    }

    /** Чотирисхилий японський дах: м'який звис і підняті кути. */
    private void hip(int hw, int z0, int z1, int y) {
        int x0 = hw + 2, a0 = z0 - 2, a1 = z1 + 2;
        for (int i = 0; x0 - i >= 0 && a0 + i <= a1 - i; i++) {
            int x = x0 - i, f = a0 + i, b = a1 - i;
            int yy = y + i / 2;
            for (int px = -x; px <= x; px++) for (int z = f; z <= b; z++) {
                if (Math.abs(px) != x && z != f && z != b) continue;
                put(px, yy, z, slab(s.roof().slab().get(), i % 2 == 1));
            }
        }
        for (int sx = -1; sx <= 1; sx += 2) {
            put(sx * x0, y, a0, s.roof().full().get());
            put(sx * x0, y, a1, s.roof().full().get());
        }
    }

    private void roof(int hw, int d, int h, Block fill) {
        switch (culture) {
            case ROMAN -> lowRoof(hw, d, h, 1);
            case JAPANESE -> hip(hw, 0, d - 1, h - 1);
            default -> gable(hw, d, h - 1, fill, 1, 1);
        }
    }

    private void basicHouse(int hw, int d, int h) {
        bw = hw;
        bd = d;
        if (culture == Culture.JAPANESE) h++;
        floor(hw, d);
        if (culture == Culture.ENGLISH) {
            walls(hw, d, 0, h, s.wall(), false);
            walls(hw, d, h, 3, s.upper(), false);
            for (int z = 1; z < d - 1; z++) for (int x = -hw + 1; x < hw; x++) put(x, h, z, slab(s.slab(), true));
            roof(hw, d, h + 3, s.upper());
        } else {
            walls(hw, d, 0, h, s.wall(), culture == Culture.NORD);
            roof(hw, d, h, culture == Culture.NORD ? s.wall() : s.upper());
        }
        door(0, 0);
        put(0, 2, 0, s.post());
        put(0, -1, -1, s.path());
        torch(-hw + 1, 2, 1, Direction.SOUTH);
        torch(hw - 1, 2, d - 2, Direction.NORTH);
        torch(1, 2, -1, Direction.NORTH);
    }

    // ---- будівлі

    private void townHall() {
        flag();
        switch (culture) {
            case NORD -> {
                floor(5, 17);
                walls(5, 17, 0, 5, s.wall(), true);
                gable(5, 17, 4, s.wall(), 2, 1);
                horns(10, -2);
                horns(10, 17);
                door(0, 0);
                put(0, 2, 0, s.post());
                put(-1, 2, 0, s.post());
                put(1, 2, 0, s.post());
                for (int y = 0; y < 2; y++) { put(-1, y, 0, ModContent.CARVED_TIMBER.get()); put(1, y, 0, ModContent.CARVED_TIMBER.get()); }
                crest(0, 5, -1);
                shield(-3, 1, -1); shield(3, 1, -1); shield(-3, 3, -1); shield(3, 3, -1);
                for (int z = 5; z <= 9; z += 4) put(0, -1, z, Blocks.CAMPFIRE);
            }
            case ENGLISH -> {
                floor(5, 13);
                walls(5, 13, 0, 4, s.wall(), false);
                walls(5, 13, 4, 4, s.upper(), false);
                for (int z = 1; z < 12; z++) for (int x = -4; x <= 4; x++) put(x, 4, z, slab(s.slab(), true));
                for (int x = -3; x <= 3; x += 2) put(x, 5, 0, x == -1 || x == 1 ? s.upper() : s.window());
                gable(5, 13, 7, s.upper(), 1, 1);
                door(0, 0);
                put(0, 2, 0, s.post()); put(-1, 2, 0, s.post()); put(1, 2, 0, s.post());
                for (int y = 0; y < 2; y++) { put(-1, y, 0, s.post()); put(1, y, 0, s.post()); }
                crest(0, 8, -1);
                shield(-3, 2, -1); shield(3, 2, -1);
                for (int y = 0; y < 15; y++) put(4, y, 11, Blocks.BRICKS);
            }
            case ROMAN -> {
                for (int z = -4; z <= 15; z++) for (int x = -8; x <= 8; x++) put(x, -1, z, s.foundation());
                lift = 1;
                for (int z = -3; z < 15; z++) for (int x = -7; x <= 7; x++) put(x, -1, z, s.foundation());
                for (int x = -2; x <= 2; x++) { lift = 0; put(x, 0, -4, stair(ModContent.MARBLE.stairs().get(), Direction.SOUTH)); lift = 1; }
                floor(6, 14);
                walls(6, 14, 0, 6, s.wall(), false);
                for (int x : new int[] {-6, -3, 3, 6}) for (int y = 0; y < 6; y++) put(x, y, -3, ModContent.MARBLE_PILLAR.get());
                for (int z = -3; z <= 0; z++) for (int x = -6; x <= 6; x++) if (z < 0) put(x, 5, z, slab(ModContent.MARBLE.slab().get(), true));
                for (int x : new int[] {-6, -3, 3, 6}) put(x, 5, -3, ModContent.MARBLE_PILLAR.get());
                lowRoof(6, 14, 6, 4);
                door(0, 0);
                crest(0, 7, -4);
                shield(-2, 2, -1); shield(2, 2, -1);
            }
            case JAPANESE -> {
                for (int z = -2; z <= 12; z++) for (int x = -8; x <= 8; x++) put(x, -1, z, s.foundation());
                for (int z = -1; z <= 11; z++) for (int x = -7; x <= 7; x++) put(x, 0, z, s.foundation());
                for (int x = -1; x <= 1; x++) put(x, 0, -2, stair(Blocks.COBBLESTONE_STAIRS, Direction.SOUTH));
                lift = 1;
                floor(6, 11);
                walls(6, 11, 0, 4, s.wall(), false);
                for (int x : new int[] {-4, -3, 3, 4}) put(x, 1, 0, s.window());
                for (int z = 2; z <= 8; z++) for (int x = -4; x <= 4; x++) put(x, 4, z, s.planks());
                hip(6, 0, 10, 3);
                for (int y = 4; y < 9; y++) for (int z = 3; z <= 7; z++) for (int x = -3; x <= 3; x++) {
                    boolean edge = Math.abs(x) == 3 || z == 3 || z == 7;
                    if (!edge) { if (y > 4 && y < 8) put(x, y, z, Blocks.AIR); continue; }
                    boolean post = Math.abs(x) == 3 && (z == 3 || z == 7);
                    put(x, y, z, post ? s.post() : y == 7 && (x == -1 || x == 1 || z == 5) ? s.window() : s.wall());
                }
                hip(3, 3, 7, 8);
                door(0, 0);
                put(0, 2, 0, s.post());
                crest(0, 7, 2);
                shield(-2, 1, -1); shield(2, 1, -1);
            }
        }
        int d = switch (culture) { case NORD -> 17; case ENGLISH -> 13; case ROMAN -> 14; default -> 11; };
        int hw = culture == Culture.NORD || culture == Culture.ENGLISH ? 5 : 6;
        put(0, 0, d - 3, ModContent.TABLE.get());
        barrel(-hw + 1, 0, 1); barrel(-hw + 1, 1, 1); barrel(hw - 1, 0, 1);
        bed(-hw + 1, d - 4); bed(hw - 1, d - 4); bed(-hw + 1, d - 7); bed(hw - 1, d - 7);
        torch(-hw + 1, 2, d / 2 + 1, Direction.EAST); torch(hw - 1, 2, d / 2 + 1, Direction.WEST);
        torch(-2, 2, 1, Direction.SOUTH); torch(2, 2, 1, Direction.SOUTH); torch(0, 2, d - 2, Direction.NORTH);
        work(0, d - 5);
        lift = 0;
        int front = culture == Culture.ROMAN ? -6 : -4;
        banner(-hw - 1, front);
        banner(hw + 1, front);
        for (int z = front; z < (culture == Culture.ROMAN ? -4 : culture == Culture.JAPANESE ? -2 : 0); z++) for (int x = -1; x <= 1; x++) put(x, -1, z, s.path());
        // Двоє вартових завжди біля входу в ратушу.
        post(-2, 0, front - 1);
        post(2, 0, front - 1);
        if (level >= 2) hallCourt(hw, d, front);
    }

    /** Ратуша 2 і 3 рівня: обнесений двір, варта біля входу, оздоблення всередині, на 3 рівні башточки. */
    private void hallCourt(int hw, int d, int front) {
        int lx = 12, z0 = front - 3, z1 = d + 2;
        int iy = culture == Culture.ROMAN || culture == Culture.JAPANESE ? 1 : 0;
        Block base = switch (culture) { case NORD -> Blocks.STRIPPED_SPRUCE_LOG; case ENGLISH -> Blocks.COBBLESTONE; case ROMAN -> ModContent.MARBLE.full().get(); case JAPANESE -> ModContent.PLASTER.get(); };
        for (int z = z0; z <= z1; z++) for (int x = -lx; x <= lx; x++) {
            if (Math.abs(x) != lx && z != z0 && z != z1) continue;
            if (z == z0 && Math.abs(x) <= 1) { put(x, -1, z, s.path()); continue; }
            put(x, -1, z, s.foundation());
            put(x, 0, z, base);
            BlockState top = switch (culture) {
                case NORD -> Blocks.SPRUCE_FENCE.defaultBlockState();
                case ENGLISH -> Blocks.COBBLESTONE_WALL.defaultBlockState();
                case ROMAN -> Blocks.STONE_BRICK_WALL.defaultBlockState();
                case JAPANESE -> slab(s.roof().slab().get(), false);
            };
            put(x, 1, z, top);
        }
        for (int sx : new int[] {-2, 2}) {
            for (int y = 0; y <= 2; y++) put(sx, y, z0, s.post());
            deco(sx, 3, z0, Blocks.LANTERN.defaultBlockState());
            post(sx, 0, z0 + 1);
        }
        for (int z = z0; z < front; z++) for (int x = -1; x <= 1; x++) put(x, -1, z, s.path());
        // Усередині: доріжка-килим, світильники, книги на 3 рівні.
        lift = iy;
        for (int z = 1; z <= d - 6; z++) if (culture != Culture.NORD || z % 4 != 1) deco(0, 0, z, carpet().defaultBlockState());
        for (int sx : new int[] {-2, 2}) {
            put(sx, 0, d / 2 - 1, s.fence());
            deco(sx, 1, d / 2 - 1, Blocks.LANTERN.defaultBlockState());
        }
        shield(-hw + 1, 2, d - 2);
        if (level >= 3) {
            for (int x = -2; x <= 2; x++) if (x != 0) for (int y = 0; y <= 1; y++) put(x, y, d - 2, Blocks.BOOKSHELF);
            put(-1, 0, d - 3, Blocks.LECTERN);
        }
        lift = 0;
        if (level >= 3) for (int sx : new int[] {-lx, lx}) for (int z : new int[] {z0, z1}) {
            for (int x = -1; x <= 1; x++) for (int dz = -1; dz <= 1; dz++) {
                put(sx + x, -1, z + dz, s.foundation());
                for (int y = 0; y < 5; y++) put(sx + x, y, z + dz, Math.abs(x) == 1 && Math.abs(dz) == 1 ? s.post() : base);
                put(sx + x, 5, z + dz, (x + dz) % 2 == 0 ? s.fence() : Blocks.AIR);
            }
            deco(sx, 6, z, Blocks.LANTERN.defaultBlockState());
            // Башточки двору декоративні, драбини в них немає: варти туди не ставимо.
        }
        if (level >= 3) { banner(-4, z0 - 1); banner(4, z0 - 1); }
    }

    private void house() {
        switch (variant) {
            case 1 -> {
                // Широка хата з городом збоку.
                basicHouse(4, 7, 3);
                bed(-3, 4); bed(3, 4); bed(-3, 2); bed(3, 2);
                put(0, 0, 5, Blocks.CRAFTING_TABLE); barrel(-1, 0, 5);
                garden(-2, bd + 1);
            }
            case 2 -> {
                // Висока вузька хата з горищем.
                basicHouse(3, 7, 4);
                bed(-2, 5); bed(2, 5); bed(-2, 2); bed(2, 2);
                put(0, 0, 5, Blocks.CRAFTING_TABLE);
                lantern(0, 3, 3, true);
            }
            case 3 -> {
                // Хата з ґанком, дровітнею й комином.
                basicHouse(3, 8, 3);
                bed(-2, 5); bed(2, 5); bed(-2, 2); bed(2, 2);
                put(0, 0, 6, Blocks.CRAFTING_TABLE); put(2, 0, 6, culture == Culture.NORD ? Blocks.SMOKER : Blocks.FURNACE);
                for (int y = 0; y < 6; y++) put(3, y, 7, Blocks.COBBLESTONE);
                deco(3, 6, 7, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false));
                for (int z = 2; z <= 5; z++) for (int y = 0; y < 2; y++) put(-5, y, z, s.post());
            }
            default -> {
                basicHouse(3, 8, 3);
                bed(-2, 5); bed(2, 5); bed(-2, 2); bed(2, 2);
                put(0, 0, 6, Blocks.CRAFTING_TABLE);
            }
        }
        shield(-2, 1, -1);
        // Подвір'я з парканом з'являється на другому рівні, город — на третьому.
        if (level >= 2) yard();
        // Город лише в «широкої» хати: решта не розростається на пів вулиці.
    }

    /** Огорожене подвір'я перед хатою з хвірткою. */
    private void yard() {
        int hw = Math.max(bw, 3) + 2;
        for (int x = -hw; x <= hw; x++) for (int z = -5; z <= -1; z++) {
            boolean edge = Math.abs(x) == hw || z == -5;
            if (edge && !(z == -5 && Math.abs(x) <= 1)) deco(x, 0, z, s.fence().defaultBlockState());
        }
        deco(-hw + 1, 0, -4, Blocks.COMPOSTER.defaultBlockState());
        deco(hw - 1, 0, -4, Blocks.HAY_BLOCK.defaultBlockState());
    }

    /** Город: грядки з морквою, картоплею й буряком, огороджені парканом. */
    private void garden(int x0, int z0) {
        for (int x = x0; x <= x0 + 4; x++) for (int z = z0; z <= z0 + 5; z++) {
            boolean edge = x == x0 || x == x0 + 4 || z == z0 || z == z0 + 5;
            if (edge) { put(x, -1, z, s.foundation()); deco(x, 0, z, s.fence().defaultBlockState()); continue; }
            put(x, -1, z, Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7));
            Block crop = (x + z) % 3 == 0 ? Blocks.CARROTS : (x + z) % 3 == 1 ? Blocks.POTATOES : Blocks.BEETROOTS;
            deco(x, 0, z, crop.defaultBlockState());
        }
        put(x0 + 2, -1, z0 + 2, Blocks.WATER);
        deco(x0 + 2, 0, z0 + 2, Blocks.AIR.defaultBlockState());
    }

    private void bakery() {
        basicHouse(3, 7, 3);
        put(-2, 0, 5, Blocks.SMOKER); put(0, 0, 5, Blocks.FURNACE); put(2, 0, 5, Blocks.SMOKER);
        put(-2, 0, 2, Blocks.HAY_BLOCK); barrel(2, 0, 2);
        work(0, 4); work(-1, 4);
        shield(2, 1, -1);
    }

    private void barracks() {
        basicHouse(4, 10, 3);
        bed(-3, 7); bed(3, 7); bed(-3, 4);
        barrel(3, 0, 4); put(3, 0, 2, Blocks.GRINDSTONE.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR));
        work(0, 3); work(-2, -3); work(2, -3);
        shield(-2, 1, -1); shield(2, 1, -1);
        banner(-5, -3); banner(5, -3);
        // Плац перед казармою: утоптана земля, ряд опудал (тюк сіна на стовпі) і мішені для лучників.
        int far = -9 - level;
        for (int z = far; z <= -2; z++) for (int x = -6; x <= 6; x++) put(x, -1, z, s.path());
        for (int x = -4; x <= 4; x += 2) {
            put(x, 0, far, s.fence());
            put(x, 1, far, Blocks.HAY_BLOCK);
        }
        put(-6, 0, far, Blocks.TARGET); put(6, 0, far, Blocks.TARGET);
        if (level >= 2) { put(-6, 1, far, Blocks.TARGET); put(6, 1, far, Blocks.TARGET); barrel(-6, 0, -3); barrel(6, 0, -3); }
        for (int sx : new int[] {-6, 6}) { put(sx, 0, -2, s.fence()); lantern(sx, 1, -2, false); }
    }

    private void farm() {
        for (int z = 0; z <= 10; z++) for (int x = -5; x <= 5; x++) {
            boolean edge = Math.abs(x) == 5 || z == 0 || z == 10;
            if (edge) put(x, -1, z, s.post() == ModContent.MARBLE_PILLAR.get() ? s.foundation() : s.post());
            else if (x == 0) put(x, -1, z, Blocks.WATER);
            else {
                put(x, -1, z, Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7));
                deco(x, 0, z, Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, (x * 3 + z * 5 + 40) % 7));
                crops.add(new BlockPos(x, 0, z));
            }
        }
        put(0, -1, 5, slab(s.slab(), true));
        put(-5, 0, 0, Blocks.HAY_BLOCK);
        put(5, 0, 0, Blocks.COMPOSTER);
        for (int sx : new int[] {-5, 5}) { put(sx, 0, 10, s.fence()); lantern(sx, 1, 10, false); }
        work(0, 0);
    }

    private void shed(int hw, int d, int h) {
        bw = hw;
        bd = d;
        for (int z = 0; z < d; z++) for (int x = -hw; x <= hw; x++) put(x, -1, z, s.foundation());
        for (int x : new int[] {-hw, hw}) for (int z : new int[] {0, d - 1}) for (int y = 0; y < h; y++) put(x, y, z, s.post());
        for (int z = 0; z < d; z++) for (int x : new int[] {-hw, hw}) put(x, h - 1, z, s.planks());
        roof(hw, d, h, s.wall());
        for (int x : new int[] {-hw + 1, hw - 1}) lantern(x, h - 2, 0, true);
        for (int x : new int[] {-hw + 1, hw - 1}) put(x, h - 1, 0, s.planks());
    }

    private void lumberCamp() {
        shed(3, 5, 4);
        Block log = Blocks.OAK_LOG;
        for (int x = -2; x <= 0; x++) { put(x, 0, 4, along(log)); if (x < 0) put(x, 1, 4, along(log)); }
        put(2, 0, 3, Blocks.CRAFTING_TABLE);
        put(1, 0, 4, Blocks.STONECUTTER);
        put(-1, 0, 1, log);
        work(0, 2); work(1, 2);
    }

    /** Пивоварня: чани (казани), бочки рядами, сушарка для солоду. */
    private void brewery() {
        basicHouse(4, 7, 4);
        put(-3, 0, 2, Blocks.WATER_CAULDRON); put(-3, 0, 3, Blocks.CAULDRON); put(-3, 0, 4, Blocks.BREWING_STAND);
        for (int z = 2; z <= 5; z++) { barrel(3, 0, z); if (z % 2 == 0) barrel(3, 1, z); }
        put(0, 0, 5, Blocks.SMOKER); put(1, 0, 5, Blocks.HAY_BLOCK);
        work(-2, 3); work(2, 3);
        lantern(0, 3, 3, true);
        if (level >= 2) for (int x = -6; x <= -5; x++) for (int z = 1; z <= 3; z++) barrel(x, 0, z);
        if (level >= 3) { put(-1, 0, 5, Blocks.BREWING_STAND); for (int z = 1; z <= 3; z++) barrel(5, 0, z); }
    }

    /** Пасіка: вулики на квітковій галявині, медогонка під навісом. */
    private void apiary() {
        shed(2, 3, 3);
        put(0, 0, 2, Blocks.BARREL); put(-1, 0, 2, Blocks.CAULDRON);
        for (int x = -6; x <= 6; x += 3) {
            put(x, -1, -3, s.foundation());
            put(x, 0, -3, Blocks.BEEHIVE);
            deco(x + 1, 0, -4, Blocks.POPPY.defaultBlockState());
            deco(x - 1, 0, -4, Blocks.DANDELION.defaultBlockState());
            deco(x, 0, -5, Blocks.CORNFLOWER.defaultBlockState());
        }
        work(0, 1);
        if (level >= 2) for (int x = -6; x <= 6; x += 3) put(x, 0, -7, Blocks.BEEHIVE);
    }

    /** Вівчарня: загорода з копицями сіна, корито, повітка для стрижки. */
    private void sheepfold() {
        shed(2, 3, 3);
        put(1, 0, 2, Blocks.WHITE_WOOL); put(1, 1, 2, Blocks.WHITE_WOOL); put(-1, 0, 2, Blocks.LIGHT_GRAY_WOOL);
        for (int x = -7; x <= 7; x++) for (int z = -10; z <= -2; z++) {
            boolean edge = Math.abs(x) == 7 || z == -10 || z == -2;
            put(x, -1, z, Blocks.GRASS_BLOCK);
            if (edge && !(z == -2 && Math.abs(x) <= 1)) deco(x, 0, z, s.fence().defaultBlockState());
        }
        put(-5, 0, -8, Blocks.HAY_BLOCK); put(5, 0, -8, Blocks.HAY_BLOCK); put(0, 0, -9, Blocks.WATER_CAULDRON);
        work(0, 1); work(0, -6);
        if (level >= 2) { put(-5, 1, -8, Blocks.HAY_BLOCK); put(3, 0, -9, Blocks.COMPOSTER); }
    }

    /** Ткацька: верстати, сувої сукна на полицях. */
    private void weavery() {
        basicHouse(3, 6, 3);
        put(-2, 0, 2, Blocks.LOOM); put(2, 0, 2, Blocks.LOOM);
        put(-2, 0, 4, Blocks.WHITE_WOOL); put(-2, 1, 4, Blocks.RED_WOOL); put(2, 0, 4, Blocks.BLUE_WOOL); put(2, 1, 4, Blocks.YELLOW_WOOL);
        put(0, 0, 4, Blocks.BARREL);
        work(-1, 2); work(1, 2);
        if (level >= 2) { put(0, 0, 2, Blocks.LOOM); work(0, 1); }
    }

    /** Гончарня: піч для випалу, гончарні круги, глеки на полицях. */
    private void pottery() {
        shed(3, 4, 3);
        put(-2, 0, 3, Blocks.FURNACE); put(-2, 1, 3, Blocks.BRICKS); put(-2, 2, 3, Blocks.BRICKS);
        put(1, 0, 3, Blocks.DECORATED_POT); put(2, 0, 3, Blocks.DECORATED_POT); put(2, 1, 3, Blocks.FLOWER_POT);
        put(0, 0, 1, Blocks.STONECUTTER);
        put(-3, 0, 0, Blocks.CLAY); put(-3, 1, 0, Blocks.CLAY);
        work(0, 2); work(1, 1);
    }

    /** Вуглярня: димлячі копиці з колод, обкладені землею. */
    private void charcoal() {
        for (int x = -4; x <= 4; x++) for (int z = 0; z <= 6; z++) put(x, -1, z, Blocks.COARSE_DIRT);
        for (int cx : new int[] {-2, 2}) {
            for (int a = -1; a <= 1; a++) for (int b = 2; b <= 4; b++) put(cx + a, 0, b, Blocks.PODZOL);
            put(cx, 1, 3, Blocks.COARSE_DIRT);
            deco(cx, 2, 3, Blocks.CAMPFIRE.defaultBlockState());
        }
        for (int z = 1; z <= 5; z++) put(4, 0, z, along(Blocks.OAK_LOG));
        put(-4, 0, 5, Blocks.BARREL);
        work(0, 1); work(0, 5);
    }

    /** Стайня: денники з сіном, жолоби, сідла на стіні. */
    private void stable() {
        basicHouse(5, 7, 4);
        for (int x = -4; x <= 4; x += 2) { put(x, 0, 5, Blocks.HAY_BLOCK); deco(x, 0, 3, s.fence().defaultBlockState()); }
        put(-4, 0, 1, Blocks.WATER_CAULDRON); put(4, 0, 1, Blocks.BARREL);
        work(-2, 2); work(2, 2);
        lantern(0, 3, 3, true);
        banner(-6, 0); banner(6, 0);
        if (level >= 2) for (int x = -9; x <= -7; x++) for (int z = 0; z <= 5; z++) if (x == -9 || z == 0 || z == 5) deco(x, 0, z, s.fence().defaultBlockState());
    }

    /** Школа: лави, кафедра, книжкові полиці. */
    private void school() {
        basicHouse(4, 7, 4);
        put(0, 0, 5, Blocks.LECTERN);
        for (int x = -3; x <= 3; x += 2) for (int z = 2; z <= 3; z++) put(x, 0, z, s.planks());
        for (int z = 1; z <= 5; z++) { put(-4, 0, z, Blocks.BOOKSHELF); put(4, 0, z, Blocks.BOOKSHELF); }
        work(0, 4);
        lantern(0, 3, 3, true);
        if (level >= 2) for (int z = 1; z <= 5; z++) { put(-4, 1, z, Blocks.BOOKSHELF); put(4, 1, z, Blocks.BOOKSHELF); }
    }

    /** Лікарня: ліжка для поранених, зілля й трави, варильня. */
    private void infirmary() {
        basicHouse(4, 8, 4);
        bed(-3, 5); bed(3, 5);
        put(0, 0, 6, Blocks.BREWING_STAND); put(-1, 0, 6, Blocks.CAULDRON); put(1, 0, 6, Blocks.BARREL);
        deco(-3, 0, 2, Blocks.POTTED_FERN.defaultBlockState()); deco(3, 0, 2, Blocks.POTTED_FERN.defaultBlockState());
        work(0, 3); work(0, 5);
        lantern(0, 3, 4, true);
        if (level >= 2) { bed(-3, 2); bed(3, 2); }
    }

    /** Лісопилка: навіс, штабелі колод, пилкові верстати. */
    private void sawmill() {
        shed(4, 6, 4);
        for (int x = -3; x <= -1; x++) for (int y = 0; y < 2; y++) put(x, y, 5, along(Blocks.OAK_LOG));
        put(1, 0, 2, Blocks.STONECUTTER); put(2, 0, 2, Blocks.STONECUTTER);
        put(3, 0, 5, Blocks.CRAFTING_TABLE);
        for (int z = 1; z <= 3; z++) put(-3, 0, z, s.planks());
        work(1, 1); work(2, 1);
        if (level >= 2) { put(-1, 0, 2, Blocks.STONECUTTER); work(-1, 1); }
        if (level >= 3) for (int x = 1; x <= 3; x++) put(x, 1, 5, along(Blocks.OAK_LOG));
    }

    /** Каменотесня: майданчик із брилами, верстати каменяра. */
    private void stonemason() {
        shed(3, 5, 4);
        put(-2, 0, 3, Blocks.STONECUTTER); put(2, 0, 3, Blocks.STONECUTTER);
        for (int x = -2; x <= 0; x++) put(x, 0, 4, Blocks.COBBLESTONE);
        put(-1, 1, 4, Blocks.STONE); put(1, 0, 4, Blocks.SMOOTH_STONE);
        work(-2, 2); work(2, 2);
        if (level >= 2) { put(0, 0, 2, Blocks.GRINDSTONE); for (int x = -5; x <= -4; x++) for (int y = 0; y < 2; y++) put(x, y, 2, Blocks.COBBLESTONE); }
    }

    /** Дубильня: чани з водою, сушарки для шкур. */
    private void tannery() {
        shed(3, 5, 3);
        put(-2, 0, 2, Blocks.CAULDRON); put(-2, 0, 3, Blocks.WATER_CAULDRON); put(2, 0, 3, Blocks.BARREL);
        for (int x : new int[] {-5, -3}) for (int y = 0; y < 2; y++) put(x, y, -1, s.fence());
        put(-4, 1, -1, s.fence());
        put(-4, 0, -1, Blocks.BROWN_CARPET);
        work(0, 2); work(1, 3);
        if (level >= 2) put(2, 0, 2, Blocks.SMOKER);
    }

    /** Осадний двір: огороджений майданчик з навісом; на позначених місцях стоять знаряддя. */
    private void siegeYard() {
        bw = 8;
        bd = 14;
        for (int x = -8; x <= 8; x++) for (int z = 0; z < 14; z++) {
            put(x, -1, z, s.path());
            for (int y = 0; y < 6; y++) put(x, y, z, Blocks.AIR);
            boolean edge = Math.abs(x) == 8 || z == 13;
            if (edge) put(x, 0, z, s.fence());
        }
        for (int x : new int[] {-8, 8}) for (int y = 1; y < 5; y++) { put(x, y, 0, s.post()); put(x, y, 13, s.post()); }
        for (int x = -8; x <= 8; x++) put(x, 5, 13, s.planks());
        put(-7, 0, 12, Blocks.CRAFTING_TABLE); put(7, 0, 12, Blocks.ANVIL);
        for (int x = -6; x <= -4; x++) put(x, 0, 12, along(Blocks.OAK_LOG));
        lantern(-8, 5, 0, false); lantern(8, 5, 0, false);
        banner(-9, 0); banner(9, 0);
        // Місця для знарядь: по два на рівень (позначені робочими місцями креслення).
        for (int i = 0; i < 2 * Math.max(1, level); i++) work(-5 + (i % 3) * 5, 3 + (i / 3) * 5);
        if (level >= 2) for (int x = -7; x <= 7; x++) put(x, 5, 12, s.planks());
    }

    private static BlockState along(Block log) { return log.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Z); }

    private void mine() {
        for (int z = 0; z < 8; z++) for (int x = -4; x <= 4; x++) put(x, -1, z, Blocks.COBBLESTONE);
        for (int z = 2; z < 8; z++) for (int x = -4; x <= 4; x++) for (int y = 0; y < 6; y++) {
            double r = Math.abs(x) / 4.6 + y / 6.5 + (z == 2 || z == 7 ? 0.12 : 0);
            boolean tunnel = Math.abs(x) <= 1 && y < 3 && z < 6;
            if (r > 1.15 || tunnel) continue;
            int k = Math.floorMod(x * 7 + y * 13 + z * 5, 11);
            put(x, y, z, k == 0 ? Blocks.IRON_ORE : k == 5 ? Blocks.COAL_ORE : k < 4 ? Blocks.ANDESITE : Blocks.STONE);
        }
        put(-1, 1, 6, Blocks.IRON_ORE); put(0, 1, 6, Blocks.COAL_ORE); put(1, 1, 6, Blocks.IRON_ORE);
        for (int y = 0; y < 3; y++) { put(-2, y, 1, s.post()); put(2, y, 1, s.post()); }
        for (int x = -2; x <= 2; x++) put(x, 3, 1, s.planks());
        lantern(0, 2, 1, true);
        for (int z = 0; z < 6; z++) deco(0, 0, z, Blocks.RAIL.defaultBlockState());
        put(3, 0, 0, Blocks.COBBLESTONE); put(4, 0, 0, Blocks.RAW_IRON_BLOCK); barrel(-4, 0, 0);
        crest(0, 4, 1);
        // Кар'єр за шахтою: шахтар справді вибирає з нього камінь і руду, шар за шаром.
        for (int x = -3; x <= 3; x++) for (int z = QUARRY_Z0 - 1; z <= QUARRY_Z0 + 5; z++) {
            boolean rim = x == -3 || x == 3 || z == QUARRY_Z0 - 1 || z == QUARRY_Z0 + 5;
            if (!rim) continue;
            put(x, -1, z, Blocks.COBBLESTONE);
            if (x == -3 && z == QUARRY_Z0 + 2) continue;
            put(x, 0, z, s.fence());
        }
        lantern(3, 1, QUARRY_Z0 - 1, false);
        work(-3, QUARRY_Z0 + 2);
    }

    /** Кар'єр: x від -2 до 2, z від QUARRY_Z0 до QUARRY_Z0 + 4. */
    public static final int QUARRY_Z0 = 10;

    private void smithy() {
        shed(3, 6, culture == Culture.JAPANESE ? 5 : 4);
        put(0, 0, 4, Blocks.BLAST_FURNACE); put(-1, 0, 4, Blocks.STONE_BRICKS); put(1, 0, 4, Blocks.STONE_BRICKS);
        for (int y = 1; y < (culture == Culture.ROMAN ? 6 : 8); y++) put(0, y, 4, Blocks.BRICKS);
        put(0, culture == Culture.ROMAN ? 6 : 8, 4, Blocks.CAMPFIRE);
        put(-2, 0, 2, Blocks.ANVIL); put(2, 0, 4, Blocks.SMITHING_TABLE); barrel(2, 0, 3);
        put(-2, 0, 4, Blocks.WATER_CAULDRON.defaultBlockState().setValue(BlockStateProperties.LEVEL_CAULDRON, 3));
        work(-1, 2);
    }

    private void market() {
        for (int z = 0; z < 5; z++) for (int x = -6; x <= 6; x++) put(x, -1, z, s.path());
        for (int c : new int[] {-4, 4}) {
            for (int x : new int[] {c - 2, c + 2}) for (int z : new int[] {1, 3}) for (int y = 0; y < 3; y++) put(x, y, z, s.fence());
            for (int x = c - 1; x <= c + 1; x++) barrel(x, 0, 1);
            for (int x = c - 2; x <= c + 2; x++) for (int z = 0; z <= 4; z++)
                put(x, z == 0 || z == 4 ? 3 : 3, z, (x - c) % 2 == 0 ? s.wool() : culture == Culture.JAPANESE ? Blocks.BLACK_WOOL : Blocks.WHITE_WOOL);
            lantern(c, 2, 2, true);
            put(c + 1, 0, 3, Blocks.HAY_BLOCK);
        }
        banner(0, 4);
        work(-4, 2); work(4, 2);
    }

    // ---- поліпшення

    private Block carpet() {
        return switch (culture) {
            case NORD -> Blocks.BLUE_CARPET;
            case ENGLISH -> Blocks.GREEN_CARPET;
            case ROMAN -> Blocks.RED_CARPET;
            case JAPANESE -> Blocks.WHITE_CARPET;
        };
    }

    private Block flower() {
        return switch (culture) {
            case NORD -> Blocks.POTTED_CORNFLOWER;
            case ENGLISH -> Blocks.POTTED_RED_TULIP;
            case ROMAN -> Blocks.POTTED_ALLIUM;
            case JAPANESE -> Blocks.POTTED_CHERRY_SAPLING;
        };
    }

    /** Рівні 2 і 3: прибудова з ліжками чи робочим місцем, ліхтарі, квіти, герб. */
    private void improve(BuildingType type) {
        if (level < 2) return;
        switch (type) {
            case FARM -> {
                // Поле подовжується: більше грядок для другого й третього фермера.
                int z1 = 10 + (level - 1) * 4;
                for (int z = 11; z <= z1; z++) for (int x = -5; x <= 5; x++) {
                    boolean edge = Math.abs(x) == 5 || z == z1;
                    if (edge) put(x, -1, z, s.post() == ModContent.MARBLE_PILLAR.get() ? s.foundation() : s.post());
                    else if (x == 0) put(x, -1, z, Blocks.WATER);
                    else {
                        put(x, -1, z, Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7));
                        deco(x, 0, z, Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, (x + z) % 7));
                        crops.add(new BlockPos(x, 0, z));
                    }
                }
                put(-5, 0, 10, Blocks.AIR); put(5, 0, 10, Blocks.AIR);
                for (int sx : new int[] {-5, 5}) { put(sx, 0, z1, s.fence()); lantern(sx, 1, z1, false); }
                return;
            }
            case WELL -> {
                for (int z = -1; z <= 3; z++) for (int x = -2; x <= 2; x++) if (Math.abs(x) == 2 || z == -1 || z == 3) put(x, -1, z, s.path());
                if (level >= 3) for (int sx : new int[] {-2, 2}) { put(sx, 0, -1, s.fence()); lantern(sx, 1, -1, false); }
                return;
            }
            case WATCHTOWER, MARKET, MINE, LUMBER_CAMP -> {
                for (int sx : new int[] {-1, 1}) deco(sx * (Math.max(bw, 3) + 1), 0, -1, flower().defaultBlockState());
                if (level >= 3) crest(0, 3, -1);
                return;
            }
            default -> {}
        }
        if (bw == 0) return;
        boolean sleep = type.beds > 0 || type == BuildingType.HOUSE;
        annex(1, sleep);
        if (level >= 3) annex(-1, sleep);
        deco(-2, 0, -1, flower().defaultBlockState());
        deco(2, 0, -1, flower().defaultBlockState());
        lantern(-1, 0, -1, false);
        lantern(1, 0, -1, false);
        if (level >= 3) {
            crest(0, 3, -1);
            banner(-bw - 1, -2);
            banner(bw + 1, -2);
        }
    }

    /** Прибудова збоку: дві ліжка або ще одне робоче місце. */
    private void annex(int side, boolean sleep) {
        int x0 = side > 0 ? bw : -bw - 4;
        for (int z = 1; z <= 6; z++) for (int x = x0; x <= x0 + 4; x++) {
            boolean edge = x == x0 || x == x0 + 4 || z == 1 || z == 6;
            put(x, -1, z, edge ? s.foundation() : s.floor());
            if (x == (side > 0 ? x0 : x0 + 4)) continue;
            if (edge) for (int y = 0; y < 3; y++) {
                boolean post = (x == x0 || x == x0 + 4) && (z == 1 || z == 6);
                put(x, y, z, post ? s.post() : y == 1 && z == 3 ? s.window() : s.wall());
            }
            put(x, 3, z, slab(s.roof().slab().get(), false));
        }
        for (int z = 0; z <= 7; z++) for (int x = x0; x <= x0 + 4; x++) if (z == 0 || z == 7 || x == (side > 0 ? x0 + 4 : x0) ) put(x, 3, z, slab(s.roof().slab().get(), false));
        // Прохід із головної кімнати.
        int wx = side > 0 ? bw : -bw;
        put(wx, 0, 3, Blocks.AIR);
        put(wx, 1, 3, Blocks.AIR);
        int in = side > 0 ? x0 + 2 : x0 + 2;
        if (sleep) {
            bed(in - 1, 4);
            bed(in + 1, 4);
        } else {
            work(in, 4);
            barrel(in + 1, 0, 2);
            put(in - 1, 0, 2, Blocks.CRAFTING_TABLE);
        }
        lantern(in, 2, 5, true);
    }

    // ---- нові будівлі

    private void well() {
        for (int z = 0; z <= 2; z++) for (int x = -1; x <= 1; x++) {
            boolean mid = x == 0 && z == 1;
            put(x, -2, z, s.foundation());
            put(x, -1, z, mid ? Blocks.WATER : s.foundation());
            if (!mid) put(x, 0, z, culture == Culture.NORD ? Blocks.COBBLESTONE_WALL : culture == Culture.ROMAN ? ModContent.MARBLE.slab().get() : Blocks.STONE_BRICK_WALL);
        }
        put(0, -3, 1, s.foundation());
        for (int x : new int[] {-1, 1}) for (int z : new int[] {0, 2}) for (int y = 1; y <= 2; y++) put(x, y, z, s.fence());
        for (int z = -1; z <= 3; z++) for (int x = -2; x <= 2; x++) put(x, 3, z, slab(s.roof().slab().get(), Math.abs(x) < 2 && z > -1 && z < 3));
        put(0, 2, 1, s.fence());
        deco(0, 1, 1, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        bw = 1;
    }

    private void warehouse() {
        basicHouse(4, 9, 4);
        for (int z = 1; z <= 7; z += 2) for (int sx : new int[] {-3, 3}) { barrel(sx, 0, z); barrel(sx, 1, z); }
        for (int z = 2; z <= 6; z += 2) put(0, 0, z, Blocks.CHEST);
        put(-1, 0, 7, Blocks.HAY_BLOCK); put(1, 0, 7, Blocks.HAY_BLOCK);
        shield(2, 1, -1);
    }

    /** Скарбниця: кам'яне склепіння з ґратами на вікнах, скрині зі смарагдами, золото й варта біля входу. */
    private void treasury() {
        basicHouse(3, 6, 4);
        for (int z = 1; z <= 4; z++) for (int x : new int[] {-3, 3}) put(x, 0, z, s.foundation());
        for (int z = 2; z <= 4; z += 2) { put(-2, 0, z, Blocks.CHEST); put(2, 0, z, Blocks.CHEST); }
        put(0, 0, 5, Blocks.GOLD_BLOCK); put(0, 1, 5, Blocks.EMERALD_BLOCK);
        for (int y = 1; y <= 2; y++) { put(-3, y, 3, Blocks.IRON_BARS); put(3, y, 3, Blocks.IRON_BARS); }
        lantern(0, 3, 3, true);
        crest(-2, 1, -1); crest(2, 1, -1);
        post(-2, 0, -2); post(2, 0, -2);
        if (level >= 2) { put(-1, 0, 5, Blocks.CHEST); put(1, 0, 5, Blocks.CHEST); put(0, 2, 5, Blocks.GOLD_BLOCK); }
        if (level >= 3) { for (int x : new int[] {-4, 4}) for (int y = 0; y < 5; y++) put(x, y, -1, Blocks.STONE_BRICKS); lantern(-4, 5, -1, false); lantern(4, 5, -1, false); }
    }

    private void granary() {
        basicHouse(3, 7, 3);
        for (int x = -2; x <= 2; x++) for (int z = 2; z <= 5; z++) if (Math.abs(x) == 2 || z == 5) put(x, 0, z, Blocks.HAY_BLOCK);
        put(0, 0, 5, Blocks.COMPOSTER); barrel(-2, 1, 5); barrel(2, 1, 5);
        crest(2, 1, -1);
    }

    private void hunterLodge() {
        basicHouse(3, 6, 3);
        put(-2, 0, 4, Blocks.SMOKER); barrel(2, 0, 4);
        bed(-2, 2);
        // Сушарка для шкур перед входом.
        for (int x : new int[] {-4, -2}) for (int y = 0; y < 2; y++) put(x, y, -2, s.fence());
        put(-3, 1, -2, s.fence());
        deco(-3, 0, -2, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false));
        work(1, -2); work(2, -2);
        shield(1, 1, -1);
    }

    /** Двір будівельників: хата майстрів, верстак, штабелі колод і каменю, риштування. */
    private void builderYard() {
        basicHouse(3, 6, 3);
        put(-2, 0, 4, Blocks.CRAFTING_TABLE); barrel(2, 0, 4);
        bed(-2, 2); bed(2, 2);
        // Штабелі матеріалу на подвір'ї.
        for (int x = -5; x <= -3; x++) for (int y = 0; y < 2; y++) put(x, y, -3, s.post());
        for (int x = 3; x <= 4; x++) put(x, 0, -3, Blocks.COBBLESTONE);
        put(3, 1, -3, Blocks.COBBLESTONE);
        // Риштування — знак, що тут живуть ті, хто будує місто.
        for (int y = 0; y < 3 + level; y++) put(5, y, 1, Blocks.SCAFFOLDING);
        work(0, -2); work(1, -2);
        if (level >= 2) { for (int y = 0; y < 3; y++) put(-5, y, 1, Blocks.SCAFFOLDING); put(-4, 0, 1, Blocks.STONECUTTER); }
        if (level >= 3) { put(4, 0, 0, Blocks.ANVIL); lantern(5, 4 + level, 1, false); }
    }

    private void fishery() {
        shed(3, 5, 3);
        barrel(-2, 0, 3); barrel(2, 0, 3); barrel(2, 1, 3);
        put(-2, 0, 1, Blocks.COMPOSTER);
        work(0, 2); work(1, 2);
    }

    private void watchtower() {
        int h = 8 + (level - 1) * 2;
        Block body = culture == Culture.NORD ? Blocks.SPRUCE_LOG : culture == Culture.JAPANESE ? s.wall() : culture == Culture.ROMAN ? Blocks.STONE_BRICKS : Blocks.COBBLESTONE;
        for (int z = 0; z <= 4; z++) for (int x = -2; x <= 2; x++) {
            put(x, -1, z, s.foundation());
            boolean edge = Math.abs(x) == 2 || z == 0 || z == 4;
            for (int y = 0; y < h; y++) if (edge) put(x, y, z, (Math.abs(x) == 2 && (z == 0 || z == 4)) ? s.post() : y % 4 == 2 ? s.window() : body);
            put(x, h, z, x == 0 && z == 3 ? Blocks.AIR : s.planks());
            if (edge) put(x, h + 1, z, (x + z) % 2 == 0 ? s.fence() : Blocks.AIR);
        }
        for (int y = 0; y <= h; y++) put(0, y, 3, Blocks.LADDER.defaultBlockState().setValue(net.minecraft.world.level.block.LadderBlock.FACING, Direction.NORTH));
        for (int x : new int[] {-2, 2}) for (int z : new int[] {0, 4}) for (int y = h + 1; y <= h + 2; y++) put(x, y, z, s.post());
        for (int z = -1; z <= 5; z++) for (int x = -3; x <= 3; x++) put(x, h + 3, z, slab(s.roof().slab().get(), false));
        for (int z = 0; z <= 4; z++) for (int x = -2; x <= 2; x++) put(x, h + 3, z, s.roof().full().get());
        door(0, 0);
        lantern(0, h + 1, 1, false);
        post(0, h + 1, 2);
        banner(-3, -1);
        bw = 2;
    }

    private void tavern() {
        basicHouse(4, 9, 3);
        for (int z = 2; z <= 4; z += 2) for (int x : new int[] {-2, 2}) {
            put(x, 0, z, s.fence());
            put(x, 1, z, culture == Culture.JAPANESE ? Blocks.BAMBOO_PRESSURE_PLATE : Blocks.OAK_PRESSURE_PLATE);
        }
        for (int x = -3; x <= 3; x++) put(x, 0, 6, x == 0 ? Blocks.AIR.defaultBlockState() : barrelState());
        put(0, 0, 7, Blocks.CAMPFIRE);
        bed(-3, 7); bed(3, 7);
        work(0, 5);
        crest(0, 3, -1);
    }

    private BlockState barrelState() { return Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP); }

    private void temple() {
        switch (culture) {
            case NORD -> {
                basicHouse(4, 12, 4);
                horns(9, -1);
                horns(9, 12);
                for (int z = 3; z <= 9; z += 3) for (int sx : new int[] {-2, 2}) for (int y = 0; y < 4; y++) put(sx, y, z, ModContent.CARVED_TIMBER.get());
                put(0, -1, 9, Blocks.CAMPFIRE);
            }
            case ENGLISH -> {
                basicHouse(4, 12, 5);
                for (int y = 0; y < 14; y++) for (int x = -1; x <= 1; x++) for (int z = -3; z <= -1; z++) {
                    boolean edge = Math.abs(x) == 1 || z != -2;
                    if (edge || y == 0) put(x, y, z, y > 9 && y < 12 && !(Math.abs(x) == 1 && z != -2) ? Blocks.AIR : Blocks.STONE_BRICKS);
                }
                put(0, 10, -2, Blocks.BELL);
                put(0, 0, -2, Blocks.AIR); put(0, 1, -2, Blocks.AIR); put(0, 0, -3, Blocks.AIR); put(0, 1, -3, Blocks.AIR);
                for (int x = -1; x <= 1; x++) for (int z = -3; z <= -1; z++) put(x, 14, z, slab(s.roof().slab().get(), false));
            }
            case ROMAN -> {
                for (int z = -4; z <= 12; z++) for (int x = -6; x <= 6; x++) put(x, -1, z, s.foundation());
                lift = 1;
                floor(5, 11);
                walls(5, 11, 0, 6, s.wall(), false);
                for (int x : new int[] {-5, -3, 3, 5}) for (int y = 0; y < 6; y++) put(x, y, -3, ModContent.MARBLE_PILLAR.get());
                for (int z = -3; z < 0; z++) for (int x = -5; x <= 5; x++) put(x, -1, z, s.foundation());
                lowRoof(5, 11, 6, 4);
                lift = 0;
                for (int x = -2; x <= 2; x++) put(x, 0, -4, stair(ModContent.MARBLE.stairs().get(), Direction.SOUTH));
                lift = 1;
                door(0, 0);
                put(0, 0, 8, Blocks.CAMPFIRE);
                lift = 0;
                bw = 5; bd = 11;
                work(0, -5);
                return;
            }
            case JAPANESE -> {
                basicHouse(3, 7, 3);
                // Торії перед святилищем.
                for (int sx : new int[] {-3, 3}) for (int y = 0; y < 5; y++) put(sx, y, -4, Blocks.RED_TERRACOTTA);
                for (int x = -4; x <= 4; x++) put(x, 5, -4, Blocks.BLACK_TERRACOTTA);
                for (int x = -3; x <= 3; x++) put(x, 3, -4, Blocks.RED_TERRACOTTA);
                put(0, 4, -4, Blocks.DARK_OAK_PLANKS);
                for (int z = -5; z <= -1; z++) put(0, -1, z, s.path());
                lantern(-2, 0, -2, false); lantern(2, 0, -2, false);
            }
        }
        work(0, 5);
        crest(0, 3, -1);
    }

    /** Верф: майстерня, стапель із ребрами недобудованого корпусу та пірс. */
    private void shipyard() {
        shed(4, 6, 4);
        barrel(-3, 0, 2); barrel(-3, 1, 2); put(3, 0, 2, Blocks.CRAFTING_TABLE); put(3, 0, 4, Blocks.LOOM);
        for (int z = -12; z <= -1; z++) for (int x = -3; x <= 3; x++) {
            put(x, -1, z, Math.abs(x) == 3 ? s.post() : s.planks());
            if (Math.abs(x) == 3 && z % 3 == 0) put(x, 0, z, s.fence());
        }
        // Ребра корпусу на стапелі.
        for (int z = -10; z <= -3; z += 2) {
            put(-2, 0, z, Blocks.STRIPPED_SPRUCE_LOG); put(2, 0, z, Blocks.STRIPPED_SPRUCE_LOG);
            put(-1, 1, z, Blocks.STRIPPED_SPRUCE_LOG); put(1, 1, z, Blocks.STRIPPED_SPRUCE_LOG);
        }
        for (int z = -11; z <= -2; z++) put(0, 0, z, Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.Z));
        lantern(-3, 1, -12, false); lantern(3, 1, -12, false);
        banner(-5, -2);
        work(0, 1);
    }

    private void bathhouse() {
        basicHouse(4, 8, 3);
        for (int z = 2; z <= 5; z++) for (int x = -2; x <= 2; x++) {
            put(x, -2, z, s.foundation());
            put(x, -1, z, Math.abs(x) == 2 || z == 2 || z == 5 ? s.foundation() : Blocks.WATER);
        }
        put(-3, 0, 6, culture == Culture.NORD ? Blocks.SMOKER : Blocks.FURNACE);
        barrel(3, 0, 6);
        crest(0, 3, -1);
    }

    // ---- мур

    /**
     * Мур навколо поселення: квадратне кільце з півшириною r, ворота посередині кожної сторони, башти по кутах.
     * floor і top для кожної клітинки з Walls.cells: висота землі та верх (вода) відносно центру.
     */
    public static Blueprint wall(Culture culture, int r, int[] floor, int[] top) { return wall(culture, r, floor, top, -1); }

    public static Blueprint wall(Culture culture, int r, int[] floor, int[] top, int gateSide) { return wall(culture, r, floor, top, gateSide, culture); }

    public static Blueprint wall(Culture culture, int r, int[] floor, int[] top, int gateSide, Culture arms) {
        Blueprint b = new Blueprint(culture);
        b.arms = arms == null ? culture : arms;
        b.ordered = true;
        List<int[]> cells = ua.simolab.aok.world.Walls.cells(r);
        java.util.Map<Long, Integer> at = new java.util.HashMap<>();
        for (int i = 0; i < cells.size() && i < floor.length; i++) at.put(key(cells.get(i)[0], cells.get(i)[1]), i);
        int ring = 8 * r;
        for (int i = 0; i < ring && i < floor.length; i++) {
            int x = cells.get(i)[0], z = cells.get(i)[1];
            if (floor[i] == Integer.MIN_VALUE || Math.abs(x) > r - 3 && Math.abs(z) > r - 3) continue;
            int along = Math.abs(x) == r ? z : x;
            if (gateSide < 0) b.column(x, z, floor[i], top[i], i, Math.abs(along) <= 1, Math.abs(along) == 2);
            else {
                // Одні головні ворота: широкий проїзд (5 блоків) лише з боку, куди дивиться ратуша; решта муру суцільна.
                Direction main = Direction.from2DDataValue(gateSide);
                boolean onMain = main.getStepX() != 0 ? x == main.getStepX() * r : z == main.getStepZ() * r;
                b.column(x, z, floor[i], top[i], i, onMain && Math.abs(along) <= 2, onMain && Math.abs(along) == 3);
            }
        }
        for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2) b.tower(sx, sz, r, at, floor, top);
        if (gateSide >= 0) b.mainGate(Direction.from2DDataValue(gateSide), r, at, floor, top);
        b.bounds();
        return b;
    }

    /**
     * Головні ворота: дві надбрамні башти обабіч проїзду, прапорці-герби, ліхтарі.
     * Вартові стоять ззовні біля воріт і впускають людей, ще двоє — на баштах.
     */
    private void mainGate(Direction side, int r, java.util.Map<Long, Integer> at, int[] floor, int[] top) {
        Direction along = side.getClockWise();
        int gx = side.getStepX() * r, gz = side.getStepZ() * r;
        int f = Integer.MAX_VALUE, t = Integer.MIN_VALUE;
        for (int k = -7; k <= 7; k++) {
            Integer i = at.get(key(gx + along.getStepX() * k, gz + along.getStepZ() * k));
            if (i == null || i >= floor.length || floor[i] == Integer.MIN_VALUE) continue;
            f = Math.min(f, floor[i]);
            t = Math.max(t, top[i]);
        }
        if (f == Integer.MAX_VALUE) return;
        int h = 10;
        Block body = culture == Culture.NORD ? Blocks.SPRUCE_LOG : culture == Culture.JAPANESE ? ModContent.PLASTER.get() : Blocks.STONE_BRICKS;
        for (int sgn = -1; sgn <= 1; sgn += 2) {
            // Башта 3×3 на відстані 4 від середини воріт, трохи виступає назовні.
            int cx = gx + along.getStepX() * 5 * sgn + side.getStepX(), cz = gz + along.getStepZ() * 5 * sgn + side.getStepZ();
            for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
                int x = cx + a, z = cz + b;
                boolean edge = Math.abs(a) == 1 || Math.abs(b) == 1, corner = Math.abs(a) == 1 && Math.abs(b) == 1;
                for (int y = f - 1; y < t; y++) put(x, y, z, s.foundation());
                for (int y = t; y < t + h; y++) put(x, y, z, edge ? (corner ? s.post() : y - t == 6 ? s.window() : body) : Blocks.AIR);
                put(x, t + h, z, s.planks());
                if (edge) put(x, t + h + 1, z, corner ? s.post() : s.fence());
            }
            // Драбина всередині, вхід з боку міста.
            int ix = cx - side.getStepX(), iz = cz - side.getStepZ();
            put(ix, t, iz, Blocks.AIR);
            put(ix, t + 1, iz, Blocks.AIR);
            for (int y = t; y < t + h; y++) put(cx, y, cz, Blocks.LADDER.defaultBlockState().setValue(net.minecraft.world.level.block.LadderBlock.FACING, side.getOpposite()));
            put(cx, t + h, cz, Blocks.AIR);
            deco(cx, t + h + 1, cz, Blocks.LANTERN.defaultBlockState());
            // Герб над зовнішньою стіною башти.
            deco(cx + side.getStepX() * 2, t + h - 2, cz + side.getStepZ() * 2, wall(ModContent.CRESTS.get(arms).get(), side));
            posts.add(new BlockPos(cx + along.getStepX() * sgn, t + h + 1, cz + along.getStepZ() * sgn));
            // Ззовні біля проїзду — вартовий, що зустрічає й впускає гостей.
            posts.add(0, new BlockPos(gx + side.getStepX() * 3 + along.getStepX() * 3 * sgn, t, gz + side.getStepZ() * 3 + along.getStepZ() * 3 * sgn));
            deco(gx + side.getStepX() * 2 + along.getStepX() * 3 * sgn, t, gz + side.getStepZ() * 2 + along.getStepZ() * 3 * sgn, Blocks.LANTERN.defaultBlockState());
        }
    }

    private static long key(int x, int z) { return ((long) x << 32) ^ (z & 0xffffffffL); }

    private BlockState wallBody(int y, int top, int i) {
        return switch (culture) {
            case NORD -> Blocks.SPRUCE_LOG.defaultBlockState();
            case ENGLISH -> (y < top + 2 ? Blocks.COBBLESTONE : Blocks.STONE_BRICKS).defaultBlockState();
            case ROMAN -> (y == top + 3 ? ModContent.MARBLE.full().get() : Blocks.STONE_BRICKS).defaultBlockState();
            case JAPANESE -> (y < top + 2 ? Blocks.COBBLESTONE : ModContent.PLASTER.get()).defaultBlockState();
        };
    }

    private void column(int x, int z, int floor, int top, int i, boolean gate, boolean gatePost) {
        Direction out = Math.abs(x) > Math.abs(z) ? (x > 0 ? Direction.EAST : Direction.WEST) : (z > 0 ? Direction.SOUTH : Direction.NORTH);
        if (gate) {
            put(x, floor - 1, z, s.path());
            for (int y = floor; y < top; y++) put(x, y, z, s.foundation());
            for (int y = top; y < top + 4; y++) put(x, y, z, Blocks.AIR);
            for (int y = top + 4; y <= top + 5; y++) put(x, y, z, wallBody(top + 3, top, i));
            if (culture == Culture.JAPANESE) put(x, top + 6, z, slab(s.roof().slab().get(), false));
            if (x == 0 || z == 0) deco(x + out.getStepX(), top + 5, z + out.getStepZ(), wall(ModContent.CRESTS.get(arms).get(), out));
            return;
        }
        int h = gatePost ? 6 : 4;
        for (int y = floor - 1; y < top + h; y++) put(x, y, z, wallBody(y, top, i));
        BlockState cap = switch (culture) {
            case NORD -> i % 2 == 0 ? Blocks.SPRUCE_FENCE.defaultBlockState() : null;
            case ENGLISH, ROMAN -> i % 2 == 0 ? Blocks.STONE_BRICK_WALL.defaultBlockState() : null;
            case JAPANESE -> slab(s.roof().slab().get(), false);
        };
        if (gatePost) {
            cap = Blocks.LANTERN.defaultBlockState();
            // Вартовий стоїть біля воріт з внутрішнього боку.
            posts.add(new BlockPos(x - out.getStepX(), top, z - out.getStepZ()));
        }
        if (cap != null) put(x, top + h, z, cap);
    }

    private void tower(int sx, int sz, int r, java.util.Map<Long, Integer> at, int[] floor, int[] top) {
        int cx = sx * r, cz = sz * r, f = Integer.MAX_VALUE, t = Integer.MIN_VALUE;
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            Integer i = at.get(key(cx + x, cz + z));
            if (i == null || i >= floor.length || floor[i] == Integer.MIN_VALUE) continue;
            f = Math.min(f, floor[i]);
            t = Math.max(t, top[i]);
        }
        if (f == Integer.MAX_VALUE) return;
        int h = 8;
        Block body = culture == Culture.NORD ? Blocks.SPRUCE_LOG : culture == Culture.JAPANESE ? ModContent.PLASTER.get() : Blocks.STONE_BRICKS;
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            boolean edge = Math.abs(x) == 2 || Math.abs(z) == 2, corner = Math.abs(x) == 2 && Math.abs(z) == 2;
            for (int y = f - 1; y < t; y++) put(cx + x, y, cz + z, s.foundation());
            for (int y = t; y < t + h; y++) put(cx + x, y, cz + z, edge ? (corner ? s.post() : y - t == 5 && (x == 0 || z == 0) ? s.window() : body) : Blocks.AIR);
            put(cx + x, t + h, cz + z, s.planks());
            if (edge) put(cx + x, t + h + 1, cz + z, culture == Culture.ENGLISH || culture == Culture.ROMAN ? ((x + z) % 2 == 0 ? Blocks.STONE_BRICK_WALL : Blocks.AIR) : corner ? s.post() : s.fence());
        }
        // Вхід з боку міста й драбина нагору.
        int dx = -sx * 2;
        put(cx + dx, t, cz, Blocks.AIR);
        put(cx + dx, t + 1, cz, Blocks.AIR);
        Direction face = sx > 0 ? Direction.WEST : Direction.EAST;
        for (int y = t; y <= t + h; y++) put(cx + sx, y, cz + sz, Blocks.LADDER.defaultBlockState().setValue(net.minecraft.world.level.block.LadderBlock.FACING, face));
        if (culture != Culture.ENGLISH) {
            for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) put(cx + x, t + h + 3, cz + z, slab(s.roof().slab().get(), false));
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) if (Math.abs(x) == 2 && Math.abs(z) == 2) put(cx + x, t + h + 2, cz + z, s.post());
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) put(cx + x, t + h + 4, cz + z, slab(s.roof().slab().get(), false));
        }
        deco(cx, t + h + 1, cz, Blocks.LANTERN.defaultBlockState());
        posts.add(new BlockPos(cx - sx, t + h + 1, cz - sz));
    }
}
