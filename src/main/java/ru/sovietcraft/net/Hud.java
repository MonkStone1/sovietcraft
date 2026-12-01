package ru.sovietcraft.net;

import ru.sovietcraft.ModItems;
import ru.sovietcraft.core.GameClock;
import ru.sovietcraft.core.SovietWorld;
import ru.sovietcraft.player.PlayerProfile;
import ru.sovietcraft.player.Wallet;
import ru.sovietcraft.work.Job;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Рассылает клиентам данные для HUD (только при изменении). */
public final class Hud {
    /** Состояние системы в этом мире: раньше жило в статической карте. */
    private static final class State {
        private final Map<UUID, Net.HudPayload> last = new HashMap<>();
    }

    private static State state() {
        return SovietWorld.active().registry(State.class, State::new);
    }

    private Hud() { }

    /** Собирает данные HUD из профиля игрока, не обращаясь к статическим реестрам систем. */
    public static void tick(MinecraftServer server) {
        if (!new GameClock().every(server, 40)) return;
        SovietWorld world = SovietWorld.active();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!ServerPlayNetworking.canSend(p, Net.HudPayload.TYPE)) continue;
            PlayerProfile profile = world.profile(p.getUUID());
            Job job = Job.of(profile.career().job());
            Net.HudPayload now = new Net.HudPayload(
                Wallet.count(p, ModItems.RUBLE), Wallet.count(p, ModItems.TALON),
                profile.rating().value(), job == null ? "Ученик" : job.title());
            if (!now.equals(state().last.get(p.getUUID()))) {
                state().last.put(p.getUUID(), now);
                ServerPlayNetworking.send(p, now);
            }
        }
    }

    /** Забывает последнее отправленное состояние игрока при выходе. */
    public static void forget(UUID id) {
        state().last.remove(id);
    }

    /** Сбрасывает кеш перед загрузкой другого мира. */
    public static void reset() {
        state().last.clear();
    }
}
