package ru.sovietcraft;

import ru.sovietcraft.city.City;

import ru.sovietcraft.core.SovietWorld;

import ru.sovietcraft.player.Career;

import ru.sovietcraft.core.GameClock;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;

import java.util.List;

/**
 * «Доска отличников» у фасада школы: топ-3 по числу сданных уроков.
 * Только TextDisplay, никаких механик; обновляется не чаще раза в игровые сутки
 * (и обязательно при достройке города — см. City.spawnExtras).
 */
public final class HonorRoll {
    public static final String TAG = "sovietcraft_honor_roll";
    /** Локальная точка фасада школы справа от двери (табличка висит над стеной). */
    public static final int LOCAL_X = -30, LOCAL_Y = 3, LOCAL_Z = -7;
    private static final int PERIOD_TICKS = 20 * 5;
    private static long lastDay = -1L;

    private HonorRoll() { }

    /** Сброс счётчика суток (вызывается при пересборке города). */
    public static void invalidate() { lastDay = -1L; }

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % PERIOD_TICKS != 0 || !City.isDone()) return;
        ServerLevel ow = server.overworld();
        BlockPos door = City.local(-34, 1, -7);
        boolean near = false;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.level() == ow && p.distanceToSqr(door.getX() + 0.5, door.getY(), door.getZ() + 0.5) < 48 * 48) { near = true; break; }
        }
        if (!near) return;   // рядом никого — доска может быть не загружена
        long day = new GameClock().day(server).value();
        if (day == lastDay && updateExisting(ow, build())) return;   // раз в сутки
        spawnOrUpdate(ow);
        lastDay = day;
    }

    /** Создать или обновить доску (идемпотентно). */
    public static void spawnOrUpdate(ServerLevel ow) {
        Component text = build();
        if (updateExisting(ow, text)) return;
        try {
            var disp = EntityType.TEXT_DISPLAY.create(ow);
            if (disp == null) return;
            BlockPos at = City.local(LOCAL_X, LOCAL_Y, LOCAL_Z);
            // доска висит на фасаде: смотрим в сторону площади (+Z), без поворота к игроку
            disp.moveTo(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 0f, 0f);
            disp.setText(text);
            disp.setBillboardConstraints(Display.BillboardConstraints.FIXED);
            disp.setBackgroundColor(0xCC1E3A24);
            disp.setLineWidth(160);
            disp.addTag(TAG);
            disp.setInvulnerable(true);
            ow.addFreshEntity(disp);
        } catch (Exception ignored) {
            // TextDisplay недоступен — доска просто не появится
        }
    }

    private static Component build() {
        List<Career> top = SovietWorld.active().topCareersByLessons(3);
        StringBuilder sb = new StringBuilder("ДОСКА ОТЛИЧНИКОВ");
        if (top.isEmpty()) {
            sb.append('\n').append("———————");
            sb.append('\n').append("Пока пусто.");
            sb.append('\n').append("Отличись — и твою");
            sb.append('\n').append("фамилию выбьют");
            sb.append('\n').append("на фасаде.");
            return Component.literal(sb.toString()).withStyle(ChatFormatting.WHITE);
        }
        int place = 1;
        for (Career c : top) {
            String name = c.name() == null || c.name().isBlank() ? "неизвестный" : c.name();
            int n = c.lessonCount();
            sb.append('\n').append(place).append(". ").append(name).append(" — ")
              .append(n).append(' ').append(plural(n));
            place++;
        }
        return Component.literal(sb.toString()).withStyle(ChatFormatting.WHITE);
    }

    private static String plural(int n) {
        int m10 = n % 10, m100 = n % 100;
        if (m10 == 1 && m100 != 11) return "урок";
        if (m10 >= 2 && m10 <= 4 && (m100 < 12 || m100 > 14)) return "урока";
        return "уроков";
    }

    /** Обновить существующую доску (и выкинуть дубликаты). true — доска была на месте. */
    private static boolean updateExisting(ServerLevel ow, Component text) {
        var displays = ow.getEntities(EntityType.TEXT_DISPLAY, e -> e.getTags().contains(TAG));
        if (displays.size() > 1) for (int i = 1; i < displays.size(); i++) displays.get(i).discard();
        if (displays.isEmpty()) return false;
        var first = displays.get(0);   // TextDisplay: setText/setBackgroundColor живут в нём, не в Display
        first.setText(text);
        first.setBackgroundColor(0xCC1E3A24);
        // самолечение старых миров: фиксируем ориентацию существующей доски
        first.setBillboardConstraints(Display.BillboardConstraints.FIXED);
        return true;
    }
}
