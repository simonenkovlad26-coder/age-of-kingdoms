package ua.simolab.aok.world;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import ua.simolab.aok.AgeOfKingdoms;
import ua.simolab.aok.entity.BanditEntity;
import ua.simolab.aok.entity.CitizenEntity;
import ua.simolab.aok.registry.ModContent;

/**
 * Набіг на поселення гравця хвилями, як рейд у Minecraft: смуга вгорі, кілька хвиль, атаман в останній.
 * Відбились — нагорода: смарагди, монети, щастя й досвід дружині. Не встигли за 6 хвилин — розбійники йдуть із награбованим.
 */
public final class Assault {
    private final List<UUID> alive = new ArrayList<>();
    private int wave, waves, ticks, pause;
    private final ServerBossEvent bar = new ServerBossEvent(Component.empty(), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_10);
    private double angle;

    private static Component msg(String k, Object... a) { return Component.translatable("msg." + AgeOfKingdoms.ID + "." + k, a); }

    Assault(ServerLevel level, Settlement s) {
        waves = Math.min(5, 2 + s.stage + (s.citizens.size() > 60 ? 1 : 0));
        angle = level.random.nextDouble() * Math.PI * 2;
        level.playSound(null, s.center, SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 12f, 1f);
        s.tell(level, Component.translatable("msg." + AgeOfKingdoms.ID + ".assault_start", s.name, waves).withStyle(ChatFormatting.RED));
        s.news(Component.translatable("talk.age_of_kingdoms.raid"));
        spawnWave(level, s);
    }

    /** Розбійники стають міцнішими з ростом поселення; в останній хвилі — атаман у залізі. */
    private void spawnWave(ServerLevel level, Settlement s) {
        wave++;
        alive.clear();
        int n = Math.min(24, 3 + s.stage * 2 + wave * 2 + s.warriors() / 10);
        int r = s.territory() + 18;
        angle += 0.6;
        BlockPos from = Settlement.surface(level, s.center.offset((int) (Math.cos(angle) * r), 0, (int) (Math.sin(angle) * r)));
        for (int i = 0; i <= n; i++) {
            boolean chief = i == n;
            if (chief && wave < waves) continue;
            BlockPos at = Settlement.surface(level, from.offset(level.random.nextInt(9) - 4, 0, level.random.nextInt(9) - 4));
            if (!level.isLoaded(at)) continue;
            BanditEntity b = new BanditEntity(ModContent.BANDIT.get(), level);
            b.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
            b.raid(s);
            b.harden(s.stage + wave, chief);
            level.addFreshEntity(b);
            alive.add(b.getUUID());
        }
        pause = 0;
        level.playSound(null, from, SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 10f, 0.8f);
        s.tell(level, Component.translatable("msg." + AgeOfKingdoms.ID + ".assault_wave", wave, waves, alive.size()).withStyle(ChatFormatting.RED));
    }

    /** @return true, коли набіг скінчився */
    boolean tick(ServerLevel level, Settlement s) {
        ticks++;
        alive.removeIf(id -> {
            var e = level.getEntity(id);
            return e == null || !e.isAlive();
        });
        // Смуга для всіх гравців поруч.
        for (ServerPlayer p : level.players()) {
            boolean near = p.blockPosition().closerThan(s.center, 160);
            if (near && !bar.getPlayers().contains(p)) bar.addPlayer(p);
            if (!near && bar.getPlayers().contains(p)) bar.removePlayer(p);
        }
        bar.setName(msg("assault_bar", s.name, wave, waves, alive.size()));
        bar.setProgress(Math.max(0f, Math.min(1f, 1f - (wave - 1 + (alive.isEmpty() ? 1f : 0f)) / waves)));
        if (alive.isEmpty()) {
            if (wave >= waves) {
                win(level, s);
                return true;
            }
            // Між хвилями — 15 секунд перепочинку.
            if (++pause > 300) spawnWave(level, s);
        }
        if (ticks > 7200) {
            s.tell(level, msg("assault_fled", s.name).copy().withStyle(ChatFormatting.GRAY));
            end();
            return true;
        }
        return false;
    }

    private void win(ServerLevel level, Settlement s) {
        int gems = 1 + s.stage + (waves >= 4 ? 1 : 0);
        long coins = 120L * s.stage * waves;
        s.addEmeralds(gems);
        s.economy.earn("defence", coins);
        s.economy.happiness = Math.min(100, s.economy.happiness + 8);
        for (CitizenData c : s.citizens) if (c.warrior() || c.res.profession.id().equals("guard")) c.xp += 2;
        level.playSound(null, s.center, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 4f, 1f);
        s.tell(level, msg("assault_won", s.name, gems, coins).copy().withStyle(ChatFormatting.GOLD));
        s.news(msg("assault_won", s.name, gems, coins));
        end();
    }

    void end() { bar.removeAllPlayers(); }

    private Assault() {}
}
