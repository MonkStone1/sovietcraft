package ru.sovietcraft.world.domino;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Реестр активных домино-сессий игроков в одном мире. */
public final class DominoSessions {
    private final Map<UUID, DominoGame> sessions = new HashMap<>();

    /** Возвращает текущую партию игрока или {@code null}. */
    public DominoGame get(UUID playerId) {
        return sessions.get(playerId);
    }

    /** Связывает игрока с партией после успешного присоединения. */
    public void put(UUID playerId, DominoGame game) {
        sessions.put(playerId, game);
    }

    /** Удаляет и возвращает партию игрока, если он был в сессии. */
    public DominoGame remove(UUID playerId) {
        return sessions.remove(playerId);
    }

    /** Очищает все сессии при загрузке другого мира. */
    public void clear() {
        sessions.clear();
    }
}
