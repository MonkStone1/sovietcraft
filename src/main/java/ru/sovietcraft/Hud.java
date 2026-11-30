package ru.sovietcraft;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Рассылает клиентам данные для HUD (только при изменении). */
public final class Hud {
    private static final Map<UUID, Net.HudPayload> LAST = new HashMap<>();

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 40 != 0) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!ServerPlayNetworking.canSend(p, Net.HudPayload.TYPE)) continue;
            Net.HudPayload now = new Net.HudPayload(
                Party.count(p, ModItems.RUBLE), Party.count(p, ModItems.TALON),
                Party.get(p.getUUID()), Jobs.titleOf(p));
            if (!now.equals(LAST.get(p.getUUID()))) {
                LAST.put(p.getUUID(), now);
                ServerPlayNetworking.send(p, now);
            }
        }
    }

    public static void forget(UUID id) { LAST.remove(id); }
    static void reset() { LAST.clear(); }
}
