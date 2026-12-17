package ua.simolab.aok.client;

import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;

public final class ClientHooks {
    public static void show(CompoundTag data) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof SettlementScreen open) open.update(data);
        else mc.setScreen(new SettlementScreen(data));
    }

    private ClientHooks() {}
}
