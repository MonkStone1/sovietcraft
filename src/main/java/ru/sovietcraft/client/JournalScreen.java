package ru.sovietcraft.client;

import ru.sovietcraft.ui.Journal;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import ru.sovietcraft.ModItems;
import ru.sovietcraft.ModSounds;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * «Личное дело»: папка с бумажками. Слева — ведомость, в центре — модули (баланс, репутация, пятилетка,
 * образование, конспекты, награды, купоны, прописка), справа — портрет, ник, кнопка и печать.
 */
public class JournalScreen extends Screen {
    static final int CW = 456, CH = 258;
    private static final int MEDALS_PER_PAGE = 16;

    private static final int INK = 0xFF2B2118, RED_INK = 0xFF8C1C13, GREEN_INK = 0xFF2E6B2E,
        GRAY_INK = 0xFF7A6E5A, BLUE_INK = 0xFF1F3A68;
    private static final int SKIN_TONE = 0xFFB88A66;

    // текстуры бумаги/фотобумаги/наклейки (генерируются gen_paper.py)
    private static final ResourceLocation PAPER = ResourceLocation.fromNamespaceAndPath("sovietcraft", "textures/gui/paper.png");
    private static final ResourceLocation PHOTO = ResourceLocation.fromNamespaceAndPath("sovietcraft", "textures/gui/photo.png");
    private static final ResourceLocation LABEL = ResourceLocation.fromNamespaceAndPath("sovietcraft", "textures/gui/label.png");
    private static final ResourceLocation FOLDER = ResourceLocation.fromNamespaceAndPath("sovietcraft", "textures/gui/folder.png");
    private static final int FOLDER_W = 256, FOLDER_H = 256;
    private static final int PAPER_W = 1024, PAPER_H = 512;
    private static final int PHOTO_W = 124, PHOTO_H = 156;
    private static final int LABEL_W = 192, LABEL_H = 24;

    // раскладка модулей (координаты холста)
    private static final int LX = 6, LY = 6, LW = 88, LH = 238;                  // ведомость
    private static final int BX = 100, BY = 6, BW = 108, BH = 34;                // баланс
    private static final int RX = 212, RY = 6, RW = 92, RH = 34;                 // репутация
    private static final int NX = 308, NY = 6, NW = 74, NH = 114;                // конспекты
    private static final int PX = 100, PY = 44, PW = 108, PH = 76;               // пятилетка
    private static final int EX = 212, EY = 44, EW = 92, EH = 76;                // образование/работа
    private static final int MX = 100, MY = 124, MW = 282, MH = 88;              // награды
    private static final int KX = 100, KY = 216, KW = 150, KH = 28;              // купоны
    private static final int HX = 254, HY = 216, HW = 128, HH = 28;              // прописка
    private static final int PRX = 388, PRY = 12, PRW = 62, PRH = 78;            // портрет
    private static final int NNX = 388, NNY = 94, NNW = 62, NNH = 16;            // ник
    private static final int BTX = 388, BTY = 114, BTW = 62, BTH = 18;           // кнопка «скрыть»

    // анимация открытия/закрытия «папки»
    private static final boolean ANIMATE = !Boolean.getBoolean("sovietcraft.reducedMotion");   // -Dsovietcraft.reducedMotion=true
    private static final long OPEN_MS = 300L, CLOSE_MS = 220L, STAMP_DELAY_MS = 220L, STAMP_MS = 120L;
    // микро-вариации: один и тот же сэмпл не должен звучать «пулемётом»
    private static final float PITCH_JITTER = 0.045f, VOLUME_JITTER = 0.08f;
    private static final long RUSTLE_GAP_MS = 90L, FLIP_GAP_MS = 110L;
    private static final int CBX = 388, CBY = 136, CBW = 62, CBH = 18;                // кнопка «Закрыть»

    private final long animStart = System.currentTimeMillis();   // init()/update() его не трогают
    private boolean closing, stampPlayed, rustlePlayed;
    private long closeStart;
    private long lastRustle, lastFlip;   // антиспам: частые клики не сливаются в треск
    private final RandomSource rnd = RandomSource.create();
    private long frameNow;

    private Journal d;
    private float sc = 1f;
    private int ox, oy;
    private int noteOpen = -1;
    private int logScroll = 0;
    private int noteScroll = 0;
    private int noteTextScroll = 0;
    private int medalPage = 0;
    private int page = 0;   // 0 — досье, 1 — доска почёта
    private List<Component> tip;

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
        sc = Math.max(0.5f, Math.min(2f, Math.min((width - 8f) / CW, (height - 8f) / CH)));
        ox = Math.round((width - CW * sc) / 2f);
        oy = Math.round((height - CH * sc) / 2f);
    }

    private int cx(double mx) { return (int) Math.floor((mx - ox) / sc); }
    private int cy(double my) { return (int) Math.floor((my - oy) / sc); }
    private static boolean in(int cx, int cy, int x, int y, int w, int h) { return cx >= x && cx < x + w && cy >= y && cy < y + h; }

    private void setTip(Component... lines) { if (noteOpen < 0) tip = new ArrayList<>(Arrays.asList(lines)); }

    @Override
    public boolean isPauseScreen() { return false; }

    private static float easeOutCubic(float t) {
        float u = 1f - t;
        return 1f - u * u * u;
    }

    /** 0 до удара печати, затем 0..1 за STAMP_MS; 1 — печать на месте. */
    private float stampPhase(long now) {
        if (!ANIMATE || closing) return 1f;
        return Math.max(0f, Math.min(1f, (now - animStart - STAMP_DELAY_MS) / (float) STAMP_MS));
    }

    /** Шуршание бумаги: громкость/тон чуть разные от раза к разу, с защитой от наложения. */
    private void playRustle(float volume, float pitch) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        long now = System.currentTimeMillis();
        if (now - lastRustle < RUSTLE_GAP_MS) return;
        lastRustle = now;
        float v = volume * (1f + rnd.nextFloat() * 2f * VOLUME_JITTER - VOLUME_JITTER);
        float p = pitch * (1f + rnd.nextFloat() * 2f * PITCH_JITTER - PITCH_JITTER);
        mc.level.playLocalSound(mc.player.getX(), mc.player.getY(), mc.player.getZ(),
            ModSounds.PAPER_RUSTLE, SoundSource.PLAYERS, v, p, false);
    }

    /** Шелест перелистываемой страницы. */
    private void playFlip(float volume, float pitch) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        long now = System.currentTimeMillis();
        if (now - lastFlip < FLIP_GAP_MS) return;
        lastFlip = now;
        float v = volume * (1f + rnd.nextFloat() * 2f * VOLUME_JITTER - VOLUME_JITTER);
        float p = pitch * (1f + rnd.nextFloat() * 2f * PITCH_JITTER - PITCH_JITTER);
        mc.level.playLocalSound(mc.player.getX(), mc.player.getY(), mc.player.getZ(),
            ModSounds.PAGE_FLIP, SoundSource.PLAYERS, v, p, false);
    }

    /** Удар печати: низкий «тук» плюс дрожь бумаги; чуть тяжелее при плохой репутации. */
    private void playStamp() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        float v = d.rating < 0 ? 0.85f : 0.75f;
        float p = (d.rating < 0 ? 0.94f : 1.0f) * (1f + rnd.nextFloat() * 2f * PITCH_JITTER - PITCH_JITTER);
        mc.level.playLocalSound(mc.player.getX(), mc.player.getY(), mc.player.getZ(),
            ModSounds.STAMP_HIT, SoundSource.PLAYERS, v, p, false);
    }

    private void startClose() {
        if (closing) return;
        if (!ANIMATE) { Minecraft.getInstance().setScreen(null); return; }
        closing = true;
        closeStart = System.currentTimeMillis();
        playRustle(0.45f, 0.92f);   // папка «закрывается»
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
        frameNow = now;

        int dx = 0, dy = 0;
        float scale = 1f, alpha = 1f, shake = 0f;
        if (ANIMATE) {
            float t = Math.min(1f, (now - animStart) / (float) OPEN_MS);
            float e = easeOutCubic(t);
            float slide = 1f - e;
            dx = (int) (-CW * sc * 0.35f * slide);
            dy = (int) (-24 * slide);
            scale = 0.97f + 0.03f * e;
            alpha = 0.15f + 0.85f * e;
            float st = stampPhase(now);
            if (!closing && st > 0f && st < 1f) shake = 2f * (1f - st) * (float) Math.sin(st * 40.0);
            if (!rustlePlayed) {
                rustlePlayed = true;
                playRustle(0.42f, 1.0f);   // папку достали из стола
            }
            if (!closing && !stampPlayed && now - animStart >= STAMP_DELAY_MS) {
                stampPlayed = true;
                playStamp();
            }
        }
        if (closing) {
            float ct = Math.min(1f, (now - closeStart) / (float) CLOSE_MS);
            float ce = ct * ct;   // ease-in: папка «уезжает»
            dx = (int) (-CW * sc * 0.35f * ce);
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
        folder(g);
        ps.popPose();
        if (page == 0) {
            logPaper(g, cx, cy);
            balance(g);
            reputation(g, cx, cy);
            notes(g, cx, cy);
            plan(g);
            education(g);
            medals(g, cx, cy);
            coupons(g);
            housing(g);
        } else {
            honorPage(g, cx, cy);
        }
        rightColumn(g, cx, cy);
        sticker(g);
        tabs(g, cx, cy);
        if (noteOpen >= 0) noteOverlay(g);

        g.setColor(1f, 1f, 1f, 1f);
        ps.popPose();
        if (tip != null) g.renderComponentTooltip(font, tip, mx, my);
    }

    // -------------------------------------------------------------- помощники

    private void paper(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x + 1, y + 1, x + w + 1, y + h + 1, 0x66000000);
        // кусок текстуры бумаги: свой сдвиг по UV для каждого модуля, чтобы не повторялось
        int u = Math.floorMod(x * 7, PAPER_W - w);
        int v = Math.floorMod(y * 13, PAPER_H - h);
        RenderSystem.enableBlend();
        g.blit(PAPER, x, y, w, h, u, v, w, h, PAPER_W, PAPER_H);
        // лёгкий кант сверху/снизу для объёма листа
        g.fill(x, y, x + w, y + 1, 0x33FFFAEC);
        g.fill(x, y + h - 1, x + w, y + h, 0x33B9A57A);
    }

    private void photoPaper(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x + 1, y + 1, x + w + 1, y + h + 1, 0x66000000);
        RenderSystem.enableBlend();
        g.blit(PHOTO, x, y, w, h, 0f, 0f, PHOTO_W, PHOTO_H, PHOTO_W, PHOTO_H);
    }

    private void txt(GuiGraphics g, String s, int x, int y, int color) { g.drawString(font, s, x, y, color, false); }

    private void scaled(GuiGraphics g, String s, int x, int y, float k, int color) {
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(x, y, 0);
        ps.scale(k, k, 1f);
        g.drawString(font, s, 0, 0, color, false);
        ps.popPose();
    }

    private void centered(GuiGraphics g, String s, int centerX, int y, float k, int color) {
        scaled(g, s, centerX - (int) (font.width(s) * k / 2f), y, k, color);
    }

    private void label(GuiGraphics g, String s, int x, int y) { scaled(g, s, x, y, 0.75f, RED_INK); }

    /** Выводит абзац с переносом; возвращает число нарисованных строк. */
    private int wrapped(GuiGraphics g, String s, int x, int y, int w, float k, int color, int maxLines) {
        if (s == null || s.isEmpty() || maxLines <= 0) return 0;
        List<FormattedCharSequence> lines = font.split(Component.literal(s), (int) (w / k));
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(x, y, 0);
        ps.scale(k, k, 1f);
        int n = 0;
        for (FormattedCharSequence l : lines) {
            if (n >= maxLines) break;
            g.drawString(font, l, 0, n * 9, color, false);
            n++;
        }
        ps.popPose();
        return n;
    }

    private String clip(String s, int wPx, float k) {
        int max = (int) (wPx / k);
        if (font.width(s) <= max) return s;
        return font.plainSubstrByWidth(s, max - font.width("…")) + "…";
    }

    private static String num(int n) { return String.format("%,d", n).replace(',', ' '); }

    // ------------------------------------------------------------------ папка

    private void folder(GuiGraphics g) {
        RenderSystem.enableBlend();
        g.blit(FOLDER, 0, 0, CW, CH, 0, 0, FOLDER_W, FOLDER_H, FOLDER_W, FOLDER_H);
        g.fill(0, 0, CW, 3, 0x33D8B574);
        g.fill(0, CH - 4, CW, CH, 0x66A97F42);
        g.fill(0, 0, 3, CH, 0x22806A4A);
        g.fill(CW - 3, 0, CW, CH, 0x22806A4A);
    }

    /** Вкладки «Досье» и «Доска почёта» на верхней кромке папки. */
    private void tabs(GuiGraphics g, int cx, int cy) {
        int x = CW - 104, y = 1, w = 48, h = 10;
        tab(g, x, y, w, h, "ДОСЬЕ", page == 0, cx, cy);
        tab(g, x + w + 4, y, w, h, "ПОЧЁТ", page == 1, cx, cy);
    }

    private void tab(GuiGraphics g, int x, int y, int w, int h, String text, boolean active, int cx, int cy) {
        boolean hover = in(cx, cy, x, y, w, h);
        g.fill(x, y, x + w, y + h, active ? 0xFFE6D6AA : hover ? 0xFFF3E9D0 : 0xFFDCC79A);
        g.fill(x, y, x + w, y + 1, 0xFF6A4A20);
        g.fill(x, y + h - 1, x + w, y + h, 0xFF6A4A20);
        g.fill(x, y, x + 1, y + h, 0xFF6A4A20);
        g.fill(x + w - 1, y, x + w, y + h, 0xFF6A4A20);
        centered(g, text, x + w / 2, y + 2, 0.8f, active ? RED_INK : GRAY_INK);
    }

    /** Вторая страница: доска почёта и транспорт/кампании. */
    private void honorPage(GuiGraphics g, int cx, int cy) {
        paper(g, 100, 6, 282, 150);
        label(g, "ДОСКА ПОЧЁТА", 105, 10);
        scaled(g, "лучшие по партийному рейтингу", 105, 20, 0.75f, GRAY_INK);
        g.fill(104, 30, 378, 31, 0xFFB9A57A);
        if (d.honor.isEmpty()) {
            scaled(g, "Пока никто не отличился.", 105, 40, 0.9f, GRAY_INK);
        }
        for (int i = 0; i < d.honor.size(); i++) {
            Journal.Honor h = d.honor.get(i);
            int y = 38 + i * 22;
            scaled(g, h.place + ".", 106, y + 2, 1.1f, RED_INK);
            scaled(g, clip(h.name, 150, 1f), 122, y, 1f, INK);
            scaled(g, String.valueOf(h.rating), 300, y, 1f, h.rating < 0 ? RED_INK : GREEN_INK);
            scaled(g, clip(h.rank, 70, 0.75f), 322, y + 1, 0.75f, GRAY_INK);
            g.fill(104, y + 18, 378, y + 19, 0x22000000);
        }
        paper(g, 100, 160, 282, 52);
        label(g, "ТРАНСПОРТ И КАМПАНИИ", 105, 164);
        int y = 176;
        for (String s2 : d.transport) {
            y += wrapped(g, s2, 105, y, 272, 0.85f, INK, 2) * 8 + 1;
        }
        wrapped(g, d.campaign, 105, y, 272, 0.85f, RED_INK, 2);
    }

    private void sticker(GuiGraphics g) {
        int w = 96, x = (CW - w) / 2, y = 245;
        RenderSystem.enableBlend();
        g.blit(LABEL, x, y, w, 12, 0f, 0f, LABEL_W, LABEL_H, LABEL_W, LABEL_H);
        centered(g, "ДЕЛО № " + d.caseNo, CW / 2, y + 2, 0.95f, INK);
    }

    // --------------------------------------------------------------- ведомость

    private void logPaper(GuiGraphics g, int cx, int cy) {
        paper(g, LX, LY, LW, LH);
        label(g, "ВЕДОМОСТЬ", LX + 5, LY + 5);
        scaled(g, "штрафы, зарплаты,", LX + 5, LY + 14, 0.75f, GRAY_INK);
        scaled(g, "траты", LX + 5, LY + 21, 0.75f, GRAY_INK);
        g.fill(LX + 4, LY + 29, LX + LW - 4, LY + 30, 0xFFB9A57A);

        if (d.log.isEmpty()) {
            scaled(g, "Записей пока нет.", LX + 5, LY + 36, 0.85f, GRAY_INK);
            return;
        }
        int rows = (LH - 36) / 19;
        int maxScroll = Math.max(0, d.log.size() - rows);
        logScroll = Math.max(0, Math.min(logScroll, maxScroll));
        for (int i = 0; i < rows; i++) {
            int idx = logScroll + i;
            if (idx >= d.log.size()) break;
            Journal.Entry e = d.log.get(idx);
            int y = LY + 33 + i * 19;
            txt(g, (e.amount > 0 ? "+" : "") + e.amount + " р.", LX + 5, y, e.amount > 0 ? GREEN_INK : RED_INK);
            String day = "сут. " + e.day;
            scaled(g, day, LX + LW - 5 - (int) (font.width(day) * 0.75f), y + 1, 0.75f, GRAY_INK);
            String shown = clip(e.text, LW - 10, 0.9f);
            scaled(g, shown, LX + 5, y + 9, 0.9f, INK);
            g.fill(LX + 4, y + 18, LX + LW - 4, y + 19, 0x22000000);
            if (!shown.equals(e.text) && in(cx, cy, LX, y, LW, 19)) setTip(Component.literal(e.text));
        }
        if (maxScroll > 0) {
            int trackH = LH - 38;
            int barH = Math.max(10, trackH * rows / d.log.size());
            int barY = LY + 33 + (trackH - barH) * logScroll / maxScroll;
            g.fill(LX + LW - 3, LY + 33, LX + LW - 1, LY + 33 + trackH, 0x22000000);
            g.fill(LX + LW - 3, barY, LX + LW - 1, barY + barH, 0xFF8C6A3F);
        }
    }

    // --------------------------------------------------------- баланс, репутация

    private void balance(GuiGraphics g) {
        paper(g, BX, BY, BW, BH);
        label(g, "БАЛАНС", BX + 5, BY + 4);
        scaled(g, num(d.rubles) + " р.", BX + 6, BY + 15, 1.5f, INK);
        g.renderItem(new ItemStack(ModItems.RUBLE), BX + BW - 22, BY + 14);
    }

    private int ratingColor() {
        return d.rating < 0 ? RED_INK : d.rating < 30 ? INK : d.rating < 80 ? GREEN_INK : 0xFF9A6A00;
    }

    private void reputation(GuiGraphics g, int cx, int cy) {
        paper(g, RX, RY, RW, RH);
        label(g, "РЕПУТАЦИЯ", RX + 5, RY + 4);
        String v = (d.rating > 0 ? "+" : "") + d.rating;
        scaled(g, v, RX + 6, RY + 13, 1.25f, ratingColor());
        int rx = RX + 6 + (int) (font.width(v) * 1.25f) + 5;
        scaled(g, clip(d.rank, RX + RW - 5 - rx, 0.8f), rx, RY + 15, 0.8f, GRAY_INK);

        int bx = RX + 6, bw = RW - 12, by = RY + 26;
        g.fill(bx, by, bx + bw, by + 4, 0xFFCDBF9C);
        float t = Math.max(0f, Math.min(1f, (d.rating + 60) / 220f));
        int color = d.rating < 0 ? 0xFFB3261E : d.rating < 30 ? 0xFFC9A227 : d.rating < 80 ? 0xFF4E9A3A : 0xFFD4A017;
        g.fill(bx, by, bx + (int) (bw * t), by + 4, color);
        for (int mark : new int[] { -30, 0, 30, 80 }) {
            int mxp = bx + (int) (bw * (mark + 60) / 220f);
            g.fill(mxp, by - 1, mxp + 1, by + 5, 0x88000000);
        }
        if (in(cx, cy, RX, RY, RW, RH)) {
            setTip(Component.literal("Партийный рейтинг: " + d.rating).withStyle(ChatFormatting.GOLD),
                   Component.literal(d.rank).withStyle(ChatFormatting.WHITE),
                   Component.literal("Метки: −30, 0, 30, 80").withStyle(ChatFormatting.GRAY));
        }
    }

    // --------------------------------------------------------------- зачётка

    private void notes(GuiGraphics g, int cx, int cy) {
        paper(g, NX, NY, NW, NH);
        label(g, "ЗАЧЁТКА", NX + 5, NY + 4);
        int visible = (NH - 18) / 13;
        int maxScroll = Math.max(0, d.notes.size() - visible);
        noteScroll = Math.max(0, Math.min(noteScroll, maxScroll));
        for (int i = 0; i < visible; i++) {
            int idx = noteScroll + i;
            if (idx >= d.notes.size()) break;
            Journal.Note n = d.notes.get(idx);
            int y = NY + 16 + i * 13;
            boolean hover = in(cx, cy, NX + 2, y - 2, NW - 4, 13);
            if (hover && n.status > 0) g.fill(NX + 2, y - 2, NX + NW - 2, y + 11, 0x22000000);
            int sq = n.status == 2 ? 0xFF4E9A3A : n.status == 1 ? 0xFFC9A227 : 0xFFA9A18A;
            g.fill(NX + 6, y + 1, NX + 11, y + 6, sq);
            scaled(g, clip(n.shortTitle, NW - 20, 0.9f), NX + 15, y + 1, 0.9f, n.status > 0 ? INK : GRAY_INK);
            if (hover) {
                setTip(Component.literal(n.title).withStyle(ChatFormatting.GOLD),
                       Component.literal(n.status == 2 ? "Зачёт стоит" : n.status == 1 ? "Изучается сейчас" : "Ещё не открыт")
                           .withStyle(n.status > 0 ? ChatFormatting.GREEN : ChatFormatting.RED),
                       Component.literal(n.status > 0 ? "Нажмите, чтобы прочитать" : "").withStyle(ChatFormatting.GRAY));
            }
        }
    }

    private List<FormattedCharSequence> noteBodyLines(Journal.Note n, int maxW) {
        List<FormattedCharSequence> out = new ArrayList<>();
        for (int i = 0; i < n.lines.size(); i++) {
            String line = n.lines.get(i);
            if (line == null || line.isBlank()) {
                out.add(FormattedCharSequence.EMPTY);
            } else {
                out.addAll(font.split(Component.literal(line), maxW));
            }
            if (i + 1 < n.lines.size()) out.add(FormattedCharSequence.EMPTY);
        }
        return out;
    }

    private void noteOverlay(GuiGraphics g) {
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(0, 0, 500);
        g.fill(0, 0, CW, CH, 0xB0000000);
        int x = 56, y = 20, w = 344, h = 218;
        paper(g, x, y, w, h);
        Journal.Note n = d.notes.get(noteOpen);
        scaled(g, n.title, x + 12, y + 10, 1.3f, RED_INK);
        g.fill(x + 10, y + 28, x + w - 10, y + 29, 0xFFB9A57A);
        List<FormattedCharSequence> all = noteBodyLines(n, w - 34);
        int topY = y + 36;
        int visibleRows = (y + h - 18 - topY) / 9;
        int maxScroll = Math.max(0, all.size() - visibleRows);
        noteTextScroll = Math.max(0, Math.min(noteTextScroll, maxScroll));
        int end = Math.min(all.size(), noteTextScroll + visibleRows);
        int yy = topY;
        for (int i = noteTextScroll; i < end; i++) {
            g.drawString(font, all.get(i), x + 14, yy, INK, false);
            yy += 9;
        }
        if (maxScroll > 0) {
            int trackH = visibleRows * 9;
            int barX = x + w - 12;
            g.fill(barX, topY, barX + 3, topY + trackH, 0x337A6E5A);
            int barH = Math.max(10, trackH * visibleRows / all.size());
            int barY = topY + (trackH - barH) * noteTextScroll / maxScroll;
            g.fill(barX, barY, barX + 3, barY + barH, 0xFF7A6E5A);
        }
        String hint = maxScroll > 0 ? "Колёсико — листать · Нажмите, чтобы закрыть" : "Нажмите, чтобы закрыть";
        centered(g, hint, x + w / 2, y + h - 12, 0.85f, GRAY_INK);
        ps.popPose();
    }

    // ---------------------------------------------------------- пятилетка, работа

    private void plan(GuiGraphics g) {
        paper(g, PX, PY, PW, PH);
        label(g, "ПЯТИЛЕТКА" + (d.planNo > 0 ? " №" + d.planNo : ""), PX + 5, PY + 4);
        wrapped(g, d.planTitle, PX + 5, PY + 14, PW - 10, 0.9f, INK, 2);

        int by = PY + 34, bw = PW - 10;
        g.fill(PX + 5, by, PX + 5 + bw, by + 8, 0xFFCDBF9C);
        if (d.planTarget > 0) {
            float t = Math.min(1f, d.planProgress / (float) d.planTarget);
            g.fill(PX + 5, by, PX + 5 + (int) (bw * t), by + 8, 0xFF4E9A3A);
            centered(g, d.planProgress + " / " + d.planTarget, PX + PW / 2, by + 1, 0.8f, INK);
        }
        if (!d.planDays.isEmpty()) scaled(g, d.planDays, PX + 5, PY + 45, 0.9f, INK);
        g.fill(PX + 4, PY + 56, PX + PW - 4, PY + 57, 0xFFB9A57A);
        wrapped(g, d.subbotnik, PX + 5, PY + 60, PW - 10, 0.85f, RED_INK, 2);
    }

    private void education(GuiGraphics g) {
        paper(g, EX, EY, EW, EH);
        label(g, "ОБРАЗОВАНИЕ И РАБОТА", EX + 5, EY + 4);
        float k = 0.8f;
        int y = EY + 14, left = (EH - 16) / 8;
        for (String s : d.education) {
            int n = wrapped(g, s, EX + 5, y, EW - 10, k, INK, left);
            y += n * 8;
            left -= n;
        }
        if (left > 0) { g.fill(EX + 4, y + 1, EX + EW - 4, y + 2, 0xFFB9A57A); y += 4; left--; }
        for (String s : d.job) {
            int n = wrapped(g, s, EX + 5, y, EW - 10, k, BLUE_INK, left);
            y += n * 8;
            left -= n;
        }
    }

    // ------------------------------------------------------------------ награды

    private void medals(GuiGraphics g, int cx, int cy) {
        paper(g, MX, MY, MW, MH);
        int pages = Math.max(1, (d.medals.size() + MEDALS_PER_PAGE - 1) / MEDALS_PER_PAGE);
        medalPage = Math.floorMod(medalPage, pages);
        label(g, "НАГРАДЫ" + (pages > 1 ? " " + (medalPage + 1) + "/" + pages : ""), MX + 5, MY + 4);
        int got = 0;
        for (Journal.Medal m : d.medals) if (m.earned) got++;
        String cnt = "получено " + got + " из " + d.medals.size();
        scaled(g, cnt, MX + MW - 5 - (int) (font.width(cnt) * 0.75f), MY + 4, 0.75f, GRAY_INK);

        RenderSystem.enableBlend();
        int from = medalPage * MEDALS_PER_PAGE;
        for (int i = 0; i < MEDALS_PER_PAGE; i++) {
            int idx = from + i;
            if (idx >= d.medals.size()) break;
            Journal.Medal m = d.medals.get(idx);
            int x = MX + 6 + (i % 8) * 34, y = MY + 12 + (i / 8) * 37;
            ResourceLocation tex = ResourceLocation.fromNamespaceAndPath("sovietcraft",
                "textures/gui/medals/" + m.id + (m.earned ? "" : "_off") + ".png");
            if (in(cx, cy, x - 1, y - 1, 34, 38)) g.fill(x - 1, y - 1, x + 33, y + 37, 0x22000000);
            g.blit(tex, x, y, 32, 32, 0f, 0f, 32, 32, 32, 32);

            int bw = 28;
            g.fill(x + 2, y + 33, x + 2 + bw, y + 36, 0xFFCDBF9C);
            float t = m.goal <= 0 ? 0f : Math.min(1f, m.progress / (float) m.goal);
            g.fill(x + 2, y + 33, x + 2 + (int) (bw * t), y + 36, m.earned ? 0xFF4E9A3A : 0xFF8A93B0);

            if (in(cx, cy, x - 1, y - 1, 34, 38)) {
                setTip(Component.literal(m.title).withStyle(m.earned ? ChatFormatting.GOLD : ChatFormatting.GRAY),
                       Component.literal(m.desc).withStyle(ChatFormatting.WHITE),
                       Component.literal("Прогресс: " + m.progress + " / " + m.goal).withStyle(ChatFormatting.YELLOW),
                       Component.literal(m.earned ? "Получена" : "Не получена")
                           .withStyle(m.earned ? ChatFormatting.GREEN : ChatFormatting.RED));
            }
        }
    }

    // ------------------------------------------------------- купоны, прописка

    private void coupons(GuiGraphics g) {
        paper(g, KX, KY, KW, KH);
        label(g, "КУПОНЫ", KX + 5, KY + 3);
        coupon(g, ModItems.TALON, d.talons, KX + 6);
        coupon(g, ModItems.TALON_GOODS, d.talonsGoods, KX + 54);
        coupon(g, ModItems.TALON_TRANSPORT, d.talonsTransport, KX + 102);
    }

    private void coupon(GuiGraphics g, Item item, int n, int x) {
        g.renderItem(new ItemStack(item), x, KY + 10);
        scaled(g, String.valueOf(n), x + 20, KY + 14, 0.9f, INK);
    }

    private void housing(GuiGraphics g) {
        paper(g, HX, HY, HW, HH);
        label(g, "ПРОПИСКА", HX + 5, HY + 4);
        if (!d.housing.isEmpty()) scaled(g, clip(d.housing.get(0), HW - 10, 0.85f), HX + 5, HY + 11, 0.85f, INK);
        if (d.housing.size() > 1) scaled(g, clip(d.housing.get(1), HW - 10, 0.75f), HX + 5, HY + 19, 0.75f, GRAY_INK);
    }

    // ------------------------------------------------------------ правая колонка

    private void rightColumn(GuiGraphics g, int cx, int cy) {
        photoPaper(g, PRX, PRY, PRW, PRH);
        portrait(g, PRX + 3, PRY + 3, PRW - 6, PRH - 6);
        g.fill(PRX + 8, PRY - 2, PRX + 11, PRY + 9, 0xFF8E959E);      // скрепка
        g.fill(PRX + 9, PRY, PRX + 10, PRY + 7, 0xFFC9CED6);

        paper(g, NNX, NNY, NNW, NNH);
        float k = Math.min(1f, (NNW - 8f) / Math.max(1, font.width(d.name)));
        centered(g, d.name, NNX + NNW / 2, NNY + 4 + (int) ((1f - k) * 4), k, INK);

        boolean hov = in(cx, cy, BTX, BTY, BTW, BTH);
        g.fill(BTX, BTY, BTX + BTW, BTY + BTH, hov ? 0xFFE6D6AA : 0xFFF3E9D0);
        g.fill(BTX, BTY, BTX + BTW, BTY + 1, 0xFF6A4A20);
        g.fill(BTX, BTY + BTH - 1, BTX + BTW, BTY + BTH, 0xFF6A4A20);
        g.fill(BTX, BTY, BTX + 1, BTY + BTH, 0xFF6A4A20);
        g.fill(BTX + BTW - 1, BTY, BTX + BTW, BTY + BTH, 0xFF6A4A20);
        centered(g, ClientState.hudVisible ? "Скрыть" : "Показать", BTX + BTW / 2, BTY + 5, 1f, INK);
        if (hov) setTip(Component.literal("Панель на экране (HUD)").withStyle(ChatFormatting.GOLD),
                        Component.literal(ClientState.hudVisible ? "Нажмите, чтобы скрыть" : "Нажмите, чтобы показать")
                            .withStyle(ChatFormatting.GRAY));
        boolean hovClose = in(cx, cy, CBX, CBY, CBW, CBH);
        g.fill(CBX, CBY, CBX + CBW, CBY + CBH, hovClose ? 0xFFE6D6AA : 0xFFF3E9D0);
        g.fill(CBX, CBY, CBX + CBW, CBY + 1, 0xFF6A4A20);
        g.fill(CBX, CBY + CBH - 1, CBX + CBW, CBY + CBH, 0xFF6A4A20);
        g.fill(CBX, CBY, CBX + 1, CBY + CBH, 0xFF6A4A20);
        g.fill(CBX + CBW - 1, CBY, CBX + CBW, CBY + CBH, 0xFF6A4A20);
        centered(g, "Закрыть", CBX + CBW / 2, CBY + 5, 1f, INK);
        if (hovClose) setTip(Component.literal("Закрыть личное дело (J / Esc)").withStyle(ChatFormatting.GRAY));
        stamp(g);
    }

    private void ring(GuiGraphics g, int x, int y, int rOut, int rIn, int color) {
        for (int dy = -rOut; dy <= rOut; dy++) {
            int xo = (int) Math.round(Math.sqrt((double) rOut * rOut - (double) dy * dy));
            if (Math.abs(dy) <= rIn) {
                int xi = (int) Math.round(Math.sqrt((double) rIn * rIn - (double) dy * dy));
                g.fill(x - xo, y + dy, x - xi, y + dy + 1, color);
                g.fill(x + xi, y + dy, x + xo, y + dy + 1, color);
            } else {
                g.fill(x - xo, y + dy, x + xo, y + dy + 1, color);
            }
        }
    }

    private void stamp(GuiGraphics g) {
        int color = d.rating < 0 ? 0xCCB3261E : d.rating >= 80 ? 0xCC9A6A00 : 0xCC1F3A8A;
        String word = d.rating < 0 ? "НАДЗОР" : d.rating >= 80 ? "ОБРАЗЦОВЫЙ" : "ЗАВЕРЕНО";
        float st = stampPhase(frameNow);
        if (ANIMATE && !closing && frameNow - animStart < STAMP_DELAY_MS) return;   // печать ещё не поставили
        float bounce = st >= 1f ? 1f : 1f + 0.45f * (1f - st) * (1f - st);   // 1.45 → 1.0
        float rot = -14f + (st >= 1f ? 0f : 6f * (1f - st) * (float) Math.sin(st * 20.0));
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(419, 214, 0);
        ps.mulPose(Axis.ZP.rotationDegrees(rot));
        ps.scale(bounce, bounce, 1f);
        ring(g, 0, 0, 26, 24, color);
        ring(g, 0, 0, 20, 19, color);
        centered(g, "СССР", 0, -15, 0.8f, color);
        String[] star = { "...#...", "..###..", "#######", ".#####.", "..###..", ".##.##.", ".#...#." };
        for (int j = 0; j < 7; j++)
            for (int i = 0; i < 7; i++)
                if (star[j].charAt(i) == '#') g.fill(-7 + i * 2, -9 + j * 2, -5 + i * 2, -7 + j * 2, color);
        centered(g, word, 0, 6, word.length() > 8 ? 0.6f : 0.8f, color);
        ps.popPose();
    }

    // ------------------------------------------------------------------ портрет

    private ResourceLocation skin() {
        Minecraft mc = Minecraft.getInstance();
        try {
            if (mc.player != null) return mc.player.getSkin().texture();
        } catch (RuntimeException ignored) { }
        return ResourceLocation.withDefaultNamespace("textures/entity/player/wide/steve.png");
    }

    private void face(GuiGraphics g, ResourceLocation t, int x, int y, int s, boolean hat) {
        RenderSystem.enableBlend();
        g.blit(t, x, y, s, s, 8f, 8f, 8, 8, 64, 64);
        if (hat) g.blit(t, x, y, s, s, 40f, 8f, 8, 8, 64, 64);
    }

    private void portrait(GuiGraphics g, int x, int y, int w, int h) {
        ResourceLocation t = skin();
        if (d.rating <= -30) portraitPrison(g, t, x, y, w, h);
        else if (d.rating < 0) portraitScared(g, t, x, y, w, h);
        else if (d.rating < 30) portraitNeutral(g, t, x, y, w, h);
        else if (d.rating < 80) portraitProfile(g, t, x, y, w, h);
        else portraitBust(g, t, x, y, w, h);
    }

    /** ≤ −30: силуэт за решёткой, табличка с номером дела (намёк на ссылку). */
    private void portraitPrison(GuiGraphics g, ResourceLocation t, int x, int y, int w, int h) {
        g.fillGradient(x, y, x + w, y + h, 0xFF84848E, 0xFF4A4A54);
        g.setColor(0.03f, 0.03f, 0.04f, 1f);
        face(g, t, x + 14, y + 10, 28, true);
        g.setColor(1f, 1f, 1f, 1f);
        g.fill(x + 22, y + 36, x + 34, y + 42, 0xFF0C0C0E);
        g.fill(x + 8, y + 42, x + w - 8, y + h, 0xFF0C0C0E);
        for (int bx = x + 3; bx < x + w; bx += 9) {
            g.fill(bx, y, bx + 3, y + h, 0xFF7C7C86);
            g.fill(bx, y, bx + 1, y + h, 0xFFB4B4BE);
        }
        g.fill(x, y + 5, x + w, y + 8, 0xFF6A6A74);
        g.fill(x, y + h - 24, x + w, y + h - 21, 0xFF6A6A74);
        g.fill(x + 8, y + h - 16, x + w - 8, y + h - 3, 0xFFEDEDED);
        g.fill(x + 8, y + h - 16, x + w - 8, y + h - 15, 0xFF555555);
        centered(g, "№ " + d.caseNo, x + w / 2, y + h - 12, 0.9f, INK);
    }

    /** −29…−1: испуганное лицо, косящий глаз (ожидание обыска). */
    private void portraitScared(GuiGraphics g, ResourceLocation t, int x, int y, int w, int h) {
        g.fillGradient(x, y, x + w, y + h, 0xFFDDE3D6, 0xFFBFC8B8);
        g.fill(x + 6, y + 46, x + w - 6, y + h, 0xFF59606B);
        g.fill(x + 22, y + 42, x + 34, y + 47, SKIN_TONE);
        int fx = x + 12, fy = y + 10;
        face(g, t, fx, fy, 32, true);
        int brow = 0xFF3B2A1A;
        g.fill(fx + 3, fy + 13, fx + 13, fy + 14, brow);                   // левый глаз: широко раскрыт
        g.fill(fx + 3, fy + 14, fx + 13, fy + 22, 0xFFFFFFFF);
        g.fill(fx + 9, fy + 16, fx + 13, fy + 20, 0xFF1B1B2A);             // зрачок смотрит в сторону
        g.fill(fx + 19, fy + 17, fx + 29, fy + 20, brow);                  // правый глаз: прищурен
        g.fill(fx + 20, fy + 18, fx + 28, fy + 19, 0xFFFFFFFF);
        g.fill(fx + 26, fy + 18, fx + 28, fy + 19, 0xFF1B1B2A);
        g.fill(fx + 3, fy + 10, fx + 8, fy + 12, brow);                    // брови «домиком»
        g.fill(fx + 8, fy + 8, fx + 13, fy + 10, brow);
        g.fill(fx + 19, fy + 8, fx + 24, fy + 10, brow);
        g.fill(fx + 24, fy + 10, fx + 29, fy + 12, brow);
        g.fill(fx + 11, fy + 24, fx + 21, fy + 30, 0xFF3A1010);            // открытый рот
        g.fill(fx + 13, fy + 27, fx + 19, fy + 30, 0xFF9C3A3A);
        g.fill(fx + 33, fy + 6, fx + 36, fy + 11, 0xFF7EC8FF);             // капля пота
        g.fill(fx + 34, fy + 4, fx + 35, fy + 6, 0xFF7EC8FF);
    }

    /** 0…29: обычная физиономия в ушанке. */
    private void portraitNeutral(GuiGraphics g, ResourceLocation t, int x, int y, int w, int h) {
        g.fillGradient(x, y, x + w, y + h, 0xFFE8DDBA, 0xFFD2C49A);
        g.fill(x + 6, y + 50, x + w - 6, y + h, 0xFF4E5B45);
        g.fill(x + 22, y + 46, x + 34, y + 51, SKIN_TONE);
        int fx = x + 12, fy = y + 16;
        face(g, t, fx, fy, 32, false);
        int fur = 0xFF74665A, light = 0xFF93857A, dark = 0xFF52463C;
        g.fill(fx - 3, fy - 9, fx + 35, fy + 3, fur);
        g.fill(fx - 3, fy + 3, fx + 35, fy + 6, light);
        g.fill(fx - 4, fy + 3, fx + 2, fy + 22, fur);
        g.fill(fx - 4, fy + 20, fx + 2, fy + 24, dark);
        g.fill(fx + 30, fy + 3, fx + 36, fy + 22, fur);
        g.fill(fx + 30, fy + 20, fx + 36, fy + 24, dark);
        g.fill(fx + 2, fy - 11, fx + 30, fy - 9, light);
        String[] star = { "...#...", "..###..", "#######", ".#####.", "..###..", ".##.##.", ".#...#." };
        for (int j = 0; j < 7; j++)
            for (int i = 0; i < 7; i++)
                if (star[j].charAt(i) == '#') g.fill(fx + 13 + i, fy - 8 + j, fx + 14 + i, fy - 7 + j, 0xFFC8102E);
    }

    /** 30…79: строгий профиль в костюме, взгляд в светлое будущее. */
    private void portraitProfile(GuiGraphics g, ResourceLocation t, int x, int y, int w, int h) {
        g.fillGradient(x, y, x + w, y + h, 0xFFFFF6C8, 0xFFFFD98A);
        int sx = x + w - 12, sy = y + 12;                                   // солнце и лучи
        for (int dy = -6; dy <= 6; dy++) {
            int dx = (int) Math.round(Math.sqrt(36.0 - dy * dy));
            g.fill(sx - dx, sy + dy, sx + dx, sy + dy + 1, 0xFFFFE066);
        }
        int ray = 0xFFFFD23F;
        g.fill(sx + 9, sy, sx + 14, sy + 1, ray);
        g.fill(sx - 14, sy, sx - 9, sy + 1, ray);
        g.fill(sx, sy + 9, sx + 1, sy + 14, ray);
        g.fill(sx, sy - 14, sx + 1, sy - 9, ray);
        for (int i = 0; i < 4; i++) {
            g.fill(sx + 7 + i, sy + 7 + i, sx + 8 + i, sy + 8 + i, ray);
            g.fill(sx - 8 - i, sy + 7 + i, sx - 7 - i, sy + 8 + i, ray);
            g.fill(sx + 7 + i, sy - 8 - i, sx + 8 + i, sy - 7 - i, ray);
            g.fill(sx - 8 - i, sy - 8 - i, sx - 7 - i, sy - 7 - i, ray);
        }
        g.fill(x + 20, y + 42, x + 30, y + 47, SKIN_TONE);                  // шея
        g.fill(x + 2, y + 46, x + w - 2, y + h, 0xFF2C3650);                // костюм
        g.fill(x + 17, y + 46, x + 27, y + h, 0xFF3A4766);
        g.fill(x + 29, y + 46, x + 39, y + h, 0xFF3A4766);
        g.fill(x + 24, y + 46, x + 32, y + 58, 0xFFF4F4F4);                 // рубашка
        g.fill(x + 27, y + 47, x + 29, y + 66, 0xFFC8102E);                 // галстук
        g.fill(x + 26, y + 46, x + 30, y + 50, 0xFFA00D24);
        g.fill(x + 14, y + 54, x + 17, y + 57, 0xFFC8102E);                 // значок
        g.fill(x + 15, y + 55, x + 16, y + 56, 0xFFF2C94C);
        RenderSystem.enableBlend();                                         // голова в профиль, лицом вправо
        g.blit(t, x + 9, y + 14, 30, 30, 0f, 8f, 8, 8, 64, 64);
        g.blit(t, x + 9, y + 14, 30, 30, 32f, 8f, 8, 8, 64, 64);
    }

    /** ≥ 80: бронзовый (или золотой, от 150) бюст на постаменте. */
    private void portraitBust(GuiGraphics g, ResourceLocation t, int x, int y, int w, int h) {
        boolean gold = d.rating >= 150;
        float r = gold ? 1.0f : 0.80f, gr = gold ? 0.84f : 0.50f, b = gold ? 0.32f : 0.25f;
        int overlay = gold ? 0x55F2C230 : 0x55B8733A;
        int m1 = gold ? 0xFFE0A82A : 0xFFB8733A, m2 = gold ? 0xFFB5841A : 0xFF8A5226;

        g.fillGradient(x, y, x + w, y + h, 0xFF4A3030, 0xFF1E1414);
        g.fill(x + 6, y + h - 22, x + w - 6, y + h, 0xFF8E8E96);            // постамент
        g.fill(x + 6, y + h - 22, x + w - 6, y + h - 20, 0xFFB5B5BD);
        g.fill(x + 14, y + h - 16, x + w - 14, y + h - 6, gold ? 0xFFD4A017 : 0xFF9A6A3A);
        centered(g, "№ " + d.caseNo, x + w / 2, y + h - 13, 0.8f, INK);
        g.fill(x + 10, y + h - 26, x + w - 10, y + h - 22, 0xFF6E6E76);

        int fx = x + 15, fy = y + 6;
        g.fill(fx + 8, fy + 26, fx + 18, fy + 31, m2);                      // шея
        for (int i = 0; i < 10; i++) {                                      // плечи
            int e = Math.min(i * 2, 18);
            g.fill(fx + 8 - e, fy + 30 + i, fx + 18 + e, fy + 31 + i, i < 5 ? m1 : m2);
        }
        g.setColor(r, gr, b, 1f);
        face(g, t, fx, fy, 26, false);
        g.setColor(1f, 1f, 1f, 1f);
        g.fill(fx, fy, fx + 26, fy + 26, overlay);
        g.fill(fx + 3, fy + 3, fx + 6, fy + 22, 0x55FFFFFF);
    }

    // ------------------------------------------------------------------- ввод

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int cx = cx(mx), cy = cy(my);
        if (closing) return true;
        if (noteOpen >= 0) { noteOpen = -1; playRustle(0.3f, 1.08f); return true; }
        if (button == 0) {
            if (in(cx, cy, CBX, CBY, CBW, CBH)) { startClose(); return true; }
            if (in(cx, cy, CW - 104, 1, 100, 10)) {
                int newPage = in(cx, cy, CW - 104, 1, 48, 10) ? 0 : 1;
                noteOpen = -1;
                if (newPage != page) {
                    page = newPage;
                    playFlip(0.55f, 1.0f);   // переложили страницу досье
                }
                return true;
            }
            if (in(cx, cy, MX, MY, MW, 12)) {
                int pages = Math.max(1, (d.medals.size() + MEDALS_PER_PAGE - 1) / MEDALS_PER_PAGE);
                medalPage = (medalPage + 1) % pages;
                if (pages > 1) playFlip(0.45f, 1.06f);
                return true;
            }
            if (in(cx, cy, BTX, BTY, BTW, BTH)) {
                ClientState.hudVisible = !ClientState.hudVisible;
                return true;
            }
            int visible = (NH - 18) / 13;
            for (int i = 0; i < visible; i++) {
                int idx = noteScroll + i;
                if (idx >= d.notes.size()) break;
                int y = NY + 16 + i * 13;
                if (d.notes.get(idx).status > 0 && in(cx, cy, NX + 2, y - 2, NW - 4, 13)) {
                    noteOpen = idx;
                    noteTextScroll = 0;
                    playFlip(0.5f, 1.0f);   // вытащили заметку из конспекта
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (noteOpen >= 0) {
            int step = (int) Math.signum(scrollY);
            if (step != 0) {
                int visibleRows = (218 - 36 - 18) / 9;
                int total = noteBodyLines(d.notes.get(noteOpen), 344 - 34).size();
                int maxScroll = Math.max(0, total - visibleRows);
                noteTextScroll = Math.max(0, Math.min(maxScroll, noteTextScroll - step));
            }
            return true;
        }
        if (in(cx(mx), cy(my), LX, LY, LW, LH)) {
            logScroll = Math.max(0, logScroll - (int) Math.signum(scrollY));
            return true;
        }
        if (in(cx(mx), cy(my), NX, NY, NW, NH)) {
            int visible = (NH - 18) / 13;
            int maxScroll = Math.max(0, d.notes.size() - visible);
            noteScroll = Math.max(0, Math.min(maxScroll, noteScroll - (int) Math.signum(scrollY)));
            return true;
        }
        if (in(cx(mx), cy(my), MX, MY, MW, MH)) {
            int pages = Math.max(1, (d.medals.size() + MEDALS_PER_PAGE - 1) / MEDALS_PER_PAGE);
            int step = (int) Math.signum(scrollY);
            int before = medalPage;
            medalPage = Math.floorMod(medalPage + step, pages);
            if (pages > 1 && medalPage != before) playFlip(0.4f, 1.1f);
            return true;
        }
        return super.mouseScrolled(mx, my, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == 256 && noteOpen >= 0) { noteOpen = -1; playRustle(0.3f, 1.08f); return true; }
        if (SovietCraftClient.journalKey != null && SovietCraftClient.journalKey.matches(key, scan)) {
            startClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }
}
