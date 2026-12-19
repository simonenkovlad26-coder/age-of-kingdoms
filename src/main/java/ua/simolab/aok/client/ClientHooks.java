package ua.simolab.aok.client;

import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;

public final class ClientHooks {
    /** Відкрити меню одразу на панелі королівства (після клавіші K). */
    public static boolean wantRealm;

    public static void show(CompoundTag data) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof SettlementScreen open) open.update(data);
        else {
            SettlementScreen s = new SettlementScreen(data);
            mc.setScreen(s);
            if (wantRealm) s.realm();
        }
        wantRealm = false;
    }

    private ClientHooks() {}
}
