package ru.sovietcraft.client;

import ru.sovietcraft.client.fx.JournalFx;
import ru.sovietcraft.ui.Journal;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Arrays;

/**
 * «Личное дело»: папка с бумажками. Слева — ведомость, в центре — модули (баланс, репутация, пятилетка,
 * образование, конспекты, награды, купоны, прописка), справа — портрет, ник, кнопка и печать.
 *
 * Экран только собирает модули и обрабатывает ввод: раскладка — {@link JournalLayout},
 * кисти — {@link Paper}, модули — {@link LedgerView}/{@link NotesView}/{@link MedalGrid}/
 * {@link DossierView}/{@link HonorView}/{@link JournalChrome}, звук и анимации — {@link JournalFx}.
 */
public class JournalScreen extends Screen {
    private final long animStart = System.currentTimeMillis();   // init()/update() его не трогают
    private final JournalFx fx = new JournalFx();
    private boolean closing, stampPlayed, rustlePlayed;
    private long closeStart;

    private Journal d;
    private float sc = 1f;
    private int ox, oy;
    private int noteOpen = -1;
    private int logScroll = 0;
    private int noteScroll = 0;
    private int noteTextScroll = 0;
    private int medalPage = 0;
    private int page = 0;   // 0 — досье, 1 — доска почёта
    private Component[] tip;

    public JournalScreen(Journal d) {
        super(Component.literal("Личное дело"));
        this.d = d;
    }

    public void update(Journal nd) {
        this.d = nd;
        if (noteOpen >= d.notes.size()) noteOpen = -1;
    }

    @Override
    protected void init() {
        sc = Math.max(0.5f, Math.min(2f,
            Math.min((width - 8f) / JournalLayout.CW, (height - 8f) / JournalLayout.CH)));
        ox = Math.round((width - JournalLayout.CW * sc) / 2f);
        oy = Math.round((height - JournalLayout.CH * sc) / 2f);
    }

    private int cx(double mx) { return (int) Math.floor((mx - ox) / sc); }
    private int cy(double my) { return (int) Math.floor((my - oy) / sc); }

    @Override
    public boolean isPauseScreen() { return false; }

    private void startClose() {
        if (closing) return;
        if (!JournalFx.ANIMATE) { Minecraft.getInstance().setScreen(null); return; }
        closing = true;
        closeStart = System.currentTimeMillis();
        fx.rustle(0.45f, 0.92f);   // папка «закрывается»
    }

    @Override
    public void onClose() { startClose(); }

    // ------------------------------------------------------------------ отрисовка

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        tip = null;
        int cx = cx(mx), cy = cy(my);
        long now = System.currentTimeMillis();

        int dx = 0, dy = 0;
        float scale = 1f, alpha = 1f, shake = 0f;
        if (JournalFx.ANIMATE) {
            float t = Math.min(1f, (now - animStart) / (float) JournalFx.OPEN_MS);
            float e = JournalFx.easeOutCubic(t);
            float slide = 1f - e;
            dx = (int) (-JournalLayout.CW * sc * 0.35f * slide);
            dy = (int) (-24 * slide);
            scale = 0.97f + 0.03f * e;
            alpha = 0.15f + 0.85f * e;
            float st = JournalFx.stampPhase(animStart, now, closing);
            if (!closing && st > 0f && st < 1f) shake = 2f * (1f - st) * (float) Math.sin(st * 40.0);
            if (!rustlePlayed) {
                rustlePlayed = true;
                fx.rustle(0.42f, 1.0f);   // папку достали из стола
            }
            if (!closing && !stampPlayed && now - animStart >= JournalFx.STAMP_DELAY_MS) {
                stampPlayed = true;
                fx.stamp(d.rating);
            }
        }
        if (closing) {
            float ct = Math.min(1f, (now - closeStart) / (float) JournalFx.CLOSE_MS);
            float ce = ct * ct;   // ease-in: папка «уезжает»
            dx = (int) (-JournalLayout.CW * sc * 0.35f * ce);
            dy = (int) (-24 * ce);
            scale = 1f - 0.03f * ce;
            alpha = 1f - ct;
            if (ct >= 1f) {
                Minecraft.getInstance().setScreen(null);
                return;
            }
        }

        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(ox + dx, oy + dy, 0);
        ps.scale(sc * scale, sc * scale, 1f);
        g.setColor(1f, 1f, 1f, alpha);

        ps.pushPose();
        ps.translate(Math.round(shake), 0, 0);   // дрожит только рамка/фон, не текст
        JournalChrome.folder(g);
        ps.popPose();

        if (page == 0) dossier(g, cx, cy);
        else HonorView.draw(g, font, d);

        remember(JournalChrome.rightColumn(g, font, d, cx, cy));
        stamp(g, now);
        JournalChrome.sticker(g, font, d);
        JournalChrome.tabs(g, font, page, cx, cy);
        if (noteOpen >= 0) NotesView.drawOverlay(g, font, d.notes.get(noteOpen), noteTextScroll);

        g.setColor(1f, 1f, 1f, 1f);
        ps.popPose();
        if (tip != null && noteOpen < 0) g.renderComponentTooltip(font, Arrays.asList(tip), mx, my);
    }

    /** Первая страница: модули рисуются в том же порядке, что и раньше. */
    private void dossier(GuiGraphics g, int cx, int cy) {
        remember(LedgerView.draw(g, font, d, logScroll, cx, cy));
        DossierView.balance(g, font, d);
        remember(DossierView.reputation(g, font, d, cx, cy));
        remember(NotesView.draw(g, font, d, noteScroll, cx, cy));
        DossierView.plan(g, font, d);
        DossierView.education(g, font, d);
        remember(MedalGrid.draw(g, font, d, medalPage, cx, cy));
        DossierView.coupons(g, font, d);
        DossierView.housing(g, font, d);
    }

    private void stamp(GuiGraphics g, long now) {
        if (JournalFx.ANIMATE && !closing && now - animStart < JournalFx.STAMP_DELAY_MS) return;   // печати ещё нет
        StampRenderer.draw(g, font, d.rating, JournalFx.stampPhase(animStart, now, closing));
    }

    private void remember(Component[] found) {
        if (found != null) tip = found;
    }

    // ------------------------------------------------------------------- ввод

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int cx = cx(mx), cy = cy(my);
        if (closing) return true;
        if (noteOpen >= 0) { noteOpen = -1; fx.rustle(0.3f, 1.08f); return true; }
        if (button == 0) {
            if (JournalLayout.in(cx, cy, JournalLayout.CBX, JournalLayout.CBY, JournalLayout.CBW, JournalLayout.CBH)) {
                startClose();
                return true;
            }
            if (JournalLayout.in(cx, cy, JournalLayout.TAB_X, JournalLayout.TAB_Y,
                JournalLayout.TAB_W * 2 + 4, JournalLayout.TAB_H)) {
                int newPage = JournalLayout.in(cx, cy, JournalLayout.TAB_X, JournalLayout.TAB_Y,
                    JournalLayout.TAB_W, JournalLayout.TAB_H) ? 0 : 1;
                noteOpen = -1;
                if (newPage != page) {
                    page = newPage;
                    fx.flip(0.55f, 1.0f);   // переложили страницу досье
                }
                return true;
            }
            if (MedalGrid.hitsHeader(cx, cy)) {
                int pages = MedalGrid.pages(d);
                medalPage = MedalGrid.nextPage(d, medalPage, 1);
                if (pages > 1) fx.flip(0.45f, 1.06f);
                return true;
            }
            if (JournalLayout.in(cx, cy, JournalLayout.BTX, JournalLayout.BTY,
                JournalLayout.BTW, JournalLayout.BTH)) {
                ClientState.hudVisible = !ClientState.hudVisible;
                return true;
            }
            int row = NotesView.hitRow(d, noteScroll, cx, cy);
            if (row >= 0) {
                noteOpen = row;
                noteTextScroll = 0;
                fx.flip(0.5f, 1.0f);   // вытащили заметку из конспекта
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (noteOpen >= 0) {
            int step = (int) Math.signum(scrollY);
            if (step != 0) {
                int maxScroll = NotesView.textMaxScroll(font, d.notes.get(noteOpen));
                noteTextScroll = Math.max(0, Math.min(maxScroll, noteTextScroll - step));
            }
            return true;
        }
        int cx = cx(mx), cy = cy(my);
        if (JournalLayout.in(cx, cy, JournalLayout.LX, JournalLayout.LY, JournalLayout.LW, JournalLayout.LH)) {
            logScroll = Math.max(0, Math.min(LedgerView.maxScroll(d), logScroll - (int) Math.signum(scrollY)));
            return true;
        }
        if (JournalLayout.in(cx, cy, JournalLayout.NX, JournalLayout.NY, JournalLayout.NW, JournalLayout.NH)) {
            noteScroll = Math.max(0, Math.min(NotesView.maxScroll(d), noteScroll - (int) Math.signum(scrollY)));
            return true;
        }
        if (JournalLayout.in(cx, cy, JournalLayout.MX, JournalLayout.MY, JournalLayout.MW, JournalLayout.MH)) {
            int step = (int) Math.signum(scrollY);
            int before = medalPage;
            medalPage = MedalGrid.nextPage(d, medalPage, step);
            if (MedalGrid.pages(d) > 1 && medalPage != before) fx.flip(0.4f, 1.1f);
            return true;
        }
        return super.mouseScrolled(mx, my, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == 256 && noteOpen >= 0) { noteOpen = -1; fx.rustle(0.3f, 1.08f); return true; }
        if (SovietCraftClient.journalKey != null && SovietCraftClient.journalKey.matches(key, scan)) {
            startClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }
}
