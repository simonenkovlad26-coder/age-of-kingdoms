package ua.simolab.aok.world;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import ua.simolab.aok.AgeOfKingdoms;
import ua.simolab.aok.culture.Culture;

/** Усі поселення світу. Зберігається у data/age_of_kingdoms.dat. */
public final class WorldState extends SavedData {
    public static final int VERSION = 1;
    private static final Codec<WorldState> CODEC = CompoundTag.CODEC.xmap(WorldState::load, WorldState::save);
    private static final SavedDataType<WorldState> TYPE = new SavedDataType<>(AgeOfKingdoms.ID, WorldState::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    public final List<Settlement> settlements = new ArrayList<>();
    public States states = new States();
    public Diplomacy diplomacy = new Diplomacy();
    /** Пошкоджені записи не губляться, а повертаються у файл без змін. */
    private final List<CompoundTag> broken = new ArrayList<>();

    public static WorldState get(MinecraftServer server) { return server.overworld().getDataStorage().computeIfAbsent(TYPE); }

    private static WorldState load(CompoundTag t) {
        WorldState w = new WorldState();
        w.states = States.load(t.getCompoundOrEmpty("states"));
        w.diplomacy = Diplomacy.load(t.getCompoundOrEmpty("diplomacy"));
        ListTag l = t.getListOrEmpty("settlements");
        for (int i = 0; i < l.size(); i++) {
            CompoundTag e = l.getCompoundOrEmpty(i);
            try {
                w.settlements.add(Settlement.load(e));
            } catch (RuntimeException ex) {
                AgeOfKingdoms.LOG.error("Settlement {} is damaged and was skipped", e.getStringOr("name", "?"), ex);
                w.broken.add(e);
            }
        }
        return w;
    }

    private CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putInt("version", VERSION);
        ListTag l = new ListTag();
        for (Settlement s : settlements) l.add(s.save());
        l.addAll(broken);
        t.put("settlements", l);
        t.put("states", states.save());
        t.put("diplomacy", diplomacy.save());
        return t;
    }

    public void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        boolean dirty = false;
        for (Settlement s : settlements) dirty |= s.tick(level);
        if (dirty) setDirty();
        if (level.getGameTime() % 20 == 0) announce(level);
        // У самоперевірці держав не будуємо: вона рахує лише свої тестові поселення.
        if (!ua.simolab.aok.test.SelfTest.MODE.equals("server")) states.tick(level, this);
        diplomacy.tick(level, this);
    }

    private final java.util.Map<UUID, UUID> where = new java.util.HashMap<>();

    /** Повідомляє гравцеві, що він підійшов до поселення: свого чи чужого. */
    private void announce(ServerLevel level) {
        for (net.minecraft.server.level.ServerPlayer p : level.players()) {
            Settlement s = nearest(level, p.blockPosition(), Settlement.RADIUS + 48);
            UUID now = s == null ? null : s.id, was = where.get(p.getUUID());
            if (java.util.Objects.equals(now, was)) continue;
            if (now == null) where.remove(p.getUUID());
            else where.put(p.getUUID(), now);
            if (s == null) continue;
            Component m = States.CROWN.equals(s.owner)
                    ? Settlement.msg(s.capital ? "near_capital" : "near_state", s.name, States.stateName(s)).withStyle(net.minecraft.ChatFormatting.RED)
                    : p.getUUID().equals(s.owner) || s.members.contains(p.getUUID())
                    ? Settlement.msg("near_own", s.name).withStyle(net.minecraft.ChatFormatting.GOLD)
                    : Settlement.msg("near_other", s.name, s.culture.title()).withStyle(net.minecraft.ChatFormatting.YELLOW);
            p.sendSystemMessage(m);
            p.displayClientMessage(m, true);
        }
    }

    public Settlement byId(UUID id) {
        for (Settlement s : settlements) if (s.id.equals(id)) return s;
        return null;
    }

    public Settlement nearest(ServerLevel level, BlockPos pos, int radius) {
        if (level.dimension() != Level.OVERWORLD) return null;
        Settlement best = null;
        double d = (double) radius * radius;
        for (Settlement s : settlements) {
            double dx = s.center.getX() - pos.getX(), dz = s.center.getZ() - pos.getZ(), q = dx * dx + dz * dz;
            if (q <= d) {
                d = q;
                best = s;
            }
        }
        return best;
    }

    /** @return текст помилки або null */
    public Component found(ServerLevel level, BlockPos ground, Direction look, Culture culture, UUID owner) {
        if (level.dimension() != Level.OVERWORLD) return Settlement.msg("overworld");
        if (nearest(level, ground, Settlement.RADIUS * 2) != null) return Settlement.msg("too_close");
        Building hall = new Building(UUID.randomUUID(), BuildingType.TOWN_HALL, culture, ground.above(), look.getOpposite());
        Component error = check(level, hall, null);
        if (error != null) return error;
        Settlement s = new Settlement(UUID.randomUUID(), culture, hall.center(), culture.townName(level.random), owner);
        s.buildings.add(hall);
        s.start(level.random);
        s.economy.market.add("log", hall.prepareGround(level, List.of()));
        settlements.add(s);
        setDirty();
        s.tell(level, Settlement.msg("founded", s.name));
        // Хто вже виростив місто, може заснувати селище й віддати його старості: воно розвиватиметься саме.
        if (!States.CROWN.equals(owner)) {
            Settlement mother = null;
            for (Settlement o : settlements) if (o != s && o.owner.equals(owner) && o.stage >= 2 && (mother == null || o.stage > mother.stage)) mother = o;
            if (mother != null) {
                s.provinceOf = mother.id;
                s.members.addAll(mother.members);
                Governor.offer(level, s, true);
            }
        }
        return null;
    }

    /** Шукає місце для будівлі навколо ратуші, як гравець, що обходить поселення. */
    public boolean autoPlace(ServerLevel level, Settlement s, BuildingType t) {
        for (int r = 18; r < (s.capital ? 92 : 80); r += 4) for (int a = 0; a < 16; a++) {
            BlockPos g = Settlement.surface(level, s.center.offset((int) (Math.cos(a * 0.3927 + r) * r), 0, (int) (Math.sin(a * 0.3927 + r) * r))).below();
            if (!level.isLoaded(g) || !level.getFluidState(g).isEmpty()) continue;
            Direction look = Direction.getApproximateNearest(g.getX() - s.center.getX(), 0, g.getZ() - s.center.getZ());
            if (placeBuilding(level, g, look, t, null, true) == null) return true;
        }
        return false;
    }

    public Component placeBuilding(ServerLevel level, BlockPos ground, Direction look, BuildingType type, ServerPlayer player, boolean confirm) {
        Settlement s = nearest(level, ground, Settlement.RADIUS * 2);
        if (s == null) return Settlement.msg("no_settlement");
        if (player != null && !s.mayManage(player)) return Settlement.msg("no_rights");
        if (!ground.closerThan(s.center, Settlement.RADIUS)) return Settlement.msg("far");
        Building b = new Building(UUID.randomUUID(), type, s.culture, ground.above(), look.getOpposite());
        Component error = check(level, b, s);
        if (error != null) return error;
        if (!confirm) {
            outline(level, b);
            return null;
        }
        boolean moved = s.moving == type;
        if (!moved && !s.economy.spend("build", type.coins(1))) return Settlement.msg("no_money", type.coins(1));
        if (moved) {
            // Перенесена будівля: безкоштовно, з тим самим рівнем і без нових витрат матеріалу.
            b.setLevel(s.movingLevel);
            b.paidLogs = b.costLogs = 0;
            b.paidCobble = b.costCobble = 0;
            s.moving = null;
        }
        // Дерева з будмайданчика йдуть на склад, а не зникають.
        int logs = b.prepareGround(level, List.copyOf(s.buildings));
        if (logs > 0) s.economy.market.add("log", logs);
        s.buildings.add(b);
        setDirty();
        s.tell(level, Settlement.msg("started", type.title()));
        return null;
    }

    private static Component check(ServerLevel level, Building b, Settlement s) {
        BoundingBox box = b.bounds();
        if (s != null) for (Building o : s.buildings) {
            if (o.type == BuildingType.WALL) continue;
            if (o.bounds().inflatedBy(1).intersects(box)) return Settlement.msg("overlap");
            // Заздалегідь бережемо місце під майбутні поліпшення — і чужі, і цієї будівлі.
            if (o.future().intersects(b.future())) return Settlement.msg("overlap_future", o.type.title());
        }
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE, wet = 0, all = 0;
        for (int x = box.minX(); x <= box.maxX(); x += 2) for (int z = box.minZ(); z <= box.maxZ(); z += 2) {
            int y = Settlement.surface(level, new BlockPos(x, 0, z)).getY();
            // Дерева не є перешкодою, тому беремо рівень землі під стовбуром.
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, y - 1, z);
            while (y > b.origin.getY() - 8 && level.getBlockState(p).is(net.minecraft.tags.BlockTags.LOGS)) p.setY(--y - 1);
            all++;
            if (!level.getFluidState(p).isEmpty()) wet++;
            lo = Math.min(lo, y);
            hi = Math.max(hi, y);
        }
        // Рибальській хатині вода поруч якраз потрібна.
        if (b.type == BuildingType.FISHERY || b.type == BuildingType.SHIPYARD ? wet * 2 > all : wet * 6 > all) return Settlement.msg("water");
        if (hi - b.origin.getY() > 5 || b.origin.getY() - lo > 5) return Settlement.msg("steep");
        if (s != null && Walls.crosses(s, box)) return Settlement.msg("on_wall");
        return null;
    }

    private static void outline(ServerLevel level, Building b) {
        BoundingBox q = b.bounds();
        for (int x = q.minX(); x <= q.maxX() + 1; x++) for (int z = q.minZ(); z <= q.maxZ() + 1; z++) {
            if (x != q.minX() && x != q.maxX() + 1 && z != q.minZ() && z != q.maxZ() + 1) continue;
            for (int k = 0; k < 3; k++) level.sendParticles(ParticleTypes.END_ROD, x, b.origin.getY() + 0.4 + k, z, 1, 0, 0, 0, 0);
        }
        BlockPos door = b.entrance();
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, door.getX() + 0.5, b.origin.getY() + 1, door.getZ() + 0.5, 20, 0.4, 0.8, 0.4, 0);
    }
}
