package ru.sovietcraft;

import ru.sovietcraft.economy.FiveYearPlan;

import ru.sovietcraft.economy.Economy;

import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.SovietWorld;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import ru.sovietcraft.blocks.RadioBlock;
import ru.sovietcraft.blocks.RadioBlockEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Радиоточка: передачи слышат только игроки в радиусе {@link #RANGE} блоков от <b>включённой</b> радиоточки.
 * Каждая сводка (ключ) доходит до игрока один раз. Выключенное радио глушит детали и предупреждения.
 */
public final class Radio {
    public static final double RANGE = 24;
    private static final int QUEUE_PERIOD_TICKS = 20 * 60 * 5;   // «очередь в магазине» раз в 5 минут

    /** Состояние системы в этом мире: раньше жило в статических картах. */
    private static final class State {
        private final List<RadioBlockEntity> radios = new ArrayList<>();
        private final Map<UUID, Set<String>> heard = new HashMap<>();
    }

    private static State state() {
        return SovietWorld.active().registry(State.class, State::new);
    }

    private Radio() { }

    public static void register(RadioBlockEntity be) { if (!state().radios.contains(be)) state().radios.add(be); }
    public static void unregister(RadioBlockEntity be) { state().radios.remove(be); }
    public static void reset() {
        state().radios.removeIf(be -> be.isRemoved() || be.getLevel() == null);
        state().heard.clear();
    }
    public static void clearAll() { state().radios.clear(); state().heard.clear(); }

    /** Слышит ли игрок включённую радиоточку. */
    public static boolean hears(ServerPlayer p) {
        for (RadioBlockEntity be : state().radios) {
            if (be.isRemoved() || be.getLevel() != p.level()) continue;
            BlockPos pos = be.getBlockPos();
            if (p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > RANGE * RANGE) continue;
            BlockState st = be.getBlockState();
            if (st.hasProperty(RadioBlock.LIT) && st.getValue(RadioBlock.LIT)) return true;
        }
        return false;
    }

    /** Передача всем, кто слышит радио (каждому — один раз на ключ). */
    public static void say(MinecraftServer server, String key, String text) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) sayTo(p, key, text);
    }

    /** Персональная передача (повестка, очередь на жильё): только если игрок слышит радио. */
    public static boolean sayTo(ServerPlayer p, String key, String text) {
        if (!hears(p)) return false;
        Set<String> heard = state().heard.computeIfAbsent(p.getUUID(), k -> new HashSet<>());
        if (heard.size() > 200) heard.clear();
        if (!heard.add(key)) return false;
        Chat.say(p, "Совинформбюро: " + text, ChatFormatting.AQUA);
        return true;
    }

    /** Включили радио: коротко пересказать сегодняшнюю сводку. */
    public static void greet(ServerPlayer p) {
        String plan = FiveYearPlan.targetText();
        Chat.say(p, "Совинформбюро: на сегодня объявлен дефицит — "
            + Economy.deficitItem().getDescription().getString() + " (по " + Economy.deficitPrice() + " тал.). Паёк — "
            + Economy.DAILY_TALONS + " талонов."
            + (plan == null ? "" : " Задача пятилетки: " + plan + "."), ChatFormatting.AQUA);
    }

    public static void tick(MinecraftServer server) {
        if (state().radios.isEmpty()) return;
        long t = server.getTickCount();
        if (t % QUEUE_PERIOD_TICKS == 0) {
            say(server, "queue" + t / QUEUE_PERIOD_TICKS, "В магазине снова очередь. Не толкайтесь, граждане.");
        }
    }
}
