package ru.sovietcraft.client;

import ru.sovietcraft.ui.Panel;

import java.util.ArrayList;
import java.util.List;

/**
 * Раскладка стола домино: чистые функции без Minecraft — клетки, рамки костей,
 * попадания мыши и подгонка панели под экран. Рисует по этим числам {@link DominoScreen}.
 */
final class DominoLayout {
    static final int BASE_CELL = 20, BASE_PER_ROW = 9, BASE_FIELD_SIZE = BASE_PER_ROW * BASE_CELL + 6;
    static final int HAND_TILE_W = 22, HAND_TILE_H = 32, HAND_GAP = 4, HAND_PER_ROW = 9;
    /** Отступы раскладки: они же участвуют в расчёте высоты панели. */
    static final int FIELD_GAP = 6, BUTTONS_GAP = 8, BOTTOM_PAD = 6;
    static final int MIN_CELL = 6, MAX_CELL = BASE_CELL;

    private DominoLayout() { }

    /** Подобранные под экран размеры панели стола. */
    static final class Fit {
        int cell, fieldSize, gridW, gridH, handH, playersH, header, step, buttonsH, bodyH, ph;
    }

    /**
     * Подгоняет панель стола под экран: поле ужимается, а не выталкивает кнопки
     * на список игроков. Высота считается после руки и списка игроков.
     */
    static Fit fit(int height, int pw, Panel panel) {
        Panel.Domino dom = panel.domino;
        int header = PanelFrame.header(panel);
        int cols = panel.buttons.size() > 1 ? 2 : 1;
        int rows = (panel.buttons.size() + cols - 1) / cols;
        int step = 22;
        int buttonsH = rows * step;
        int gridW = dom.gridW > 0 ? dom.gridW : BASE_PER_ROW;
        int gridH = dom.gridH > 0 ? dom.gridH : BASE_PER_ROW;
        int handRows = Math.max(1, (dom.hand.size() + HAND_PER_ROW - 1) / HAND_PER_ROW);
        int handH = handRows * (HAND_TILE_H + HAND_GAP) - HAND_GAP;
        int playersH = ((dom.players.size() + 1) / 2) * 11;

        // Всё, что не поле: шапка, отступы, рука, список игроков, кнопки.
        int fixed = header + FIELD_GAP + handH + HAND_GAP + playersH
            + BUTTONS_GAP + buttonsH + BOTTOM_PAD;
        int availForField = height - 16 - fixed;
        if (availForField < 40) availForField = 40;

        // ячейка подбирается по самой тесной стороне, но не мельче MIN_CELL
        int byWidth = (pw - 16) / Math.max(1, gridW);
        int byHeight = (availForField - 6) / Math.max(1, gridH);
        int cell = Math.max(MIN_CELL, Math.min(MAX_CELL, Math.min(byWidth, byHeight)));
        int fieldSize = cell * gridW + 6;
        int bodyH = FIELD_GAP + (cell * gridH + 6) + HAND_GAP + handH + 4 + playersH;
        int ph = header + bodyH + BUTTONS_GAP + buttonsH + BOTTOM_PAD;

        // На мелком «Авто» панель обязана влезть в экран целиком: ужимаем поле,
        // а не выталкиваем кнопки на список игроков.
        while (ph > height - 8 && cell > MIN_CELL) {
            cell--;
            fieldSize = cell * gridW + 6;
            bodyH = FIELD_GAP + (cell * gridH + 6) + HAND_GAP + handH + 4 + playersH;
            ph = header + bodyH + BUTTONS_GAP + buttonsH + BOTTOM_PAD;
        }
        if (ph > height - 8 && handRows > 1) {
            // совсем тесно: руку тоже можно уложить плотнее
            handH = Math.min(handH, HAND_TILE_H);
            bodyH = FIELD_GAP + (cell * gridH + 6) + HAND_GAP + handH + 4 + playersH;
            ph = header + bodyH + BUTTONS_GAP + buttonsH + BOTTOM_PAD;
        }
        if (ph > height - 8) {
            // последняя мера: список игроков в одну строку
            playersH = 11;
            bodyH = FIELD_GAP + (cell * gridH + 6) + HAND_GAP + handH + 4 + playersH;
            ph = header + bodyH + BUTTONS_GAP + buttonsH + BOTTOM_PAD;
        }

        Fit fit = new Fit();
        fit.cell = cell;
        fit.fieldSize = fieldSize;
        fit.gridW = gridW;
        fit.gridH = gridH;
        fit.handH = handH;
        fit.playersH = playersH;
        fit.header = header;
        fit.step = step;
        fit.buttonsH = buttonsH;
        fit.bodyH = bodyH;
        fit.ph = ph;
        return fit;
    }

    /** Клетка стыка + раскладка сервера → рамка кости: x, y, ширина, высота. */
    static int[] tileBox(int cell, int cellX, int cellY, int span) {
        switch (span) {
            case 1:  return new int[]{cellX - cell, cellY, cell * 2, cell};   // вторая половина слева
            case -1: return new int[]{cellX, cellY, cell * 2, cell};          // справа
            case 2:  return new int[]{cellX, cellY - cell, cell, cell * 2};   // сверху
            case -2: return new int[]{cellX, cellY, cell, cell * 2};          // снизу
            // дубль стоит вертикально и на четверть клетки выступает над рядом
            case 3: {
                int h = Math.max(cell + cell / 2, 10);
                return new int[]{cellX + cell / 8, cellY - (h - cell) / 2,
                    Math.max(cell - cell / 4, 8), h};
            }
            default: return new int[]{cellX, cellY, cell, cell};
        }
    }

    /** Раскладка кости на сукне: 3 — дубль поперёк линии, ±1 — вторая половина справа/слева, ±2 — снизу/сверху. */
    static int spanAt(Panel.Domino d, int index) {
        if (index >= 0 && index < d.boardSpan.size() && d.boardSpan.get(index) != null) {
            return d.boardSpan.get(index);
        }
        Panel.Tile t = d.board.get(index);
        return t.a == t.b ? 3 : -1;
    }

    /** Порядок половин для рисования; старые пакеты без раскладки — по геометрии кости. */
    static int orientAt(Panel.Domino d, int index, int span) {
        if (index >= 0 && index < d.boardOrient.size() && d.boardOrient.get(index) != null) {
            return d.boardOrient.get(index);
        }
        return span >= 2 || span == 3 ? 2 : 0;
    }

    /** Клетки уже выставленных костей — ровно по сетке из сервера (центр, змейка). */
    static List<int[]> boardCells(int fx, int fy, int cell, Panel.Domino dom) {
        List<int[]> cells = new ArrayList<>();
        for (int i = 0; i < dom.board.size() && i < dom.boardPos.size(); i++) {
            Panel.Pos p = dom.boardPos.get(i);
            cells.add(new int[]{fx + 3 + p.x * cell, fy + 3 + p.y * cell, cell, cell});
        }
        // fallback для старых пакетов без координат — старая змейка
        if (cells.isEmpty()) {
            for (int i = 0; i < dom.board.size(); i++) {
                int row = i / BASE_PER_ROW;
                int col = i % BASE_PER_ROW;
                int drawCol = row % 2 == 0 ? col : BASE_PER_ROW - 1 - col;
                cells.add(new int[]{fx + 3 + drawCol * BASE_CELL, fy + 3 + row * BASE_CELL, BASE_CELL, BASE_CELL});
            }
        }
        return cells;
    }

    /** Зона, куда сервер разрешает класть кость (клетка стыка), или null. */
    static int[] placeCell(int fx, int fy, int cell, Panel.Pos p) {
        return p == null ? null : new int[]{fx + 3 + p.x * cell, fy + 3 + p.y * cell};
    }

    /** Прямоугольники костей в руке. */
    static List<int[]> handHits(int px, int pw, int handY, int handSize) {
        List<int[]> hits = new ArrayList<>();
        int perRow = Math.min(handSize, HAND_PER_ROW);
        int handW = perRow * (HAND_TILE_W + HAND_GAP) - HAND_GAP;
        int hx = px + (pw - handW) / 2;
        for (int i = 0; i < handSize; i++) {
            int row = i / HAND_PER_ROW;
            int col = i % HAND_PER_ROW;
            hits.add(new int[]{hx + col * (HAND_TILE_W + HAND_GAP),
                handY + row * (HAND_TILE_H + HAND_GAP), HAND_TILE_W, HAND_TILE_H});
        }
        return hits;
    }

    static boolean hits(int[] r, double mx, double my) {
        return r != null && inRect(r[0] - 2, r[1] - 2, r[2] + 4, r[3] + 4, mx, my);
    }

    static boolean inRect(int x, int y, int w, int h, double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    /** Можно ли положить кость к этому концу цепочки. */
    static boolean canPlace(Panel.Domino d, Panel.Tile t, boolean leftSide) {
        if (d.forcedFirst != null
            && (t.a != d.forcedFirst.a || t.b != d.forcedFirst.b)) return false;
        if (d.board.isEmpty()) return true;
        int end = leftSide ? d.leftEnd : d.rightEnd;
        return t.a == end || t.b == end;
    }
}
