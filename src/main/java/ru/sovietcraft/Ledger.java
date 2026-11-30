package ru.sovietcraft;

import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Журнал движения рублей игрока (последние 40 записей, новые первыми). */
public final class Ledger {
    public static final class Entry {
        public int day;
        public String text;
        public int amount;
    }

    private static final int MAX = 40;
    private static final Map<UUID, List<Entry>> MAP = new HashMap<>();

    public static void add(ServerPlayer p, String text, int amount) {
        if (amount == 0) return;
        Entry e = new Entry();
        e.day = (int) (p.getServer().overworld().getDayTime() / 24000L);
        e.text = text;
        e.amount = amount;
        List<Entry> list = MAP.computeIfAbsent(p.getUUID(), k -> new ArrayList<>());
        list.add(0, e);
        while (list.size() > MAX) list.remove(list.size() - 1);
    }

    public static List<Entry> list(UUID id) { return MAP.getOrDefault(id, List.of()); }

    static void save(Persistence.Data d) {
        MAP.forEach((k, v) -> d.ledger.put(k.toString(), new ArrayList<>(v)));
    }

    static void load(Persistence.Data d) {
        MAP.clear();
        d.ledger.forEach((k, v) -> MAP.put(UUID.fromString(k), new ArrayList<>(v)));
    }
}
