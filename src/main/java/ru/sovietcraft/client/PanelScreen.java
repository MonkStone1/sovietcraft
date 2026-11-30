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
    private static final ResourceLocation PAPER = ResourceLocation.fromNamespaceAndPath("sovietcraft", "textures/gui/paper.png");
    private static final int PAPER_W = 1024, PAPER_H = 512;

    private static final int BASE_CELL = 20, BASE_PER_ROW = 9, BASE_FIELD_SIZE = BASE_PER_ROW * BASE_CELL + 6;
    private static final int HAND_TILE_W = 22, HAND_TILE_H = 32, HAND_GAP = 4, HAND_PER_ROW = 9;

    private void paper(GuiGraphics g, int x, int y, int w, int h) {
        int u = Math.floorMod(x * 7, PAPER_W - w);
        int v = Math.floorMod(y * 13, PAPER_H - h);
        RenderSystem.enableBlend();
        g.blit(PAPER, x, y, w, h, u, v, w, h, PAPER_W, PAPER_H);
    }

    private Panel panel;
    private List<FormattedCharSequence> lines = new ArrayList<>();
    private int px, py, pw, ph, bodyTop;
    private final List<Button> paperButtons = new ArrayList<>();

    private int fx, fy, handY, handH = 0, playersY, playersH = 0;
    private int fieldSize = BASE_FIELD_SIZE;
    private int cell = BASE_CELL;
    private int gridW = BASE_PER_ROW, gridH = BASE_PER_ROW;
    private final List<int[]> handHits = new ArrayList<>();
    private final List<int[]> boardPos = new ArrayList<>();
    private int leftPlaceX, leftPlaceY, rightPlaceX, rightPlaceY;
    private boolean hasLeftPlace, hasRightPlace;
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
        rebuildWidgets();
    }

    @Override
    protected void init() {
        paperButtons.clear();
        handHits.clear();
        boardPos.clear();
        hasLeftPlace = false;
        hasRightPlace = false;

        pw = Math.min(PANEL_W, width - 20);
        int textW = pw - 20;
        Panel.Domino dom = panel.domino;

        int cols = (dom != null ? panel.buttons.size() > 1 : panel.buttons.size() > 4) ? 2 : 1;
        int rows = (panel.buttons.size() + cols - 1) / cols;
        int header = 28 + (panel.progress != null ? 12 : 0);
        int step = dom != null ? 22 : 24;
        int buttonsH = rows * step;
        int bodyH;

        // defaults for non-domino
        fieldSize = BASE_FIELD_SIZE;
        cell = BASE_CELL;
        gridW = BASE_PER_ROW;
        gridH = BASE_PER_ROW;

        if (dom != null) {
            if (dom.gridW > 0) gridW = dom.gridW;
            if (dom.gridH > 0) gridH = dom.gridH;
            int handRows = Math.max(1, (dom.hand.size() + HAND_PER_ROW - 1) / HAND_PER_ROW);
            handH = handRows * (HAND_TILE_H + HAND_GAP) - HAND_GAP;
            playersH = ((dom.players.size() + 1) / 2) * 11;

            // Подгоняем поле под высоту экрана чтобы при «Авто» не обрезало низ
            int maxBodyH = height - 20 - header - buttonsH - 16;
            if (maxBodyH < 60) maxBodyH = 60;
            // место под поле = весь body минус рука и список игроков
            int maxField = maxBodyH - handH - playersH - 18; // 6+4+8 padding
            if (maxField < 60) maxField = 60;
            int wantedField = Math.min(BASE_FIELD_SIZE, maxField);
            // не вылезает за ширину панели
            wantedField = Math.min(wantedField, pw - 10);
            // ячейка должна быть целой
            cell = Math.max(12, (wantedField - 6) / gridW);
            fieldSize = cell * gridW + 6;
            // высота поля по сетке
            int fieldH = cell * gridH + 6;
            // если вертикально не влезает — ещё уменьшаем ячейку
            if (handH + playersH + fieldH + 18 > maxBodyH) {
                int availForField = maxBodyH - handH - playersH - 18;
                if (availForField >= 60) {
                    cell = Math.max(12, (availForField - 6) / Math.max(gridW, gridH));
                    fieldSize = cell * gridW + 6;
                    fieldH = cell * gridH + 6;
                }
            }
            bodyH = fieldH + 6 + handH + 4 + playersH + 8;
            lines = new ArrayList<>();
        } else {
            lines = new ArrayList<>();
            for (String para : panel.body) {
                if (para == null || para.isBlank()) lines.add(FormattedCharSequence.EMPTY);
                else lines.addAll(font.split(Component.literal(para), textW));
            }
            int maxBodyH = Math.max(30, height - 20 - header - buttonsH - 16);
            int maxLines = Math.max(1, maxBodyH / 10);
            if (lines.size() > maxLines) lines = new ArrayList<>(lines.subList(0, maxLines));
            bodyH = lines.size() * 10;
        }

        ph = header + bodyH + 10 + buttonsH + 6;
        // гарантируем что панель влезает по высоте даже на «Авто»
        if (ph > height - 10) {
            ph = height - 10;
            // если обрезали — поправить bodyTop чтобы не уехать за экран
        }
        px = (width - pw) / 2;
        py = Math.max(5, (height - ph) / 2);
        if (py + ph > height - 5) py = Math.max(5, height - ph - 5);
        bodyTop = py + header;

        if (dom != null) {
            int fieldH = cell * gridH + 6;
            fx = px + (pw - fieldSize) / 2;
            fy = bodyTop + 4;
            handY = fy + fieldH + 6;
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

        int by = bodyTop + bodyH + 10;
        // если панель обрезали по высоте — кнопки не должны уехать за экран
        if (by + buttonsH > py + ph - 6) by = py + ph - buttonsH - 6;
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
                    boolean canL = canPlace(d, t, true);
                    boolean canR = canPlace(d, t, false);
                    if (hasLeftPlace && inRect(leftPlaceX - 2, leftPlaceY - 2, cell + 4, cell + 4, mouseX, mouseY) && canL)
                        ClientPlayNetworking.send(new Net.ActionPayload("domino_place", dragIndex + ":L"));
                    else if (hasRightPlace && inRect(rightPlaceX - 2, rightPlaceY - 2, cell + 4, cell + 4, mouseX, mouseY) && canR)
                        ClientPlayNetworking.send(new Net.ActionPayload("domino_place", dragIndex + ":R"));
                }
            }
            dragIndex = -1;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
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
        for (FormattedCharSequence line : lines) {
            g.drawString(font, line, px + 10, y, 0xFF2B2118, false);
            y += 10;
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

        // костяшки на столе — каждая ровно в своей клетке, первая строго в центре
        long now = System.currentTimeMillis();
        for (int i = 0; i < d.board.size () && i < boardPos.size(); i++) {
            int[] r = boardPos.get(i);
            Panel.Tile t = d.board.get(i);
            boolean doubleTile = t.a == t.b;
            int w = doubleTile ? 12 : 20;
            int h = doubleTile ? 20 : 12;
            // центрируем фишку внутри клетки
            int x = r[0] + (cell - w) / 2;
            int y = r[1] + (cell - h) / 2;

            // на краю поворачиваем дубль поперёк хода — визуально змейка
            if (i == animIndex) {
                float k = (now - animStart) / 300f;
                if (k < 1f) {
                    float scale = 0.4f + 0.6f * k;
                    float dy = -(1f - k) * 18f;
                    g.pose().pushPose();
                    g.pose().translate(x + w / 2.0, y + h / 2.0 + dy, 0);
                    g.pose().scale(scale, scale, 1f);
                    g.pose().translate(-(x + w / 2.0), -(y + h / 2.0), 0);
                    drawTile(g, x, y, w, h, t.a, t.b, doubleTile, false);
                    g.pose().popPose();
                    continue;
                }
            }
            drawTile(g, x, y, w, h, t.a, t.b, doubleTile, i == 0 || i == d.board.size() - 1);
        }

        // зоны сброса — только клетка рядом с нужным концом, а не вся стена
        if (dragIndex >= 0 && dragIndex < d.hand.size()) {
            Panel.Tile t = d.hand.get(dragIndex);
            boolean canL = canPlace(d, t, true);
            boolean canR = canPlace(d, t, false);
            if (d.board.isEmpty()) {
                // первая кость — подсвечиваем центр
                if (hasLeftPlace) zone(g, leftPlaceX, leftPlaceY, cell, cell, true);
            } else {
                if (hasLeftPlace) {
                    zone(g, leftPlaceX, leftPlaceY, cell, cell, canL);
                    // подпись внутри зоны, чтобы не перекрывала сукно
                    if (canL || !canR) {
                        g.pose().pushPose();
                        g.pose().translate(0,0,1);
                        String lbl = "◀";
                        int tw = font.width(lbl);
                        g.fill(leftPlaceX + (cell - tw)/2 -2, leftPlaceY + cell/2 -5, leftPlaceX + (cell + tw)/2 +2, leftPlaceY + cell/2 +5, 0xAA000000);
                        g.drawString(font, lbl, leftPlaceX + (cell - tw)/2, leftPlaceY + cell/2 -4, 0xFFFFFFFF, false);
                        g.pose().popPose();
                    }
                }
                if (hasRightPlace && !(hasLeftPlace && leftPlaceX==rightPlaceX && leftPlaceY==rightPlaceY)) {
                    zone(g, rightPlaceX, rightPlaceY, cell, cell, canR);
                    if (canR || !canL) {
                        g.pose().pushPose();
                        g.pose().translate(0,0,1);
                        String lbl = "▶";
                        int tw = font.width(lbl);
                        g.fill(rightPlaceX + (cell - tw)/2 -2, rightPlaceY + cell/2 -5, rightPlaceX + (cell + tw)/2 +2, rightPlaceY + cell/2 +5, 0xAA000000);
                        g.drawString(font, lbl, rightPlaceX + (cell - tw)/2, rightPlaceY + cell/2 -4, 0xFFFFFFFF, false);
                        g.pose().popPose();
                    }
                }
            }
        }

        // рука
        for (int i = 0; i < d.hand.size() && i < handHits.size(); i++) {
            int[] r = handHits.get(i);
            Panel.Tile t = d.hand.get(i);
            boolean drag = i == dragIndex;
            boolean forced = d.forcedFirst != null
                && t.a == d.forcedFirst.a && t.b == d.forcedFirst.b;
            drawTile(g, r[0], r[1], r[2], r[3], t.a, t.b, true, drag || forced);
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

    private void zone(GuiGraphics g, int x, int y, int w, int h, boolean ok) {
        int color = ok ? 0x8844FF66 : 0x88FF4444;
        g.fill(x, y, x + w, y + h, color);
        g.fill(x, y, x + w, y + 1, ok ? 0xFF44FF66 : 0xFFFF4444);
        g.fill(x, y + h - 1, x + w, y + h, ok ? 0xFF44FF66 : 0xFFFF4444);
        g.fill(x, y, x, y + h, ok ? 0xFF44FF66 : 0xFFFF4444);
        g.fill(x + w - 1, y, x + w, y + h, ok ? 0xFF44FF66 : 0xFFFF4444);
    }

    private void drawTile(GuiGraphics g, int x, int y, int w, int h, int a, int b,
                          boolean vertical, boolean highlight) {
        g.fill(x, y, x + w, y + h, 0xFF2B2118);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, highlight ? 0xFFFFE9A8 : 0xFFF1E6C8);
        if (vertical) {
            g.fill(x + 2, y + h / 2, x + w - 2, y + h / 2 + 1, 0xFF8C7A5A);
            pips(g, x, y, w, h / 2, a);
            pips(g, x, y + h / 2, w, h / 2, b);
        } else {
            g.fill(x + w / 2, y + 2, x + w / 2 + 1, y + h - 2, 0xFF8C7A5A);
            pips(g, x, y, w / 2, h, a);
            pips(g, x + w / 2, y, w / 2, h, b);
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
                HAND_TILE_W, HAND_TILE_H, t.a, t.b, true, true);
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
