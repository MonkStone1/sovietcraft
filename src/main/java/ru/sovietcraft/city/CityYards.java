package ru.sovietcraft.city;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import ru.sovietcraft.city.CityGeometry.HouseSite;

import static ru.sovietcraft.city.CityGeometry.*;

/**
 * Строит корпуса, внутреннее убранство и дворовые объекты по локальным координатам через Pen.
 * Геометрические данные и пиксельный шрифт находятся в отдельных классах домена города.
 */
/** Дворовые площадки: песочницы, купола, радуги, лесенки, качели и грибы-навесы. */
final class CityYards {
    private CityYards() { }

    static void yardPlaygrounds(Pen c) {
        // песочницы
        sandbox(c, -44, 26);
        sandbox(c, 19, 27);
        // купола-паутинки
        dome(c, -33, 27);
        dome(c, 48, 27);
        dome(c, -19, 24);
        dome(c, 25, 23);
        // дуговые лесенки-радуги
        archRainbow(c, 34, 23);
        archRainbow(c, 32, 31);
        archRainbow(c, -24, 31);
        // шведские стенки / рукоходы
        ladderFrame(c, 17, 22);
        ladderFrame(c, 42, 22);
        ladderFrame(c, -27, 23);
        ladderFrame(c, 40, 27);
        // качели
        swingSet(c, -35, 22);
        swingSet(c, 34, 27);
        // заросшие сорняками углы дворов
        CityGreenery.weedPatch(c, -48, 22, 5, 4);
        CityGreenery.weedPatch(c, 48, 22, 5, 4);
        CityGreenery.weedPatch(c, -48, 32, 5, 4);
        CityGreenery.weedPatch(c, 48, 32, 5, 4);
        // кусты вдоль домов (живая изгородь)
        for (HouseSite kh : khrushkas()) {
            for (int sec = 0; sec < KH_SECTIONS; sec++) {
                if (sec == 0) bushLine(c, kh.x - 3, kh.z + 1, kh.x - 3, kh.z + KH_DEPTH + 2);
                if (sec == KH_SECTIONS - 1) bushLine(c, kh.x + KH_LEN + 2, kh.z + 1, kh.x + KH_LEN + 2, kh.z + KH_DEPTH + 2);
            }
            int zLine = kh.z == 8 ? kh.z - 2 : kh.z + KH_DEPTH + 2;
            bushLine(c, kh.x + 2, zLine, kh.x + KH_LEN - 3, zLine);
        }
        // деревья во дворе — заросший вид
        CityGreenery.oakTree(c, -42, 30);
        CityGreenery.birchTree(c, -26, 20);
        CityGreenery.oakTree(c, 42, 30);
        CityGreenery.birchTree(c, 26, 20);
        // грибки у школы/универа
        mushroom(c, -40, -6);
        mushroom(c, 40, -6);
    }

    static void bushLine(Pen c, int x1, int z1, int x2, int z2) {
        int dx = Integer.compare(x2, x1), dz = Integer.compare(z2, z1);
        int x = x1, z = z1;
        while (true) {
            if (surface(x, z) == GRASS && c.level.getBlockState(c.pos(x, 1, z)).isAir() && (x + z) % 2 == 0) {
                c.set(x, 1, z, OAK_LEAVES_B);
            }
            if (x == x2 && z == z2) break;
            if (x != x2) x += dx;
            if (z != z2) z += dz;
        }
    }

    static void sandbox(Pen c, int ox, int oz) {
        // 5x5 песочница: песок внутри, брёвна по периметру
        for (int dx = 0; dx < 5; dx++) for (int dz = 0; dz < 5; dz++) {
            int x = ox + dx, z = oz + dz;
            boolean edge = dx == 0 || dx == 4 || dz == 0 || dz == 4;
            if (edge) {
                // бортик из досок
                if (c.level.getBlockState(c.pos(x, 1, z)).isAir()) c.set(x, 1, z, CityProps.s(Blocks.OAK_LOG));
            } else {
                // внутри — песок на уровне газона
                c.set(x, 0, z, CityProps.s(Blocks.SAND));
                // очистить над песком
                if (c.level.getBlockState(c.pos(x, 1, z)) != CityProps.s(Blocks.AIR)) c.set(x, 1, z, AIR);
                if (c.level.getBlockState(c.pos(x, 2, z)) != CityProps.s(Blocks.AIR)) c.set(x, 2, z, AIR);
            }
        }
        // зонтик-грибок иногда в углу (столбик)
        if (((ox + oz) & 1) == 0) {
            c.set(ox + 2, 1, oz + 2, CityProps.s(Blocks.OAK_FENCE));
            c.set(ox + 2, 2, oz + 2, CityProps.s(Blocks.OAK_FENCE));
            c.set(ox + 2, 3, oz + 2, CityProps.s(Blocks.RED_CONCRETE));
        }
    }

    static void dome(Pen c, int ox, int oz) {
        // Входные координаты — северо-западный угол площадки, как и у остальных построек.
        ox += 2;
        oz += 2;
        // полусфера из железных прутьев радиусом ~2.5 блока, высотой 4
        // основание 5x5
        // строим каркас как сферу: точки где dist ~ 6-9
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = 0; dy <= 4; dy++) {
            int dist = dx * dx + dz * dz + (dy - 1) * (dy - 1);
            if (dist >= 4 && dist <= 9 && dy >= 0) {
                // вертикальная полусфера, оставляем проёмы внизу
                if (dy == 0 && (Math.abs(dx) == 2 || Math.abs(dz) == 2)) continue; // низ открыт для входа
                c.set(ox + dx, dy + 1, oz + dz, IRON_BARS_B);
            }
        }
        // низ — кольцо основания
        for (int dx = -2; dx <= 2; dx++) {
            c.set(ox + dx, 1, oz - 2, IRON_BARS_B);
            c.set(ox + dx, 1, oz + 2, IRON_BARS_B);
        }
        for (int dz = -1; dz <= 1; dz++) {
            c.set(ox - 2, 1, oz + dz, IRON_BARS_B);
            c.set(ox + 2, 1, oz + dz, IRON_BARS_B);
        }
        // сорняки вокруг купола
        CityGreenery.weedPatch(c, ox, oz, 3, 3);
    }

    static void archRainbow(Pen c, int ox, int oz) {
        // радужная дуга-радуга: 7 блоков длиной, 2 рельса, перекладины
        int len = 7;
        int[] hs = {1, 2, 3, 4, 3, 2, 1};
        BlockState[] cols = {RED, ORANGE, YELLOW, GREEN, LIGHT_BLUE, BLUE, RED};
        for (int i = 0; i < len; i++) {
            int h = hs[i];
            BlockState col = cols[i % cols.length];
            // две стойки
            for (int y = 1; y <= h; y++) {
                c.set(ox + i, y, oz, col);
                c.set(ox + i, y, oz + 2, col);
            }
            // перекладина наверху
            c.set(ox + i, h, oz + 1, IRON_BARS_B);
        }
        // сорняки под аркой
        CityGreenery.weedPatch(c, ox + 3, oz + 1, 4, 2);
    }

    static void ladderFrame(Pen c, int ox, int oz) {
        // шведская стенка + рукоход: две вертикальные рамы 4 блока высотой, сверху горизонтальная лесенка 6х2
        int w = 5;
        // передняя рама
        for (int y = 1; y <= 4; y++) {
            c.set(ox, y, oz, IRON_BARS_B);
            c.set(ox, y, oz + 2, IRON_BARS_B);
            c.set(ox + w, y, oz, IRON_BARS_B);
            c.set(ox + w, y, oz + 2, IRON_BARS_B);
            // перекладины шведской стенки каждые 1 блок по высоте
            if (y <= 3) {
                c.set(ox, y, oz + 1, IRON_BARS_B);
                c.set(ox + w, y, oz + 1, IRON_BARS_B);
            }
        }
        // верх — две боковые балки
        for (int i = 0; i <= w; i++) {
            c.set(ox + i, 4, oz, IRON_BARS_B);
            c.set(ox + i, 4, oz + 2, IRON_BARS_B);
            // поперечные перекладины рукохода
            c.set(ox + i, 4, oz + 1, IRON_BARS_B);
        }
        // цепи-свесы
        if (c.level.getBlockState(c.pos(ox + 2, 3, oz + 1)).isAir()) c.set(ox + 2, 3, oz + 1, CHAIN_B);
        CityGreenery.weedPatch(c, ox + 2, oz + 1, 3, 2);
    }

    static void swingSet(Pen c, int ox, int oz) {
        // простые качели: П-образная рама и две цепи с сиденьями
        for (int y = 1; y <= 4; y++) {
            c.set(ox, y, oz, CityProps.s(Blocks.OAK_LOG));
            c.set(ox + 3, y, oz, CityProps.s(Blocks.OAK_LOG));
        }
        c.set(ox, 4, oz, CityProps.s(Blocks.OAK_LOG));
        c.set(ox + 1, 4, oz, CityProps.s(Blocks.OAK_LOG));
        c.set(ox + 2, 4, oz, CityProps.s(Blocks.OAK_LOG));
        c.set(ox + 3, 4, oz, CityProps.s(Blocks.OAK_LOG));
        // цепи
        c.set(ox + 1, 3, oz, CHAIN_B);
        c.set(ox + 1, 2, oz, CityProps.s(Blocks.OAK_SLAB));
        c.set(ox + 2, 3, oz, CHAIN_B);
        c.set(ox + 2, 2, oz, CityProps.s(Blocks.OAK_SLAB));
        CityGreenery.weedPatch(c, ox + 1, oz, 2, 2);
    }

    static void mushroom(Pen c, int ox, int oz) {
        // грибок-карусель: столб и шляпка
        c.set(ox, 1, oz, CityProps.s(Blocks.OAK_FENCE));
        c.set(ox, 2, oz, CityProps.s(Blocks.OAK_FENCE));
        c.set(ox, 3, oz, CityProps.s(Blocks.OAK_FENCE));
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) c.set(ox + dx, 4, oz + dz, RED);
        c.set(ox, 5, oz, CityProps.s(Blocks.LANTERN));
    }
}
