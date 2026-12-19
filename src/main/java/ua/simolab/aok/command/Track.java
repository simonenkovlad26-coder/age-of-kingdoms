package ua.simolab.aok.command;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import ua.simolab.aok.AgeOfKingdoms;

/** Стрілка над панеллю швидкого доступу: куди йти до вибраного міста і скільки лишилось. */
public final class Track {
    private record Goal(BlockPos pos, String name) {}

    private static final Map<UUID, Goal> GOALS = new HashMap<>();
    private static final String[] SIDES = {"s", "sw", "w", "nw", "n", "ne", "e", "se"};
    private static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};

    public static void start(ServerPlayer p, BlockPos pos, String name) {
        GOALS.put(p.getUUID(), new Goal(pos, name));
        p.displayClientMessage(Component.translatable("msg." + AgeOfKingdoms.ID + ".track_on", name), false);
    }

    public static void stop(ServerPlayer p) { GOALS.remove(p.getUUID()); }

    /** Сторона світу 0..7 (пд, пд-зх, зх, пн-зх, пн, пн-сх, сх, пд-сх). */
    public static int side(BlockPos from, BlockPos to) {
        double dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ();
        return Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(-dx, dz)) / 45), 8);
    }

    /** Сторона світу й відстань: «на північний схід, 1450 м». */
    public static Component where(BlockPos from, BlockPos to) {
        double dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ();
        int side = Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(-dx, dz)) / 45), 8);
        return Component.translatable("msg." + AgeOfKingdoms.ID + ".dir." + SIDES[side], (int) Math.sqrt(dx * dx + dz * dz));
    }

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 10 != 0 || GOALS.isEmpty()) return;
        GOALS.entrySet().removeIf(e -> {
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null) return true;
            Goal g = e.getValue();
            double dx = g.pos.getX() + 0.5 - p.getX(), dz = g.pos.getZ() + 0.5 - p.getZ();
            int dist = (int) Math.sqrt(dx * dx + dz * dz);
            if (dist < 30) {
                p.displayClientMessage(Component.translatable("msg." + AgeOfKingdoms.ID + ".track_done", g.name), true);
                return true;
            }
            // Кут цілі відносно погляду гравця → одна з восьми стрілок.
            float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            float rel = Mth.wrapDegrees(yaw - p.getYRot());
            int a = Math.floorMod(Math.round(rel / 45), 8);
            String arrow = ARROWS[a == 0 ? 0 : a];
            p.displayClientMessage(Component.literal(arrow + " ").append(Component.literal(g.name)).append(Component.literal("  " + dist + " м  ")).append(Component.literal(arrow)), true);
            return false;
        });
    }

    private Track() {}
}
