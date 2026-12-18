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
    private final Culture culture;
    private final Style s;
    private int lift;
    public BlockPos min = BlockPos.ZERO;
    public BlockPos max = BlockPos.ZERO;

    private Blueprint(Culture culture) {
        this.culture = culture;
        this.s = Style.of(culture);
    }

    public static Blueprint of(Culture culture, BuildingType type) {
        Blueprint b = new Blueprint(culture);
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
        }
        int x0 = 0, y0 = 0, z0 = 0, x1 = 0, y1 = 0, z1 = 0;
        for (Step st : b.steps()) {
            x0 = Math.min(x0, st.pos.getX()); x1 = Math.max(x1, st.pos.getX());
            y0 = Math.min(y0, st.pos.getY()); y1 = Math.max(y1, st.pos.getY());
            z0 = Math.min(z0, st.pos.getZ()); z1 = Math.max(z1, st.pos.getZ());
        }
        b.min = new BlockPos(x0, y0, z0);
        b.max = new BlockPos(x1, y1, z1);
        return b;
    }

    /** Знизу вгору, а двері, ліжка, світло та прикраси наприкінці. */
    public List<Step> steps() {
        List<Step> out = new ArrayList<>();
        main.forEach((p, st) -> out.add(new Step(p, st)));
        out.sort(Comparator.comparingInt(st -> st.pos.getY()));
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

    private void crest(int x, int y, int z) { deco(x, y, z, wall(ModContent.CRESTS.get(culture).get(), Direction.NORTH)); }

    private void shield(int x, int y, int z) { deco(x, y, z, wall(ModContent.SHIELDS.get(culture).get(), Direction.NORTH)); }

    private void banner(int x, int z) {
        put(x, -1, z, s.foundation());
        put(x, 0, z, s.fence());
        put(x, 1, z, s.fence());
        deco(x, 2, z, wall(ModContent.BANNERS.get(culture).get(), Direction.NORTH));
    }

    /** Високий стяг біля ратуші: поселення видно здалеку. Візерунок як на гербі культури. */
    private void flag() {
        int px = -10, pz = -3;
        put(px, -1, pz, s.foundation());
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (dx != 0 || dz != 0) put(px + dx, -1, pz + dz, s.foundation());
        put(px, 0, pz, Blocks.STONE_BRICK_WALL);
        for (int y = 1; y <= 16; y++) put(px, y, pz, s.fence());
        put(px, 17, pz, Blocks.LANTERN);
        for (int i = 0; i < 6; i++) for (int j = 0; j < 4; j++) {
            int x = px + 1 + i, y = 12 + j;
            boolean core = i >= 1 && i <= 4 && j >= 1 && j <= 2, heart = (i == 2 || i == 3) && j >= 1 && j <= 2;
            Block w = switch (culture) {
                case NORD -> heart ? Blocks.BLACK_WOOL : core ? Blocks.WHITE_WOOL : Blocks.BLUE_WOOL;
                case ENGLISH -> i == 2 || j == 2 ? Blocks.RED_WOOL : Blocks.WHITE_WOOL;
                case ROMAN -> heart ? Blocks.ORANGE_WOOL : core ? Blocks.YELLOW_WOOL : Blocks.RED_WOOL;
                case JAPANESE -> heart ? Blocks.BLACK_WOOL : Blocks.WHITE_WOOL;
            };
            put(x, y, pz, w);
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
    }

    private void house() {
        basicHouse(3, 8, 3);
        bed(-2, 5); bed(2, 5); bed(-2, 2); bed(2, 2);
        put(0, 0, 6, Blocks.CRAFTING_TABLE);
        shield(-2, 1, -1);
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
}
