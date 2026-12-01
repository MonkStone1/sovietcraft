package ru.sovietcraft.world.domino;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Реестр партий по позициям доминошных столов в одном мире. */
public final class DominoTables {
    private final Map<BlockPos, DominoGame> tables = new HashMap<>();

    /** Возвращает существующую партию или создаёт новую для стола. */
    public DominoGame getOrCreate(MinecraftServer server, BlockPos pos) {
        return tables.computeIfAbsent(pos, key -> new DominoGame(server, key));
    }

    /** Находит партию, в которой числится игрок, для восстановления рассинхронизированной сессии. */
    public DominoGame containing(UUID playerId) {
        for (DominoGame game : tables.values()) if (game.contains(playerId)) return game;
        return null;
    }

    /** Удаляет партию после того, как последний игрок покинул стол. */
    public void remove(DominoGame game) {
        tables.remove(game.getPos(), game);
    }

    /** Возвращает снимок партий для серверного тика. */
    public List<DominoGame> games() {
        return new ArrayList<>(tables.values());
    }

    /** Очищает все партии при загрузке другого мира. */
    public void clear() {
        tables.clear();
    }
}
