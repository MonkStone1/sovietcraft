package ru.sovietcraft.client.fx;

import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import ru.sovietcraft.ModSounds;

/**
 * Звук и анимация «Личного дела»: шуршание бумаги, шелест страниц и удар печати.
 * Микро-вариации тона и громкости не дают одному сэмплу звучать «пулемётом»,
 * а антиспам-пауза склеивает частые клики в один шорох.
 */
public final class JournalFx {
    /** -Dsovietcraft.reducedMotion=true выключает анимации и ставит печать сразу на место. */
    public static final boolean ANIMATE = !Boolean.getBoolean("sovietcraft.reducedMotion");
    public static final long OPEN_MS = 300L, CLOSE_MS = 220L, STAMP_DELAY_MS = 220L, STAMP_MS = 120L;
    private static final float PITCH_JITTER = 0.045f, VOLUME_JITTER = 0.08f;
    private static final long RUSTLE_GAP_MS = 90L, FLIP_GAP_MS = 110L;

    private final RandomSource rnd = RandomSource.create();
    private long lastRustle, lastFlip;

    /** 0 — печати ещё нет, 1 — уже стоит на месте. */
    public static float stampPhase(long animStart, long now, boolean closing) {
        if (!ANIMATE || closing) return 1f;
        return Math.max(0f, Math.min(1f, (now - animStart - STAMP_DELAY_MS) / (float) STAMP_MS));
    }

    public static float easeOutCubic(float t) {
        float u = 1f - t;
        return 1f - u * u * u;
    }

    /** Шуршание бумаги: папку достали из стола или закрывают. */
    public void rustle(float volume, float pitch) {
        if (!canPlay()) return;
        long now = System.currentTimeMillis();
        if (now - lastRustle < RUSTLE_GAP_MS) return;
        lastRustle = now;
        play(ModSounds.PAPER_RUSTLE, volume, pitch);
    }

    /** Шелест перелистываемой страницы. */
    public void flip(float volume, float pitch) {
        if (!canPlay()) return;
        long now = System.currentTimeMillis();
        if (now - lastFlip < FLIP_GAP_MS) return;
        lastFlip = now;
        play(ModSounds.PAGE_FLIP, volume, pitch);
    }

    private static boolean canPlay() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.level != null;
    }

    /** Удар печати: низкий «тук» плюс дрожь бумаги; чуть тяжелее при плохой репутации. */
    public void stamp(int rating) {
        Minecraft mc = Minecraft.getInstance();
        if (!canPlay()) return;
        float volume = rating < 0 ? 0.85f : 0.75f;
        float pitch = (rating < 0 ? 0.94f : 1.0f) * jitter(PITCH_JITTER);
        mc.level.playLocalSound(mc.player.getX(), mc.player.getY(), mc.player.getZ(),
            ModSounds.STAMP_HIT, SoundSource.PLAYERS, volume, pitch, false);
    }

    private void play(SoundEvent event, float volume, float pitch) {
        Minecraft mc = Minecraft.getInstance();
        mc.level.playLocalSound(mc.player.getX(), mc.player.getY(), mc.player.getZ(),
            event, SoundSource.PLAYERS, volume * jitter(VOLUME_JITTER), pitch * jitter(PITCH_JITTER), false);
    }

    private float jitter(float amount) {
        return 1f + rnd.nextFloat() * 2f * amount - amount;
    }
}
