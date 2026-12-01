package ru.sovietcraft.client;

import ru.sovietcraft.client.fx.DominoFx;
import ru.sovietcraft.net.Net;
import ru.sovietcraft.ui.Panel;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/** Стол домино: сукно, рука, drag-and-drop и строки игроков. */
class DominoScreen extends Screen {
    private Panel panel;
    private int px, py, pw, ph, bodyTop;
    private int fx, fy, handY, handH, playersY;
    private int fieldSize, cell, gridH;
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

    DominoScreen(Panel panel) {
        super(Component.literal(panel.title == null ? "" : panel.title));
        this.panel = panel;
    }

    /** Сервер прислал новое состояние стола — пересобираем окно под новый Panel. */
    void update(Panel p) {
        int oldBoard = panel != null && panel.domino != null ? panel.domino.board.size() : 0;
        int newBoard = p.domino != null ? p.domino.board.size() : 0;
        if (newBoard > oldBoard) {
            animStart = System.currentTimeMillis();
            animIndex = newBoard - 1;
        }
        if (p.domino == null || p.domino.over || !p.domino.yourTurn) dragIndex = -1;
        this.panel = p;
        rebuildWidgets();
    }

    @Override
    protected void init() {
        handHits.clear();
        boardPos.clear();
        hasLeftPlace = false;
        hasRightPlace = false;
        endTiles[0] = null;
        endTiles[1] = null;

        Panel.Domino dom = panel.domino;
        pw = Math.min(PanelFrame.DOMINO_PANEL_W, width - 20);
        DominoLayout.Fit fit = DominoLayout.fit(height, pw, panel);
        cell = fit.cell;
        fieldSize = fit.fieldSize;
        gridH = fit.gridH;
        handH = fit.handH;
        ph = fit.ph;

        px = (width - pw) / 2;
        py = Math.max(2, (height - ph) / 2);
        if (py + ph > height - 2) py = Math.max(0, height - ph - 2);
        bodyTop = py + fit.header;

        int fieldH = cell * gridH + 6;
        fx = px + (pw - fieldSize) / 2;
        fy = bodyTop + DominoLayout.FIELD_GAP;
        handY = fy + fieldH + DominoLayout.HAND_GAP;
        playersY = handY + handH + 4;

        boardPos.addAll(DominoLayout.boardCells(fx, fy, cell, dom));

        // зоны, куда можно положить — прямо рядом с концами, а не вся стена
        int[] left = DominoLayout.placeCell(fx, fy, cell, dom.leftPlace);
        if (left != null) {
            leftPlaceX = left[0];
            leftPlaceY = left[1];
            hasLeftPlace = true;
        }
        int[] right = DominoLayout.placeCell(fx, fy, cell, dom.rightPlace);
        if (right != null) {
            rightPlaceX = right[0];
            rightPlaceY = right[1];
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
            endTiles[0] = DominoLayout.tileBox(cell, leftPlaceX, leftPlaceY, DominoLayout.spanAt(dom, 0));
            endTiles[1] = DominoLayout.tileBox(cell, rightPlaceX, rightPlaceY,
                DominoLayout.spanAt(dom, dom.board.size() - 1));
        }
        handHits.addAll(DominoLayout.handHits(px, pw, handY, dom.hand.size()));

        int cols = panel.buttons.size() > 1 ? 2 : 1;
        for (Button widget : PanelFrame.buttons(font, panel, px, py, pw, ph, cols, fit.step, fit.buttonsH,
            b -> { if (PanelFrame.press(b)) onClose(); })) {
            addRenderableWidget(widget);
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
                    if (DominoLayout.inRect(fx, fy, fieldSize, cell * gridH + 6, mouseX, mouseY)) {
                        ClientPlayNetworking.send(new Net.ActionPayload("domino_place", dragIndex + ":L"));
                    }
                } else if (DominoLayout.hits(endTiles[0], mouseX, mouseY)
                    && DominoLayout.canPlace(d, t, true)) {
                    ClientPlayNetworking.send(new Net.ActionPayload("domino_place", dragIndex + ":L"));
                } else if (DominoLayout.hits(endTiles[1], mouseX, mouseY)
                    && DominoLayout.canPlace(d, t, false)) {
                    ClientPlayNetworking.send(new Net.ActionPayload("domino_place", dragIndex + ":R"));
                }
            }
            dragIndex = -1;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    // ------------------------------------------------------------- rendering

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        PanelFrame.background(g, font, panel, px, py, pw, ph);
        Panel.Domino d = panel.domino;
        if (d != null) table(g, d);
    }

    private void table(GuiGraphics g, Panel.Domino d) {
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
            int span = DominoLayout.spanAt(d, i);
            int[] box = DominoLayout.tileBox(cell, r[0], r[1], span);
            int x = box[0], y = box[1], w = box[2], h = box[3];
            int orient = DominoLayout.orientAt(d, i, span);

            if (i == animIndex) {
                float k = DominoFx.appear(now, animStart);
                if (k < 1f) {
                    float scale = DominoFx.scale(k);
                    float dy = DominoFx.rise(k);
                    g.pose().pushPose();
                    g.pose().translate(x + w / 2.0, y + h / 2.0 + dy, 0);
                    g.pose().scale(scale, scale, 1f);
                    g.pose().translate(-(x + w / 2.0), -(y + h / 2.0), 0);
                    DominoTiles.tile(g, x, y, w, h, t, orient, false);
                    g.pose().popPose();
                    continue;
                }
            }
            DominoTiles.tile(g, x, y, w, h, t, orient, t.a == t.b && i != 0 && i != d.board.size() - 1);
        }

        // подсветка концов цепочки: зелёным — сюда кость подходит, красным — нет
        if (dragIndex >= 0 && dragIndex < d.hand.size() && !d.board.isEmpty()) {
            Panel.Tile t = d.hand.get(dragIndex);
            DominoTiles.outer(g, endTiles[0], DominoLayout.canPlace(d, t, true));
            DominoTiles.outer(g, endTiles[1], DominoLayout.canPlace(d, t, false));
        }

        // рука
        for (int i = 0; i < d.hand.size() && i < handHits.size(); i++) {
            int[] r = handHits.get(i);
            Panel.Tile t = d.hand.get(i);
            boolean drag = i == dragIndex;
            boolean forced = d.forcedFirst != null
                && t.a == d.forcedFirst.a && t.b == d.forcedFirst.b;
            DominoTiles.hand(g, r[0], r[1], r[2], r[3], t, drag || forced);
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

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        Panel.Domino d = panel.domino;
        if (d != null && dragIndex >= 0 && dragIndex < d.hand.size() && !d.over) {
            Panel.Tile t = d.hand.get(dragIndex);
            DominoTiles.hand(g, (int) dragX - DominoLayout.HAND_TILE_W / 2, (int) dragY - DominoLayout.HAND_TILE_H / 2,
                DominoLayout.HAND_TILE_W, DominoLayout.HAND_TILE_H, t, true);
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
