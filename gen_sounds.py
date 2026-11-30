"""
Синтез звуков мода SovietCraft: шуршание бумаги, удар печати, перелистывание.

Никаких внешних сэмплов и ffmpeg: звук считается из «физики» —
гранулярное крошение бумаги, модальные резонансы стола и короткая реверберация комнаты.

Запуск из корня проекта:  python gen_sounds.py
Нужны: numpy, soundfile (pip install numpy soundfile).

Результат: src/main/resources/assets/sovietcraft/sounds/*.ogg (моно, 48 кГц, Ogg Vorbis).
"""
import os
import numpy as np

try:
    import soundfile as sf
except ImportError:  # pragma: no cover
    sf = None

BASE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(BASE, "src/main/resources/assets/sovietcraft")
SOUNDS = os.path.join(RES, "sounds")

SR = 48000
rng = np.random.default_rng(20241130)


# ---------------------------------------------------------------- утилиты DSP

def t_axis(dur):
    return np.arange(int(round(dur * SR))) / SR


def spectrum_shape(x, f_lo, f_hi, tilt=0.0):
    """Мягкая полосовая окраска в частотной области: f_lo..f_hi, tilt (дБ/окт)."""
    n = len(x)
    if n == 0:
        return x
    spec = np.fft.rfft(x)
    freqs = np.fft.rfftfreq(n, 1.0 / SR)
    mask = np.ones_like(freqs)
    if f_lo and f_lo > 0:
        mask *= 1.0 / (1.0 + (f_lo / np.maximum(freqs, 1e-6)) ** 4)
    if f_hi and f_hi > 0:
        mask *= 1.0 / (1.0 + (freqs / f_hi) ** 4)
    if tilt:
        mask *= (np.maximum(freqs, 40.0) / 1000.0) ** (tilt / 6.02)
    return np.fft.irfft(spec * mask, n)


def modal(freq, decay, dur, phase=0.0, bend=1.0, bend_ms=25.0):
    """Затухающая мода с лёгким понижением высоты в первые bend_ms (как у живого удара)."""
    t = t_axis(dur)
    f = freq * (1.0 + (bend - 1.0) * np.exp(-t / (bend_ms / 1000.0)))
    ph = 2.0 * np.pi * np.cumsum(f) / SR + phase
    env = np.exp(-t / decay)
    env *= 1.0 - np.exp(-t / 0.0006)          # мягкая атака ~0.6 мс
    return np.sin(ph) * env


def noise_burst(dur, decay, attack=0.0004, seed=None):
    r = np.random.default_rng(seed) if seed is not None else rng
    t = t_axis(dur)
    env = np.exp(-t / decay) * (1.0 - np.exp(-t / attack))
    return r.standard_normal(len(t)) * env


def add_at(buf, start_s, sig):
    i = int(round(start_s * SR))
    if i >= len(buf):
        return
    j = min(len(buf), i + len(sig))
    buf[i:j] += sig[: j - i]


def reverb_ir(dur=0.18, decay=0.055, damp=4200, seed=7):
    """Короткий «комнатный» хвост: шум с экспоненциальным спадом и тёмным верхом."""
    r = np.random.default_rng(seed)
    t = t_axis(dur)
    ir = r.standard_normal(len(t)) * np.exp(-t / decay)
    ir = spectrum_shape(ir, 180.0, damp)
    ir[0] += 0.5                              # раннее отражение-щелчок
    return ir / (np.sqrt(np.sum(ir ** 2)) + 1e-9)


def room(x, wet=0.10, ir=None):
    if ir is None:
        ir = reverb_ir()
    wetsig = np.convolve(x, ir, mode="full")[: len(x)]
    return x + wet * wetsig * (np.max(np.abs(x)) + 1e-9) / (np.max(np.abs(wetsig)) + 1e-9)


def finish(x, peak=0.82, fade_in=0.003, fade_out=0.045, drive=1.15):
    """Мягкое ограничение, чистка низа, фейды, нормализация."""
    x = spectrum_shape(x, 45.0, 0.0)
    x = np.tanh(x * drive) / np.tanh(drive)
    n = len(x)
    fi = min(n, int(fade_in * SR))
    if fi > 1:
        x[:fi] *= np.linspace(0.0, 1.0, fi) ** 1.5
    fo = min(n, int(fade_out * SR))
    if fo > 1:
        x[-fo:] *= np.linspace(1.0, 0.0, fo) ** 1.8
    m = np.max(np.abs(x)) + 1e-9
    return x / m * peak


# ---------------------------------------------------------------- бумага

def crinkle(dur, n_grains, f_lo, f_hi, tau_ms, swish=0.55, body=0.18,
            rate_curve=None, seed=1, air_lo=750.0, air_hi=6800.0, air_tilt=-3.0):
    """Крошение бумаги: рой модальных «тиков» + воздушный свист + корпус папки.

    rate_curve(t01) -> 0..1 — плотность активности во времени (плавное начало, пик).
    """
    r = np.random.default_rng(seed)
    t = t_axis(dur)
    out = np.zeros_like(t)

    if rate_curve is None:
        def rate_curve(u):
            return np.clip(np.sin(np.pi * np.clip(u, 0, 1)) ** 0.55, 0.0, 1.0)

    # моменты «хрустов»: плотность промодулирована кривой активности
    cand = np.sort(r.random(n_grains * 3)) * dur
    accept = r.random(len(cand)) < rate_curve(cand / dur)
    times = cand[accept][:n_grains]
    times = np.sort(times)

    # короткие «заломы»: часть тиков идёт пачками (бумага сминается рывками)
    for i in range(len(times)):
        amp = float(np.exp(r.normal(0.0, 0.55))) * 0.6
        f = float(np.exp(r.uniform(np.log(f_lo), np.log(f_hi))))
        tau = float(tau_ms * np.exp(r.normal(0.0, 0.45))) / 1000.0
        g_dur = min(dur - times[i], max(0.012, tau * 6.0))
        if g_dur <= 0.002:
            continue
        ph = r.uniform(0, 2 * np.pi)
        # тон + обертон: бумага «щебечет», а не пищит одной частотой
        g = modal(f, tau, g_dur, phase=ph, bend=1.0)
        g += 0.45 * modal(f * 1.62, tau * 0.6, g_dur, phase=r.uniform(0, 6.28))
        g += 0.25 * modal(f * 0.72, tau * 1.3, g_dur, phase=r.uniform(0, 6.28))
        # пылевой призвук внутри тика
        g += 0.20 * spectrum_shape(noise_burst(g_dur, tau * 0.8, seed=1000 + i), f * 0.8, f * 3.0)
        add_at(out, times[i], g * amp)

    # воздушный слой: трение листа о лист
    air = r.standard_normal(len(t))
    air = spectrum_shape(air, air_lo, air_hi, tilt=air_tilt)
    mod = np.convolve(r.standard_normal(len(t)), np.ones(220) / 220.0, mode="same")
    mod = (mod - mod.min()) / (np.ptp(mod) + 1e-9)
    out += swish * air * (0.25 + 0.75 * mod) * rate_curve(t / dur)

    # корпус: папка/стол отдаёт низким «бум»
    if body:
        thud = modal(float(r.uniform(78, 120)), 0.075, dur, bend=1.12)
        thud *= np.exp(-t / (dur * 0.55))
        out += body * thud

    return out


def make_paper_rustle(seed, dur, n_grains, f_lo=1700, f_hi=8200, tau=7.0,
                      swish=0.55, body=0.16, peak=0.78, wet=0.09,
                      air_lo=750.0, air_hi=6800.0, air_tilt=-3.0, drive=1.0):
    x = crinkle(dur, n_grains, f_lo, f_hi, tau, swish=swish, body=body, seed=seed,
                air_lo=air_lo, air_hi=air_hi, air_tilt=air_tilt)
    x = room(x, wet=wet)
    return finish(x, peak=peak, fade_out=0.06, drive=drive)


def make_page_flip(seed, dur=0.22):
    """Перелистывание: быстрый свист с ударом в начале и щелчком в конце."""
    r = np.random.default_rng(seed)
    t = t_axis(dur)
    x = np.zeros_like(t)

    # рывок листа: шум с нарастающей и опадающей огибающей
    swipe = spectrum_shape(r.standard_normal(len(t)), 900.0, 11000.0, tilt=-3.0)
    env = np.clip(t / 0.02, 0, 1) ** 2 * np.exp(-np.maximum(t - 0.022, 0) / 0.045)
    x += 0.85 * swipe * env

    # пара острых заломов
    for k in range(7):
        st = float(r.uniform(0.004, dur * 0.85))
        f = float(r.uniform(2300, 7000))
        g = modal(f, 0.006, 0.03, phase=r.uniform(0, 6.28))
        add_at(x, st, g * r.uniform(0.15, 0.4))

    # «шлёпок» листа в конце
    slap = spectrum_shape(noise_burst(0.05, 0.012, seed=seed + 9), 700.0, 5200.0)
    add_at(x, dur - 0.055, slap * 0.35)
    add_at(x, dur - 0.055, modal(150.0, 0.02, 0.06) * 0.12)

    x = room(x, wet=0.07)
    return finish(x, peak=0.62, fade_out=0.05, drive=1.05)


# ---------------------------------------------------------------- печать

def make_stamp(seed, weight=1.0, peak=0.86):
    """Удар резиновой печати по бумаге на деревянном столе.

    Слои: щелчок контакта → низ «тук» (резонанс стола) → моды дерева/корпуса →
    сжатие бумаги → мелкое крошение после удара → хвост комнаты.
    """
    r = np.random.default_rng(seed)
    dur = 0.30
    t = t_axis(dur)
    x = np.zeros_like(t)

    # 1) контакт: очень короткий широкополосный щелчок
    click = spectrum_shape(noise_burst(0.012, 0.0016, attack=0.00008, seed=seed + 1),
                           900.0, 12000.0)
    add_at(x, 0.0, click * 0.55)

    # 2) низкий «тук»: тело стола, с понижением тона
    body = np.zeros_like(t)
    for f, d, a in ((88.0, 0.115, 1.00), (131.0, 0.085, 0.55),
                    (196.0, 0.055, 0.32), (262.0, 0.038, 0.18)):
        body += a * modal(f * weight, d, dur, phase=r.uniform(0, 6.28), bend=1.14, bend_ms=22.0)
    body *= np.exp(-t / 0.26)
    x += 0.85 * body

    # 3) моды дерева/корпуса печати — короткий деревянный призвук
    for f, d, a in ((430.0, 0.020, 0.16), (720.0, 0.012, 0.09), (1180.0, 0.008, 0.05)):
        x += a * modal(f * weight ** 0.5, d, dur, phase=r.uniform(0, 6.28))

    # 4) сжатие бумаги под печатью
    squish = spectrum_shape(noise_burst(0.06, 0.016, attack=0.0007, seed=seed + 2), 260.0, 2600.0)
    add_at(x, 0.002, squish * 0.22)

    # 5) бумага крошится вслед за ударом
    rub = crinkle(0.16, 70, 1400.0, 5200.0, 5.0, swish=0.25, body=0.0,
                  rate_curve=lambda u: np.exp(-4.0 * u), seed=seed + 3)
    add_at(x, 0.012, rub * 0.16)

    # 6) комната
    x = room(x, wet=0.13, ir=reverb_ir(0.20, 0.05, 3200, seed=seed + 4))
    x = spectrum_shape(x, 55.0, 0.0)
    return finish(x, peak=peak, fade_in=0.0008, fade_out=0.08, drive=1.35)


# ---------------------------------------------------------------- запись

def write(name, sig):
    if sf is None:
        raise SystemExit("нужен soundfile: pip install numpy soundfile")
    os.makedirs(SOUNDS, exist_ok=True)
    path = os.path.join(SOUNDS, name + ".ogg")
    sig = np.asarray(sig, dtype=np.float32)
    sig = np.clip(sig, -1.0, 1.0)
    sf.write(path, sig, SR, format="OGG", subtype="VORBIS")
    peak = float(np.max(np.abs(sig)))
    rms = float(np.sqrt(np.mean(sig ** 2)))
    print(f"  {name:16s} {len(sig)/SR:.2f} с  peak {peak:.2f}  rms {rms:.3f}")


def build():
    print("звуки →", os.path.relpath(SOUNDS, BASE))
    # шуршание: три варианта одного события — разная плотность и характер
    write("paper_rustle", make_paper_rustle(11, 0.40, 380, 1250, 5000, 6.5, 0.32, 0.18))
    write("paper_rustle2", make_paper_rustle(23, 0.32, 250, 1500, 6200, 5.0, 0.28, 0.10, peak=0.72))
    write("paper_rustle3", make_paper_rustle(37, 0.48, 520, 1050, 4400, 8.0, 0.36, 0.24, peak=0.80))
    # перелистывание листа
    write("page_flip", make_page_flip(51, 0.22))
    write("page_flip2", make_page_flip(67, 0.19))
    # удар печати: тяжёлый и чуть легче
    write("stamp_hit", make_stamp(101, weight=1.00, peak=0.86))
    write("stamp_hit2", make_stamp(113, weight=1.12, peak=0.80))


if __name__ == "__main__":
    build()
