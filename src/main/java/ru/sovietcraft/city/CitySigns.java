package ru.sovietcraft.city;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import ru.sovietcraft.city.CityGeometry.Inst;

import static ru.sovietcraft.city.CityGeometry.*;

/**
 * Строит корпуса, внутреннее убранство и дворовые объекты по локальным координатам через Pen.
 * Геометрические данные и пиксельный шрифт находятся в отдельных классах домена города.
 */
/** Надписи на фасадах: объёмные буквы из блоков, баннеры и колонны входов. */
final class CitySigns {
    private CitySigns() { }

    static void drawBlockText(Pen pen, int startX, int baseY, int z, String text, BlockState col) {
        int x = startX;
        for (int i = 0; i < text.length(); i++) {
            char ch = Character.toUpperCase(text.charAt(i));
            if (ch == ' ') { x += 3; continue; } // пробел 2 + зазор 1 =3
            int[] rows = Font3x5.rows(ch);
            if (rows == null) { x += 4; continue; }
            int cw = 3;
            if (ch == ' ') cw = 2;
            // 5 строк, row0 — верх
            for (int r = 0; r < 5; r++) {
                int mask = rows[r];
                int y = baseY + (4 - r);
                for (int colIdx = 0; colIdx < cw; colIdx++) {
                    int bit = (mask >> (cw - 1 - colIdx)) & 1;
                    if (bit == 1) pen.set(x + colIdx, y, z, col);
                }
            }
            x += cw + 1;
        }
    }

    static void instBlockLabel(Pen cityPen, Inst in, BlockState letterCol) {
        Pen b = cityPen.at(in.bx, in.bz);
        int top = in.floors * in.h;
        int parapetY = top + 1; // парапет
        int baseY = parapetY + 1; // буквы стоят на парапете
        int z = in.d - 1; // южная стена (парапет)
        // для 1-этажных — чуть выше, чтобы не утонуть
        if (in.floors == 1) baseY = top + 2;
        // Сокращения помещаются на крышу и не пересекают соседние здания.
        // Университет занимает две строки с полным промежутком между ними.
        if (in == CANTEEN || in == SHOP) return; // на узких зданиях — текстовые таблички у входа
        if (in == UNIVERSITY) {
            drawBlockText(b, in.w / 2 - Font3x5.textWidth("УНИВЕР") / 2, baseY + 6, z, "УНИВЕР", letterCol);
            drawBlockText(b, in.w / 2 - Font3x5.textWidth("СИТЕТ") / 2, baseY, z, "СИТЕТ", letterCol);
        } else {
            String text = in == SCHOOL ? "ШКОЛА" : in == HR ? "КАДР" : in.label;
            drawBlockText(b, in.w / 2 - Font3x5.textWidth(text) / 2, baseY, z, text, letterCol);
        }
    }

    static void plazaBanner(Pen c) {
        // стойки
        for (int y = 1; y <= 9; y++) {
            c.set(-7, y, -10, PILLAR);
            c.set(7, y, -10, PILLAR);
        }
        // полотно 15x3 из красного бетона
        for (int x = -7; x <= 7; x++) for (int y = 10; y <= 12; y++) c.set(x, y, -10, RED);
        for (int x = -7; x <= 7; x++) c.set(x, 13, -10, CityProps.s(Blocks.GOLD_BLOCK)); // кайма
        // TextDisplay повесим в City.spawnExtras / finish — там есть доступ к ServerLevel
    }

    static void entrancePillar(Pen cityPen, int worldX, int worldZ, int entranceIndex, BlockState post) {
        // cityPen — центральный Pen города, worldX/worldZ — мировые? Нет, локальные
        // локальные координаты подъезда уже переведены в cityPen.at
        // делаем столб высотой 3 из забора/столба
        int x = worldX - cityPen.ox;
        int z = worldZ - cityPen.oz;
        // стойка
        for (int y = 1; y <= 3; y++) cityPen.set(x, y, z, post);
        cityPen.set(x, 4, z, CityProps.s(Blocks.LANTERN));
        // Текст создаётся через TextDisplay в City.finish.
    }
}
