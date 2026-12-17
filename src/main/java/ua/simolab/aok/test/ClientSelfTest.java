package ua.simolab.aok.test;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.level.GameType;
import java.util.Set;
import ua.simolab.aok.AgeOfKingdoms;
import ua.simolab.aok.client.SettlementScreen;
import ua.simolab.aok.network.Net;
import ua.simolab.aok.world.Building;
import ua.simolab.aok.world.BuildingType;
import ua.simolab.aok.world.Settlement;
import ua.simolab.aok.world.WorldState;

/** Обходить поселення і знімає екран. Працює лише у CI. */
public final class ClientSelfTest {
    public static final boolean ON = SelfTest.MODE.equals("client");
    private static int wait = 200;
    private static int at;
    private static List<Runnable> steps;

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null || --wait > 0) return;
        if (steps == null) {
            steps = new ArrayList<>();
            plan(mc, mc.getSingleplayerServer());
        }
        if (at < steps.size()) steps.get(at++).run();
        else mc.stop();
    }

    private static void later(int delay, Runnable r) {
        steps.add(() -> {
            r.run();
            wait = delay;
        });
    }

    private static void shot(Minecraft mc, String name) {
        later(10, () -> Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), 1, c -> AgeOfKingdoms.LOG.info("[selftest] {}", c.getString())));
    }

    private static void plan(Minecraft mc, MinecraftServer server) {
        ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
        mc.options.hideGui = true;
        later(5, () -> server.execute(() -> p.setGameMode(GameType.SPECTATOR)));
        for (Settlement s : WorldState.get(server).settlements) {
            Building hall = s.buildings.getFirst();
            BlockPos c = hall.center();
            var f = hall.front.getUnitVec3i();
            view(server, p, c.getX() + f.getX() * 38 + f.getZ() * 22, c.getY() + 24, c.getZ() + f.getZ() * 38 + f.getX() * 22, c.getX(), c.getY() + 3, c.getZ(), 300);
            shot(mc, s.culture.id + "_1_above");
            view(server, p, c.getX() + f.getX() * 25 + f.getZ() * 4, c.getY() + 3, c.getZ() + f.getZ() * 25 + f.getX() * 4, c.getX(), c.getY() + 5, c.getZ(), 100);
            shot(mc, s.culture.id + "_2_hall");
            for (BuildingType t : new BuildingType[] {BuildingType.HOUSE, BuildingType.SMITHY, BuildingType.MARKET, BuildingType.BARRACKS, BuildingType.FARM, BuildingType.MINE}) {
                if (s.culture != ua.simolab.aok.culture.Culture.NORD && t != BuildingType.HOUSE && t != BuildingType.BARRACKS) continue;
                for (Building b : s.buildings) if (b.type == t) {
                    BlockPos o = b.center();
                    var n = b.front.getUnitVec3i();
                    view(server, p, o.getX() + n.getX() * 13 + n.getZ() * 5, o.getY() + 4, o.getZ() + n.getZ() * 13 + n.getX() * 5, o.getX(), o.getY() + 2, o.getZ(), 70);
                    shot(mc, s.culture.id + "_3_" + t.id);
                    break;
                }
            }
            for (String job : new String[] {"guard", "farmer"}) s.citizens.stream().filter(d -> d.res.profession.id().equals(job)).findFirst().ifPresent(d -> {
                later(40, () -> server.execute(() -> {
                    var e = ua.simolab.aok.entity.CitizenEntity.live(d.id);
                    if (e == null) return;
                    e.setNoAi(true);
                    e.setYRot(0); e.setYBodyRot(0); e.setYHeadRot(0);
                    look(p, e.getX() + 0.9, e.getY() + 1.3, e.getZ() + 2.6, e.getX(), e.getY() + 1.1, e.getZ());
                }));
                shot(mc, s.culture.id + "_4_" + job);
            });
            if (s.culture.ordinal() == 0) {
                later(40, () -> server.execute(() -> look(p, c.getX() + f.getX() * 20, c.getY() + 4, c.getZ() + f.getZ() * 20, c.getX(), c.getY() + 4, c.getZ())));
                later(40, () -> server.execute(() -> Net.open(p, s)));
                for (int i = 0; i < 4; i++) {
                    int n = i;
                    later(15, () -> { if (mc.screen instanceof SettlementScreen m) m.show(n); });
                    shot(mc, "menu_" + i);
                }
                later(5, () -> mc.setScreen(null));
            }
        }
    }

    private static void view(MinecraftServer server, ServerPlayer p, double x, double y, double z, double tx, double ty, double tz, int wait) {
        later(wait, () -> server.execute(() -> look(p, x, y, z, tx, ty, tz)));
    }

    private static void look(ServerPlayer p, double x, double y, double z, double tx, double ty, double tz) {
        double dx = tx - x, dy = ty - y - 1.6, dz = tz - z;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz)), pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        p.teleportTo(p.level(), x, y, z, Set.<Relative>of(), yaw, pitch, true);
    }

    private ClientSelfTest() {}
}
