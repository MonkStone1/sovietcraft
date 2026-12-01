package ru.sovietcraft.core;

import net.minecraft.server.level.ServerPlayer;

/** Проверки доступа игрока к правилам мира. */
public final class PlayerAccess {
    private PlayerAccess() { }

    /** В творческом режиме и спектаторе законы Союза не действуют. */
    public static boolean exempt(ServerPlayer player) {
        return player.isCreative() || player.isSpectator();
    }
}
