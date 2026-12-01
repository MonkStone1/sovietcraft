package ru.sovietcraft;


import ru.sovietcraft.persistence.WorldState;


import ru.sovietcraft.core.SovietWorld;
import ru.sovietcraft.player.PlayerProfile;

import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Переходный фасад к карьере, образованию и счётчикам игрока в {@link PlayerProfile}. */
@Deprecated
public final class Careers {
    /** @deprecated Используйте типизированную карьеру из пакета player. */
    @Deprecated
    public static final class Career extends ru.sovietcraft.player.Career {
        public Career() {
            super();
        }
    }

    private Careers() { }

    /** Возвращает карьеру из профиля игрока. */
    public static ru.sovietcraft.player.Career get(UUID id) {
        return SovietWorld.active().profile(id).career();
    }

    /** Возвращает карьеру из профиля игрока. */
    public static ru.sovietcraft.player.Career get(ServerPlayer p) { return get(p.getUUID()); }

    /** Присваивает номер дела при первом заходе: сколько игроков было до вас, плюс один. */
    public static void ensureCase(ServerPlayer p) {
        SovietWorld.active().ensureCase(p);
    }

    /** Лучшие по числу сданных уроков (для доски отличников и статистики). */
    public static List<ru.sovietcraft.player.Career> topByLessons(int limit) {
        return SovietWorld.active().topCareersByLessons(limit);
    }

    public static void save(WorldState d) {
        SovietWorld world = SovietWorld.active();
        d.careers().nextCase(world.nextCaseValue());
        for (PlayerProfile profile : world.profiles()) {
            if (profile.hasCareer()) d.careers().map().put(profile.id().toString(), profile.career());
        }
    }

    /** Восстанавливает карьеры из подсостояния мира; миграции уроков уже применены. */
    public static void load(WorldState d) {
        SovietWorld world = SovietWorld.active();
        int maxCase = 0;
        for (Map.Entry<String, ru.sovietcraft.player.Career> e : d.careers().map().entrySet()) {
            ru.sovietcraft.player.Career c = e.getValue() == null
                ? new ru.sovietcraft.player.Career() : e.getValue();
            c.normalizeAfterLoad();
            maxCase = Math.max(maxCase, c.caseNo());
            world.profile(UUID.fromString(e.getKey())).restoreCareer(c);
        }
        world.setNextCaseNumber(Math.max(Math.max(1, d.careers().nextCase()), maxCase + 1));
    }

}
