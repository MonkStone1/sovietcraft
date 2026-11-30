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
    private static final ResourceLocation TABLE = ResourceLocation.fromNamespaceAndPath("sovietcraft", "textures/block/domino_top.png");
    private static final int PAPER_W = 1024, PAPER_H = 512;

    private static final int CELL = 20, PER_ROW = 9, FIELD_SIZE = PER_ROW * CELL + 6;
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

    private int fx, fy, handY, handH, playersY, playersH;
    private final List<int[]> handHits = new ArrayList<>();
    private final List<int[]> boardPos = new ArrayList<>();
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

        pw = Math.min(PANEL_W, width - 20);
        int textW = pw - 20;
        Panel.Domino dom = panel.domino;

        int cols = (dom != null ? panel.buttons.size() > 1 : panel.buttons.size() > 4) ? 2 : 1;
        int rows = (panel.buttons.size() + cols - 1) / cols;
        int header = 28 + (panel.progress != null ? 12 : 0);
        int step = dom != null ? 22 : 24;
        int buttonsH = rows * step;
        int bodyH;

        if (dom != null) {
            fx = px + (pw - FIELD_SIZE) / 2;
            fy = bodyTop + 4;
            // позиции board пересчитываются после px/py, поэтому сначала базовая высота
            int handRows = Math.max(1, (dom.hand.size() + HAND_PER_ROW - 1) / HAND_PER_ROW);
            handH = handRows * (HAND_TILE_H + HAND_GAP) - HAND_GAP;
            playersH = ((dom.players.size() + 1) / 2) * 11;
            bodyH = FIELD_SIZE + 6 + handH + 4 + playersH + 8;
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
        px = (width - pw) / 2;
        py = Math.max(5, (height - ph) / 2);
        bodyTop = py + header;

        if (dom != null) {
            fx = px + (pw - FIELD_SIZE) / 2;
            fy = bodyTop + 4;
            handY = fy + FIELD_SIZE + 6;
            playersY = handY + handH + 4;

            for (int i = 0; i < dom.board.size(); i++) {
                int row = i / PER_ROW;
                int col = i % PER_ROW;
                int drawCol = row % 2 == 0 ? col : PER_ROW - 1 - col;
                boardPos.add(new int[]{fx + 3 + drawCol * CELL, fy + 3 + row * CELL, CELL, CELL});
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
                if (inRect(fx, fy, 40, FIELD_SIZE, mouseX, mouseY) && canPlace(d, t, true))
                    ClientPlayNetworking.send(new Net.ActionPayload("domino_place", dragIndex + ":L"));
                else if (inRect(fx + FIELD_SIZE - 40, fy, 40, FIELD_SIZE, mouseX, mouseY) && canPlace(d, t, false))
                    ClientPlayNetworking.send(new Net.ActionPayload("domino_place", dragIndex + ":R"));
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
        // столешница
        g.fill(fx, fy, fx + FIELD_SIZE, fy + FIELD_SIZE, 0xFF1E5B3A);
        g.blit(TABLE, fx, fy, FIELD_SIZE, FIELD_SIZE, 0, 0, 16, 16, 16, 16);
        g.fill(fx, fy, fx + FIELD_SIZE, fy + FIELD_SIZE, 0x551E5B3A);
        g.fill(fx, fy, fx + FIELD_SIZE, fy + 1, 0xFFD4AF37);
        g.fill(fx, fy + FIELD_SIZE - 1, fx + FIELD_SIZE, fy + FIELD_SIZE, 0xFFD4AF37);
        g.fill(fx, fy, fx + 1, fy + FIELD_SIZE, 0xFFD4AF37);
        g.fill(fx + FIELD_SIZE - 1, fy, fx + FIELD_SIZE, fy + FIELD_SIZE, 0xFFD4AF37);

        // костяшки на столе
        long now = System.currentTimeMillis();
        for (int i = 0; i < d.board.size() && i < boardPos.size(); i++) {
            int[] r = boardPos.get(i);
            Panel.Tile t = d.board.get(i);
            boolean doubleTile = t.a == t.b;
            int w = doubleTile ? 12 : 20;
            int h = doubleTile ? 20 : 12;
            int x = r[0] + (CELL - w) / 2;
            int y = r[1] + (CELL - h) / 2;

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

        // зоны сброса
        if (dragIndex >= 0 && dragIndex < d.hand.size()) {
            Panel.Tile t = d.hand.get(dragIndex);
            boolean canL = canPlace(d, t, true);
            boolean canR = canPlace(d, t, false);
            zone(g, fx, fy, 40, FIELD_SIZE, canL);
            zone(g, fx + FIELD_SIZE - 40, fy, 40, FIELD_SIZE, canR);
            g.drawCenteredString(font, "Слева", fx + 20, fy + FIELD_SIZE / 2 - 4, 0xFFFFFFFF);
            g.drawCenteredString(font, "Справа", fx + FIELD_SIZE - 20, fy + FIELD_SIZE / 2 - 4, 0xFFFFFFFF);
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
            int y = fy + FIELD_SIZE / 2 - 20;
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
