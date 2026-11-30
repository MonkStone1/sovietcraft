"""Текстуры плакатов, картин, блоков и предметов городской жизни + звуки-заглушки.
Запуск из корня проекта: python gen_props.py
Нужен Pillow >= 9 (для .ogg ещё ffmpeg).
Все рисунки рисуются в 4x разрешении и уменьшаются -> гладкие края."""
import os, math, random, subprocess
from functools import lru_cache
from PIL import Image, ImageDraw, ImageFont

BASE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(BASE, "src/main/resources/assets/sovietcraft")
random.seed(7)

SS = 4            # коэффициент сглаживания
PAINT_PX = 64     # пикселей на блок у картин и плакатов
BLOCK_PX = 32     # размер текстур блоков (16 = ванильный)
ITEM_PX = 32      # размер текстур предметов

RED=(190,30,30); DK=(120,20,20); CREAM=(240,228,190); BLK=(30,28,26); GOLD=(222,176,40)
GRN=(52,110,60); BLUE=(40,70,130); BRN=(110,72,40); GRY=(120,120,125); WHITE=(240,240,240)
SKIN=(224,176,136); WOOD=(122,80,42)

FONTS = ["DejaVuSans-Bold.ttf", "arialbd.ttf", "Arial Bold.ttf", "LiberationSans-Bold.ttf",
         "NotoSans-Bold.ttf", "/System/Library/Fonts/Supplemental/Arial Bold.ttf"]


# ================================================================ утилиты
def mix(c0, c1, t):
    return tuple(int(c0[i] + (c1[i] - c0[i]) * t) for i in range(3))

def shade(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c[:3])

@lru_cache(maxsize=None)
def get_font(px):
    for n in FONTS:
        try:
            return ImageFont.truetype(n, px)
        except OSError:
            continue
    return None

def out(path, im):
    p = os.path.join(RES, path)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    im.save(p)

def add_noise(im, amt):
    px = im.load()
    W, H = im.size
    for y in range(H):
        for x in range(W):
            c = px[x, y]
            if len(c) == 4 and c[3] == 0:
                continue
            n = random.randint(-amt, amt)
            px[x, y] = tuple(max(0, min(255, v + n)) for v in c[:3]) + tuple(c[3:])
    return im


class Art:
    """Холст. Координаты — «логические» (lg единиц на блок), размер на выходе — px на блок."""
    def __init__(self, w, h, lg, bg, px=None, mode="RGB"):
        px = px or lg
        self.W, self.H = w * lg, h * lg
        self.k = px * SS / lg
        self.mode = mode
        self.size = (w * px, h * px)
        self.im = Image.new(mode, (w * px * SS, h * px * SS), bg)
        self.d = ImageDraw.Draw(self.im)

    # --- внутреннее
    def _p(self, pts): return [(x * self.k, y * self.k) for x, y in pts]
    def _w(self, w): return max(1, int(round(w * self.k)))
    def _box(self, x0, y0, x1, y1):
        x0, x1 = sorted((x0, x1)); y0, y1 = sorted((y0, y1))
        return [x0 * self.k, y0 * self.k, max(x0 * self.k, x1 * self.k - 1), max(y0 * self.k, y1 * self.k - 1)]
    def _merge(self, ov):
        self.im = Image.alpha_composite(self.im.convert("RGBA"), ov).convert(self.mode)
        self.d = ImageDraw.Draw(self.im)

    # --- примитивы
    def rect(self, x0, y0, x1, y1, fill=None, outline=None, w=1):
        self.d.rectangle(self._box(x0, y0, x1, y1), fill=fill, outline=outline, width=self._w(w))
    def rrect(self, x0, y0, x1, y1, r, fill=None, outline=None, w=1):
        self.d.rounded_rectangle(self._box(x0, y0, x1, y1), radius=r * self.k, fill=fill,
                                 outline=outline, width=self._w(w))
    def ell(self, x0, y0, x1, y1, fill=None, outline=None, w=1):
        self.d.ellipse(self._box(x0, y0, x1, y1), fill=fill, outline=outline, width=self._w(w))
    def poly(self, pts, fill=None, outline=None, w=1):
        P = self._p(pts)
        if fill is not None:
            self.d.polygon(P, fill=fill)
        if outline is not None:
            self.d.line(P + [P[0]], fill=outline, width=self._w(w), joint="curve")
    def line(self, pts, fill, w=1):
        self.d.line(self._p(pts), fill=fill, width=self._w(w), joint="curve")
    def pie(self, box, a0, a1, fill):
        self.d.pieslice(self._box(*box), a0, a1, fill=fill)
    def arc(self, box, a0, a1, fill, w=1):
        self.d.arc(self._box(*box), a0, a1, fill=fill, width=self._w(w))
    def star(self, cx, cy, r, fill, outline=None, w=.5):
        pts = []
        for i in range(10):
            ang = -math.pi / 2 + i * math.pi / 5
            rr = r if i % 2 == 0 else r * .42
            pts.append((cx + rr * math.cos(ang), cy + rr * math.sin(ang)))
        self.poly(pts, fill=fill, outline=outline, w=w)
    def vgrad(self, x0, y0, x1, y1, c0, c1):
        ya, yb = int(y0 * self.k), int(y1 * self.k)
        n = max(1, yb - ya)
        for yy in range(ya, yb):
            self.d.line([(x0 * self.k, yy), (x1 * self.k - 1, yy)], fill=mix(c0, c1, (yy - ya) / n))

    # --- полупрозрачные эффекты
    def tpoly(self, pts, color, alpha):
        ov = Image.new("RGBA", self.im.size, (0, 0, 0, 0))
        ImageDraw.Draw(ov).polygon(self._p(pts), fill=tuple(color[:3]) + (int(alpha),))
        self._merge(ov)
    def tell(self, x0, y0, x1, y1, color, alpha):
        ov = Image.new("RGBA", self.im.size, (0, 0, 0, 0))
        ImageDraw.Draw(ov).ellipse(self._box(x0, y0, x1, y1), fill=tuple(color[:3]) + (int(alpha),))
        self._merge(ov)
    def halo(self, cx, cy, r, color, amax=150, steps=14):
        ov = Image.new("RGBA", self.im.size, (0, 0, 0, 0))
        od = ImageDraw.Draw(ov)
        for i in range(steps):
            rr = r * (1 - i / steps)
            al = int(amax * ((i + 1) / steps) ** 1.6)
            od.ellipse([(cx - rr) * self.k, (cy - rr) * self.k, (cx + rr) * self.k, (cy + rr) * self.k],
                       fill=tuple(color[:3]) + (al,))
        self._merge(ov)

    # --- текст (если шрифта нет — рисуем «буквы» плашками)
    def text(self, s, cx, cy, maxw, size, fill, minsize=4):
        while True:
            f = get_font(max(4, int(size * self.k)))
            if f is None:
                step = size * .62
                if len(s) * step > maxw and size > minsize:
                    size -= .5; continue
                x = cx - len(s) * step / 2
                for ch in s:
                    if ch != " ":
                        self.rect(x, cy - size * .35, x + step * .72, cy + size * .35, fill=fill)
                    x += step
                return
            bb = self.d.textbbox((0, 0), s, font=f)
            if (bb[2] - bb[0]) / self.k <= maxw or size <= minsize:
                break
            size -= .5
        self.d.text((cx * self.k - (bb[0] + bb[2]) / 2, cy * self.k - (bb[1] + bb[3]) / 2), s, font=f, fill=fill)

    def finish(self):
        return self.im.resize(self.size, Image.LANCZOS)


def save(path, a, noise=0):
    im = a.finish()
    if noise:
        add_noise(im, noise)
    out(path, im)


def frame(a, col=(104, 68, 32), w=4):
    W, H = a.W, a.H
    a.rect(0, 0, W, H, outline=col, w=w)
    a.rect(0, 0, W, H, outline=shade(col, .5), w=1)
    a.rect(1, 1, W - 1, H - 1, outline=shade(col, 1.3), w=1)
    a.rect(w - 1, w - 1, W - w + 1, H - w + 1, outline=shade(col, .45), w=1)

def weave(a, x0, y0, x1, y1, c1, c2, s=2):
    a.rect(x0, y0, x1, y1, fill=c1)
    for yy in range(int(y0), int(y1), s):
        for xx in range(int(x0), int(x1), s):
            if ((xx // s) + (yy // s)) % 2 == 0:
                a.rect(xx, yy, min(xx + s, x1), min(yy + s, y1), fill=c2)

def diamond(a, cx, cy, rx, ry, fill, outline=None, w=1):
    a.poly([(cx, cy - ry), (cx + rx, cy), (cx, cy + ry), (cx - rx, cy)], fill=fill, outline=outline, w=w)

def wood(a, x0, y0, x1, y1, base, lines=8, gw=.3, vertical=False):
    a.rect(x0, y0, x1, y1, fill=base)
    for _ in range(lines):
        c = shade(base, random.choice((.8, .88, 1.1, 1.16)))
        if vertical:
            x = random.uniform(x0, x1); l = (y1 - y0) * random.uniform(.4, 1); s = random.uniform(y0, y1 - l)
            a.line([(x, s), (x + random.uniform(-.4, .4), s + l / 2), (x, s + l)], fill=c, w=gw)
        else:
            y = random.uniform(y0, y1); l = (x1 - x0) * random.uniform(.4, 1); s = random.uniform(x0, x1 - l)
            a.line([(s, y), (s + l / 2, y + random.uniform(-.4, .4)), (s + l, y)], fill=c, w=gw)

def rivet(a, x, y, r=.55, base=(150,160,190)):
    a.ell(x - r - .15, y - r - .15, x + r + .15, y + r + .15, fill=shade(base, .4))
    a.ell(x - r, y - r, x + r, y + r, fill=base)
    a.ell(x - r * .6, y - r * .7, x, y - r * .1, fill=shade(base, 1.4))


# ================================================================ КАРТИНЫ (3x2 = 192x128 и т.д.)
def carpet():
    a = Art(3, 2, 64, (120, 24, 30), px=PAINT_PX)
    W, H = a.W, a.H
    weave(a, 0, 0, W, H, (122, 24, 30), (132, 30, 36))
    a.rect(3, 3, W - 3, H - 3, outline=GOLD, w=2)
    weave(a, 6, 6, W - 6, H - 6, (96, 14, 24), (106, 18, 30))
    for x in range(32, W - 20, 16):                                   # орнамент каймы
        for y in (11, H - 11):
            diamond(a, x, y, 4, 4, CREAM, GOLD, .8); diamond(a, x, y, 1.6, 1.6, RED)
    for y in range(32, H - 20, 16):
        for x in (11, W - 11):
            diamond(a, x, y, 4, 4, CREAM, GOLD, .8); diamond(a, x, y, 1.6, 1.6, RED)
    for cx in (11, W - 11):
        for cy in (11, H - 11):
            a.star(cx, cy, 4.4, GOLD, (120, 80, 10))
    a.rect(17, 17, W - 17, H - 17, outline=GOLD, w=1.5)
    weave(a, 18.5, 18.5, W - 18.5, H - 18.5, (150, 34, 38), (162, 42, 44))
    for sx, x0 in ((1, 18.5), (-1, W - 18.5)):                        # уголки поля
        for sy, y0 in ((1, 18.5), (-1, H - 18.5)):
            a.poly([(x0, y0), (x0 + sx * 30, y0), (x0, y0 + sy * 22)], fill=(100, 16, 26), outline=GOLD, w=1)
            a.ell(x0 + sx * 7 - 2, y0 + sy * 6 - 2, x0 + sx * 7 + 2, y0 + sy * 6 + 2, fill=CREAM, outline=GOLD, w=.5)
    cx, cy = W / 2, H / 2
    diamond(a, cx, cy, 46, 34, (36, 92, 52), GOLD, 1.6)               # центральный медальон
    diamond(a, cx, cy, 38, 28, None, CREAM, 1)
    diamond(a, cx, cy, 28, 21, CREAM, GOLD, 1)
    diamond(a, cx, cy, 20, 15, (160, 32, 36), GOLD, 1)
    diamond(a, cx, cy, 12, 9, (36, 92, 52), CREAM, .8)
    a.star(cx, cy, 7, GOLD, (130, 90, 10))
    for x in (34, W - 34):                                            # боковые ромбы
        diamond(a, x, cy, 12, 17, CREAM, GOLD, 1)
        diamond(a, x, cy, 7, 10, (160, 32, 36), GOLD, .8)
        a.ell(x - 2, cy - 2, x + 2, cy + 2, fill=GOLD)
    for x in (cx - 24, cx + 24):
        for y in (24, H - 24):
            a.ell(x - 2, y - 2, x + 2, y + 2, fill=GOLD)
    frame(a, (70, 20, 20), 2)
    save("textures/painting/carpet.png", a)


def fir(a, x, base, h, dark, light):
    n = max(4, int(h / 6)); step = h * .88 / n
    a.rect(x - h * .025, base - h * .14, x + h * .025, base, fill=shade(dark, .6))
    for t in range(n):
        y0 = base - h + t * step; y1 = y0 + step * 1.9
        hw = (t + 1.3) / (n + .3) * h * .27; ym = (y0 + y1) / 2
        pts = [(x, y0), (x + hw * .55 + random.uniform(-.5, .5), ym), (x + hw, y1)]
        for i in range(1, 5):
            pts.append((x + hw - 2 * hw * i / 5, y1 - (i % 2) * random.uniform(1, 2.2)))
        pts += [(x - hw, y1), (x - hw * .55 + random.uniform(-.5, .5), ym)]
        a.poly(pts, fill=dark)
        a.poly([(x, y0 + .5), (x + hw * .55, ym), (x + hw * .95, y1 - 2.4), (x, y1 - 2.4)], fill=light)

def bear(a, x, y, s, d=1):
    fur = (118, 78, 42); dark = (62, 40, 20); lite = (168, 122, 74)
    X = lambda v: x + d * v * s
    Y = lambda v: y + v * s
    for lx in (-11, -6, 5, 10):
        a.rect(X(lx), Y(-7), X(lx + 4), Y(0), fill=dark)
    a.ell(X(-14), Y(-19), X(11), Y(-4), fill=fur, outline=dark, w=.5)
    a.ell(X(-6), Y(-20), X(7), Y(-10), fill=lite)
    for i in range(6):
        a.line([(X(-10 + i * 3), Y(-15)), (X(-9 + i * 3), Y(-11))], fill=dark, w=.3)
    a.ell(X(8.5), Y(-26), X(12), Y(-22), fill=dark)
    a.ell(X(15), Y(-26), X(18.5), Y(-22), fill=dark)
    a.ell(X(7), Y(-23), X(21), Y(-9), fill=fur, outline=dark, w=.5)
    a.ell(X(15), Y(-17), X(23), Y(-10), fill=(192, 152, 102), outline=dark, w=.4)
    a.ell(X(21), Y(-17), X(23.5), Y(-14.5), fill=BLK)
    a.ell(X(15.5), Y(-20), X(17.5), Y(-18), fill=BLK)

def trunk(a, x, w, col):
    H = a.H
    a.rect(x - w / 2, 0, x + w / 2, H, fill=col)
    a.rect(x + w * .1, 0, x + w / 2, H, fill=shade(col, 1.35))
    a.rect(x - w / 2, 0, x - w * .25, H, fill=shade(col, .62))
    for _ in range(int(w * 2)):
        xx = x - w / 2 + random.uniform(0, w)
        a.line([(xx, 0), (xx + random.uniform(-1, 1), H)], fill=shade(col, random.choice((.7, 1.2))), w=.6)
    for _ in range(46):
        xx = x - w / 2 + random.uniform(0, w * .8); yy = random.uniform(0, H)
        a.line([(xx, yy), (xx + random.uniform(1, 3), yy)], fill=shade(col, .5), w=.5)

def foliage(a, x, n=16):
    for _ in range(n):
        cx = x + random.uniform(-26, 26); cy = random.uniform(0, 18); r = random.uniform(4, 8)
        a.ell(cx - r, cy - r * .7, cx + r, cy + r * .7, fill=random.choice(((24, 64, 38), (34, 84, 46), (20, 52, 32))))

def forest_morning():
    a = Art(3, 2, 64, (150, 190, 150), px=PAINT_PX)
    W, H = a.W, a.H
    a.vgrad(0, 0, W, 76, (252, 232, 176), (206, 224, 200))
    a.halo(120, 34, 46, (255, 246, 205), 190)
    for x in range(-4, W + 8, 8):                                     # дальний лес
        fir(a, x + random.uniform(-2, 2), 66 + random.uniform(-2, 2), random.uniform(26, 34), (118, 150, 126), (140, 168, 142))
    a.tpoly([(0, 54), (W, 54), (W, 80), (0, 80)], (238, 242, 222), 120)
    for x in range(-2, W + 12, 14):                                   # средний лес
        fir(a, x + random.uniform(-3, 3), 78 + random.uniform(-2, 2), random.uniform(40, 50), (46, 90, 58), (72, 122, 78))
    a.vgrad(0, 76, W, H, (104, 144, 84), (50, 86, 42))
    for _ in range(160):
        x = random.uniform(0, W); y = random.uniform(80, H)
        a.line([(x, y), (x + random.uniform(-1, 1), y - random.uniform(2, 4))], fill=random.choice(((130, 170, 90), (40, 74, 36))), w=.5)
    sy = lambda x: 100 - (x - 34) * 26 / 116
    a.poly([(34, 100), (150, 74), (152, 86), (36, 113)], fill=(84, 56, 32))     # поваленное бревно
    for _ in range(22):
        x = random.uniform(40, 146); y = sy(x) + random.uniform(3, 10)
        a.line([(x, y), (x + random.uniform(4, 10), y - 1.5)], fill=(52, 34, 20), w=.7)
    a.line([(34, 100), (150, 74)], fill=(140, 100, 60), w=1.6)
    a.line([(36, 113), (152, 86)], fill=(40, 26, 14), w=1.4)
    a.ell(146, 74, 156, 86, fill=(196, 156, 100), outline=(60, 40, 20), w=.8)
    a.ell(149, 77, 153, 83, outline=(150, 112, 66), w=.6)
    for bx, s, d in ((56, .62, -1), (74, .56, 1), (100, 1.1, -1), (134, .58, -1)):
        bear(a, bx, sy(bx) + 1.5, s, d)
    for _ in range(46):                                                # папоротники
        bx = random.uniform(0, W); by = random.uniform(112, H)
        for ang in (-.7, 0, .7):
            a.line([(bx, by), (bx + 6 * math.sin(ang), by - 7 * math.cos(ang))], fill=random.choice(((30, 82, 40), (46, 104, 52))), w=.9)
    trunk(a, 14, 14, (92, 58, 32)); trunk(a, 178, 12, (86, 54, 30))
    foliage(a, 14); foliage(a, 178)
    for dx in (0, 22, 46):                                             # лучи солнца
        a.tpoly([(114 + dx * .2, 30), (126 + dx * .2, 30), (96 + dx * 1.6 + 30, H), (60 + dx * 1.6 + 30, H)], (255, 244, 200), 26)
    frame(a, (96, 64, 30), 3)
    save("textures/painting/bear.png", a)


def leader():
    a = Art(1, 2, 64, (190, 36, 36), px=PAINT_PX)
    a.vgrad(0, 0, 64, 128, (196, 40, 38), (136, 22, 26))
    a.rect(5, 5, 59, 123, fill=CREAM, outline=GOLD, w=1.5)
    a.vgrad(9, 9, 55, 93, (160, 178, 158), (96, 116, 102))
    a.halo(32, 40, 24, (235, 240, 225), 140)
    a.poly([(9, 93), (9, 76), (18, 68), (26, 64), (38, 64), (46, 68), (55, 76), (55, 93)], fill=(66, 82, 66), outline=(30, 40, 30), w=.8)
    a.poly([(24, 64), (32, 80), (40, 64)], fill=WHITE)                         # рубашка
    a.poly([(22, 64), (32, 84), (26, 66)], fill=(52, 66, 52), outline=(30, 40, 30), w=.6)   # лацканы
    a.poly([(42, 64), (32, 84), (38, 66)], fill=(52, 66, 52), outline=(30, 40, 30), w=.6)
    a.poly([(31, 70), (33, 70), (34.5, 83), (32, 86), (29.5, 83)], fill=RED, outline=DK, w=.5)  # галстук
    a.rect(27, 54, 37, 66, fill=(190, 142, 106))                              # шея
    a.ell(19, 38, 23.5, 49, fill=(210, 160, 122), outline=(150, 100, 70), w=.5)   # уши
    a.ell(40.5, 38, 45, 49, fill=(210, 160, 122), outline=(150, 100, 70), w=.5)
    a.ell(21, 24, 43, 61, fill=SKIN, outline=(150, 100, 70), w=.6)            # лицо
    a.pie((20, 20, 44, 44), 190, 350, (176, 178, 176))                        # седина
    a.ell(23, 22, 41, 30, fill=(176, 178, 176))
    a.pie((21, 24, 43, 61), 20, 90, (200, 154, 116))                          # тень на скуле
    for ex in (25.5, 34.5):                                                    # глаза
        a.ell(ex, 40, ex + 4.2, 43.2, fill=WHITE, outline=(80, 60, 50), w=.4)
        a.ell(ex + 1.2, 40.4, ex + 3.2, 42.8, fill=(60, 44, 30))
        a.line([(ex - .5, 38.6), (ex + 4.6, 38)], fill=(110, 110, 110), w=.9)  # брови
    a.line([(32, 43), (31, 49), (33.4, 50)], fill=(170, 120, 90), w=.7)       # нос
    a.poly([(26, 52), (32, 50.5), (38, 52), (36, 55), (32, 53.8), (28, 55)], fill=(150, 150, 150), outline=(110, 110, 110), w=.4)  # усы
    a.line([(29, 56.5), (35, 56.5)], fill=(120, 60, 56), w=.7)                # рот
    a.star(18, 80, 3.2, GOLD, (130, 90, 10)); a.rect(16.5, 83, 19.5, 87, fill=RED)  # награды
    a.star(46, 80, 3.2, RED, DK); a.rect(44.5, 83, 47.5, 87, fill=GOLD)
    a.rect(9, 9, 55, 93, outline=(40, 50, 40), w=1)
    a.rect(9, 98, 55, 118, fill=(120, 20, 24), outline=GOLD, w=1)             # табличка
    a.star(32, 108, 6, GOLD, (130, 90, 10))
    a.line([(13, 108), (24, 108)], fill=CREAM, w=1); a.line([(40, 108), (51, 108)], fill=CREAM, w=1)
    frame(a, GOLD, 2)
    save("textures/painting/leader.png", a)


def limb(a, p0, p1, w):
    a.line([p0, p1], fill=(110, 115, 130), w=w + 1.4)
    a.line([p0, p1], fill=(238, 240, 246), w=w)

def cosmonaut():
    a = Art(2, 2, 64, (4, 8, 34), px=PAINT_PX)
    a.vgrad(0, 0, 128, 128, (3, 6, 28), (22, 34, 86))
    for _ in range(120):
        x = random.uniform(0, 128); y = random.uniform(0, 100); r = random.choice((.3, .4, .5, .7))
        a.ell(x - r, y - r, x + r, y + r, fill=random.choice(((255, 255, 225), (200, 220, 255), (255, 230, 200))))
    for _ in range(7):
        x = random.uniform(4, 124); y = random.uniform(4, 70)
        a.line([(x - 2, y), (x + 2, y)], fill=(255, 255, 235), w=.3); a.line([(x, y - 2), (x, y + 2)], fill=(255, 255, 235), w=.3)
    a.halo(110, 160, 94, (110, 170, 255), 120)                                 # Земля
    a.ell(30, 80, 190, 240, fill=(28, 78, 160), outline=(130, 190, 255), w=1.2)
    a.tell(44, 90, 150, 190, (90, 160, 240), 70)
    a.poly([(76, 102), (88, 94), (104, 92), (122, 95), (138, 104), (128, 112), (112, 108), (100, 114), (88, 112)],
           fill=(62, 138, 72), outline=(34, 90, 44), w=.6)
    a.poly([(96, 124), (108, 120), (116, 130), (112, 146), (102, 150), (98, 138)], fill=(70, 144, 76), outline=(34, 90, 44), w=.6)
    a.ell(100, 125, 110, 133, fill=(200, 180, 100))
    for box in ((84, 116, 102, 121), (118, 110, 138, 116), (70, 128, 90, 133), (116, 150, 140, 156)):
        a.tell(*box, (255, 255, 255), 170)
    # ракета «Восток»
    for x0 in (12, 30):
        a.rect(x0, 38, x0 + 6, 66, fill=(206, 209, 220), outline=(110, 115, 130), w=.6)
        a.poly([(x0, 38), (x0 + 3, 31), (x0 + 6, 38)], fill=(206, 209, 220), outline=(110, 115, 130), w=.6)
        a.poly([(x0 + 1, 66), (x0 + 5, 66), (x0 + 4, 70), (x0 + 2, 70)], fill=(50, 50, 58))
        a.poly([(x0 + 1, 70), (x0 + 5, 70), (x0 + 3, 82)], fill=(255, 150, 30))
    a.rect(18, 28, 30, 70, fill=(228, 230, 238), outline=(110, 115, 130), w=.7)
    a.rect(18, 28, 21, 70, fill=(190, 194, 208))
    a.poly([(18, 28), (24, 12), (30, 28)], fill=(228, 230, 238), outline=(110, 115, 130), w=.7)
    a.poly([(21, 19), (24, 12), (27, 19)], fill=RED)
    a.ell(21.5, 34, 26.5, 39, fill=(60, 110, 190), outline=(110, 115, 130), w=.6)
    a.rect(18, 56, 30, 59, fill=RED)
    a.poly([(19, 70), (29, 70), (28, 75), (20, 75)], fill=(50, 50, 58))
    a.poly([(20, 75), (28, 75), (24, 96)], fill=(255, 150, 30)); a.poly([(22, 75), (26, 75), (24, 88)], fill=(255, 235, 110))
    # спутник
    for ex, ey in ((16, 94), (14, 101), (14, 107), (16, 114)):
        a.line([(40, 104), (ex, ey)], fill=(205, 205, 215), w=.6)
    a.ell(36, 100, 44, 108, fill=(190, 195, 205), outline=(110, 115, 130), w=.6)
    a.ell(37.5, 101, 40, 103.5, fill=WHITE)
    # трос и космонавт
    a.line([(77, 60), (62, 72), (48, 68), (36, 52)], fill=(150, 156, 175), w=.9)
    a.rrect(78, 36, 98, 60, 3, fill=(170, 175, 188), outline=(100, 105, 120), w=.7)
    limb(a, (82, 62), (76, 80), 7); limb(a, (90, 62), (100, 78), 7)
    a.ell(71.5, 78, 80.5, 84, fill=(86, 88, 100), outline=(40, 40, 50), w=.5)
    a.ell(96, 75, 105, 81, fill=(86, 88, 100), outline=(40, 40, 50), w=.5)
    a.rrect(77, 38, 95, 64, 4, fill=(238, 240, 246), outline=(110, 115, 130), w=.8)
    a.rect(78, 58, 94, 60.5, fill=(140, 145, 160))
    a.star(86, 47, 3.6, RED, DK)
    a.rect(81, 52, 91, 56, fill=(120, 125, 140)); a.ell(82, 53, 84, 55, fill=(255, 90, 60)); a.ell(86, 53, 88, 55, fill=(90, 220, 120))
    limb(a, (78, 42), (64, 33), 6); a.ell(59.5, 29.5, 67, 37, fill=(250, 250, 255), outline=(110, 115, 130), w=.6)
    limb(a, (94, 42), (106, 52), 6); a.ell(103, 49, 110.5, 56.5, fill=(250, 250, 255), outline=(110, 115, 130), w=.6)
    a.ell(76, 15, 96, 38, fill=(240, 242, 248), outline=(110, 115, 130), w=.9)
    a.arc((76, 15, 96, 38), 200, 340, RED, 1.6)
    a.ell(79.5, 20, 92.5, 34, fill=(30, 50, 110), outline=(70, 80, 120), w=.6)
    a.ell(81, 21.5, 87.5, 26.5, fill=(150, 190, 240))
    a.pie((79.5, 20, 92.5, 34), 40, 140, (30, 90, 150))
    a.rect(80, 37.5, 92, 39.5, fill=RED)
    frame(a, (70, 70, 80), 2)
    save("textures/painting/cosmonaut.png", a)


def still_life():
    a = Art(2, 1, 64, (100, 130, 120), px=PAINT_PX)
    a.vgrad(0, 0, 128, 38, (116, 144, 134), (84, 110, 102))
    for x in range(0, 128, 8):
        a.line([(x, 0), (x, 38)], fill=(100, 128, 118), w=.8)
    for x in range(4, 128, 8):
        for y in range(5, 36, 10):
            a.ell(x - 1.2, y - 1.2, x + 1.2, y + 1.2, fill=(150, 176, 160))
    a.rect(0, 36, 128, 64, fill=(236, 226, 200))                               # скатерть
    for j, y in enumerate(range(40, 64, 6)):
        for i, x in enumerate(range(0, 128, 6)):
            if (i + j) % 2 == 0:
                a.rect(x, y, x + 6, y + 6, fill=(200, 68, 60))
    a.rect(0, 36, 128, 40, fill=(110, 72, 40)); a.rect(0, 36, 128, 37, fill=(150, 104, 58)); a.rect(0, 39, 128, 40, fill=(70, 44, 22))
    for box in ((12, 51, 38, 58), (42, 51, 96, 59), (96, 51, 116, 57), (112, 52, 128, 58)):
        a.tell(*box, (30, 20, 20), 80)
    # стакан в подстаканнике
    a.poly([(16, 22), (32, 22), (30, 52), (18, 52)], fill=(206, 158, 74), outline=(130, 160, 170), w=.8)
    a.poly([(16, 22), (32, 22), (31.8, 28), (16.2, 28)], fill=(228, 240, 244))
    a.line([(25, 36), (35, 13)], fill=(215, 218, 226), w=1); a.ell(33, 11, 37, 16, fill=(215, 218, 226), outline=(120, 124, 135), w=.4)
    a.poly([(17.2, 34), (30.8, 34), (30, 52), (18, 52)], fill=(216, 178, 72), outline=(130, 96, 24), w=.8)
    for x in (20, 24, 28):
        a.rrect(x - 1, 37, x + 1, 49, 1, fill=(120, 88, 40))
    a.star(24, 43, 3, RED)
    a.arc((29, 35, 39, 49), -80, 80, (216, 178, 72), 2); a.arc((29, 35, 39, 49), -80, 80, (130, 96, 24), .6)
    a.line([(19, 24), (19.8, 50)], fill=(255, 255, 255), w=.8)
    # хлеб
    a.rrect(46, 36, 92, 54, 7, fill=(176, 112, 48), outline=(104, 62, 24), w=1)
    a.rrect(50, 37.5, 88, 44, 3, fill=(208, 144, 72))
    for x in (56, 66, 76):
        a.line([(x, 38), (x + 5, 46)], fill=(120, 70, 28), w=1.3)
    a.rrect(40, 44, 58, 56, 2, fill=(242, 216, 152), outline=(150, 95, 40), w=1.2)
    for hx, hy in ((45, 48), (50, 52), (53, 47), (47, 54)):
        a.ell(hx - .6, hy - .6, hx + .6, hy + .6, fill=(214, 184, 120))
    # кефир
    a.rrect(98, 32, 112, 54, 3, fill=(232, 238, 242), outline=(140, 150, 165), w=.8)
    a.rect(102, 22, 108, 32, fill=(232, 238, 242), outline=(140, 150, 165), w=.8)
    a.rect(101, 19, 109, 23, fill=(190, 196, 208), outline=(110, 118, 135), w=.6)
    a.rect(99, 38, 111, 48, fill=(60, 100, 170)); a.rect(99, 41, 111, 44, fill=WHITE)
    a.line([(100.5, 34), (100.5, 52)], fill=WHITE, w=.9)
    # яблоко
    a.ell(115, 44, 126, 55, fill=(196, 42, 36), outline=(110, 20, 20), w=.8)
    a.ell(117, 46, 120, 49, fill=(240, 120, 110))
    a.line([(120.5, 44.5), (121.5, 41)], fill=(90, 56, 28), w=.8)
    a.ell(121.5, 40, 126, 43, fill=(70, 150, 70), outline=(30, 90, 36), w=.4)
    frame(a, (92, 60, 28), 3)
    save("textures/painting/still_life.png", a)


# ================================================================ ПЛАКАТЫ
def finish_poster(a, name):
    W, H = a.W, a.H
    a.tell(-10, -10, 18, 18, (150, 110, 50), 30); a.tell(W - 18, H - 18, W + 10, H + 10, (150, 110, 50), 36)
    frame(a, BLK, 2)
    save(f"textures/painting/{name}.png", a)

def poster_boltun():
    a = Art(1, 1, 64, CREAM, px=PAINT_PX)
    a.vgrad(0, 0, 64, 64, (244, 232, 196), (226, 208, 168))
    a.rect(0, 0, 64, 13, fill=RED); a.rect(0, 13, 64, 14.2, fill=DK)
    a.text("НЕ БОЛТАЙ!", 32, 6.8, 58, 10, CREAM)
    a.poly([(6, 54), (9, 46), (20, 42), (28, 41), (36, 41), (44, 42), (55, 46), (58, 54)], fill=(58, 68, 100), outline=BLK, w=.7)
    a.rect(28, 37, 36, 45, fill=(190, 142, 106))
    a.ell(22, 17, 42, 39, fill=SKIN, outline=(150, 100, 70), w=.6)
    a.poly([(19, 33), (19, 22), (24, 14), (40, 14), (45, 22), (45, 33), (41, 25), (32, 21), (23, 25)], fill=RED, outline=DK, w=.7)
    a.ell(40, 33, 47, 40, fill=RED, outline=DK, w=.6)                          # узел платка
    for ex in (25.8, 34.4):
        a.ell(ex, 25.4, ex + 3.8, 28, fill=WHITE, outline=(80, 60, 50), w=.4); a.ell(ex + 1, 25.6, ex + 2.8, 27.8, fill=(50, 40, 30))
        a.line([(ex - .4, 24), (ex + 4.2, 23.4)], fill=(90, 60, 40), w=.7)
    a.line([(32, 28), (31.4, 31), (33.2, 31.4)], fill=(170, 120, 90), w=.5)
    a.ell(28.5, 33, 35.5, 35.5, fill=(190, 50, 56))
    a.ell(23, 40, 31, 47, fill=(236, 196, 156), outline=(150, 100, 70), w=.5)  # большой палец
    a.rrect(26.5, 36, 39.5, 50, 4, fill=(236, 196, 156), outline=(150, 100, 70), w=.6)  # кулак
    a.rrect(30.5, 24, 33.8, 38, 1.6, fill=(240, 202, 164), outline=(150, 100, 70), w=.6)  # палец у губ
    for y in (41, 44, 47):
        a.line([(29, y), (37, y)], fill=(170, 120, 90), w=.4)
    a.rect(0, 54, 64, 64, fill=BLK)
    a.text("СЛЕДИ ЗА ЯЗЫКОМ", 32, 59, 58, 7, CREAM)
    finish_poster(a, "poster_boltun")

def poster_plan():
    a = Art(2, 1, 64, CREAM, px=PAINT_PX)
    a.vgrad(0, 0, 128, 64, (244, 232, 196), (226, 208, 168))
    a.rect(0, 0, 128, 15, fill=RED); a.rect(0, 15, 128, 16.2, fill=DK)
    a.text("ПЛАН — ЗАКОН!", 64, 8, 110, 11, CREAM)
    a.rect(4, 56, 124, 57.5, fill=BLK)
    for cx in (15, 47):                                                        # труба
        a.rect(cx, 24, cx + 6, 40, fill=(120, 54, 46), outline=DK, w=.6); a.rect(cx, 26, cx + 6, 28, fill=WHITE)
        a.tell(cx - 2, 18, cx + 8, 25, (170, 170, 170), 150); a.tell(cx + 2, 15, cx + 12, 22, (190, 190, 190), 120)
    a.rect(8, 38, 56, 56, fill=(160, 64, 52), outline=DK, w=.8)                # цех
    for y in (42, 46, 50, 54):
        a.line([(8, y), (56, y)], fill=(130, 50, 42), w=.4)
    for i in range(3):
        x = 8 + i * 16
        a.poly([(x, 38), (x, 30), (x + 16, 38)], fill=(128, 48, 42), outline=DK, w=.6)
        a.rect(x + 3, 42, x + 13, 48, fill=(250, 222, 120), outline=DK, w=.5)
        a.line([(x + 8, 42), (x + 8, 48)], fill=DK, w=.4)
    a.rect(28, 49, 36, 56, fill=(80, 40, 30), outline=DK, w=.5)
    for i, hgt in enumerate((6, 12, 18, 25, 32)):                              # диаграмма
        x = 68 + i * 11; top = 56 - hgt; col = GOLD if i == 4 else RED
        a.rect(x, top, x + 8, 56, fill=col, outline=DK, w=.7)
        a.rect(x + 1, top + 1, x + 2.6, 55, fill=shade(col, 1.3))
    a.star(112, 18.5, 3.6, GOLD, (130, 90, 10))
    finish_poster(a, "poster_plan")

def poster_drink():
    a = Art(1, 1, 64, CREAM, px=PAINT_PX)
    a.vgrad(0, 0, 64, 64, (244, 232, 196), (226, 208, 168))
    a.rect(29, 14, 35, 27, fill=(70, 140, 80), outline=(30, 80, 40), w=.7)    # бутылка
    a.rrect(24, 26, 40, 49, 3, fill=(80, 156, 90), outline=(30, 80, 40), w=.8)
    a.rect(24.5, 27, 28, 48, fill=(120, 190, 126))
    a.rect(28, 11, 36, 15, fill=(60, 120, 70), outline=(30, 80, 40), w=.6); a.rect(29, 9, 35, 11.5, fill=GOLD)
    a.rect(25, 33, 39, 42, fill=CREAM, outline=(120, 90, 40), w=.5); a.rect(25, 36, 39, 38, fill=RED)
    a.line([(26.5, 28), (26.5, 46)], fill=(210, 240, 210), w=.7)
    a.ell(10, 8, 54, 52, outline=RED, w=4.5)                                   # запрет
    a.line([(16.6, 14.6), (47.4, 45.4)], fill=RED, w=4.5)
    a.rect(0, 54, 64, 64, fill=BLK)
    a.text("ПЬЯНСТВУ — НЕТ!", 32, 59, 58, 8, CREAM)
    finish_poster(a, "poster_drink")

def poster_light():
    a = Art(1, 1, 64, (24, 30, 70), px=PAINT_PX)
    a.vgrad(0, 0, 64, 64, (20, 26, 62), (54, 68, 124))
    a.halo(32, 25, 28, (255, 228, 120), 170)
    for i in range(12):
        ang = i * math.pi / 6 + .26
        a.line([(32 + 14 * math.cos(ang), 25 + 14 * math.sin(ang)), (32 + 21 * math.cos(ang), 25 + 21 * math.sin(ang))], fill=GOLD, w=1.2)
    a.poly([(27, 32), (37, 32), (35, 38), (29, 38)], fill=(212, 212, 218), outline=(100, 100, 110), w=.5)
    a.ell(24, 12, 40, 34, fill=(255, 238, 120), outline=GOLD, w=.9)
    a.ell(27, 15, 32, 21, fill=(255, 252, 215))
    a.line([(29, 33), (29, 26), (30.5, 22), (32, 26), (33.5, 22), (35, 26), (35, 33)], fill=(255, 150, 40), w=.7)
    a.rect(28, 38, 36, 45, fill=(170, 172, 182), outline=(90, 92, 104), w=.5)
    for y in (40, 42, 44):
        a.line([(28, y), (36, y)], fill=(100, 102, 114), w=.5)
    a.ell(29.5, 44, 34.5, 47, fill=(60, 60, 68))
    a.rect(0, 50, 64, 64, fill=(18, 22, 48)); a.rect(0, 50, 64, 51, fill=GOLD)
    a.text("ЭКОНОМЬ СВЕТ!", 32, 57, 58, 8, GOLD)
    finish_poster(a, "poster_light")


# ================================================================ БЛОКИ (логическая сетка 16 -> 32 px)
def blk(name, a, noise=5):
    save(f"textures/block/{name}.png", a, noise)

def knob(a, cx, cy, r):
    a.ell(cx - r - .25, cy - r - .25, cx + r + .25, cy + r + .25, fill=(20, 14, 10))
    a.ell(cx - r, cy - r, cx + r, cy + r, fill=(70, 52, 38))
    a.ell(cx - r * .7, cy - r * .7, cx + r * .5, cy + r * .5, fill=(96, 72, 52))
    a.ell(cx - r * .5, cy - r * .6, cx - r * .1, cy - r * .2, fill=(185, 165, 135))
    a.line([(cx, cy), (cx + r * .6, cy - r * .6)], fill=GOLD, w=.25)

def radio_side(top=False):
    a = Art(1, 1, 16, WOOD, px=BLOCK_PX)
    wood(a, 0, 0, 16, 16, (128, 86, 46) if top else WOOD, lines=10, gw=.25)
    if top:
        for i in range(4):
            a.rect(3.5, 3.5 + i * 2.2, 12.5, 4.5 + i * 2.2, fill=(46, 28, 14))
            a.rect(3.5, 4.5 + i * 2.2, 12.5, 4.8 + i * 2.2, fill=(160, 112, 64))
    a.rect(0, 0, 16, 16, outline=shade(WOOD, .55), w=1)
    a.rect(1, 1, 15, 15, outline=shade(WOOD, 1.25), w=.4)
    blk("radio_top" if top else "radio_side", a, 5)

def radio_front(on):
    a = Art(1, 1, 16, WOOD, px=BLOCK_PX)
    wood(a, 0, 0, 16, 16, WOOD, lines=8, gw=.25)
    a.rect(0, 0, 16, 16, outline=shade(WOOD, .55), w=1)
    a.rect(1.8, 1.8, 14.2, 6.6, fill=(34, 24, 16))
    a.rect(2.3, 2.3, 13.7, 6.1, fill=(255, 226, 140) if on else (122, 96, 56))
    a.rect(2.3, 2.3, 13.7, 3.3, fill=(255, 242, 190) if on else (150, 122, 76))
    for i in range(12):
        x = 2.7 + i * .9
        a.line([(x, 5.0), (x, 6.0 if i % 3 == 0 else 5.6)], fill=(70, 50, 25), w=.15)
    nx = 9.8 if on else 5.8
    a.line([(nx, 2.3), (nx, 6.1)], fill=RED if on else (110, 30, 28), w=.3)
    a.ell(12.4, 2.6, 13.4, 3.6, fill=(120, 240, 130) if on else (30, 70, 34))
    a.rect(1.8, 7.6, 10, 14.2, fill=(56, 42, 28), outline=(28, 20, 12), w=.4)
    for i in range(7):
        a.line([(2.3, 8.2 + i * .85), (9.5, 8.2 + i * .85)], fill=(118, 96, 58), w=.22)
    for j in range(8):
        a.line([(2.6 + j * .95, 8.1), (2.6 + j * .95, 13.8)], fill=(84, 66, 40), w=.12)
    knob(a, 12.4, 9.4, 1.35); knob(a, 12.4, 12.7, 1.35)
    a.ell(11.9, 14.2, 12.9, 15.0, fill=(255, 80, 60) if on else (90, 30, 26))
    blk("radio_front_on" if on else "radio_front", a, 4)

def mailbox_front():
    a = Art(1, 1, 16, (60, 90, 150), px=BLOCK_PX)
    a.vgrad(0, 0, 16, 16, (72, 104, 168), (46, 72, 128))
    a.rect(0, 0, 16, 16, outline=(22, 32, 66), w=.8)
    a.rect(.8, .8, 15.2, 15.2, outline=(100, 132, 192), w=.3)
    for x, y in ((2, 2), (14, 2), (2, 14), (14, 14)):
        rivet(a, x, y)
    a.rrect(3.5, 3, 12.5, 5, .6, fill=(14, 18, 34), outline=(10, 12, 24), w=.3)
    a.rect(3.9, 3.3, 12.1, 3.9, fill=(42, 48, 72))
    a.rrect(4, 6.2, 12, 9.2, .4, fill=(240, 230, 196), outline=(120, 100, 60), w=.3)
    a.rect(5, 7, 9.2, 7.5, fill=(60, 50, 40)); a.rect(5, 8.1, 8, 8.6, fill=(60, 50, 40))
    a.star(10.4, 7.7, .9, RED)
    a.rrect(4, 10, 12, 14, .5, fill=(52, 80, 140), outline=(22, 32, 66), w=.4)
    a.ell(7.3, 11.1, 8.7, 12.5, fill=(206, 172, 60), outline=(110, 80, 10), w=.2)
    a.rect(7.85, 12.1, 8.15, 13.3, fill=(20, 20, 20))
    blk("mailbox_front", a, 4)

def mailbox_side():
    a = Art(1, 1, 16, (50, 75, 130), px=BLOCK_PX)
    a.vgrad(0, 0, 16, 16, (62, 90, 150), (40, 62, 112))
    a.rect(0, 0, 16, 16, outline=(22, 32, 66), w=.8)
    a.rect(.8, .8, 15.2, 15.2, outline=(96, 126, 186), w=.3)
    a.line([(8, 1), (8, 15)], fill=(30, 44, 88), w=.4); a.line([(8.4, 1), (8.4, 15)], fill=(92, 122, 180), w=.2)
    for x, y in ((2, 2), (14, 2), (2, 14), (14, 14), (2, 8), (14, 8)):
        rivet(a, x, y)
    blk("mailbox_side", a, 4)

def soda_front():
    a = Art(1, 1, 16, (170, 40, 40), px=BLOCK_PX)
    a.vgrad(0, 0, 16, 16, (188, 50, 48), (144, 30, 32))
    a.rect(0, 0, 16, 16, outline=(80, 16, 18), w=.8)
    a.rect(.8, .8, 15.2, 15.2, outline=(216, 92, 88), w=.3)
    a.rect(2, 1.6, 14, 4, fill=CREAM, outline=(90, 20, 20), w=.4)
    a.star(3.6, 2.8, 1, RED)
    a.rect(5.4, 2.1, 12.8, 2.6, fill=(150, 30, 30)); a.rect(5.4, 3, 10.8, 3.4, fill=(150, 30, 30))
    a.rect(2, 5, 9.8, 11.2, fill=(196, 226, 238), outline=(70, 18, 18), w=.5)
    a.rect(2.5, 5.5, 9.3, 6.4, fill=(230, 246, 252))
    for x, col in ((3, (240, 200, 60)), (5.2, (200, 50, 50)), (7.4, (80, 170, 90))):
        a.rrect(x, 6.8, x + 1.6, 10.6, .4, fill=col, outline=shade(col, .5), w=.3)
        a.rect(x + .3, 6.4, x + 1.3, 6.9, fill=(200, 200, 205))
    a.rect(10.6, 5, 14, 11.2, fill=(120, 24, 26), outline=(70, 16, 18), w=.4)
    a.rect(11.4, 5.8, 13.2, 6.6, fill=(10, 10, 12))
    a.ell(11.4, 7.6, 13.2, 9.4, fill=GOLD, outline=(120, 90, 20), w=.3)
    a.ell(12, 10, 12.8, 10.8, fill=(110, 230, 120))
    a.rect(2.5, 12, 13.5, 14.6, fill=(36, 30, 30), outline=(70, 16, 18), w=.4)
    for i in range(6):
        a.line([(3.2 + i * 1.9, 12.5), (3.2 + i * 1.9, 14.2)], fill=(84, 84, 90), w=.25)
    a.poly([(6.4, 11.6), (9.6, 11.6), (9.2, 13.8), (6.8, 13.8)], fill=(204, 232, 242), outline=(110, 140, 150), w=.25)
    blk("soda_front", a, 4)

def soda_side():
    a = Art(1, 1, 16, (150, 35, 35), px=BLOCK_PX)
    a.vgrad(0, 0, 16, 16, (172, 44, 44), (130, 28, 30))
    a.rect(0, 0, 16, 16, outline=(80, 16, 18), w=.8)
    a.rect(.8, .8, 15.2, 15.2, outline=(210, 88, 84), w=.3)
    for x in range(3, 14, 2):
        a.line([(x, 2), (x, 14)], fill=(120, 24, 26), w=.3); a.line([(x + .35, 2), (x + .35, 14)], fill=(196, 70, 66), w=.15)
    a.star(8, 8, 2.6, CREAM, (90, 20, 20))
    for x, y in ((2, 2), (14, 2), (2, 14), (14, 14)):
        rivet(a, x, y, base=(210, 190, 170))
    blk("soda_side", a, 4)

def bench():
    a = Art(1, 1, 16, (150, 105, 55), px=BLOCK_PX)
    tones = [(158, 112, 60), (142, 98, 50), (150, 104, 56)]
    ys = [0, 5.33, 10.67, 16]
    for i in range(3):
        y0, y1 = ys[i], ys[i + 1]; ym = (y0 + y1) / 2
        wood(a, 0, y0, 16, y1, tones[i], lines=7, gw=.18)
        a.rect(0, y0, 16, y0 + .5, fill=shade(tones[i], 1.18))
        a.rect(0, y1 - .6, 16, y1, fill=shade(tones[i], .55))
        kx = random.uniform(4, 12)
        a.ell(kx - 1, ym - .6, kx + 1, ym + .6, fill=shade(tones[i], .6), outline=shade(tones[i], .4), w=.2)
        a.ell(kx - .5, ym - .3, kx + .5, ym + .3, fill=shade(tones[i], .45))
        for x in (1.2, 14.8):
            a.ell(x - .4, ym - .4, x + .4, ym + .4, fill=(54, 54, 58)); a.ell(x - .25, ym - .3, x, ym - .05, fill=(150, 150, 158))
    blk("bench", a, 7)

PIPS = {0: [], 1: [(0, 0)], 2: [(-1, -1), (1, 1)], 3: [(-1, -1), (0, 0), (1, 1)],
        4: [(-1, -1), (1, -1), (-1, 1), (1, 1)], 5: [(-1, -1), (1, -1), (0, 0), (-1, 1), (1, 1)],
        6: [(-1, -1), (1, -1), (-1, 0), (1, 0), (-1, 1), (1, 1)]}

def domino_tile(a, cx, cy, ang, top, bot, w=4.6, h=9.2):
    c, s = math.cos(ang), math.sin(ang)
    R = lambda u, v: (cx + u * c - v * s, cy + u * s + v * c)
    q = lambda u0, v0, u1, v1: [R(u0, v0), R(u1, v0), R(u1, v1), R(u0, v1)]
    a.poly([(x + .5, y + .6) for x, y in q(-w / 2, -h / 2, w / 2, h / 2)], fill=(16, 66, 34))
    a.poly(q(-w / 2, -h / 2, w / 2, h / 2), fill=(240, 236, 218), outline=(60, 58, 52), w=.35)
    a.line([R(-w / 2 + .5, 0), R(w / 2 - .5, 0)], fill=(60, 58, 52), w=.3)
    for half, n in ((-1, top), (1, bot)):
        for pu, pv in PIPS[n]:
            x, y = R(pu * w * .24, half * h * .25 + pv * h * .1)
            a.ell(x - .5, y - .5, x + .5, y + .5, fill=(24, 22, 20))

def domino_top():
    a = Art(1, 1, 16, (40, 110, 60), px=BLOCK_PX)
    a.vgrad(0, 0, 16, 16, (46, 120, 66), (34, 98, 54))
    domino_tile(a, 5.6, 8.4, -.28, 3, 5)
    domino_tile(a, 11.2, 7.4, .45, 6, 2)
    a.rect(0, 0, 16, 16, outline=(110, 72, 38), w=1.4)
    a.rect(1.4, 1.4, 14.6, 14.6, outline=(24, 70, 38), w=.3)
    blk("domino_top", a, 6)


# ================================================================ ПРЕДМЕТЫ (логическая сетка 16 -> 32 px)
def item_art():
    return Art(1, 1, 16, (0, 0, 0, 0), px=ITEM_PX, mode="RGBA")

def item(name, a):
    save(f"textures/item/{name}.png", a)

def i_cutlet():
    a = item_art()
    a.ell(.8, 5, 15.2, 14.6, fill=(244, 244, 238), outline=(120, 125, 135), w=.6)
    a.ell(2.2, 6.2, 13.8, 13.4, outline=(150, 175, 205), w=.4)
    a.ell(3.3, 6.6, 10.6, 12.2, fill=(150, 86, 40), outline=(88, 48, 20), w=.6)
    a.ell(4.2, 7.1, 8.8, 9.4, fill=(190, 122, 64))
    for x, y in ((5, 10), (7.5, 8.2), (8.6, 10.6), (6, 11)):
        a.ell(x - .25, y - .25, x + .25, y + .25, fill=(110, 62, 28))
    a.ell(8.8, 8, 13.2, 12.2, fill=(246, 238, 205), outline=(190, 175, 130), w=.5)
    a.ell(9.8, 8.6, 11.8, 9.9, fill=(255, 224, 100))
    a.poly([(5.5, 6.2), (6.4, 4.8), (7.3, 6.2), (6.4, 6.6)], fill=(70, 150, 70), outline=(30, 90, 36), w=.3)
    item("cutlet", a)

def i_compote():
    a = item_art()
    a.ell(4.5, 14, 11.5, 15.5, fill=(0, 0, 0, 60))
    a.rrect(4, 4.2, 12, 14.6, 1.2, fill=(214, 230, 238), outline=(100, 128, 140), w=.6)
    a.rrect(4.8, 6, 11.2, 14, 1, fill=(150, 36, 32))
    a.rect(4.8, 6, 11.2, 7, fill=(190, 70, 56))
    for x, y in ((6.2, 8.6), (9, 9.6), (7.2, 11.8), (9.8, 12.2)):
        a.ell(x - .8, y - .8, x + .8, y + .8, fill=(100, 14, 20), outline=(60, 8, 12), w=.2)
        a.ell(x - .5, y - .5, x - .1, y - .1, fill=(220, 120, 110))
    a.rect(5.5, 9.5, 10.5, 12, fill=(240, 232, 200), outline=(130, 110, 70), w=.3)
    a.rect(5.5, 10.4, 10.5, 11, fill=RED)
    a.rect(4, 2.6, 12, 4.2, fill=(160, 164, 172), outline=(70, 72, 80), w=.5)
    a.rect(4.4, 2.9, 11.6, 3.3, fill=(214, 218, 226))
    a.line([(5.2, 5), (5.2, 13)], fill=(255, 255, 255), w=.4)
    item("compote", a)

def i_sandwich():
    a = item_art()
    bread, dark = (222, 176, 104), (130, 86, 40)
    a.ell(1.5, 13, 14.5, 15.2, fill=(0, 0, 0, 50))
    a.rrect(2, 10.4, 14, 13.2, 1.2, fill=bread, outline=dark, w=.5)
    a.rect(2.3, 9.6, 13.7, 10.6, fill=(246, 214, 90))
    a.poly([(2, 8.8), (14, 8.8), (13, 10), (11, 9.4), (9, 10.2), (7, 9.4), (5, 10.2), (3, 9.4)], fill=(80, 170, 80), outline=(30, 100, 40), w=.3)
    a.ell(2.2, 6.4, 13.8, 9.6, fill=(228, 120, 120), outline=(150, 60, 60), w=.5)
    for x, y in ((5, 8), (8, 7.4), (11, 8.2)):
        a.ell(x - .4, y - .3, x + .4, y + .3, fill=(250, 200, 190))
    a.pie((1.5, 2, 14.5, 9), 180, 360, bread)
    a.arc((1.5, 2, 14.5, 9), 180, 360, dark, .6)
    a.rect(1.5, 5.4, 14.5, 7, fill=bread); a.rect(1.5, 5.4, 14.5, 5.8, fill=(240, 200, 130))
    a.line([(1.5, 5.4), (1.5, 7)], fill=dark, w=.5); a.line([(14.5, 5.4), (14.5, 7)], fill=dark, w=.5)
    a.line([(5, 3.4), (8, 3.1)], fill=(246, 214, 160), w=.5)
    item("sandwich", a)

def i_soda():
    a = item_art()
    a.ell(4, 14.2, 12, 15.6, fill=(0, 0, 0, 60))
    a.poly([(4, 3), (12, 3), (11, 14), (5, 14)], fill=(204, 232, 242), outline=(100, 130, 142), w=.6)
    a.poly([(4.4, 5.2), (11.6, 5.2), (10.8, 13.6), (5.2, 13.6)], fill=(130, 214, 150))
    a.poly([(4.4, 5.2), (11.6, 5.2), (11.4, 7), (4.6, 7)], fill=(190, 240, 200))
    a.ell(4.4, 3.8, 11.6, 6, fill=(250, 255, 250))
    for x, y in ((6, 9), (8, 11), (9.6, 8.6), (7, 12.4), (8.4, 7.4)):
        a.ell(x - .3, y - .3, x + .3, y + .3, fill=(240, 255, 245))
    for x in (6.5, 8, 9.5):
        a.line([(x, 3.2), (x + (x - 8) * .15, 13.8)], fill=(150, 180, 192), w=.2)
    a.rect(4.8, 13.8, 11.2, 14.8, fill=(190, 196, 206), outline=(100, 106, 118), w=.4)
    a.line([(4.9, 4), (5.5, 12.5)], fill=(255, 255, 255), w=.4)
    item("soda", a)

def i_painting():
    a = item_art()
    a.rect(.8, 1.8, 15.2, 14.2, fill=(206, 164, 56), outline=(110, 76, 14), w=.6)
    a.rect(1.4, 2.4, 14.6, 13.6, outline=(244, 214, 110), w=.4)
    a.rect(2.8, 3.8, 13.2, 12.2, fill=(120, 180, 226), outline=(110, 76, 14), w=.5)
    a.vgrad(2.8, 3.8, 13.2, 9, (110, 170, 226), (240, 224, 170))
    a.ell(9.4, 4.8, 11.8, 7.2, fill=(255, 238, 150))
    a.poly([(2.8, 10), (6, 7.6), (9, 9.6), (13.2, 8), (13.2, 12.2), (2.8, 12.2)], fill=(70, 140, 80))
    a.poly([(2.8, 11), (7, 9.6), (13.2, 11), (13.2, 12.2), (2.8, 12.2)], fill=(52, 112, 62))
    a.line([(4.4, 10.2), (4.4, 7.4)], fill=(90, 60, 30), w=.3); a.poly([(4.4, 7.4), (6.2, 8), (4.4, 8.8)], fill=RED)
    a.rect(.8, 1.8, 15.2, 14.2, outline=(110, 76, 14), w=.5)
    item("soviet_painting", a)


# ================================================================ ЗАПУСК
carpet(); forest_morning(); leader(); cosmonaut(); still_life()
poster_boltun(); poster_plan(); poster_drink(); poster_light()
radio_side(False); radio_side(True); radio_front(False); radio_front(True)
mailbox_front(); mailbox_side(); soda_front(); soda_side(); bench(); domino_top()
i_cutlet(); i_compote(); i_sandwich(); i_soda(); i_painting()

# ---------------------------------------------------------------- звуки-заглушки
sd = os.path.join(RES, "sounds")
os.makedirs(sd, exist_ok=True)

def snd(name, filt):
    try:
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "lavfi", "-i", filt,
                        "-c:a", "libvorbis", "-ac", "1", os.path.join(sd, name + ".ogg")], check=False)
    except FileNotFoundError:
        print("ffmpeg не найден — пропускаю", name)

snd("paper_rustle", "anoisesrc=d=0.25:c=pink:a=0.25,highpass=f=1500,afade=t=out:st=0.05:d=0.2")
snd("stamp_hit", "sine=f=110:d=0.18,afade=t=out:st=0.02:d=0.16,volume=0.9")

print("готово")