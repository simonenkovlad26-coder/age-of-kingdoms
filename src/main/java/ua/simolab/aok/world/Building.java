package ua.simolab.aok.world;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import ua.simolab.aok.build.Blueprint;
import ua.simolab.aok.culture.Culture;

public final class Building {
    public final UUID id;
    public final BuildingType type;
    public final BlockPos origin;
    public final Direction front;
    public int progress;
    /** Скільки матеріалу вже взято зі складу на цю будову. */
    public int paidLogs, paidCobble;
    /** Товар, якого бракує будові просто зараз, або null. */
    public String waiting;
    /** Рівень будівлі, 1..3. Поліпшення перебудовує її за новим кресленням. */
    public int level = 1;
    /** Скільки матеріалу коштує поточна будова чи поліпшення. */
    public int costLogs, costCobble;
    /** Для муру: півширина кільця та виміряний рельєф під кожною клітинкою. */
    public int wallRadius;
    public int[] wallFloor = new int[0], wallTop = new int[0];
    /** Для муру: з якого боку головні ворота з двома баштами (бік, куди дивиться ратуша); -1 — без них. */
    public int gateSide = -1;
    private final Culture culture;
    private Blueprint print;
    private List<Blueprint.Step> steps;

    public Building(UUID id, BuildingType type, Culture culture, BlockPos origin, Direction front) {
        this.id = id;
        this.type = type;
        this.culture = culture;
        this.origin = origin.immutable();
        this.front = front;
        this.costLogs = type.logs;
        this.costCobble = type.cobble;
    }

    /** Переводить на наступний рівень: будівельник пройде нове креслення, однакові блоки пропустить. */
    public void upgrade() {
        keep = bounds();
        level++;
        print = null;
        steps = null;
        progress = 0;
        paidLogs = paidCobble = 0;
        costLogs = type == BuildingType.TOWN_HALL ? 40 * level : type.logs * level / 2;
        costCobble = type == BuildingType.TOWN_HALL ? 60 * level : type.cobble * level / 2;
    }

    public Blueprint print() {
        if (print == null) print = type == BuildingType.WALL ? Blueprint.wall(culture, wallRadius, wallFloor, wallTop, gateSide, arms) : Blueprint.of(culture, type, level, variant(), arms);
        return print;
    }

    private List<Blueprint.Step> steps() {
        if (steps == null) steps = print().steps();
        return steps;
    }

    public int total() { return steps().size(); }

    /** Кожна хата трохи інша: вид креслення залежить від самої будівлі, тож не змінюється після перезаходу. */
    public int variant() { return legacy ? 0 : Math.floorMod(id.hashCode(), 4); }

    /** Герб на будівлі (після захоплення — володаря); null — своєї культури. */
    public Culture arms;

    /** Перемалювати герби, прапори й знамена на гербі нового володаря: міняються лише ці блоки. */
    public void repaint(net.minecraft.server.level.ServerLevel level, Culture to) {
        List<Blueprint.Step> before = steps();
        arms = to;
        print = null;
        steps = null;
        List<Blueprint.Step> after = steps();
        for (int i = 0; i < Math.min(before.size(), after.size()) && i < progress; i++) {
            var a = before.get(i);
            var b = after.get(i);
            if (!a.pos().equals(b.pos()) || a.state().equals(b.state())) continue;
            BlockPos p = toWorld(b.pos());
            Rotation r = Blueprint.facing(front);
            // Лише там, де досі стоїть старий герб (не чіпаємо те, що гравець перебудував).
            if (level.isLoaded(p) && level.getBlockState(p).getBlock() == a.state().getBlock()) level.setBlock(p, b.state().rotate(r), 2);
        }
    }

    /** Будівля зі світу старої версії: креслення без нових видів хат. */
    public boolean legacy;
    public static final int PRINT = 1;

    /** Задати рівень одразу (будівлю, перенесену на нове місце, будують уже такою, якою вона була). */
    public void setLevel(int lv) {
        level = Math.max(1, Math.min(BuildingType.MAX_LEVEL, lv));
        print = null;
        steps = null;
        progress = 0;
    }

    /** Розбирає будівлю: блоки креслення прибираються, фундамент лишається. @return скільки блоків прибрано */
    public int demolish(net.minecraft.server.level.ServerLevel level) {
        int n = 0;
        for (Blueprint.Step st : steps()) {
            if (st.pos().getY() < 0) continue;
            BlockPos p = toWorld(st.pos());
            if (!level.isLoaded(p) || level.getBlockState(p).isAir()) continue;
            level.removeBlockEntity(p);
            level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
            n++;
        }
        return n;
    }

    public boolean done() { return progress >= total(); }

    public BlockPos toWorld(BlockPos local) { return origin.offset(local.rotate(Blueprint.facing(front))); }

    public List<BlockPos> toWorld(List<BlockPos> local) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p : local) out.add(toWorld(p));
        return out;
    }

    public BoundingBox bounds() { return BoundingBox.fromCorners(toWorld(print().min), toWorld(print().max)); }

    /** Місце, яке будівля займе на найвищому рівні: інші будівлі туди не ставляться. */
    private BoundingBox futureBox;

    public BoundingBox future() {
        if (type == BuildingType.WALL || !type.upgradable()) return bounds();
        // Креслення найвищого рівня будуємо один раз: межі потрібні часто (розміщення, освітлення).
        if (futureBox == null) {
            Blueprint top = Blueprint.of(culture, type, BuildingType.MAX_LEVEL, variant());
            futureBox = BoundingBox.fromCorners(toWorld(top.min), toWorld(top.max));
        }
        BoundingBox now = bounds();
        return new BoundingBox(Math.min(futureBox.minX(), now.minX()), Math.min(futureBox.minY(), now.minY()), Math.min(futureBox.minZ(), now.minZ()),
                Math.max(futureBox.maxX(), now.maxX()), Math.max(futureBox.maxY(), now.maxY()), Math.max(futureBox.maxZ(), now.maxZ()));
    }

    public BlockPos center() {
        Blueprint b = print();
        return toWorld(new BlockPos((b.min.getX() + b.max.getX()) / 2, 0, (b.min.getZ() + b.max.getZ()) / 2));
    }

    /** Точка перед входом, куди можна дійти за будь-якого стану будівництва. */
    public BlockPos entrance() { return toWorld(new BlockPos(0, 0, print().min.getZ() - 1)); }

    private static boolean isTree(BlockState s) {
        return s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES) || s.is(Blocks.RED_MUSHROOM_BLOCK) || s.is(Blocks.BROWN_MUSHROOM_BLOCK) || s.is(Blocks.MUSHROOM_STEM);
    }

    private static boolean isEarth(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY) || s.is(Blocks.SANDSTONE);
    }

    /** Старий контур будівлі, що поліпшується: його не рівняють і не рубають. */
    private BoundingBox keep;

    private boolean covered(int x, int z, List<Building> others, int grow) {
        if (keep != null && x >= keep.minX() - grow && x <= keep.maxX() + grow && z >= keep.minZ() - grow && z <= keep.maxZ() + grow) return true;
        for (Building o : others) {
            if (o.type == BuildingType.WALL || o == this) continue;
            BoundingBox b = o.bounds();
            if (x >= b.minX() - grow && x <= b.maxX() + grow && z >= b.minZ() - grow && z <= b.maxZ() + grow) return true;
        }
        return false;
    }

    /** Розчищає місце: вирубує дерева поруч, рівняє основу та робить пологі схили замість обривів. */
    /** @return скільки колод дали зрубані дерева */
    public int prepareGround(ServerLevel level, List<Building> others) {
        BoundingBox b = bounds();
        int ground = origin.getY() - 1, quiet = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        BlockState air = Blocks.AIR.defaultBlockState();
        int logs = fellTrees(level, b, type == BuildingType.TOWN_HALL ? 10 : 5, others);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int slope = 6;
        for (int x = b.minX() - 1 - slope; x <= b.maxX() + 1 + slope; x++) for (int z = b.minZ() - 1 - slope; z <= b.maxZ() + 1 + slope; z++) {
            int dx = Math.max(0, Math.max(b.minX() - 1 - x, x - b.maxX() - 1)), dz = Math.max(0, Math.max(b.minZ() - 1 - z, z - b.maxZ() - 1));
            int far = Math.max(dx, dz);
            if (!level.isLoaded(p.set(x, ground, z)) || covered(x, z, others, 1)) continue;
            int low = ground - far, high = ground + far;
            int top = ground + 24;
            while (top > ground - 12 && !level.getBlockState(p.set(x, top, z)).isSolidRender()) top--;
            if (far > 0 && !isEarth(level.getBlockState(p.set(x, top, z)))) continue;
            for (int y = ground + 24; y > high; y--) {
                p.set(x, y, z);
                if (!level.getBlockState(p).isAir()) level.setBlock(p, air, quiet);
            }
            if (top < low) {
                if (far > 0 && top < low - 8) continue;
                for (int y = top + 1; y <= low; y++) level.setBlock(p.set(x, y, z), (y == low ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), Block.UPDATE_ALL);
                for (int y = top; y > top - 2; y--) if (level.getBlockState(p.set(x, y, z)).is(Blocks.GRASS_BLOCK)) level.setBlock(p, Blocks.DIRT.defaultBlockState(), quiet);
            } else if (top > high && isEarth(level.getBlockState(p.set(x, high, z))) && !level.getBlockState(p).is(BlockTags.SAND))
                level.setBlock(p, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        }
        return logs;
    }

    private int fellTrees(ServerLevel level, BoundingBox b, int grow, List<Building> others) {
        BlockState air = Blocks.AIR.defaultBlockState();
        int quiet = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        ArrayDeque<BlockPos> open = new ArrayDeque<>();
        for (BlockPos q : BlockPos.betweenClosed(b.minX() - grow, origin.getY() - 4, b.minZ() - grow, b.maxX() + grow, origin.getY() + 30, b.maxZ() + grow)) {
            if (!level.isLoaded(q) || covered(q.getX(), q.getZ(), others, 1)) continue;
            BlockState s = level.getBlockState(q);
            if (!isTree(s)) continue;
            if (s.is(BlockTags.LOGS) || s.is(Blocks.MUSHROOM_STEM)) open.add(q.immutable());
            else level.setBlock(q, air, quiet);
        }
        int limit = 6000, logs = 0;
        while (!open.isEmpty() && limit-- > 0) {
            BlockPos q = open.poll();
            if (!level.isLoaded(q) || covered(q.getX(), q.getZ(), others, 1)) continue;
            BlockState s = level.getBlockState(q);
            if (!isTree(s) || q.distManhattan(origin) > 90) continue;
            boolean trunk = s.is(BlockTags.LOGS) || s.is(Blocks.MUSHROOM_STEM);
            level.setBlock(q, air, quiet);
            if (!trunk) continue;
            if (s.is(BlockTags.LOGS)) logs++;
            for (BlockPos n : BlockPos.betweenClosed(q.offset(-3, -1, -3), q.offset(3, 2, 3))) {
                BlockState t = level.getBlockState(n);
                boolean next = n.distManhattan(q) <= 3 && (t.is(BlockTags.LOGS) || t.is(Blocks.MUSHROOM_STEM)) && Math.abs(n.getX() - q.getX()) <= 1 && Math.abs(n.getZ() - q.getZ()) <= 1;
                if (next || isTree(t) && !t.is(BlockTags.LOGS)) open.add(n.immutable());
            }
        }
        return logs;
    }

    /**
     * Бере зі складу матеріал на наступний блок: витрата рівномірно розкладена на всю будову.
     * @return false, якщо на складі бракує, і тоді будова чекає
     */
    public boolean pay(ua.simolab.aok.core.economy.Market m) {
        if (type == BuildingType.TOWN_HALL && level == 1 || done()) return true;
        int step = progress + 1;
        int logs = (int) Math.ceil(costLogs * (double) step / total()) - paidLogs;
        int cobble = (int) Math.ceil(costCobble * (double) step / total()) - paidCobble;
        if (logs > 0 && m.stock("log") < logs) {
            if (!"log".equals(waiting)) m.request("log", logs);
            waiting = "log";
            return false;
        }
        if (cobble > 0 && m.stock("cobblestone") < cobble) {
            if (!"cobblestone".equals(waiting)) m.request("cobblestone", cobble);
            waiting = "cobblestone";
            return false;
        }
        if (logs > 0) m.take("log", logs);
        if (cobble > 0) m.take("cobblestone", cobble);
        paidLogs += Math.max(0, logs);
        paidCobble += Math.max(0, cobble);
        waiting = null;
        return true;
    }

    /** Ставить наступний блок. Порожні кроки не витрачають часу будівельника. */
    /** Де стоїть наступний блок: до муру будівельник ходить уздовж кільця. */
    public BlockPos nextPos() { return done() ? entrance() : toWorld(steps().get(progress).pos()); }

    public BlockPos buildNext(ServerLevel level) {
        Rotation r = Blueprint.facing(front);
        while (!done()) {
            Blueprint.Step st = steps().get(progress);
            BlockPos pos = toWorld(st.pos());
            if (!level.isLoaded(pos)) return null;
            progress++;
            BlockState want = st.state().rotate(r);
            if (level.getBlockState(pos).equals(want)) continue;
            want = Block.updateFromNeighbourShapes(want, level, pos);
            // Двері та ліжка складаються з двох половин: перша половина ще не бачить другої.
            if (want.isAir() && !st.state().isAir()) want = st.state().rotate(r);
            level.setBlock(pos, want, st.state().hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF)
                    || st.state().hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.BED_PART) ? Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE : Block.UPDATE_ALL);
            return pos;
        }
        return null;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putString("id", id.toString());
        t.putString("type", type.id);
        t.putLong("origin", origin.asLong());
        t.putInt("front", front.get2DDataValue());
        t.putInt("progress", progress);
        t.putInt("paid_logs", paidLogs);
        t.putInt("paid_cobble", paidCobble);
        t.putInt("level", level);
        t.putInt("cost_logs", costLogs);
        t.putInt("cost_cobble", costCobble);
        // Версія креслень: щоб у старих світах готові будівлі не «розбудовувались» заново, коли креслення змінюються.
        t.putInt("print", PRINT);
        if (arms != null) t.putString("arms", arms.id);
        t.putBoolean("done", done());
        if (type == BuildingType.WALL) {
            t.putInt("wall_r", wallRadius);
            t.putInt("gate_side", gateSide);
            t.putIntArray("wall_floor", wallFloor);
            t.putIntArray("wall_top", wallTop);
        }
        return t;
    }

    public static Building load(CompoundTag t, Culture culture) {
        Building b = new Building(UUID.fromString(t.getStringOr("id", "")), BuildingType.byId(t.getStringOr("type", "")), culture,
                BlockPos.of(t.getLongOr("origin", 0)), Direction.from2DDataValue(t.getIntOr("front", 0)));
        b.progress = t.getIntOr("progress", 0);
        // Старі збереження: будову оплачували наперед.
        b.paidLogs = t.getIntOr("paid_logs", b.type.logs);
        b.paidCobble = t.getIntOr("paid_cobble", b.type.cobble);
        b.level = t.getIntOr("level", 1);
        b.costLogs = t.getIntOr("cost_logs", b.type.logs);
        b.costCobble = t.getIntOr("cost_cobble", b.type.cobble);
        b.wallRadius = t.getIntOr("wall_r", 0);
        b.gateSide = t.getIntOr("gate_side", -1);
        b.wallFloor = t.getIntArray("wall_floor").orElse(new int[0]);
        b.wallTop = t.getIntArray("wall_top").orElse(new int[0]);
        t.getString("arms").ifPresent(a -> b.arms = Culture.byId(a));
        int print = t.getIntOr("print", 0);
        b.legacy = print == 0;
        // Будівля, готова в старій версії, лишається готовою (нових прикрас із нового креслення не домальовуємо поверх).
        boolean wasDone = t.getBooleanOr("done", print == 0 && b.progress > 0 && b.progress >= b.total() * 7 / 10);
        if (wasDone && b.progress < b.total()) b.progress = b.total();
        return b;
    }
}
