package ua.simolab.aok.test;

import net.minecraft.server.MinecraftServer;

/** Автоматична перевірка у CI. Без -Daok.selftest нічого не робить. */
public final class SelfTest {
    public static final String MODE = System.getProperty("aok.selftest", "");

    public static void serverTick(MinecraftServer server) {
        if (MODE.equals("server")) ServerScenario.tick(server);
    }

    private SelfTest() {}
}
