package ru.sovietcraft.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import ru.sovietcraft.Net;
import ru.sovietcraft.Panel;

import java.util.ArrayList;
import java.util.List;

/** Универсальное окно мода: панели, лобби и партия в домино с drag-and-drop. */
public class PanelScreen extends Screen {
    private static final int PANEL_W = 300;
    /** Партии в домино нужно больше места по ширине: сукно и рука по 7 костей. */
    private static final int DOMINO_PANEL_W = 340;
    private static final ResourceLocation PAPER = ResourceLocation.fromNamespaceAndPath("sovietcraft", "textures/gui/paper.png");
    private static final int PAPER_W = 1024, PAPER_H = 512;

    private static final int BASE_CELL = 20, BASE_PER_ROW = 9, BASE_FIELD_SIZE = BASE_PER_ROW * BASE_CELL + 6;
    private static final int HAND_TILE_W = 22, HAND_TILE_H = 32, HAND_GAP = 4, HAND_PER_ROW = 9;
    /** Отступы раскладки: они же участвуют в расчёте высоты панели. */
    private static final int FIELD_GAP = 6, BUTTONS_GAP = 8, BOTTOM_PAD = 6;
    private static final int MIN_CELL = 6, MAX_CELL = BASE_CELL;

    private void paper(GuiGraphics g, int x, int y, int w, int h) {
        int u = Math.floorMod(x * 7, PAPER_W - w);
        int v = Math.floorMod(y * 13, PAPER_H - h);
        RenderSystem.enableBlend();
        g.blit(PAPER, x, y, w, h, u, v, w, h, PAPER_W, PAPER_H);
    }

    private Panel panel;
    private List<FormattedCharSequence> lines = new ArrayList<>();
    private int px, py, pw, ph, bodyTop;
    private int scrollOffset = 0, maxScroll = 0, visibleLines = 0;
    private final List<Button> paperButtons = new ArrayList<>();

    private int fx, fy, handY, handH = 0, playersY, playersH = 0;
    private int fieldSize = BASE_FIELD_SIZE;
    private int cell = BASE_CELL;
    private int gridW = BASE_PER_ROW, gridH = BASE_PER_ROW;
    private final List<int[]> handHits = new ArrayList<>();
    private final List<int[]> boardPos = new ArrayList<>();
    private int leftPlaceX, leftPlaceY, rightPlaceX, rightPlaceY;
    private boolean hasLeftPlace, hasRightPlace;
    /** Рамки крайних костей цепочки: сюда и кладут следующую. */
    private final int[][] endTiles = {null, null};
    private int dragIndex = -1;
    private double dragX, dragY;
    private long animStart;
    private int animIndex = -1;

    public PanelScreen(Panel panel) {
        super(Component.literal(panel.title == null ? "" : panel.title));
        this.panel = panel;
    }

    /** Сервер прислал новое содержимое — полностью перестраиваем окно под новый Panel. */
    public void update(Panel p) {
        int oldBoard = panel != null && panel.domino != null ? panel.domino.board.size() : 0;
        int newBoard = p.domino != null ? p.domino.board.size() : 0;
        if (newBoard > oldBoard) {
            animStart = System.currentTimeMillis();
            animIndex = newBoard - 1;
        }
        if (p.domino == null || p.domino.over || !p.domino.yourTurn) dragIndex = -1;
        this.panel = p;
        this.scrollOffset = 0;
        rebuildWidgets();
    }

    @Override
    protected void init() {
        paperButtons.clear();
        handHits.clear();
        boardPos.clear();
        hasLeftPlace = false;
        hasRightPlace = false;
        endTiles[0] = null;
        endTiles[1] = null;

        Panel.Domino dom = panel.domino;
        pw = Math.min(dom != null ? DOMINO_PANEL_W : PANEL_W, width - 20);
        int textW = pw - 20;

        int cols = (dom != null ? panel.buttons.size() > 1 : panel.buttons.size() > 4) ? 2 : 1;
        int rows = (panel.buttons.size() + cols - 1) / cols;
        int header = 28 + (panel.progress != null ? 12 : 0);
        int step = dom != null ? 22 : 24;
        int buttonsH = rows * step;
        int bodyH;
        int handRows = 1;

        // defaults for non-domino
        fieldSize = BASE_FIELD_SIZE;
        cell = BASE_CELL;
        gridW = BASE_PER_ROW;
        gridH = BASE_PER_ROW;

        if (dom != null) {
            if (dom.gridW > 0) gridW = dom.gridW;
            if (dom.gridH > 0) gridH = dom.gridH;
            handRows = Math.max(1, (dom.hand.size() + HAND_PER_ROW - 1) / HAND_PER_ROW);
            handH = handRows * (HAND_TILE_H + HAND_GAP) - HAND_GAP;
            playersH = ((dom.players.size() + 1) / 2) * 11;

            // Всё, что не поле: шапка, отступы, рука, список игроков, кнопки.
            int fixed = header + FIELD_GAP + handH + HAND_GAP + playersH
                + BUTTONS_GAP + buttonsH + BOTTOM_PAD;
            int availForField = height - 16 - fixed;
            if (availForField < 40) availForField = 40;

            // ячейка подбирается по самой тесной стороне, но не мельче MIN_CELL
            int byWidth = (pw - 16) / Math.max(1, gridW);
            int byHeight = (availForField - 6) / Math.max(1, gridH);
            cell = Math.max(MIN_CELL, Math.min(MAX_CELL, Math.min(byWidth, byHeight)));
            fieldSize = cell * gridW + 6;

            bodyH = FIELD_GAP + (cell * gridH + 6) + HAND_GAP + handH + 4 + playersH;
            lines = new ArrayList<>();
            visibleLines = 0;
            maxScroll = 0;
        } else {
            lines = new ArrayList<>();
            for (String para : panel.body) {
                if (para == null || para.isBlank()) lines.add(FormattedCharSequence.EMPTY);
                else lines.addAll(font.split(Component.literal(para), textW));
            }
            int maxBodyH = Math.max(30, height - 20 - header - buttonsH - 16);
            int maxLines = Math.max(1, maxBodyH / 10);
            visibleLines = Math.min(lines.size(), maxLines);
            maxScroll = Math.max(0, lines.size() - visibleLines);
            scrollOffset = Math.max(0, Math.min(scrollOffset, maxScroll));
            bodyH = visibleLines * 10;
        }

        ph = header + bodyH + BUTTONS_GAP + buttonsH + BOTTOM_PAD;

        // На мелком «Авто» панель обязана влезть в экран целиком: ужимаем поле,
        // а не выталкиваем кнопки на список игроков.
        if (dom != null) {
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
        }

        px = (width - pw) / 2;
        py = Math.max(2, (height - ph) / 2);
        if (py + ph > height - 2) py = Math.max(0, height - ph - 2);
        bodyTop = py + header;

        if (dom != null) {
            int fieldH = cell * gridH + 6;
            fx = px + (pw - fieldSize) / 2;
            fy = bodyTop + FIELD_GAP;
            handY = fy + fieldH + HAND_GAP;
            playersY = handY + handH + 4;

            // позиции уже выставленных костей — ровно по сетке из сервера (центр, змейка)
            for (int i = 0; i < dom.board.size() && i < dom.boardPos.size(); i++) {
                Panel.Pos pp = dom.boardPos.get(i);
                int pxCell = fx + 3 + pp.x * cell;
                int pyCell = fy + 3 + pp.y * cell;
                boardPos.add(new int[]{pxCell, pyCell, cell, cell});
            }
            // fallback для старых пакетов без координат — старая змейка
            if (boardPos.isEmpty() && !dom.board.isEmpty()) {
                for (int i = 0; i < dom.board.size(); i++) {
                    int row = i / BASE_PER_ROW;
                    int col = i % BASE_PER_ROW;
                    int drawCol = row % 2 == 0 ? col : BASE_PER_ROW - 1 - col;
                    boardPos.add(new int[]{fx + 3 + drawCol * BASE_CELL, fy + 3 + row * BASE_CELL, BASE_CELL, BASE_CELL});
                }
            }

            // зоны куда можно положить — прямо рядом с концами, а не вся стена
            if (dom.leftPlace != null) {
                leftPlaceX = fx + 3 + dom.leftPlace.x * cell;
                leftPlaceY = fy + 3 + dom.leftPlace.y * cell;
                hasLeftPlace = true;
            }
            if (dom.rightPlace != null) {
                rightPlaceX = fx + 3 + dom.rightPlace.x * cell;
                rightPlaceY = fy + 3 + dom.rightPlace.y * cell;
                hasRightPlace = true;
            }
            // если доска пуста — левая и правая совпадают (центр)
            if (dom.board.isEmpty() && hasLeftPlace) {
                hasRightPlace = true;
                rightPlaceX = leftPlaceX;
                rightPlaceY = leftPlaceY;
            }
            // рамки крайних костей: по ним и подсвечиваем, куда класть
            if (!dom.board.isEmpty()) {
                endTiles[0] = tileBox(leftPlaceX, leftPlaceY, spanAt(dom, 0));
                endTiles[1] = tileBox(rightPlaceX, rightPlaceY, spanAt(dom, dom.board.size() - 1));
            }

            int perRow = Math.min(dom.hand.size(), HAND_PER_ROW);
            int handW = perRow * (HAND_TILE_W + HAND_GAP) - HAND_GAP;
            int hx = px + (pw - handW) / 2;
            for (int i = 0; i < dom.hand.size(); i++) {
                int row = i / HAND_PER_ROW;
                int col = i % HAND_PER_ROW;
                handHits.add(new int[]{hx + col * (HAND_TILE_W + HAND_GAP),
                    handY + row * (HAND_TILE_H + HAND_GAP), HAND_TILE_W, HAND_TILE_H});
            }
        }

        // кнопки всегда внизу панели, ниже списка игроков — так они не налезают на текст
        int by = py + ph - BOTTOM_PAD - buttonsH;
        int bw = cols == 1 ? pw - 40 : (pw - 50) / 2;
        for (int i = 0; i < panel.buttons.size(); i++) {
            Panel.Btn b = panel.buttons.get(i);
            int x = px + 20 + (i % cols) * (bw + 10);
            int y = by + (i / cols) * step;
            Button w = Button.builder(Component.literal(fit(b.label, bw - 8)), btn -> onPressed(b))
                .bounds(x, y, bw, 20).build();
            w.active = b.enabled;
            if (b.hint != null && !b.hint.isEmpty()) w.setTooltip(Tooltip.create(Component.literal(b.hint)));
            addRenderableWidget(w);
            paperButtons.add(w);
        }
    }

    /** Подпись кнопки не должна вылезать за её края: ужимаем с многоточием. */
    private String fit(String label, int maxW) {
        if (label == null) return "";
        if (font.width(label) <= maxW) return label;
        String ell = "…";
        String s = label;
        while (s.length() > 1 && font.width(s + ell) > maxW) s = s.substring(0, s.length() - 1);
        return s + ell;
    }

    private void onPressed(Panel.Btn b) {
        switch (b.action) {
            case "close" -> onClose();
            case "domino_leave" -> {
                ClientPlayNetworking.send(new Net.ActionPayload(b.action, b.arg == null ? "" : b.arg));
                onClose();
            }
            case "toggle_hud" -> ClientState.hudVisible = !ClientState.hudVisible;
            default -> ClientPlayNetworking.send(new Net.ActionPayload(b.action, b.arg == null ? "" : b.arg));
        }
    }

    // ------------------------------------------------------------- drag & drop

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        Panel.Domino d = panel.domino;
        if (d != null && !d.over && d.yourTurn && button == 0) {
            for (int i = 0; i < handHits.size(); i++) {
                int[] r = handHits.get(i);
                if (mouseX >= r[0] && mouseX < r[0] + r[2] && mouseY >= r[1] && mouseY < r[1] + r[3]) {
                    dragIndex = i;
                    dragX = mouseX;
                    dragY = mouseY;
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (panel.domino == null && maxScroll > 0) {
            int step = (int) Math.signum(scrollY);
            if (step != 0) {
                scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset - step));
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (dragIndex >= 0 && button == 0) {
            this.dragX = mouseX;
            this.dragY = mouseY;
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (dragIndex >= 0 && button == 0) {
            Panel.Domino d = panel.domino;
            if (d != null && d.yourTurn && !d.over && dragIndex < d.hand.size()) {
                Panel.Tile t = d.hand.get(dragIndex);
                // класть нужно прямо возле того конца, к которому хочешь присоединить
                if (d.board.isEmpty()) {
                    if (inRect(fx, fy, fieldSize, cell * gridH + 6, mouseX, mouseY))
                        ClientPlayNetworking.send(new Net.ActionPayload("domino_place", dragIndex + ":L"));
                } else {
                    // класть можно на крайнюю кость цепочки: слева или справа
                    if (hits(endTiles[0], mouseX, mouseY) && canPlace(d, t, true))
                        ClientPlayNetworking.send(new Net.ActionPayload("domino_place", dragIndex + ":L"));
                    else if (hits(endTiles[1], mouseX, mouseY) && canPlace(d, t, false))
                        ClientPlayNetworking.send(new Net.ActionPayload("domino_place", dragIndex + ":R"));
                }
            }
            dragIndex = -1;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private static boolean hits(int[] r, double mx, double my) {
        return r != null && inRect(r[0] - 2, r[1] - 2, r[2] + 4, r[3] + 4, mx, my);
    }

    private static boolean inRect(int x, int y, int w, int h, double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static boolean canPlace(Panel.Domino d, Panel.Tile t, boolean leftSide) {
        if (d.forcedFirst != null
            && (t.a != d.forcedFirst.a || t.b != d.forcedFirst.b)) return false;
        if (d.board.isEmpty()) return true;
        int end = leftSide ? d.leftEnd : d.rightEnd;
        return t.a == end || t.b == end;
    }

    // ------------------------------------------------------------- rendering

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        g.fill(px - 2, py - 2, px + pw + 2, py + ph + 2, 0xFFD4AF37);
        paper(g, px, py, pw, ph);
        g.fill(px, py, px + pw, py + 22, 0x557A1A1F);
        {
            int maxW = pw - 16;
            String t = this.title.getString();
            int tw = font.width(t);
            if (tw <= maxW) {
                g.drawCenteredString(font, this.title, px + pw / 2, py + 7, 0xFF8C1C13);
            } else {
                float k = (float) maxW / tw;
                PoseStack ps = g.pose();
                ps.pushPose();
                ps.translate(px + pw / 2f, py + 7, 0);
                ps.scale(k, k, 1f);
                g.drawString(font, t, (int) (-tw / 2f), 0, 0xFF8C1C13, false);
                ps.popPose();
            }
        }
        if (panel.progress != null) {
            PoseStack ps = g.pose();
            ps.pushPose();
            float k = 0.85f;
            int w0 = font.width(panel.progress);
            if (w0 * k > pw - 16) k = (pw - 16f) / w0;
            float w = w0 * k;
            ps.translate(px + pw / 2 - w / 2f, py + 26, 0);
            ps.scale(k, k, 1f);
            g.drawString(font, panel.progress, 0, 0, 0xFF7A6E5A, false);
            ps.popPose();
        }

        if (panel.domino != null) {
            renderDomino(g, panel.domino);
            return;
        }

        int y = bodyTop;
        int end = Math.min(lines.size(), scrollOffset + visibleLines);
        for (int i = scrollOffset; i < end; i++) {
            g.drawString(font, lines.get(i), px + 10, y, 0xFF2B2118, false);
            y += 10;
        }
        if (maxScroll > 0) {
            int trackH = visibleLines * 10;
            int barX = px + pw - 7;
            g.fill(barX, bodyTop, barX + 3, bodyTop + trackH, 0x337A6E5A);
            int barH = Math.max(10, trackH * visibleLines / lines.size());
            int barY = bodyTop + (trackH - barH) * scrollOffset / maxScroll;
            g.fill(barX, barY, barX + 3, barY + barH, 0xFF7A6E5A);
        }
    }

    private void renderDomino(GuiGraphics g, Panel.Domino d) {
        int fieldH = cell * gridH + 6;
        // Просто зелёное сукно по центру — без текстуры стола
        g.fill(fx, fy, fx + fieldSize, fy + fieldH, 0xFF1F6B36);
        // лёгкая виньетка внутри чтобы не было плоско
        g.fill(fx + 1, fy + 1, fx + fieldSize - 1, fy + fieldH - 1, 0xFF2A7A45);
        g.fill(fx, fy, fx + fieldSize, fy + 1, 0xFFD4AF37);
        g.fill(fx, fy + fieldH - 1, fx + fieldSize, fy + fieldH, 0xFFD4AF37);
        g.fill(fx, fy, fx + 1, fy + fieldH, 0xFFD4AF37);
        g.fill(fx + fieldSize - 1, fy, fx + fieldSize, fy + fieldH, 0xFFD4AF37);

        // костяшки на столе: обычная кость 2:1 вдоль линии, дубль — поперёк неё
        long now = System.currentTimeMillis();
        for (int i = 0; i < d.board.size() && i < boardPos.size(); i++) {
            int[] r = boardPos.get(i);
            Panel.Tile t = d.board.get(i);
            int span = spanAt(d, i);
            int[] box = tileBox(r[0], r[1], span);
            int x = box[0], y = box[1], w = box[2], h = box[3];
            int orient = orientAt(d, i, span);

            if (i == animIndex) {
                float k = (now - animStart) / 300f;
                if (k < 1f) {
                    float scale = 0.4f + 0.6f * k;
                    float dy = -(1f - k) * 18f;
                    g.pose().pushPose();
                    g.pose().translate(x + w / 2.0, y + h / 2.0 + dy, 0);
                    g.pose().scale(scale, scale, 1f);
                    g.pose().translate(-(x + w / 2.0), -(y + h / 2.0), 0);
                    drawTileByOrient(g, x, y, w, h, t, orient, false);
                    g.pose().popPose();
                    continue;
                }
            }
            drawTileByOrient(g, x, y, w, h, t, orient, t.a == t.b && i != 0 && i != d.board.size() - 1);
        }

        // подсветка концов цепочки: зелёным — сюда кость подходит, красным — нет
        if (dragIndex >= 0 && dragIndex < d.hand.size() && !d.board.isEmpty()) {
            Panel.Tile t = d.hand.get(dragIndex);
            outer(g, endTiles[0], canPlace(d, t, true));
            outer(g, endTiles[1], canPlace(d, t, false));
        }

        // рука
        for (int i = 0; i < d.hand.size() && i < handHits.size(); i++) {
            int[] r = handHits.get(i);
            Panel.Tile t = d.hand.get(i);
            boolean drag = i == dragIndex;
            boolean forced = d.forcedFirst != null
                && t.a == d.forcedFirst.a && t.b == d.forcedFirst.b;
            drawTile(g, r[0], r[1], r[2], r[3], t, drag || forced);
        }
        if (d.hand.isEmpty())
            g.drawCenteredString(font, "Рука пуста", px + pw / 2, handY + 8, 0xFF7A6E5A);

        // игроки
        for (int i = 0; i < d.players.size(); i++) {
            Panel.PlayerInfo info = d.players.get(i);
            int col = i % 2;
            int row = i / 2;
            int x = px + 10 + col * (pw - 20) / 2;
            int y = playersY + row * 11;
            int color = info.turn ? 0xFF8C1C13 : info.you ? 0xFF2B2118 : 0xFF7A6E5A;
            String s = (info.you ? "*" : "") + info.name + ": " + info.hand + " / " + info.score;
            g.drawString(font, s, x, y, color, false);
        }

        if (d.over) {
            int y = fy + fieldH / 2 - 20;
            g.fill(px + 8, y - 4, px + pw - 8, y + 34, 0xCCF1E6C8);
            for (FormattedCharSequence line : font.split(Component.literal(d.result), pw - 30)) {
                g.drawCenteredString(font, line, px + pw / 2, y, 0xFF8C1C13);
                y += 10;
            }
        }
    }

    /** Раскладка кости на сукне: 3 — дубль поперёк линии, -1/+1 — вторая половина справа/слева, -2/+2 — снизу/сверху. */
    private int spanAt(Panel.Domino d, int index) {
        if (index >= 0 && index < d.boardSpan.size() && d.boardSpan.get(index) != null) {
            return d.boardSpan.get(index);
        }
        Panel.Tile t = d.board.get(index);
        return t.a == t.b ? 3 : -1;
    }

    /** Порядок половин для рисования; старые пакеты без раскладки — по геометрии кости. */
    private int orientAt(Panel.Domino d, int index, int span) {
        if (index >= 0 && index < d.boardOrient.size() && d.boardOrient.get(index) != null) {
            return d.boardOrient.get(index);
        }
        return span >= 2 || span == 3 ? 2 : 0;
    }

    /**
     * Клетка стыка + раскладка → рамка кости на сукне.
     * Возвращает x, y, ширину, высоту и признак «половины сверху-снизу».
     */
    private int[] tileBox(int cellX, int cellY, int span) {
        switch (span) {
            case 1:  return new int[]{cellX - cell, cellY, cell * 2, cell, 0};   // вторая половина слева
            case -1: return new int[]{cellX, cellY, cell * 2, cell, 0};          // справа
            case 2:  return new int[]{cellX, cellY - cell, cell, cell * 2, 1};   // сверху
            case -2: return new int[]{cellX, cellY, cell, cell * 2, 1};          // снизу
            // дубль стоит вертикально и на четверть клетки выступает над рядом
            case 3: {
                int h = Math.max(cell + cell / 2, 10);
                return new int[]{cellX + cell / 8, cellY - (h - cell) / 2,
                    Math.max(cell - cell / 4, 8), h, 1};
            }
            default: return new int[]{cellX, cellY, cell, cell, 0};
        }
    }

    /** Толстая рамка вокруг крайней кости: сюда можно (или нельзя) доклеить свою. */
    private void outer(GuiGraphics g, int[] r, boolean ok) {
        if (r == null) return;
        int x = r[0] - 1, y = r[1] - 1, w = r[2] + 2, h = r[3] + 2;
        int color = ok ? 0xFF44FF66 : 0xFFFF5555;
        for (int t = 0; t < 2; t++) {
            g.fill(x, y + t, x + w, y + t + 1, color);
            g.fill(x, y + h - 1 - t, x + w, y + h - t, color);
            g.fill(x + t, y, x + t + 1, y + h, color);
            g.fill(x + w - 1 - t, y, x + w - t, y + h, color);
        }
    }

    private void zone(GuiGraphics g, int x, int y, int w, int h, boolean ok) {
        int color = ok ? 0x8844FF66 : 0x88FF4444;
        g.fill(x, y, x + w, y + h, color);
        g.fill(x, y, x + w, y + 1, ok ? 0xFF44FF66 : 0xFFFF4444);
        g.fill(x, y + h - 1, x + w, y + h, ok ? 0xFF44FF66 : 0xFFFF4444);
        g.fill(x, y, x, y + h, ok ? 0xFF44FF66 : 0xFFFF4444);
        g.fill(x + w - 1, y, x + w, y + h, ok ? 0xFF44FF66 : 0xFFFF4444);
    }

    /** Кость в руке (и под курсором) — всегда «стоя»: половины сверху и снизу. */
    private void drawTile(GuiGraphics g, int x, int y, int w, int h, Panel.Tile t, boolean highlight) {
        drawTileByOrient(g, x, y, w, h, t, 2, highlight);
    }

    /** Рисует кость по порядку половин: 0 — a слева, 1 — a справа, 2 — a сверху, 3 — a снизу. */
    private void drawTileByOrient(GuiGraphics g, int x, int y, int w, int h,
                                  Panel.Tile t, int orient, boolean highlight) {
        g.fill(x, y, x + w, y + h, 0xFF2B2118);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, highlight ? 0xFFFFE9A8 : 0xFFF1E6C8);
        boolean vertical = orient >= 2;
        int a = t.a, b = t.b;
        if (orient == 1) { a = t.b; b = t.a; }
        if (orient == 3) { a = t.b; b = t.a; }
        if (vertical) {
            g.fill(x + 2, y + h / 2, x + w - 2, y + h / 2 + 1, 0xFF8C7A5A);
            pips(g, x, y, w, h / 2, a);
            pips(g, x, y + h / 2, w, h - h / 2, b);
        } else {
            g.fill(x + w / 2, y + 2, x + w / 2 + 1, y + h - 2, 0xFF8C7A5A);
            pips(g, x, y, w / 2, h, a);
            pips(g, x + w / 2, y, w - w / 2, h, b);
        }
        if (highlight) {
            g.fill(x, y, x + w, y + 1, 0xFFFFD700);
            g.fill(x, y + h - 1, x + w, y + h, 0xFFFFD700);
            g.fill(x, y, x + 1, y + h, 0xFFFFD700);
            g.fill(x + w - 1, y, x + w, y + h, 0xFFFFD700);
        }
    }

    private void pips(GuiGraphics g, int x, int y, int w, int h, int n) {
        int cx = x + w / 2, cy = y + h / 2;
        int dx = Math.max(2, w / 4), dy = Math.max(2, h / 4);
        switch (n) {
            case 0 -> { }
            case 1 -> pip(g, cx, cy);
            case 2 -> { pip(g, cx - dx, cy - dy); pip(g, cx + dx, cy + dy); }
            case 3 -> { pip(g, cx - dx, cy - dy); pip(g, cx, cy); pip(g, cx + dx, cy + dy); }
            case 4 -> { pip(g, cx - dx, cy - dy); pip(g, cx + dx, cy - dy);
                        pip(g, cx - dx, cy + dy); pip(g, cx + dx, cy + dy); }
            case 5 -> { pip(g, cx - dx, cy - dy); pip(g, cx + dx, cy - dy); pip(g, cx, cy);
                        pip(g, cx - dx, cy + dy); pip(g, cx + dx, cy + dy); }
            case 6 -> { pip(g, cx - dx, cy - dy); pip(g, cx + dx, cy - dy);
                        pip(g, cx - dx, cy); pip(g, cx + dx, cy);
                        pip(g, cx - dx, cy + dy); pip(g, cx + dx, cy + dy); }
            default -> { }
        }
    }

    private void pip(GuiGraphics g, int x, int y) {
        g.fill(x - 1, y - 1, x + 1, y + 1, 0xFF2B2118);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        Panel.Domino d = panel.domino;
        if (d != null && dragIndex >= 0 && dragIndex < d.hand.size() && !d.over) {
            Panel.Tile t = d.hand.get(dragIndex);
            drawTile(g, (int) dragX - HAND_TILE_W / 2, (int) dragY - HAND_TILE_H / 2,
                HAND_TILE_W, HAND_TILE_H, t, true);
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
