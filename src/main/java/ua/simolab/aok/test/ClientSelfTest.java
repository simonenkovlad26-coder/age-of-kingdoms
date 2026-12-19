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
            view(server, p, c.getX() + f.getX() * 19 + f.getZ() * 4, c.getY() + 5, c.getZ() + f.getZ() * 19 + f.getX() * 4, c.getX(), c.getY() + 5, c.getZ(), 100);
            shot(mc, s.culture.id + "_2_hall");
            for (BuildingType t : new BuildingType[] {BuildingType.HOUSE, BuildingType.SMITHY, BuildingType.MARKET, BuildingType.BARRACKS, BuildingType.FARM, BuildingType.MINE}) {
                if (s.culture != ua.simolab.aok.culture.Culture.NORD && t != BuildingType.HOUSE && t != BuildingType.BARRACKS) continue;
                for (Building b : s.buildings) if (b.type == t) {
                    BlockPos o = b.center();
                    var n = b.front.getUnitVec3i();
                    view(server, p, o.getX() + n.getX() * 11 + n.getZ() * 4, o.getY() + 3, o.getZ() + n.getZ() * 11 + n.getX() * 4, o.getX(), o.getY() + 2, o.getZ(), 70);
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
                later(40, () -> server.execute(() -> {
                    // Для знімка дипломатії одне з тестових поселень стає державою.
                    var all = ua.simolab.aok.world.WorldState.get(server).settlements;
                    all.getLast().owner = ua.simolab.aok.world.States.CROWN;
                    all.getLast().capital = true;
                    Net.open(p, s);
                }));
                for (int i = 0; i < 8; i++) {
                    int n = i;
                    later(15, () -> { if (mc.screen instanceof SettlementScreen m) m.show(n); });
                    shot(mc, "menu_" + i);
                }
                later(5, () -> mc.setScreen(null));
            }
        }
        // Бойовий щит у руці: від першої та третьої особи, у спокої та в блоці.
        Settlement first = WorldState.get(server).settlements.getFirst();
        BlockPos c = first.buildings.getFirst().center();
        later(20, () -> server.execute(() -> {
            p.setGameMode(GameType.CREATIVE);
            p.getAbilities().flying = true;
            p.onUpdateAbilities();
            p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, new net.minecraft.world.item.ItemStack(ua.simolab.aok.registry.ModContent.WAR_SHIELDS.get(first.culture).get()));
            p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(ua.simolab.aok.registry.ModContent.WEAPONS.get(first.culture).get()));
            p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(ua.simolab.aok.registry.ModContent.HELMETS.get(first.culture).get()));
            p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new net.minecraft.world.item.ItemStack(ua.simolab.aok.registry.ModContent.ARMORS.get(first.culture).get()));
            look(p, c.getX() + 12, c.getY() + 6, c.getZ() + 12, c.getX(), c.getY() + 3, c.getZ());
        }));
        later(30, () -> mc.options.hideGui = false);
        shot(mc, "shield_1_hand");
        later(10, () -> mc.player.startUsingItem(net.minecraft.world.InteractionHand.OFF_HAND));
        shot(mc, "shield_2_block");
        later(10, () -> {
            mc.player.stopUsingItem();
            mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
        });
        shot(mc, "shield_3_front");
        later(10, () -> mc.player.startUsingItem(net.minecraft.world.InteractionHand.OFF_HAND));
        shot(mc, "shield_4_front_block");
        // 200 дружинників у строю перед камерою: скільки кадрів тримає клієнт.
        later(10, () -> {
            mc.player.stopUsingItem();
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            server.execute(() -> {
                for (int i = 0; i < 200; i++) {
                    ua.simolab.aok.world.CitizenData d = first.addCitizen(server.overworld().random);
                    d.res.profession = ua.simolab.aok.world.Goods.PROFESSIONS.get("warrior");
                    d.res.employed = true;
                    d.armed = true;
                }
                BlockPos hold = c.relative(first.buildings.getFirst().front, 24);
                first.army.set(ua.simolab.aok.world.Army.Mode.HOLD, null, hold, null);
                look(p, hold.getX() + 16, hold.getY() + 10, hold.getZ() + 16, hold.getX(), hold.getY(), hold.getZ());
            });
        });
        later(500, () -> {
            long live = first.citizens.stream().filter(d -> d.warrior() && ua.simolab.aok.entity.CitizenEntity.isLive(d.id)).count();
            AgeOfKingdoms.LOG.info("[selftest] client army: live {} fps {} server mspt {}", live, mc.getFps(), server.getAverageTickTimeNanos() / 1e6);
        });
        shot(mc, "army_200");
        // Чотири кораблі культур поруч.
        later(10, () -> server.execute(() -> {
            BlockPos base = c.relative(first.buildings.getFirst().front, 30);
            for (ua.simolab.aok.culture.Culture cu : ua.simolab.aok.culture.Culture.values()) {
                ua.simolab.aok.entity.ShipEntity sh = ua.simolab.aok.registry.ModContent.SHIP.get().create(server.overworld(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                sh.setup(cu, null);
                BlockPos at = ua.simolab.aok.world.Settlement.surface(server.overworld(), base.offset(cu.ordinal() * 7 - 10, 0, 0));
                sh.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 90, 0);
                server.overworld().addFreshEntity(sh);
            }
            look(p, base.getX() + 4, base.getY() + 9, base.getZ() + 16, base.getX() - 1, base.getY() + 1, base.getZ());
        }));
        later(60, () -> {});
        shot(mc, "ships");
        // Облогові знаряддя: таран, катапульта, требушет кожної культури.
        later(10, () -> server.execute(() -> {
            BlockPos base = c.relative(first.buildings.getFirst().front.getOpposite(), 34);
            int i = 0;
            for (var type : java.util.List.of(ua.simolab.aok.registry.ModContent.RAM.get(), ua.simolab.aok.registry.ModContent.CATAPULT.get(), ua.simolab.aok.registry.ModContent.TREBUCHET.get())) {
                var e = type.create(server.overworld(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                e.setup(first);
                e.order = ua.simolab.aok.entity.SiegeEntity.Order.HOLD;
                BlockPos at = ua.simolab.aok.world.Settlement.surface(server.overworld(), base.offset(i * 7 - 7, 0, 0));
                e.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 90, 0);
                server.overworld().addFreshEntity(e);
                i++;
            }
            look(p, base.getX() + 3, base.getY() + 7, base.getZ() + 15, base.getX(), base.getY() + 2, base.getZ());
        }));
        later(60, () -> {});
        shot(mc, "siege");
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
