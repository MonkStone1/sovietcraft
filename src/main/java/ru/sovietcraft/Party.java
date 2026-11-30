package ru.sovietcraft;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Партийный рейтинг («социальный кредит») и общие помощники. */
public final class Party {
    private static final Map<UUID, Integer> RATING = new HashMap<>();

    public static final int STARVATION_THRESHOLD = -30;
    /** Партбилет: номенклатурные должности требуют членства в партии. */
    public static final int CARD_RATING = 80;

    public static int get(UUID id) { return RATING.getOrDefault(id, 0); }
    public static void add(ServerPlayer p, int delta) { RATING.merge(p.getUUID(), delta, Integer::sum); }

    public static String rank(int r) {
        if (r <= STARVATION_THRESHOLD) return "Враг народа (лишён пайка)";
        if (r < 0)  return "Неблагонадёжный";
        if (r < 30) return "Беспартийный";
        if (r < 80) return "Комсомолец";
        return "Член партии";
    }

    /** В творческом режиме и спектаторе законы Союза не действуют. */
    public static boolean exempt(ServerPlayer p) { return p.isCreative() || p.isSpectator(); }

    public static void say(ServerPlayer p, String text, ChatFormatting color) {
        p.sendSystemMessage(Component.literal(text).withStyle(color));
    }

    public static void bar(ServerPlayer p, String text) {
        p.displayClientMessage(Component.literal(text), true);
    }

    public static void give(ServerPlayer p, ItemStack stack) {
        if (!p.getInventory().add(stack)) p.drop(stack, false);
    }

    public static int count(ServerPlayer p, Item item) {
        int c = 0;
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(item)) c += s.getCount();
        }
        return c;
    }

    public static boolean take(ServerPlayer p, Item item, int n) {
        if (count(p, item) < n) return false;
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize() && n > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(item)) {
                int t = Math.min(n, s.getCount());
                s.shrink(t);
                n -= t;
            }
        }
        return true;
    }

    static void save(Persistence.Data d) {
        RATING.forEach((k, v) -> d.rating.put(k.toString(), v));
    }

    static void load(Persistence.Data d) {
        RATING.clear();
        d.rating.forEach((k, v) -> RATING.put(UUID.fromString(k), v));
    }

}
