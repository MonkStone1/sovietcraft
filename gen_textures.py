"""
Текстуры SovietCraft: картины, плакаты, блоки, предметы.

Запуск из корня проекта: python gen_textures.py
Нужна Pillow >= 9. Звуки — отдельным gen_sounds.py.

Всё рисуется при высоком разрешении (128 px на блок у картин, 64 px у блоков и предметов)
в 4-кратном суперсэмплинге и уменьшается LANCZOS: получаются гладкие края, а сверху
накладывается «фактура» — тканое полотно у ковра, холст и мазки у картин, зерно у плакатов.
"""
import os
import math
import random
from functools import lru_cache
from PIL import Image, ImageDraw, ImageFont, ImageChops, ImageFilter

BASE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(BASE, "src/main/resources/assets/sovietcraft")
random.seed(7)

SS = 4              # суперсэмплинг
PAINT_PX = 128      # пикселей на блок у картин и плакатов
BLOCK_PX = 64       # текстуры блоков (16 = ванильный размер)
ITEM_PX = 64        # текстуры предметов

RED = (176, 38, 34); DK = (108, 18, 22); CREAM = (238, 226, 190); BLK = (26, 24, 22)
GOLD = (206, 162, 56); GRN = (52, 106, 60); BLUE = (38, 66, 122); BRN = (108, 70, 40)
GRY = (118, 118, 122); WHITE = (242, 242, 238); SKIN = (222, 174, 134); WOOD = (120, 78, 42)
NAVY = (34, 40, 58); IVORY = (226, 214, 178); OXBLOOD = (108, 24, 30)

FONTS = {
    "sans":  ["DejaVuSans-Bold.ttf", "LiberationSans-Bold.ttf", "arialbd.ttf", "Arial Bold.ttf"],
    "serif": ["DejaVuSerif-Bold.ttf", "LiberationSerif-Bold.ttf", "timesbd.ttf"],
    "mono":  ["DejaVuSansMono-Bold.ttf", "LiberationMono-Bold.ttf"],
}


# ================================================================ утилиты
def mix(c0, c1, t):
    return tuple(int(c0[i] + (c1[i] - c0[i]) * t) for i in range(len(c0)))


def shade(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c[:3])


def lerp_pt(p0, p1, t):
    return (p0[0] + (p1[0] - p0[0]) * t, p0[1] + (p1[1] - p0[1]) * t)


@lru_cache(maxsize=None)
def get_font(family, px):
    for n in FONTS.get(family, FONTS["sans"]):
        try:
            return ImageFont.truetype(n, px)
        except OSError:
            continue
    for n in FONTS["sans"]:
        try:
            return ImageFont.truetype(n, px)
        except OSError:
            continue
    return None


def out(path, im):
    p = os.path.join(RES, path)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    im.save(p)


# ---------------------------------------------------------------- фактуры
def grain(im, sigma=12.0, amt=1.0):
    """Зерно: аддитивный гауссов шум (эмульсия/бумага)."""
    n = Image.effect_noise(im.size, sigma)
    n = n.point(lambda v: max(0, min(255, int(128 + (v - 128) * amt))))
    return ImageChops.add(im, Image.merge("RGB", (n, n, n)), scale=1.0, offset=-128)


def weave_pattern(size, pitch=4, amp=16):
    """Паттерн переплетения нитей: чередование светлых/тёмных полос по X и Y."""
    W, H = size
    pat = Image.new("L", size, 128)
    d = ImageDraw.Draw(pat)
    for x in range(0, W, pitch):
        v = 128 + (amp if (x // pitch) % 2 == 0 else -amp)
        d.rectangle([x, 0, x + pitch // 2, H], fill=v)
    for y in range(0, H, pitch):
        v = 128 + (int(amp * 0.7) if (y // pitch) % 2 == 0 else -int(amp * 0.7))
        d.rectangle([0, y, W, y + pitch // 2], fill=v)
    return pat.filter(ImageFilter.GaussianBlur(pitch * 0.28))


def textile(im, pitch=4, strength=0.16, sigma=9.0, grain_amt=0.9):
    """Ткань: переплетение + зерно + лёгкое размытие (мягкая шерсть)."""
    pat = weave_pattern(im.size, pitch, int(18 * strength / 0.16))
    layer = Image.merge("RGB", (pat, pat, pat))
    im = Image.blend(im, ImageChops.multiply(im, layer.point(lambda v: min(255, int(v * 1.55)))), strength)
    im = Image.blend(im, ImageChops.add(ImageChops.multiply(im, layer), Image.new("RGB", im.size, (0, 0, 0))), strength * 0.6)
    im = im.filter(ImageFilter.GaussianBlur(0.4))
    return grain(im, sigma, grain_amt)


def canvas_tex(im, pitch=3, strength=0.10, sigma=7.0):
    """Холст (лен): мелкая диагональная сетка + зерно + мазки."""
    W, H = im.size
    pat = Image.new("L", (W, H), 128)
    d = ImageDraw.Draw(pat)
    for x in range(-H, W, pitch):
        d.line([(x, 0), (x + H, H)], fill=136)
    for x in range(-H, W, pitch):
        d.line([(x + pitch // 2, 0), (x + pitch // 2 + H, H)], fill=120)
    pat = pat.filter(ImageFilter.GaussianBlur(pitch * 0.3))
    layer = Image.merge("RGB", (pat, pat, pat))
    im = Image.blend(im, layer, strength)
    im = grain(im, sigma, 0.8)
    return im


def brush_strokes(im, count=140, alpha=10, length=26):
    """Полупрозрачные мазки — «живописность»."""
    W, H = im.size
    ov = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(ov)
    for _ in range(count):
        x, y = random.uniform(0, W), random.uniform(0, H)
        ang = random.uniform(-0.5, 0.5) + (math.pi / 2 if random.random() < 0.35 else 0)
        l = length * random.uniform(0.5, 1.6)
        dx, dy = math.cos(ang) * l, math.sin(ang) * l
        col = random.choice(((255, 255, 255), (0, 0, 0), (255, 246, 220)))
        d.line([(x, y), (x + dx, y + dy)], fill=col + (alpha,), width=max(1, int(random.uniform(1, 3))))
    ov = ov.filter(ImageFilter.GaussianBlur(0.8))
    return Image.alpha_composite(im.convert("RGBA"), ov).convert("RGB")


def vignette(im, strength=0.3, power=1.0):
    W, H = im.size
    mask = Image.new("L", (W, H), 0)
    ImageDraw.Draw(mask).ellipse([-W * 0.18, -H * 0.22, W * 1.18, H * 1.22], fill=255)
    mask = mask.filter(ImageFilter.GaussianBlur(min(W, H) * 0.09))
    dark = Image.new("RGB", (W, H), (0, 0, 0))
    return Image.composite(im, Image.blend(im, dark, strength ** power), mask)


def wash(im, color, alpha):
    return Image.blend(im, Image.new("RGB", im.size, color[:3]), alpha)


def aged(im, strength=0.18, warm=(236, 208, 156)):
    """Старина: тёплый тон + неравномерное выцветание + зерно."""
    im = Image.blend(im, Image.new("RGB", im.size, warm), strength * 0.5)
    im = grain(im, 6.0, 1.0)
    return vignette(im, strength * 0.8)


# ---------------------------------------------------------------- геометрия
def stair(pts, step=2.0, closed=True):
    """Ступенчатая («килимовая») обводка ломаной: каждая ступенька — 2 вершины."""
    P = list(pts) + ([pts[0]] if closed else [])
    res = []
    for i in range(len(P) - 1):
        (x0, y0), (x1, y1) = P[i], P[i + 1]
        dx, dy = x1 - x0, y1 - y0
        n = max(1, int(round(max(abs(dx), abs(dy)) / step)))
        for k in range(n):
            res.append((x0 + dx * (k + 1) / n, y0 + dy * k / n))
            res.append((x0 + dx * (k + 1) / n, y0 + dy * (k + 1) / n))
    return res


def scale_pts(pts, cx, cy, s):
    return [(cx + (x - cx) * s, cy + (y - cy) * s) for x, y in pts]


def ellipse_pts(cx, cy, rx, ry, n=24, phase=0.0):
    return [(cx + rx * math.cos(phase + 2 * math.pi * i / n), cy + ry * math.sin(phase + 2 * math.pi * i / n))
            for i in range(n)]


def mirror_x(pts, cx):
    return [(2 * cx - x, y) for x, y in pts]


def mirror_y(pts, cy):
    return [(x, 2 * cy - y) for x, y in pts]


def quad_shape(a, pts_q, cx, cy, fill=None, outline=None, w=1.0, step=0.0):
    """Фигура, симметричная по обеим осям: pts_q — четверть (от верха к правой стороне)."""
    q = stair(pts_q, step) if step else list(pts_q)
    right = q
    left = mirror_x(q, cx)
    low_r = mirror_y(right, cy)
    low_l = mirror_y(left, cy)
    full = right + low_r[::-1][1:] + low_l[::-1] + left[::-1]
    a.poly(full, fill=fill, outline=outline, w=w)
    return full


class Art:
    """Холст. Координаты — «логические» (lg единиц на блок), на выходе — px на блок."""

    def __init__(self, w, h, lg, bg, px=None, mode="RGB", lg_h=None):
        px = px or lg
        self.W, self.H = w * lg, h * (lg_h or lg)
        self.k = px * SS / lg
        self.mode = mode
        self.size = (w * px, h * px)
        self.lg = lg
        self.im = Image.new(mode, (w * px * SS, h * px * SS), bg)
        self.d = ImageDraw.Draw(self.im)

    # --- внутреннее
    def _p(self, pts):
        return [(x * self.k, y * self.k) for x, y in pts]

    def _w(self, w):
        return max(1, int(round(w * self.k)))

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

    def chord(self, box, a0, a1, fill, outline=None, w=1):
        self.d.chord(self._box(*box), a0, a1, fill=fill, outline=outline, width=self._w(w))

    def star(self, cx, cy, r, fill, outline=None, w=.5, points=5, inner=.42):
        pts = []
        for i in range(points * 2):
            ang = -math.pi / 2 + i * math.pi / points
            rr = r if i % 2 == 0 else r * inner
            pts.append((cx + rr * math.cos(ang), cy + rr * math.sin(ang)))
        self.poly(pts, fill=fill, outline=outline, w=w)

    def star8(self, cx, cy, r, fill, outline=None, w=.4):
        self.star(cx, cy, r, fill, outline, w, points=8, inner=.5)

    def vgrad(self, x0, y0, x1, y1, c0, c1, steps=None):
        ya, yb = int(y0 * self.k), int(y1 * self.k)
        n = max(1, yb - ya)
        for yy in range(ya, yb):
            self.d.line([(x0 * self.k, yy), (x1 * self.k - 1, yy)], fill=mix(c0, c1, (yy - ya) / n))

    def hgrad(self, x0, y0, x1, y1, c0, c1):
        xa, xb = int(x0 * self.k), int(x1 * self.k)
        n = max(1, xb - xa)
        for xx in range(xa, xb):
            self.d.line([(xx, y0 * self.k), (xx, y1 * self.k - 1)], fill=mix(c0, c1, (xx - xa) / n))

    # --- полупрозрачные эффекты
    def tpoly(self, pts, color, alpha):
        ov = Image.new("RGBA", self.im.size, (0, 0, 0, 0))
        ImageDraw.Draw(ov).polygon(self._p(pts), fill=tuple(color[:3]) + (int(alpha),))
        self._merge(ov)

    def tell(self, x0, y0, x1, y1, color, alpha):
        ov = Image.new("RGBA", self.im.size, (0, 0, 0, 0))
        ImageDraw.Draw(ov).ellipse(self._box(x0, y0, x1, y1), fill=tuple(color[:3]) + (int(alpha),))
        self._merge(ov)

    def tline(self, pts, color, alpha, w=1):
        ov = Image.new("RGBA", self.im.size, (0, 0, 0, 0))
        ImageDraw.Draw(ov).line(self._p(pts), fill=tuple(color[:3]) + (int(alpha),),
                                width=self._w(w), joint="curve")
        self._merge(ov)

    def halo(self, cx, cy, r, color, amax=150, steps=16):
        ov = Image.new("RGBA", self.im.size, (0, 0, 0, 0))
        od = ImageDraw.Draw(ov)
        for i in range(steps):
            rr = r * (1 - i / steps)
            al = int(amax * ((i + 1) / steps) ** 1.8)
            od.ellipse([(cx - rr) * self.k, (cy - rr) * self.k, (cx + rr) * self.k, (cy + rr) * self.k],
                       fill=tuple(color[:3]) + (al,))
        self._merge(ov)

    def glow(self, box, color, amax=120, steps=10):
        x0, y0, x1, y1 = box
        cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
        rx, ry = (x1 - x0) / 2, (y1 - y0) / 2
        ov = Image.new("RGBA", self.im.size, (0, 0, 0, 0))
        od = ImageDraw.Draw(ov)
        for i in range(steps):
            t = i / steps
            s = 1 + t * 1.6
            al = int(amax * (1 - t) ** 2)
            od.ellipse([(cx - rx * s) * self.k, (cy - ry * s) * self.k,
                        (cx + rx * s) * self.k, (cy + ry * s) * self.k],
                       fill=tuple(color[:3]) + (al,))
        self._merge(ov)

    # --- текст
    def measure(self, s, size, family="sans", track=0.0):
        f = get_font(family, max(4, int(size * self.k)))
        if f is None:
            return len(s) * size * 0.62
        total = 0.0
        for ch in s:
            total += self.d.textlength(ch, font=f)
        total += track * size * self.k * max(0, len(s) - 1)
        return total / self.k

    def text(self, s, cx, cy, maxw, size, fill, family="sans", track=0.0, minsize=3.0,
             shadow=None, stroke=0.0, stroke_fill=None, squish=1.0, anchor="mm"):
        """Текст с разрядкой (track в долях кегля), авто-подгонкой по ширине и обводкой."""
        while True:
            f = get_font(family, max(4, int(size * self.k)))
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
            widths = [self.d.textlength(ch, font=f) for ch in s]
            trk = track * size * self.k
            total = sum(widths) + trk * max(0, len(s) - 1)
            if total / self.k <= maxw or size <= minsize:
                break
            size -= 0.5

        x = cx * self.k - total / 2
        asc, desc = f.getmetrics()
        base_y = cy * self.k - (asc + desc) / 2
        for ch, wch in zip(s, widths):
            if ch != " ":
                if stroke and stroke_fill:
                    self.d.text((x, base_y), ch, font=f, fill=stroke_fill,
                                stroke_width=max(1, int(stroke * self.k)), stroke_fill=stroke_fill)
                if shadow:
                    self.d.text((x + self.k * 0.35, base_y + self.k * 0.35), ch, font=f, fill=shadow)
                self.d.text((x, base_y), ch, font=f, fill=fill)
            x += wch + trk

    def finish(self):
        return self.im.resize(self.size, Image.LANCZOS)


def save(path, a, noise=0, textile_=False, canvas_=False, strokes=0, vign=0.0, age=0.0):
    im = a.finish()
    if strokes:
        im = brush_strokes(im, strokes)
    if canvas_:
        im = canvas_tex(im, 3, 0.10)
    if textile_:
        im = textile(im, 4, 0.15)
    if noise:
        im = grain(im, noise, 1.0)
    if vign:
        im = vignette(im, vign)
    if age:
        im = aged(im, age)
    out(path, im)


# ---------------------------------------------------------------- декор
def frame(a, col=(104, 68, 32), w=4):
    W, H = a.W, a.H
    a.rect(0, 0, W, H, outline=col, w=w)
    a.rect(0, 0, W, H, outline=shade(col, .45), w=1)
    a.rect(1, 1, W - 1, H - 1, outline=shade(col, 1.35), w=1)
    a.rect(w - 1, w - 1, W - w + 1, H - w + 1, outline=shade(col, .4), w=1)


def gold_frame(a, w=3.4):
    """Золочёная рама: несколько валиков света и тени."""
    W, H = a.W, a.H
    cols = [(120, 78, 16), (206, 160, 52), (240, 206, 112), (168, 122, 26)]
    for i, c in enumerate(cols):
        a.rect(i * w / 4, i * w / 4, W - i * w / 4, H - i * w / 4, outline=c, w=w / 4)
    a.rect(0, 0, W, H, outline=(70, 44, 8), w=.8)
    a.rect(w, w, W - w, H - w, outline=(72, 46, 10), w=.7)


def weave(a, x0, y0, x1, y1, c1, c2, s=2):
    a.rect(x0, y0, x1, y1, fill=c1)
    for yy in range(int(y0), int(y1), s):
        for xx in range(int(x0), int(x1), s):
            if ((xx // s) + (yy // s)) % 2 == 0:
                a.rect(xx, yy, min(xx + s, x1), min(yy + s, y1), fill=c2)


def diamond(a, cx, cy, rx, ry, fill, outline=None, w=1):
    a.poly([(cx, cy - ry), (cx + rx, cy), (cx, cy + ry), (cx - rx, cy)], fill=fill, outline=outline, w=w)


def stepped_diamond(a, cx, cy, rx, ry, fill, outline=None, w=1, step=1.4):
    pts = [(cx, cy - ry), (cx + rx, cy), (cx, cy + ry), (cx - rx, cy)]
    a.poly(stair(pts, step), fill=fill, outline=outline, w=w)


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


def rivet(a, x, y, r=.55, base=(150, 160, 190)):
    a.ell(x - r - .15, y - r - .15, x + r + .15, y + r + .15, fill=shade(base, .4))
    a.ell(x - r, y - r, x + r, y + r, fill=base)
    a.ell(x - r * .6, y - r * .7, x, y - r * .1, fill=shade(base, 1.4))


def rosette(a, cx, cy, r, petal, core, ring=None, n=8, rot=0.0):
    """Розетка-«гюль»: лепестки-эллипсы вокруг центра."""
    for i in range(n):
        ang = rot + 2 * math.pi * i / n
        px, py = cx + math.cos(ang) * r * .55, cy + math.sin(ang) * r * .55
        a.ell(px - r * .38, py - r * .38, px + r * .38, py + r * .38, fill=petal)
    if ring:
        a.ell(cx - r * .72, cy - r * .72, cx + r * .72, cy + r * .72, outline=ring, w=max(.4, r * .07))
    a.ell(cx - r * .34, cy - r * .34, cx + r * .34, cy + r * .34, fill=core)


def gul(a, cx, cy, r, body, edge, dot, step=1.0):
    """Ступенчатый ромб-«гюль» с точкой внутри и зубцами по краю."""
    stepped_diamond(a, cx, cy, r, r * 1.15, body, edge, max(.3, r * .06), step)
    stepped_diamond(a, cx, cy, r * .55, r * .65, edge, None, step)
    stepped_diamond(a, cx, cy, r * .3, r * .36, dot)


def zigzag_band(a, x0, y0, x1, y1, n_teeth, col, bg=None, up=True):
    """Зубчатая кайма (килим)."""
    if bg:
        a.rect(x0, y0, x1, y1, fill=bg)
    step = (x1 - x0) / n_teeth
    pts = []
    for i in range(n_teeth):
        xa = x0 + i * step
        pts += [(xa, y0), (xa + step / 2, y1), (xa + step, y0)]
    a.poly(pts, fill=col)


def stitches(a, x0, y0, x1, y1, col, pitch=1.6, w=.18, vertical=False):
    """Пунктир — шов/стежка."""
    if vertical:
        y = y0
        while y < y1:
            a.line([(x0, y), (x0, min(y + pitch, y1))], fill=col, w=w); y += pitch * 2
    else:
        x = x0
        while x < x1:
            a.line([(x, y0), (min(x + pitch, x1), y0)], fill=col, w=w); x += pitch * 2


# ================================================================ КОВЁР 3x2
def half_step(cx, cy, hw, hh, profile, step=1.6):
    """Полупрофиль фигуры (от верхней точки к нижней) со ступеньками по сетке."""
    q = [(cx + w * hw, cy + y * hh) for w, y in profile]
    return stair(q, step)


def mirror_x_pts(pts, cx):
    return [(2 * cx - x, y) for x, y in pts]


def medallion(a, cx, cy, hw, hh, layers, step=1.6, dots=None):
    """Ступенчатый медальон из вложенных силуэтов (килимовая «гюль»)."""
    PROFILE = [(0, -1.0), (.10, -1.0), (.10, -.87), (.24, -.87), (.24, -.72), (.44, -.72),
               (.44, -.56), (.64, -.56), (.64, -.38), (.82, -.38), (.82, -.18), (.94, -.18),
               (.94, .04), (.78, .04), (.78, .26), (.58, .26), (.58, .48), (.40, .48),
               (.40, .68), (.24, .68), (.24, .86), (.10, .86), (.10, 1.0), (0, 1.0)]
    for scale, fill in layers:
        half = half_step(cx, cy, hw * scale, hh * scale, PROFILE, step)
        full = half + mirror_x_pts(half, cx)[::-1][1:-1]
        a.poly(full, fill=fill)
        a.poly(full, outline=shade(fill, .72), w=.28)
    if dots:
        col = dots
        for i, (fx, fy) in enumerate(((.62, -.62), (-.62, -.62), (.62, .62), (-.62, .62))):
            a.ell(cx + fx * hw - 1, cy + fy * hh - 1, cx + fx * hw + 1, cy + fy * hh + 1, fill=col)
            a.ell(cx + fx * hw - .38, cy + fy * hh - .38, cx + fx * hw + .38, cy + fy * hh + .38,
                  fill=shade(col, 1.45))


def carpet_model(a):
    """Ковёр: бордюр с гюлями, плотное поле, ступенчатая «гюль» в центре и два клейма по бокам."""
    W, H = a.W, a.H        # 192 x 128 «тканых» единиц
    NAVY_B = (30, 36, 54)
    GOLD_L = (216, 176, 88)
    CREAM_L = (228, 218, 184)
    FIELD_R = (162, 42, 40)

    # ---- внешние каймы
    a.rect(0, 0, W, H, fill=(118, 26, 30))
    a.rect(.6, .6, W - .6, H - .6, outline=GOLD_L, w=.5)
    a.rect(1.5, 1.5, W - 1.5, H - 1.5, outline=CREAM_L, w=.45)
    a.rect(2.2, 2.2, W - 2.2, H - 2.2, outline=(148, 42, 42), w=.6)

    # ---- широкий тёмный бордюр (два ряда мелких гюлей)
    B0, B1 = 3.0, 14.0
    a.rect(B0, B0, W - B0, H - B0, fill=NAVY_B)
    a.rect(B0, B0, W - B0, H - B0, outline=(64, 74, 100), w=.35)
    band = B1 - B0
    rows = (B0 + band * .31, B0 + band * .69)
    # горизонтальные ряды мелких гюлей
    k = 0
    x = B0 + band * .30
    while x < W - B0 - 1:
        for cy in rows:
            rosette(a, x, cy, 1.55 if k % 2 == 0 else 1.35,
                    (196, 150, 66) if k % 2 == 0 else (156, 44, 44),
                    (232, 220, 186) if k % 2 == 0 else (210, 172, 84),
                    None, 8, rot=.18 if k % 2 == 0 else .5)
        x += band * .265
        k += 1
    # вертикальные полосы бордюра
    k = 0
    y = B0 + band * .30
    while y < H - B0 - 1:
        for cx in (B0 + band * .31, W - B0 - band * .31):
            rosette(a, cx, y, 1.55 if k % 2 == 0 else 1.35,
                    (196, 150, 66) if k % 2 == 0 else (156, 44, 44),
                    (232, 220, 186) if k % 2 == 0 else (210, 172, 84),
                    None, 8, rot=.18 if k % 2 == 0 else .5)
        y += band * .265
        k += 1
    # разделительные линии бордюра
    for yy in (rows[0] + band * .2, rows[0] - band * .2):
        a.line([(B0 + 1, yy), (W - B0 - 1, yy)], fill=(58, 66, 92), w=.3)
    for xx in (B0 + band * .5, W - B0 - band * .5):
        a.line([(xx, B0 + 1), (xx, H - B0 - 1)], fill=(58, 66, 92), w=.3)

    # ---- внутренние каймы
    a.rect(B1, B1, W - B1, H - B1, outline=CREAM_L, w=.45)
    a.rect(B1 + .8, B1 + .8, W - B1 - .8, H - B1 - .8, outline=(160, 46, 42), w=1.0)
    a.rect(B1 + 1.9, B1 + 1.9, W - B1 - 1.9, H - B1 - 1.9, outline=GOLD_L, w=.3)

    # ---- красное поле
    F0 = 15.4
    a.rect(F0, F0, W - F0, H - F0, fill=FIELD_R)
    a.rect(F0, F0, W - F0, H - F0, outline=(126, 28, 30), w=.5)

    # плотный узор поля: мелкие ступенчатые ромбы в шахматку
    fw, fh = W - 2 * F0, H - 2 * F0
    nx, ny = 40, 27
    for iy in range(ny):
        for ix in range(nx):
            cx = F0 + fw * (ix + .5) / nx
            cy = F0 + fh * (iy + .5) / ny
            if (ix + iy) % 2 == 0:
                stepped_diamond(a, cx, cy, .72, .86, (146, 32, 34), None, step=.4)
                a.ell(cx - .22, cy - .22, cx + .22, cy + .22, fill=(212, 190, 146))
            else:
                stepped_diamond(a, cx, cy, .52, .62, (226, 210, 174), None, step=.3)
                a.ell(cx - .18, cy - .18, cx + .18, cy + .18, fill=(176, 52, 46))

    # ---- угловые клейма (серо-зелёные)
    for sx, x0 in ((1, F0), (-1, W - F0)):
        for sy, y0 in ((1, F0), (-1, H - F0)):
            pts = [(x0, y0), (x0 + sx * 44, y0), (x0 + sx * 44, y0 + sy * 3.2), (x0 + sx * 30, y0 + sy * 3.2),
                   (x0 + sx * 30, y0 + sy * 8.4), (x0 + sx * 20, y0 + sy * 8.4), (x0 + sx * 20, y0 + sy * 15),
                   (x0 + sx * 11, y0 + sy * 15), (x0 + sx * 11, y0 + sy * 22), (x0 + sx * 4.6, y0 + sy * 22),
                   (x0 + sx * 4.6, y0 + sy * 30), (x0, y0 + sy * 30)]
            a.poly(pts, fill=(128, 144, 128), outline=(70, 90, 74), w=.4)
            mx, my = x0 + sx * 15.6, y0 + sy * 12.4
            stepped_diamond(a, mx, my, 7.4, 6.0, (208, 196, 160), (120, 76, 40), .35, 1.1)
            stepped_diamond(a, mx, my, 4.6, 3.8, (150, 40, 44), (208, 196, 160), .3, .9)
            rosette(a, mx, my, 2.4, (204, 170, 92), (232, 222, 192), (110, 40, 36), 8)

    # ---- боковые светлые клейма
    cx0, cy0 = W / 2, H / 2
    for sgn in (-1, 1):
        mx = cx0 + sgn * 54
        pts = [(mx, cy0 - 24), (mx + 8, cy0 - 24), (mx + 8, cy0 - 17), (mx + 14, cy0 - 17),
               (mx + 14, cy0 - 8), (mx + 18, cy0 - 8), (mx + 18, cy0 + 4), (mx + 12, cy0 + 4),
               (mx + 12, cy0 + 13), (mx + 6, cy0 + 13), (mx + 6, cy0 + 20), (mx, cy0 + 20)]
        pp = stair(pts if sgn > 0 else mirror_x_pts(pts, mx), 1.2)
        a.poly(pp, fill=CREAM_L, outline=(112, 74, 34), w=.4)
        a.poly(scale_pts(pp, mx, cy0, .84), fill=NAVY_B, outline=(150, 40, 44), w=.35)
        a.poly(scale_pts(pp, mx, cy0, .64), fill=(158, 42, 44), outline=GOLD_L, w=.3)
        stepped_diamond(a, mx, cy0, 9.0, 11.0, (206, 194, 158), (120, 76, 40), .35, 1.0)
        stepped_diamond(a, mx, cy0, 6.4, 8.0, NAVY_B, (150, 40, 44), .3, .9)
        stepped_diamond(a, mx, cy0, 4.2, 5.4, (158, 42, 44), GOLD_L, .3, .8)
        a.star8(mx, cy0, 2.4, (216, 178, 92))
        a.ell(mx - .9, cy0 - .9, mx + .9, cy0 + .9, fill=(240, 230, 200))

    # ---- главный медальон
    medallion(a, cx0, cy0, 42, 44, [
        (1.00, NAVY_B),
        (.92, CREAM_L),
        (.84, NAVY_B),
        (.74, (160, 44, 42)),
        (.62, CREAM_L),
        (.50, (44, 52, 78)),
        (.38, (196, 156, 78)),
        (.26, (158, 42, 42)),
    ], step=1.1, dots=(216, 178, 92))
    # внутренняя розетка
    rosette(a, cx0, cy0, 10.5, (170, 48, 46), (230, 214, 178), (128, 40, 36), 8, rot=.2)
    a.star8(cx0, cy0, 3.0, (226, 168, 78), (150, 40, 44))
    a.ell(cx0 - 1.6, cy0 - 1.6, cx0 + 1.6, cy0 + 1.6, fill=(244, 234, 206))
    # ---- зубчатые ленты сверху и снизу поля
    for yy, up in ((F0, False), (H - F0, True)):
        n = 30
        step = fw / n
        pts = []
        for i in range(n):
            xa = F0 + i * step
            pts += [(xa, yy), (xa + step / 2, yy + (-2.2 if up else 2.2)), (xa + step, yy)]
        a.poly(pts, fill=(198, 184, 148))

def carpet():
    """Ковёр 384x256: модель рисуется крупно (192x128 «тканых» единиц), затем квантуется
    до килимовой пиксельной сетки 2x2 — как настоящий тканый ворс."""
    a = Art(3, 2, 64, OXBLOOD, px=256)      # 768x512 до уменьшения
    carpet_model(a)
    im = a.im.resize((384, 256), Image.LANCZOS)
    im = im.resize((768, 512), Image.NEAREST).resize((384, 256), Image.LANCZOS)
    out("textures/painting/carpet.png", textile(im, 3, .13, 6.0, .8))
    return im
# ================================================================ КАРТИНЫ
def pine(a, x, base, h, dark, mid, light, seed=0, width=1.0):
    """Сосна: ствол, сплошной ступенчатый силуэт кроны и «иглы» по его краю."""
    rnd = random.Random(seed)
    tw = max(0.8, h * 0.034 * width)
    # ствол
    a.poly([(x - tw * .85, base), (x - tw * .35, base - h * .16), (x - tw * .3, base - h * .74),
            (x + tw * .3, base - h * .74), (x + tw * .35, base - h * .16), (x + tw * .85, base)],
           fill=shade(dark, .82))
    a.line([(x - tw * .08, base - h * .05), (x - tw * .04, base - h * .7)], fill=light, w=max(.22, tw * .3))
    # ступенчатый силуэт кроны
    layers = max(5, int(h / 5.0))
    prof_r, prof_l = [], []
    for i in range(layers):
        t = i / layers
        yy = base - h * (.34 + t * .66)
        spread = h * .30 * (1 - t * .76) * width
        prof_r.append((x + spread, yy))
        prof_r.append((x + spread * .78, yy - h * .035))
        prof_l.append((x - spread, yy))
        prof_l.append((x - spread * .78, yy - h * .035))
    crown = [(x, base - h)] + prof_r + [(x + tw * .6, base - h * .3), (x + tw * .6, base)] +             [(x - tw * .6, base)] + [(x - tw * .6, base - h * .3)] + prof_l[::-1]
    a.poly(crown, fill=mid)
    # тени и блики по силуэту
    a.poly([(x, base - h)] + prof_r + [(x + tw * .6, base - h * .3), (x + tw * .6, base), (x, base)],
           fill=shade(mid, .82))
    a.poly([(x, base - h)] + prof_l + [(x - tw * .6, base - h * .3), (x - tw * .6, base), (x, base)],
           fill=shade(mid, 1.12))
    # иглы по краям ярусов
    for i in range(layers):
        t = i / layers
        yy = base - h * (.34 + t * .66)
        spread = h * .30 * (1 - t * .76) * width
        for s_ in (-1, 1):
            for j in range(5):
                f = .35 + .65 * (j / 4)
                nx = x + s_ * spread * f
                ny = yy - h * .012 * f
                ln = h * .045 * (1.15 - f * .5) * rnd.uniform(.8, 1.15)
                col = rnd.choice((dark, mid, light, mid))
                a.line([(nx, ny), (nx + s_ * ln * .55, ny + ln * .75)], fill=col, w=max(.26, h * .009))
                a.line([(nx, ny + h * .012), (nx + s_ * ln * .3, ny + h * .012 + ln * .55)],
                       fill=col, w=max(.24, h * .008))
    # макушка
    a.poly([(x, base - h - h * .05), (x + tw * 1.4, base - h + h * .04),
            (x - tw * 1.4, base - h + h * .04)], fill=shade(mid, 1.1))


def bear(a, x, y, s, d=1, seed=0):
    """Медведь на бревне: торс, голова, уши, морда, лапы, когти, блик шерсти."""
    rnd = random.Random(seed)
    fur, darkf, lite = (104, 68, 36), (54, 34, 16), (166, 120, 72)
    X = lambda v: x + d * v * s
    Y = lambda v: y + v * s
    # лапы
    for lx, ln in ((-15, 5), (-9, 4.5), (7, 4.5), (12, 5)):
        a.poly([(X(lx), Y(-2)), (X(lx + ln), Y(-1.4)), (X(lx + ln + .8), Y(.6)), (X(lx - .6), Y(.8))],
               fill=darkf)
        for c in range(3):
            a.line([(X(lx + .4 + c * 1.2), Y(.5)), (X(lx + .2 + c * 1.2), Y(-.4))], fill=(196, 176, 148), w=.25)
    # торс
    a.ell(X(-16), Y(-21), X(13), Y(-3), fill=fur, outline=darkf, w=.5)
    a.ell(X(-9), Y(-20), X(6), Y(-9), fill=lite)
    for i in range(9):
        a.line([(X(-12 + i * 2.2), Y(-17 + rnd.uniform(-1, 1))),
                (X(-11 + i * 2.2), Y(-12 + rnd.uniform(-1, 1)))], fill=darkf, w=.25)
    # голова
    a.ell(X(9), Y(-28), X(13.4), Y(-22.6), fill=darkf)   # ухо
    a.ell(X(16.6), Y(-28), X(21), Y(-22.6), fill=darkf)
    a.ell(X(10), Y(-26.4), X(12.6), Y(-24), fill=(120, 84, 48))
    a.ell(X(17.4), Y(-26.4), X(20), Y(-24), fill=(120, 84, 48))
    a.ell(X(7.5), Y(-25), X(22.5), Y(-9.5), fill=fur, outline=darkf, w=.5)
    a.ell(X(16), Y(-18.6), X(24.4), Y(-10.4), fill=(186, 148, 100), outline=darkf, w=.4)
    a.ell(X(22), Y(-18.4), X(24.6), Y(-15.6), fill=(40, 30, 22))
    a.ell(X(15.8), Y(-21.4), X(17.8), Y(-19.4), fill=(30, 22, 16))
    a.ell(X(16.2), Y(-21.0), X(16.9), Y(-20.3), fill=(240, 240, 230))
    a.line([(X(18.6), Y(-15.4)), (X(21.4), Y(-15.2))], fill=(60, 40, 26), w=.3)
    a.line([(X(21.2), Y(-13.6)), (X(22.6), Y(-14.6))], fill=(60, 40, 26), w=.25)


def forest_morning():
    """«Утро в сосновом лесу»: туман, косой свет, поваленное дерево, медвежата."""
    a = Art(3, 2, 64, (196, 208, 170), px=PAINT_PX)
    W, H = a.W, a.H
    # небо и туман
    a.vgrad(0, 0, W, 62, (250, 226, 160), (214, 222, 190))
    a.halo(118, 26, 44, (255, 244, 200), 150)
    a.ell(100, 16, 136, 36, fill=(255, 248, 214))
    # дальний лес — дымка
    for x in range(-6, W + 10, 5):
        hh = random.uniform(20, 32)
        a.poly([(x, 62), (x + random.uniform(1.2, 2.4), 62 - hh), (x + 4, 62)],
               fill=mix((150, 172, 150), (210, 218, 196), random.uniform(0, .45)))
    a.tpoly([(0, 46), (W, 42), (W, 74), (0, 78)], (244, 246, 226), 120)
    # средний план
    for x in range(-4, W + 14, 9):
        pine(a, x + random.uniform(-2, 2), 76 + random.uniform(-3, 3), random.uniform(34, 46),
             (58, 96, 66), (78, 122, 82), (104, 148, 100), seed=x)
    a.tpoly([(0, 66), (W, 62), (W, 86), (0, 90)], (232, 240, 218), 90)
    # земля
    a.vgrad(0, 74, W, H, (110, 146, 84), (44, 76, 38))
    for _ in range(420):
        x, y = random.uniform(0, W), random.uniform(78, H)
        y = max(y, 80 + (H - 80) * ((y - 78) / (H - 78)) ** .6)
        c = random.choice(((132, 172, 92), (100, 142, 74), (56, 90, 46), (40, 70, 34)))
        a.line([(x, y), (x + random.uniform(-1.4, 1.4), y - random.uniform(2, 5))], fill=c, w=.5)
    # поваленное дерево
    sy = lambda x: 101 - (x - 30) * 27 / 122
    a.poly([(28, 96), (154, 68), (158, 82), (34, 112)], fill=(96, 64, 36), outline=(58, 38, 20), w=.5)
    a.poly([(28, 96), (154, 68), (155, 73), (31, 102)], fill=(140, 100, 60))
    for _ in range(60):
        x = random.uniform(32, 152); y = sy(x) + random.uniform(3, 12)
        a.line([(x, y), (x + random.uniform(6, 16), y - random.uniform(.6, 2.4))],
               fill=random.choice(((64, 42, 22), (120, 84, 48), (44, 28, 14))), w=.45)
    a.ell(150, 68, 160, 82, fill=(208, 166, 108), outline=(64, 42, 20), w=.7)
    a.ell(152, 70, 158, 80, outline=(158, 118, 70), w=.5)
    a.ell(154.4, 73, 155.8, 77, outline=(120, 84, 48), w=.4)
    # медвежата
    for bx, s, d, sd in ((48, .72, -1, 3), (66, .64, 1, 5), (92, 1.15, -1, 11), (124, .6, -1, 13),
                         (140, .52, 1, 17)):
        bear(a, bx, sy(bx) + 2.0, s, d, sd)
    # папоротники и трава на переднем плане
    for _ in range(90):
        bx = random.uniform(0, W); by = random.uniform(112, H + 6)
        for ang in (-.85, -.42, 0, .42, .85):
            a.line([(bx, by), (bx + 7 * math.sin(ang), by - 8 * math.cos(ang))],
                   fill=random.choice(((28, 76, 38), (44, 100, 50), (60, 118, 58))), w=.7)
    # передние стволы
    for tx, tw, sd in ((12, 13, 1), (184, 11, 2)):
        a.rect(tx - tw / 2, 0, tx + tw / 2, H, fill=(86, 56, 30))
        a.rect(tx + tw * .08, 0, tx + tw / 2, H, fill=(112, 76, 42))
        a.rect(tx - tw / 2, 0, tx - tw * .22, H, fill=(58, 36, 18))
        rnd = random.Random(sd)
        for _ in range(int(tw * 3)):
            xx = tx - tw / 2 + rnd.uniform(0, tw)
            a.line([(xx, 0), (xx + rnd.uniform(-1.2, 1.2), H)], fill=shade((96, 62, 34), rnd.choice((.7, 1.25))), w=.7)
        for _ in range(50):
            xx = tx - tw / 2 + rnd.uniform(0, tw * .8); yy = rnd.uniform(0, H)
            a.line([(xx, yy), (xx + rnd.uniform(1.2, 3.4), yy + rnd.uniform(-.5, .5))], fill=(46, 28, 14), w=.5)
    for tx in (12, 184):
        full = random.Random(tx)
        for _ in range(40):
            cx = tx + full.uniform(-30, 30); cy = full.uniform(-2, 20); r = full.uniform(4, 9)
            a.ell(cx - r, cy - r * .7, cx + r, cy + r * .7, fill=full.choice(((22, 60, 36), (32, 78, 44), (18, 50, 30))))
    # косые лучи света
    for dx in (0, 22, 46):
        a.tpoly([(112 + dx * .2, 26), (128 + dx * .2, 26), (96 + dx * 1.7 + 34, H), (54 + dx * 1.7 + 34, H)],
                (255, 246, 200), 22)
    a.tpoly([(0, H - 26), (W, H - 40), (W, H), (0, H)], (30, 54, 28), 90)
    save("textures/painting/bear.png", a, canvas_=True, strokes=160, vign=.28, age=.08)


def laurel(a, cx, cy, r, col=(196, 158, 60), leaf=(72, 108, 62)):
    for s in (-1, 1):
        for i in range(9):
            t = i / 8
            ang = math.pi / 2 + s * (0.25 + t * 0.95)
            px, py = cx + math.cos(ang) * r * (1 - t * .1) * s * 0 + s * math.sin(t * 2.1) * r * .55, cy + r * (.55 - t * 1.1)
            lx, ly = cx + s * (r * .55 - t * r * .1), cy + r * (.5 - t * 1.0)
            a.ell(lx - 1.5, ly - .8, lx + 1.5, ly + .8, fill=leaf, outline=shade(leaf, .7), w=.2)
            a.ell(lx - 2.2, ly + .4, lx + .6, ly + 2.0, fill=shade(leaf, 1.2))


def leader():
    """Портрет вождя: китель, орден, золочёная рама, табличка."""
    a = Art(1, 2, 64, (150, 34, 34), px=PAINT_PX)
    a.vgrad(0, 0, 64, 128, (176, 44, 40), (118, 22, 26))
    a.rect(4.6, 4.6, 59.4, 123.4, fill=(228, 216, 186), outline=(150, 110, 40), w=.8)
    a.rect(6.4, 6.4, 57.6, 121.6, fill=(198, 188, 160), outline=(120, 88, 32), w=.4)
    # фон портрета: оливковый, с ореолом
    a.vgrad(8, 8, 56, 96, (150, 160, 138), (104, 116, 100))
    a.halo(32, 42, 30, (226, 232, 210), 130)
    for i in range(18):
        x = 8 + i * 2.7
        a.line([(x, 8), (x, 96)], fill=(140, 150, 128), w=.3)
    a.rect(8, 8, 56, 96, outline=(58, 66, 52), w=.8)
    # китель
    a.poly([(8, 96), (8, 80), (16, 70), (24, 65), (40, 65), (48, 70), (56, 80), (56, 96)],
           fill=(72, 82, 62), outline=(34, 42, 28), w=.7)
    a.poly([(16, 70), (24, 65), (26, 96), (12, 96)], fill=(62, 72, 54))
    a.poly([(48, 70), (40, 65), (38, 96), (52, 96)], fill=(60, 70, 52))
    a.line([(32, 66), (32, 96)], fill=(46, 54, 38), w=.6)     # планка
    a.poly([(23, 65), (32, 84), (27, 66)], fill=(214, 208, 186), outline=(150, 142, 120), w=.4)
    a.poly([(41, 65), (32, 84), (37, 66)], fill=(206, 200, 178), outline=(148, 140, 118), w=.4)
    a.poly([(30.8, 70), (33.2, 70), (34.6, 82), (32, 86), (29.4, 82)], fill=(146, 26, 26), outline=(96, 16, 18), w=.3)
    for yy in (74, 78, 82):
        a.line([(30, yy), (34, yy)], fill=(186, 156, 96), w=.3)
    # шея и воротник
    a.rect(27, 56, 37, 68, fill=(178, 130, 96))
    a.poly([(27, 56), (37, 56), (36, 64), (32, 66), (28, 64)], fill=(166, 118, 86))
    a.poly([(26, 62), (32, 67), (38, 62), (38, 66), (32, 70), (26, 66)], fill=(196, 190, 168))
    # уши и лицо
    a.ell(19.4, 38, 23.6, 49, fill=(206, 156, 118), outline=(148, 100, 68), w=.45)
    a.ell(40.4, 38, 44.6, 49, fill=(206, 156, 118), outline=(148, 100, 68), w=.45)
    a.ell(24.2, 44.4, 26.4, 47.6, fill=(180, 128, 100))
    a.ell(37.6, 44.4, 39.8, 47.6, fill=(180, 128, 100))
    a.ell(20.8, 23.6, 43.2, 60.4, fill=SKIN, outline=(146, 98, 66), w=.5)
    a.ell(23, 27, 41, 43, fill=(230, 186, 146))     # свет на лбу
    a.pie((20.8, 23.6, 43.2, 60.4), 30, 150, (196, 146, 106))
    # волосы
    a.pie((20, 21, 44, 47), 180, 360, (168, 170, 166))
    a.ell(20.6, 22.4, 43.4, 33, fill=(176, 178, 174))
    a.poly([(20.6, 28), (22.6, 24), (24, 30)], fill=(150, 152, 148))
    a.poly([(43.4, 28), (41.4, 24), (40, 30)], fill=(150, 152, 148))
    for i in range(14):
        xx = 21 + i * 1.6
        a.line([(xx, 23.6), (xx + .6, 27.4)], fill=(196, 198, 194), w=.22)
    # брови, глаза
    for ex in (25.2, 34.4):
        a.ell(ex, 39.4, ex + 4.6, 42.6, fill=(248, 246, 236), outline=(96, 70, 56), w=.35)
        a.ell(ex + 1.3, 39.8, ex + 3.3, 42.2, fill=(74, 56, 38))
        a.ell(ex + 1.6, 40.1, ex + 2.5, 41.1, fill=(20, 16, 12))
        a.line([(ex - .6, 38.3), (ex + 5.0, 37.6)], fill=(122, 120, 114), w=.85)
        a.line([(ex - .2, 43.2), (ex + 4.6, 42.9)], fill=(178, 132, 100), w=.35)   # мешок под глазом
    # нос
    a.line([(32, 42.4), (31, 48.4), (33.4, 49.4)], fill=(178, 126, 92), w=.6)
    a.ell(30.2, 48.2, 33.8, 50.2, fill=(196, 146, 108))
    # усы и рот
    a.poly([(25.6, 52.2), (32, 50.8), (38.4, 52.2), (36, 55.2), (32, 53.8), (28, 55.2)],
           fill=(158, 158, 154), outline=(112, 112, 108), w=.35)
    for i in range(10):
        a.line([(27 + i * 1.1, 52.4 + (0.2 if i % 2 else 0)), (27 + i * 1.1, 54.4)], fill=(196, 196, 192), w=.2)
    a.line([(29.4, 56.6), (34.8, 56.4)], fill=(140, 78, 70), w=.55)
    a.line([(30, 57.4), (34, 57.3)], fill=(176, 118, 106), w=.3)
    # награды
    a.star(18.6, 79.4, 3.6, (226, 186, 70), (132, 92, 20))
    a.star(18.6, 79.4, 1.8, (250, 216, 120))
    a.rect(16.4, 83, 20.8, 88, fill=(150, 30, 30), outline=(96, 20, 22), w=.3)
    a.star(45.4, 79.4, 3.6, (196, 40, 36), (108, 20, 22))
    a.star(45.4, 79.4, 1.8, (236, 96, 84))
    a.rect(43.2, 83, 47.6, 88, fill=(206, 170, 64), outline=(132, 96, 24), w=.3)
    a.rect(8, 8, 56, 96, outline=(40, 48, 36), w=.7)
    # табличка
    a.rect(9, 99, 55, 118.4, fill=(128, 24, 26), outline=(196, 156, 62), w=.9)
    a.rect(10.4, 100.4, 53.6, 117, outline=(214, 178, 84), w=.35)
    a.star(32, 109, 6.2, (222, 182, 74), (140, 96, 22))
    a.star(32, 109, 3.0, (246, 214, 128))
    a.line([(13, 109), (23, 109)], fill=(226, 214, 178), w=.9)
    a.line([(41, 109), (51, 109)], fill=(226, 214, 178), w=.9)
    a.line([(19, 115.6), (45, 115.6)], fill=(206, 168, 70), w=.5)
    a.line([(22, 117.2), (42, 117.2)], fill=(172, 128, 40), w=.35)
    gold_frame(a, 3.2)
    save("textures/painting/leader.png", a, canvas_=True, strokes=90, vign=.22, age=.12)


def limb(a, p0, p1, w, col=(238, 240, 246), edge=(104, 110, 126)):
    a.line([p0, p1], fill=edge, w=w + 1.5)
    a.line([p0, p1], fill=col, w=w)
    a.line([lerp_pt(p0, p1, .2), lerp_pt(p0, p1, .85)], fill=(252, 253, 255), w=w * .26)


def cosmonaut():
    """«Первый в космосе»: звёздное небо, Земля, «Восток», спутник, космонавт в шлеме."""
    a = Art(2, 2, 64, (4, 8, 32), px=PAINT_PX)
    W, H = a.W, a.H
    a.vgrad(0, 0, W, H, (3, 5, 24), (26, 40, 92))
    # звёзды: яркость и ореол у крупных
    for _ in range(260):
        x, y = random.uniform(0, W), random.uniform(0, 104)
        b = random.random()
        r = .2 + b * .55
        col = random.choice(((255, 255, 235), (204, 224, 255), (255, 232, 200), (240, 244, 255)))
        a.ell(x - r, y - r, x + r, y + r, fill=shade(col, .55 + .45 * b))
        if b > .93:
            a.halo(x, y, 1.8, col, 110, 6)
            a.line([(x - 2.6, y), (x + 2.6, y)], fill=col, w=.22)
            a.line([(x, y - 2.6), (x, y + 2.6)], fill=col, w=.22)
    # Земля
    a.glow((26, 78, 186, 236), (92, 156, 240), 80, 12)
    a.ell(28, 80, 184, 236, fill=(26, 72, 148), outline=(126, 186, 250), w=1.1)
    a.ell(30, 82, 182, 234, fill=(34, 84, 164))
    for box, alpha in (((34, 84, 96, 150), 70), ((108, 96, 170, 140), 55), ((46, 150, 170, 190), 40)):
        a.tell(*box, (70, 148, 232), alpha)
    # материки
    a.poly([(78, 100), (92, 92), (108, 90), (124, 94), (140, 104), (130, 112), (112, 108), (100, 114), (88, 112)],
           fill=(58, 128, 66), outline=(30, 84, 40), w=.5)
    a.poly([(96, 120), (108, 116), (118, 126), (114, 144), (104, 150), (98, 138)],
           fill=(66, 138, 72), outline=(30, 84, 40), w=.5)
    a.ell(100, 124, 111, 133, fill=(198, 176, 96))
    for box in ((82, 114, 100, 120), (118, 108, 138, 115), (68, 128, 88, 134), (116, 150, 140, 157)):
        a.tell(*box, (244, 250, 255), 170)
    a.tell(34, 150, 180, 232, (10, 26, 70), 60)
    # ракета «Восток»
    for x0 in (12, 30):
        a.rrect(x0, 38, x0 + 6.4, 66, 1.4, fill=(214, 217, 226), outline=(104, 110, 126), w=.5)
        a.poly([(x0, 38), (x0 + 3.2, 30), (x0 + 6.4, 38)], fill=(214, 217, 226), outline=(104, 110, 126), w=.5)
        a.poly([(x0 + 1, 66), (x0 + 5.4, 66), (x0 + 4.4, 70.6), (x0 + 2, 70.6)], fill=(46, 46, 54))
        a.poly([(x0 + 1.4, 70.6), (x0 + 5, 70.6), (x0 + 3.2, 84)], fill=(255, 152, 34))
        a.poly([(x0 + 2.2, 70.6), (x0 + 4.2, 70.6), (x0 + 3.2, 80)], fill=(255, 236, 120))
    a.rrect(17.4, 26, 30.6, 70, 1.2, fill=(232, 234, 242), outline=(104, 110, 126), w=.6)
    a.rect(17.4, 26, 20.6, 70, fill=(190, 194, 208))
    a.rect(21, 26, 23, 70, fill=(246, 248, 252))
    a.poly([(17.4, 26), (24, 9), (30.6, 26)], fill=(232, 234, 242), outline=(104, 110, 126), w=.6)
    a.poly([(20.8, 18), (24, 9), (27.2, 18)], fill=(150, 26, 26))
    a.ell(21.2, 34, 26.8, 39.6, fill=(56, 106, 186), outline=(104, 110, 126), w=.5)
    a.ell(22, 34.6, 24, 36.6, fill=(160, 196, 240))
    a.rect(17.4, 55.4, 30.6, 58.8, fill=(150, 26, 26))
    a.star(24, 57, 1.5, (226, 186, 70))
    a.poly([(18.6, 70), (29.4, 70), (28.4, 75.4), (19.6, 75.4)], fill=(46, 46, 54))
    # спутник
    for ex, ey in ((16, 94), (13, 101), (13, 107), (16, 114)):
        a.line([(40, 104), (ex, ey)], fill=(196, 198, 210), w=.5)
    a.ell(35, 99, 45, 109, fill=(196, 200, 210), outline=(104, 110, 126), w=.5)
    a.ell(36.6, 100.6, 39.4, 103.4, fill=WHITE)
    a.arc((35, 99, 45, 109), 200, 340, (150, 156, 172), 1.0)
    # трос
    a.line([(77, 58), (64, 74), (48, 70), (36, 52)], fill=(148, 154, 174), w=.8)
    # космонавт: ранец, тело, руки, ноги, шлем
    a.rrect(106, 44, 116, 58, 2, fill=(160, 166, 182), outline=(92, 98, 114), w=.5)
    limb(a, (82, 62), (76, 80), 7)
    limb(a, (92, 62), (102, 79), 7)
    a.ell(70.6, 78, 80.4, 85.4, fill=(84, 86, 100), outline=(38, 38, 48), w=.5)
    a.ell(99, 75.4, 108.8, 82.8, fill=(84, 86, 100), outline=(38, 38, 48), w=.5)
    a.rrect(76, 36, 98, 66, 4.5, fill=(238, 240, 246), outline=(104, 110, 126), w=.7)
    a.rect(77.4, 58, 96.6, 61, fill=(146, 151, 166))
    a.rect(78, 40, 82, 64, fill=(250, 251, 254))
    a.star(87, 46, 4.0, (150, 26, 26), (96, 16, 18))
    a.rect(80.6, 52, 93.4, 56.4, fill=(120, 126, 142), outline=(76, 80, 96), w=.3)
    a.ell(82, 53, 84.4, 55.4, fill=(255, 92, 60))
    a.ell(86.4, 53, 88.8, 55.4, fill=(96, 224, 124))
    limb(a, (77, 42), (63, 33), 6)
    a.ell(58.4, 28.4, 66.6, 36.6, fill=(250, 250, 255), outline=(104, 110, 126), w=.5)
    a.line([(60, 31), (64, 33.4)], fill=(200, 206, 220), w=.4)
    limb(a, (96, 42), (108, 50), 6)
    a.ell(104.4, 46.4, 112.6, 54.6, fill=(250, 250, 255), outline=(104, 110, 126), w=.5)
    # шлем
    a.ell(75, 13, 97, 39, fill=(242, 244, 250), outline=(104, 110, 126), w=.8)
    a.arc((75, 13, 97, 39), 200, 340, (172, 30, 30), 1.4)
    a.ell(78.6, 18.4, 93.4, 35.4, fill=(34, 56, 118), outline=(78, 88, 128), w=.5)
    a.ell(79.4, 19, 93, 24, fill=(72, 104, 176))
    a.ell(80.4, 20.4, 86, 25.4, fill=(158, 196, 244))
    a.ell(83, 21.4, 85.4, 23.4, fill=(226, 240, 255))
    a.pie((78.6, 18.4, 93.4, 35.4), 40, 140, (26, 76, 134))
    a.line([(80, 31), (88, 27)], fill=(96, 130, 190), w=.3)
    a.rect(79, 37, 93, 39.6, fill=(150, 26, 26))
    a.rect(78, 12, 94, 13.4, fill=(200, 206, 220))
    save("textures/painting/cosmonaut.png", a, canvas_=True, strokes=70, vign=.25, age=.05)


def still_life():
    """Натюрморт: чай в подстаканнике, хлеб, кефир, яблоко, клеёнка."""
    a = Art(2, 1, 64, (96, 126, 116), px=PAINT_PX)
    W, H = a.W, a.H
    # обои с тиснением
    a.vgrad(0, 0, W, 40, (120, 148, 136), (86, 112, 104))
    for x in range(0, W, 8):
        a.line([(x, 0), (x, 40)], fill=(104, 132, 120), w=.6)
    for x in range(4, W, 8):
        for y in range(4, 38, 9):
            a.star8(x, y, 1.5, (150, 176, 160))
            a.ell(x - .5, y - .5, x + .5, y + .5, fill=(74, 100, 92))
    # скатерть-клеёнка
    a.rect(0, 34, W, H, fill=(232, 222, 194))
    for j, y in enumerate(range(38, H, 6)):
        for i, x in enumerate(range(0, W, 6)):
            if (i + j) % 2 == 0:
                a.rect(x, y, x + 6, y + 6, fill=(196, 74, 64))
                a.line([(x + 1, y + 1), (x + 5, y + 5)], fill=(216, 108, 96), w=.3)
    a.tpoly([(0, 34), (W, 34), (W, 44), (0, 44)], (255, 255, 255), 40)
    a.rect(0, 34, W, 38, fill=(112, 74, 40)); a.rect(0, 34, W, 35.4, fill=(152, 106, 60))
    a.rect(0, 37.4, W, 38.6, fill=(70, 44, 22))
    # тени под предметами
    for box, alpha in (((10, 52, 40, 60), 70), ((40, 52, 100, 61), 60), ((96, 52, 118, 59), 55), ((112, 52, 126, 59), 50)):
        a.tell(*box, (36, 24, 20), alpha)
    # стакан в подстаканнике
    a.poly([(16, 20), (33, 20), (31, 53), (18, 53)], fill=(214, 168, 88), outline=(132, 96, 32), w=.7)
    a.poly([(16.8, 21), (32.2, 21), (31.6, 27), (17.4, 27)], fill=(238, 214, 150))
    a.poly([(17.4, 26), (31.6, 26), (31.2, 34), (17.8, 34)], fill=(150, 74, 32))       # чай
    a.poly([(17.8, 27), (31.2, 27), (31, 30), (18, 30)], fill=(186, 104, 44))
    a.line([(20, 22), (20.6, 50)], fill=(255, 255, 255), w=.7)
    a.poly([(18.4, 34), (30.6, 34), (30, 53), (19, 53)], fill=(222, 182, 76), outline=(130, 96, 24), w=.6)
    for x in (21, 25, 29):
        a.rrect(x - 1.1, 36, x + 1.1, 50, 1, fill=(140, 104, 48), outline=(96, 68, 28), w=.3)
    a.star(25, 43, 2.8, (150, 26, 26), (96, 16, 18))
    a.arc((30, 34, 41, 50), -84, 84, (218, 180, 74), 2.2)
    a.arc((30, 34, 41, 50), -84, 84, (132, 96, 24), .5)
    a.ell(23.4, 15.6, 29, 21, fill=(226, 226, 232), outline=(150, 156, 168), w=.3)   # пар
    a.ell(26, 12, 30.4, 17, fill=(236, 236, 240), outline=(164, 168, 178), w=.25)
    # подстаканник сбоку: дужка
    a.arc((10, 30, 18, 46), -90, 90, (206, 162, 68), 1.4)
    # хлеб
    a.rrect(44, 34, 92, 54, 8, fill=(178, 114, 50), outline=(104, 62, 24), w=.9)
    a.rrect(46, 33, 90, 45, 7, fill=(210, 148, 76))
    for x in (52, 62, 72, 82):
        a.line([(x, 34), (x + 6, 44)], fill=(126, 74, 30), w=1.2)
        a.line([(x + .6, 34), (x + 6.6, 43)], fill=(232, 176, 106), w=.35)
    for _ in range(90):
        x, y = random.uniform(45, 91), random.uniform(35, 53)
        a.ell(x - .25, y - .25, x + .25, y + .25, fill=random.choice(((150, 92, 38), (230, 186, 120))))
    a.line([(44, 50), (92, 50)], fill=(120, 72, 28), w=.5)
    # ломоть хлеба
    a.rrect(36, 43, 56, 57, 2.5, fill=(240, 214, 150), outline=(152, 98, 42), w=1)
    for hx, hy in ((40, 47), (45, 51), (49, 46), (42, 53), (52, 53)):
        a.ell(hx - .8, hy - .8, hx + .8, hy + .8, fill=(212, 182, 118))
    a.line([(36, 44), (56, 44)], fill=(196, 156, 92), w=.6)
    # кефир
    a.rrect(98, 30, 113, 55, 3, fill=(234, 240, 244), outline=(136, 146, 162), w=.7)
    a.rect(102.6, 19, 108.4, 30, fill=(234, 240, 244), outline=(136, 146, 162), w=.6)
    a.rrect(101.6, 16, 109.4, 20, .8, fill=(192, 198, 210), outline=(108, 116, 134), w=.5)
    a.rect(98.6, 36, 112.4, 47, fill=(54, 96, 168))
    a.rect(98.6, 39.4, 112.4, 43.4, fill=(244, 246, 250))
    a.ell(103.6, 40, 107.4, 43, fill=(150, 26, 26))
    a.line([(100, 32), (100, 53)], fill=(255, 255, 255), w=.7)
    a.line([(111, 32), (111.4, 52)], fill=(212, 220, 228), w=.5)
    # яблоко
    a.ell(114, 43, 126.4, 56, fill=(190, 44, 38), outline=(108, 20, 22), w=.7)
    a.ell(115.6, 45, 119.4, 49, fill=(238, 118, 106))
    a.ell(120.6, 47.4, 125.4, 52.4, fill=(164, 32, 30))
    a.line([(120, 43.6), (121, 39.6)], fill=(92, 58, 28), w=.8)
    a.poly([(121.4, 41), (126.4, 38.6), (122.6, 43.4)], fill=(74, 148, 74), outline=(32, 92, 38), w=.35)
    # крошки и блики
    for _ in range(40):
        x, y = random.uniform(36, 96), random.uniform(53, 58)
        a.ell(x - .3, y - .3, x + .3, y + .3, fill=(196, 150, 88))
    a.tpoly([(0, 0), (W, 0), (W, 14), (0, 10)], (255, 246, 220), 26)
    save("textures/painting/still_life.png", a, canvas_=True, strokes=120, vign=.26, age=.1)


# ================================================================ ПЛАКАТЫ
def poster_paper(a, w=1, h=1):
    """Общий фон плаката: бумага с зерном, обтрёпанными углами и лёгкой тенью."""
    W, H = a.W, a.H
    a.rect(0, 0, W, H, fill=(238, 226, 194))
    a.tell(-W * .12, -H * .12, W * .16, H * .16, (150, 112, 52), 26)
    a.tell(W * .84, H * .84, W * 1.12, H * 1.12, (150, 112, 52), 34)
    a.rect(0, 0, W, H, outline=(58, 46, 30), w=1.4)
    a.rect(.8, .8, W - .8, H - .8, outline=(198, 176, 128), w=.4)


def finish_poster(a, name, strokes=60, age=.14):
    save(f"textures/painting/{name}.png", a, canvas_=False, strokes=strokes, vign=.2, age=age)


def poster_boltun():
    """«Не болтай!»: красная лента, работяга с пальцем у губ, крупный шрифт."""
    a = Art(1, 1, 64, CREAM, px=PAINT_PX)
    W, H = a.W, a.H
    a.vgrad(0, 0, W, H, (240, 230, 198), (222, 204, 164))
    a.poly([(0, 0), (W, 0), (W, 15), (0, 15)], fill=(158, 32, 30))
    a.rect(0, 15, W, 16.6, fill=(104, 20, 22))
    a.rect(0, 16.6, W, 17.4, fill=(206, 168, 78))
    a.text("НЕ БОЛТАЙ!", W / 2, 8.2, 56, 10.6, (244, 236, 210), "sans", track=.02, shadow=(96, 16, 18))
    # фигура: плечи, шея, лицо, косынка
    a.poly([(3, 56), (6, 46), (16, 41), (26, 39.5), (38, 39.5), (48, 41), (58, 46), (61, 56)],
           fill=(54, 64, 96), outline=(24, 30, 52), w=.7)
    a.poly([(3, 56), (6, 46), (16, 41), (20, 56)], fill=(46, 56, 86))
    a.rect(27.4, 34, 36.6, 44, fill=(184, 136, 102))
    a.ell(21.4, 14.6, 42.6, 37.6, fill=SKIN, outline=(148, 100, 68), w=.55)
    a.ell(23.2, 17.2, 40.8, 29.6, fill=(234, 192, 154))
    a.ell(24.6, 19.6, 39.4, 24.4, fill=(240, 200, 162))
    # косынка
    a.poly([(18.4, 30), (18, 21), (23, 13.4), (41, 13.4), (46, 21), (45.6, 30), (41, 22), (32, 18.4), (23, 22)],
           fill=(156, 30, 30), outline=(100, 16, 18), w=.6)
    a.poly([(18.4, 30), (18, 21), (21, 16), (24, 30)], fill=(174, 40, 38))
    a.ell(40.4, 30.4, 46.6, 36.6, fill=(156, 30, 30), outline=(100, 16, 18), w=.45)
    a.line([(41.2, 32.6), (45.8, 34.4)], fill=(196, 70, 62), w=.4)
    # глаза, брови, нос
    for ex in (25.2, 33.8):
        a.ell(ex, 24.4, ex + 4.2, 27.2, fill=(250, 248, 238), outline=(88, 62, 48), w=.35)
        a.ell(ex + 1.2, 24.6, ex + 3.0, 27.0, fill=(52, 40, 28))
        a.ell(ex + 1.5, 24.9, ex + 2.3, 25.8, fill=(16, 12, 8))
        a.line([(ex - .4, 23.1), (ex + 4.6, 22.4)], fill=(88, 58, 38), w=.7)
    a.line([(31.8, 27.2), (31.2, 30.4), (33.2, 30.8)], fill=(176, 126, 96), w=.45)
    # палец у губ и кулак
    a.ell(22.4, 37.4, 30.6, 45.6, fill=(232, 190, 152), outline=(148, 100, 68), w=.5)
    a.rrect(26.6, 35.2, 39.4, 50.4, 4.2, fill=(232, 190, 152), outline=(148, 100, 68), w=.55)
    a.rrect(30.9, 22.4, 33.9, 36.4, 1.5, fill=(236, 194, 156), outline=(148, 100, 68), w=.45)
    a.ell(30.7, 21.0, 34.3, 24.6, fill=(240, 202, 164), outline=(148, 100, 68), w=.4)
    a.ell(31.4, 21.8, 32.6, 23.0, fill=(250, 220, 188))
    for y in (38.6, 42, 45.4):
        a.line([(28.4, y), (37.6, y)], fill=(172, 122, 92), w=.35)
    a.line([(31.4, 36), (31.4, 45)], fill=(192, 142, 108), w=.3)
    # нижняя плашка
    a.rect(0, 55.6, W, H, fill=(26, 24, 22))
    a.rect(0, 55.6, W, 56.4, fill=(206, 168, 78))
    a.text("СЛЕДИ ЗА ЯЗЫКОМ", W / 2, 60.4, 56, 5.6, (236, 226, 196), "sans", track=.04)
    finish_poster(a, "poster_boltun")


def poster_plan():
    """«Выполним пятилетку досрочно!»: цех, дым, растущий график."""
    a = Art(2, 1, 64, CREAM, px=PAINT_PX)
    W, H = a.W, a.H
    a.vgrad(0, 0, W, H, (244, 232, 198), (222, 204, 166))
    a.rect(0, 0, W, 15.4, fill=(158, 32, 30))
    a.rect(0, 15.4, W, 16.8, fill=(104, 20, 22))
    a.rect(0, 16.8, W, 17.6, fill=(206, 168, 78))
    a.text("ПЛАН — ЗАКОН!", W / 2, 8.4, 74, 7.6, (244, 236, 210), "sans", track=.03, shadow=(96, 16, 18))
    a.star(6.4, 8.4, 2.6, (222, 182, 74), (140, 96, 22))
    a.star(W - 6.4, 8.4, 2.6, (222, 182, 74), (140, 96, 22))
    # трубы с дымом
    for cx in (12, 40):
        a.rect(cx, 24, cx + 6.4, 40, fill=(122, 52, 44), outline=(92, 20, 22), w=.6)
        a.rect(cx + .6, 26, cx + 5.8, 28.4, fill=(238, 226, 196))
        for i in range(3):
            a.rect(cx + 1.2, 31 + i * 2.6, cx + 5.2, 32.2 + i * 2.6, fill=(196, 60, 52))
        a.rect(cx - .6, 23.4, cx + 7, 24.6, fill=(92, 20, 22))
        for k in range(4):
            r = 2.4 + k * 1.4
            a.tell(cx - 1 + k * 2.4 - r, 20 - k * 3.4 - r * .6, cx + 4 + k * 2.4 + r, 20 - k * 3.4 + r * .6,
                   (196, 196, 192), 96 - k * 18)
    # цех
    a.rect(6, 38, 58, 57, fill=(168, 70, 58), outline=(96, 20, 22), w=.8)
    for y in (42, 46, 50, 54):
        a.line([(6, y), (58, y)], fill=(140, 56, 48), w=.4)
    for i in range(3):
        x = 6 + i * 17.3
        a.poly([(x, 38), (x + 8.6, 30.4), (x + 17.3, 38)], fill=(138, 54, 46), outline=(92, 20, 22), w=.6)
        a.rect(x + 3, 42.4, x + 14, 49, fill=(250, 224, 132), outline=(92, 20, 22), w=.5)
        a.line([(x + 8.6, 42.4), (x + 8.6, 49)], fill=(120, 60, 30), w=.4)
        a.line([(x + 3, 45.6), (x + 14, 45.6)], fill=(120, 60, 30), w=.4)
    a.rect(28, 50, 38, 57, fill=(84, 40, 30), outline=(60, 26, 20), w=.5)
    a.rect(8, 57, 120, 58.4, fill=(60, 40, 24))
    # график: красные столбцы и стрелка
    base_y = 57
    for i, hgt in enumerate((7, 12, 17, 23, 29)):
        x = 66 + i * 9.6
        top = base_y - hgt
        col = (206, 168, 78) if i == 4 else (168, 44, 40)
        a.rect(x, top, x + 7.4, base_y, fill=col, outline=(96, 20, 22), w=.5)
        a.rect(x + .8, top + .8, x + 2.4, base_y - .6, fill=shade(col, 1.35))
        a.rect(x, top, x + 7.4, top + .8, fill=shade(col, 1.2))
    a.line([(67, base_y - 9), (74, base_y - 13), (83, base_y - 18), (92, base_y - 22),
            (102, base_y - 28), (109, base_y - 33)], fill=(150, 26, 26), w=1.6)
    a.poly([(108, base_y - 37), (114.6, base_y - 34), (107.4, base_y - 28.4)], fill=(150, 26, 26))
    a.star(112, 22, 5.2, (222, 182, 74), (140, 96, 22))
    a.star(112, 22, 2.6, (246, 214, 128))
    # подпись
    a.rect(0, 58.4, W, H, fill=(26, 24, 22))
    a.text("ВЫПОЛНИМ ПЯТИЛЕТКУ ДОСРОЧНО!", W / 2, 61.6, 120, 4.6, (238, 228, 198), "sans", track=.02)
    finish_poster(a, "poster_plan")


def poster_drink():
    """«Не пей!»: зелёная бутылка, красный запрет, крупный текст."""
    a = Art(1, 1, 64, CREAM, px=PAINT_PX)
    W, H = a.W, a.H
    a.vgrad(0, 0, W, H, (240, 230, 198), (220, 202, 162))
    # бутылка
    a.rrect(20, 22, 44, 50, 3.6, fill=(66, 132, 78), outline=(28, 74, 38), w=.7)
    a.rect(25, 9, 39, 22, fill=(64, 128, 76), outline=(28, 74, 38), w=.6)
    a.rect(26, 12, 38, 21, fill=(46, 104, 60))
    a.rrect(25.4, 7, 38.6, 11, 1, fill=(196, 158, 68), outline=(120, 88, 26), w=.5)
    a.rect(22, 22, 27, 49, fill=(112, 180, 118))
    a.rect(24, 30, 40, 42, fill=(238, 228, 196), outline=(120, 90, 40), w=.5)
    a.rect(24, 33.4, 40, 36.4, fill=(150, 26, 26))
    a.text("ВОДКА", 32, 39.6, 14, 5.4, (40, 36, 30), "sans", track=.01)
    a.line([(21, 26), (26, 26)], fill=(200, 236, 200), w=.6)
    a.ell(40, 47, 47.6, 54.6, fill=(226, 236, 214), outline=(140, 156, 130), w=.5)   # стопка
    a.line([(41.6, 49), (41.6, 53)], fill=(255, 255, 255), w=.5)
    # запрет
    a.ell(9, 6.6, 55, 52.6, outline=(168, 32, 30), w=5.0)
    a.line([(15.6, 13.2), (48.4, 46.4)], fill=(168, 32, 30), w=5.0)
    a.ell(9, 6.6, 55, 52.6, outline=(120, 18, 20), w=.7)
    # плашка
    a.rect(0, 54, W, H, fill=(26, 24, 22))
    a.rect(0, 54, W, 54.8, fill=(206, 168, 78))
    a.text("ПЬЯНСТВУ — НЕТ!", W / 2, 59.4, 58, 6.4, (238, 228, 198), "sans", track=.02)
    finish_poster(a, "poster_drink")


def poster_light():
    """«Береги свет!»: лампа накаливания в синем, лучи, крупный текст."""
    a = Art(1, 1, 64, (24, 30, 70), px=PAINT_PX)
    W, H = a.W, a.H
    a.vgrad(0, 0, W, H, (16, 22, 56), (46, 62, 118))
    a.glow((16, 6, 48, 36), (255, 226, 120), 120, 12)
    for i in range(16):
        ang = i * math.pi / 8 + .2
        r0, r1 = 15.5, 21.5
        a.line([(32 + r0 * math.cos(ang), 22 + r0 * math.sin(ang) * .95),
                (32 + r1 * math.cos(ang), 22 + r1 * math.sin(ang) * .95)], fill=(214, 176, 72), w=1.2)
    # цоколь
    a.rect(28.4, 34, 35.6, 40.4, fill=(170, 172, 182), outline=(88, 90, 102), w=.5)
    for y in (35.4, 37, 38.6):
        a.line([(28.4, y), (35.6, y)], fill=(104, 106, 118), w=.45)
    a.ell(30, 40.4, 34, 43.6, fill=(62, 62, 70), outline=(30, 30, 36), w=.4)
    a.rect(30.2, 43.6, 33.8, 45.6, fill=(120, 120, 128))
    # колба
    a.ell(20.4, 8.4, 43.6, 34.4, fill=(255, 238, 150), outline=(214, 176, 72), w=.7)
    a.ell(22.4, 10.4, 41.6, 32.4, fill=(255, 246, 196))
    a.ell(24, 12, 32, 20, fill=(255, 253, 232))
    a.poly([(29.4, 33.6), (29.4, 27), (31, 22.6), (32, 26.6), (33.2, 22.2), (34.4, 26.6), (34.6, 33.6)],
           fill=(255, 158, 44), outline=(214, 110, 24), w=.4)
    a.line([(31, 24.4), (31.4, 32.6)], fill=(255, 216, 120), w=.5)
    # счётчик / рубильник
    a.rect(44, 44, 55, 53, fill=(58, 62, 84), outline=(20, 24, 40), w=.5)
    a.ell(46.6, 46.6, 52.4, 50.6, fill=(240, 238, 220), outline=(120, 120, 130), w=.4)
    a.line([(49.5, 50.4), (51, 47.4)], fill=(160, 40, 36), w=.6)
    a.rect(0, 50, W, H, fill=(14, 18, 40))
    a.rect(0, 50, W, 50.9, fill=(206, 168, 78))
    a.text("БЕРЕГИ СВЕТ!", W / 2, 55.4, 60, 6.8, (244, 214, 120), "sans", track=.02, shadow=(90, 60, 10))
    a.text("УХОДЯ — ГАСИ", W / 2, 61.2, 52, 4.4, (222, 214, 186), "sans", track=.05)
    finish_poster(a, "poster_light")
# ================================================================ БЛОКИ (логическая сетка 16 -> 64 px)
def blk(name, a, noise=5):
    save(f"textures/block/{name}.png", a, noise)


def knob(a, cx, cy, r):
    a.ell(cx - r - .25, cy - r - .25, cx + r + .25, cy + r + .25, fill=(18, 12, 8))
    a.ell(cx - r, cy - r, cx + r, cy + r, fill=(68, 50, 36))
    a.ell(cx - r * .72, cy - r * .72, cx + r * .5, cy + r * .5, fill=(96, 72, 52))
    a.ell(cx - r * .5, cy - r * .6, cx - r * .1, cy - r * .2, fill=(190, 170, 140))
    a.line([(cx, cy), (cx + r * .6, cy - r * .6)], fill=(214, 176, 74), w=.2)
    a.arc((cx - r, cy - r, cx + r, cy + r), 30, 150, (40, 28, 20), .25)


def radio_side(top=False):
    a = Art(1, 1, 16, WOOD, px=BLOCK_PX)
    wood(a, 0, 0, 16, 16, (128, 86, 46) if top else WOOD, lines=14, gw=.18)
    if top:
        for i in range(4):
            a.rect(3.4, 3.4 + i * 2.2, 12.6, 4.6 + i * 2.2, fill=(40, 24, 12))
            a.rect(3.4, 4.6 + i * 2.2, 12.6, 4.95 + i * 2.2, fill=(170, 120, 68))
            a.rect(3.4, 3.4 + i * 2.2, 12.6, 3.6 + i * 2.2, fill=(96, 62, 30))
    else:
        for y in (3.2, 7.8, 12.4):
            a.line([(1.4, y), (14.6, y)], fill=(70, 44, 22), w=.22)
            a.line([(1.4, y + .35), (14.6, y + .35)], fill=(150, 108, 62), w=.12)
    a.rect(0, 0, 16, 16, outline=shade(WOOD, .5), w=.7)
    a.rect(.8, .8, 15.2, 15.2, outline=shade(WOOD, 1.28), w=.3)
    a.rect(0, 0, 16, 16, outline=(40, 24, 12), w=.4)
    blk("radio_top" if top else "radio_side", a, 4)


def radio_front(on):
    a = Art(1, 1, 16, WOOD, px=BLOCK_PX)
    wood(a, 0, 0, 16, 16, WOOD, lines=10, gw=.2)
    a.rect(0, 0, 16, 16, outline=shade(WOOD, .5), w=.7)
    # шкала
    a.rect(1.7, 1.7, 14.3, 6.7, fill=(30, 20, 12))
    a.rect(2.2, 2.2, 13.8, 6.2, fill=(255, 226, 140) if on else (120, 94, 54))
    a.vgrad(2.2, 2.2, 13.8, 6.2, (255, 244, 196) if on else (150, 122, 76),
            (240, 196, 108) if on else (104, 80, 46))
    for i in range(16):
        x = 2.6 + i * .72
        a.line([(x, 5.1), (x, 6.0 if i % 4 == 0 else 5.5)],
               fill=(70, 50, 25) if not on else (96, 66, 30), w=.13)
    nx = 9.8 if on else 5.8
    a.line([(nx, 2.2), (nx, 6.2)], fill=(178, 34, 28) if on else (104, 28, 24), w=.28)
    a.ell(12.4, 2.5, 13.5, 3.6, fill=(120, 240, 130) if on else (28, 66, 32), outline=(20, 40, 22), w=.12)
    if on:
        a.ell(11.9, 2.0, 14.0, 4.1, fill=(120, 240, 130))
    # динамик
    a.rect(1.7, 7.5, 10.1, 14.3, fill=(52, 38, 24), outline=(26, 18, 10), w=.4)
    a.rect(1.7, 7.5, 10.1, 7.9, fill=(78, 58, 36))
    for i in range(9):
        y = 8.1 + i * .68
        a.line([(2.2, y), (9.6, y)], fill=(112, 90, 54), w=.2)
        a.line([(2.2, y + .22), (9.6, y + .22)], fill=(40, 28, 16), w=.12)
    for j in range(10):
        x = 2.3 + j * .78
        a.line([(x, 8.0), (x, 14.0)], fill=(70, 54, 32), w=.1)
    # ручки и лампа
    knob(a, 12.4, 9.4, 1.35); knob(a, 12.4, 12.7, 1.35)
    a.ell(11.9, 14.1, 12.9, 15.0, fill=(255, 80, 60) if on else (86, 28, 24))
    if on:
        a.ell(12.1, 14.2, 12.7, 14.7, fill=(255, 180, 150))
    blk("radio_front_on" if on else "radio_front", a, 3)


def mailbox_front():
    a = Art(1, 1, 16, (60, 90, 150), px=BLOCK_PX)
    a.vgrad(0, 0, 16, 16, (78, 110, 174), (44, 70, 126))
    a.rect(0, 0, 16, 16, outline=(20, 30, 62), w=.7)
    a.rect(.7, .7, 15.3, 15.3, outline=(106, 138, 198), w=.25)
    a.tpoly([(1, 1), (15, 1), (15, 6), (1, 6)], (255, 255, 255), 26)
    for x, y in ((1.9, 1.9), (14.1, 1.9), (1.9, 14.1), (14.1, 14.1)):
        rivet(a, x, y, .5)
    # щель
    a.rrect(3.4, 2.9, 12.6, 5.1, .6, fill=(10, 14, 28), outline=(8, 10, 20), w=.3)
    a.rect(3.8, 3.2, 12.2, 3.8, fill=(38, 44, 68))
    a.tline([(4.2, 3.3), (11.8, 3.3)], (150, 170, 210), 90, .2)
    # бумажка-индекс
    a.rrect(3.9, 6.0, 12.1, 9.4, .35, fill=(240, 230, 196), outline=(118, 98, 58), w=.3)
    a.rect(4.9, 6.8, 9.3, 7.3, fill=(56, 48, 40))
    a.rect(4.9, 7.9, 8.2, 8.4, fill=(56, 48, 40))
    a.rect(9.9, 7.9, 11.4, 8.4, fill=(56, 48, 40))
    a.star(10.4, 7.55, .85, (176, 38, 34))
    a.rect(3.9, 9.0, 12.1, 9.15, fill=(196, 184, 150))
    # дверца и замок
    a.rrect(3.9, 9.8, 12.1, 14.2, .5, fill=(50, 78, 138), outline=(20, 30, 62), w=.4)
    a.rect(4.2, 10.1, 11.8, 10.5, fill=(84, 118, 178))
    a.ell(7.2, 11.0, 8.8, 12.6, fill=(210, 176, 64), outline=(108, 78, 12), w=.2)
    a.ell(7.6, 11.4, 8.4, 12.2, fill=(238, 210, 112))
    a.rect(7.85, 12.1, 8.15, 13.3, fill=(22, 22, 22))
    a.ell(10.9, 11.3, 11.9, 12.3, fill=(120, 140, 180), outline=(40, 60, 100), w=.15)
    blk("mailbox_front", a, 3)


def mailbox_side():
    a = Art(1, 1, 16, (50, 75, 130), px=BLOCK_PX)
    a.vgrad(0, 0, 16, 16, (66, 94, 154), (38, 60, 110))
    a.rect(0, 0, 16, 16, outline=(20, 30, 62), w=.7)
    a.rect(.7, .7, 15.3, 15.3, outline=(100, 130, 190), w=.25)
    a.line([(8, .7), (8, 15.3)], fill=(28, 42, 86), w=.4)
    a.line([(8.4, .7), (8.4, 15.3)], fill=(94, 124, 182), w=.18)
    for x, y in ((1.9, 1.9), (14.1, 1.9), (1.9, 14.1), (14.1, 14.1), (1.9, 8.0), (14.1, 8.0)):
        rivet(a, x, y, .5)
    blk("mailbox_side", a, 3)


def soda_front():
    a = Art(1, 1, 16, (170, 40, 40), px=BLOCK_PX)
    a.vgrad(0, 0, 16, 16, (192, 54, 50), (140, 28, 30))
    a.rect(0, 0, 16, 16, outline=(76, 14, 16), w=.7)
    a.rect(.7, .7, 15.3, 15.3, outline=(220, 96, 90), w=.25)
    # вывеска
    a.rect(1.9, 1.5, 14.1, 4.1, fill=CREAM, outline=(88, 18, 20), w=.35)
    a.star(3.5, 2.8, 1.0, (176, 38, 34))
    a.rect(5.2, 2.05, 12.9, 2.5, fill=(146, 28, 28))
    a.rect(5.2, 2.95, 10.6, 3.4, fill=(146, 28, 28))
    a.tell(1.9, 1.5, 14.1, 2.3, (255, 255, 255), 60)
    # витрина
    a.rect(1.9, 4.9, 9.9, 11.3, fill=(192, 226, 240), outline=(66, 16, 16), w=.45)
    a.vgrad(1.9, 4.9, 9.9, 6.6, (236, 248, 254), (200, 230, 244))
    a.tline([(2.6, 5.4), (4.2, 10.6)], (255, 255, 255), 150, .5)
    for x, col in ((2.9, (238, 198, 58)), (5.1, (198, 48, 48)), (7.3, (78, 168, 88))):
        a.rrect(x, 6.7, x + 1.7, 10.7, .4, fill=col, outline=shade(col, .5), w=.25)
        a.rect(x + .3, 6.3, x + 1.4, 6.9, fill=(200, 200, 206))
        a.rect(x + .2, 8.2, x + 1.5, 8.7, fill=(244, 240, 226))
        a.tline([(x + .3, 7.0), (x + .3, 10.4)], (255, 255, 255), 130, .2)
    # монетник и краны
    a.rect(10.5, 4.9, 14.1, 11.3, fill=(116, 22, 24), outline=(66, 14, 16), w=.35)
    a.rect(11.3, 5.7, 13.3, 6.6, fill=(8, 8, 10), outline=(30, 20, 20), w=.2)
    a.rrect(11.3, 7.4, 13.3, 9.3, .4, fill=(206, 162, 56), outline=(118, 88, 18), w=.25)
    a.rect(11.6, 7.9, 13.0, 8.2, fill=(140, 100, 24))
    a.ell(11.9, 9.9, 12.9, 10.9, fill=(110, 230, 120), outline=(30, 90, 40), w=.15)
    a.rect(13.0, 9.9, 13.6, 10.9, fill=(90, 90, 96))
    # поддон
    a.rect(2.4, 11.9, 13.6, 14.6, fill=(32, 28, 28), outline=(66, 16, 16), w=.4)
    for i in range(7):
        a.line([(3.0 + i * 1.6, 12.4), (3.0 + i * 1.6, 14.2)], fill=(82, 82, 88), w=.22)
    a.poly([(6.2, 11.5), (9.8, 11.5), (9.4, 13.8), (6.6, 13.8)], fill=(200, 232, 242),
           outline=(108, 138, 150), w=.22)
    blk("soda_front", a, 3)


def soda_side():
    a = Art(1, 1, 16, (150, 35, 35), px=BLOCK_PX)
    a.vgrad(0, 0, 16, 16, (176, 46, 44), (126, 26, 28))
    a.rect(0, 0, 16, 16, outline=(76, 14, 16), w=.7)
    a.rect(.7, .7, 15.3, 15.3, outline=(212, 90, 86), w=.25)
    x = 2.8
    while x < 14:
        a.line([(x, 1.4), (x, 14.6)], fill=(116, 22, 24), w=.28)
        a.line([(x + .35, 1.4), (x + .35, 14.6)], fill=(200, 76, 70), w=.13)
        x += 1.9
    a.star(8, 8, 2.7, CREAM, (88, 18, 20))
    a.star(8, 8, 1.4, (208, 170, 72))
    for x, y in ((1.9, 1.9), (14.1, 1.9), (1.9, 14.1), (14.1, 14.1)):
        rivet(a, x, y, .5, base=(208, 188, 168))
    blk("soda_side", a, 3)


def bench():
    a = Art(1, 1, 16, (150, 105, 55), px=BLOCK_PX)
    tones = [(160, 114, 62), (142, 98, 50), (152, 106, 58)]
    ys = [0, 5.33, 10.67, 16]
    for i in range(3):
        y0, y1 = ys[i], ys[i + 1]; ym = (y0 + y1) / 2
        wood(a, 0, y0, 16, y1, tones[i], lines=12, gw=.13)
        a.rect(0, y0, 16, y0 + .45, fill=shade(tones[i], 1.22))
        a.rect(0, y1 - .55, 16, y1, fill=shade(tones[i], .52))
        kx = random.uniform(4.5, 11.5)
        a.ell(kx - 1.1, ym - .7, kx + 1.1, ym + .7, fill=shade(tones[i], .62), outline=shade(tones[i], .42), w=.18)
        a.ell(kx - .55, ym - .35, kx + .55, ym + .35, fill=shade(tones[i], .46))
        for x in (1.2, 14.8):
            a.ell(x - .42, ym - .42, x + .42, ym + .42, fill=(52, 52, 56))
            a.ell(x - .28, ym - .32, x, ym - .04, fill=(154, 154, 162))
            a.ell(x - .42, ym + .12, x + .42, ym + .42, fill=(90, 90, 96))
    a.rect(0, 0, 16, 16, outline=(90, 58, 24), w=.3)
    blk("bench", a, 6)


PIPS = {0: [], 1: [(0, 0)], 2: [(-1, -1), (1, 1)], 3: [(-1, -1), (0, 0), (1, 1)],
        4: [(-1, -1), (1, -1), (-1, 1), (1, 1)], 5: [(-1, -1), (1, -1), (0, 0), (-1, 1), (1, 1)],
        6: [(-1, -1), (1, -1), (-1, 0), (1, 0), (-1, 1), (1, 1)]}


def domino_tile(a, cx, cy, ang, top, bot, w=4.6, h=9.2):
    c, s = math.cos(ang), math.sin(ang)
    R = lambda u, v: (cx + u * c - v * s, cy + u * s + v * c)
    q = lambda u0, v0, u1, v1: [R(u0, v0), R(u1, v0), R(u1, v1), R(u0, v1)]
    a.poly([(x + .55, y + .65) for x, y in q(-w / 2, -h / 2, w / 2, h / 2)], fill=(10, 48, 26))
    a.poly(q(-w / 2, -h / 2, w / 2, h / 2), fill=(242, 238, 222), outline=(56, 54, 48), w=.3)
    a.poly(q(-w / 2 + .35, -h / 2 + .35, w / 2 - .35, -h / 2 + .9), fill=(252, 250, 240))
    a.poly(q(-w / 2 + .4, h / 2 - .9, w / 2 - .4, h / 2 - .35), fill=(212, 206, 188))
    a.line([R(-w / 2 + .5, 0), R(w / 2 - .5, 0)], fill=(56, 54, 48), w=.26)
    for half, n in ((-1, top), (1, bot)):
        for pu, pv in PIPS[n]:
            x, y = R(pu * w * .24, half * h * .25 + pv * h * .1)
            a.ell(x - .52, y - .52, x + .52, y + .52, fill=(22, 20, 18))
            a.ell(x - .3, y - .34, x - .05, y - .1, fill=(96, 92, 86))


def domino_top():
    a = Art(1, 1, 16, (40, 110, 60), px=BLOCK_PX)
    a.vgrad(0, 0, 16, 16, (50, 124, 70), (32, 96, 52))
    for _ in range(60):                                   # сукно
        x, y = random.uniform(1.4, 14.6), random.uniform(1.4, 14.6)
        a.ell(x - .08, y - .08, x + .08, y + .08, fill=random.choice(((66, 140, 82), (34, 96, 54))))
    domino_tile(a, 5.6, 8.4, -.28, 3, 5)
    domino_tile(a, 11.2, 7.4, .45, 6, 2)
    a.rect(0, 0, 16, 16, outline=(112, 74, 38), w=1.2)
    a.rect(.9, .9, 15.1, 15.1, outline=(70, 44, 22), w=.3)
    a.rect(1.35, 1.35, 14.65, 14.65, outline=(24, 70, 38), w=.25)
    blk("domino_top", a, 5)


# ================================================================ ПРЕДМЕТЫ (логическая сетка 16 -> 64 px)
def item_art():
    return Art(1, 1, 16, (0, 0, 0, 0), px=ITEM_PX, mode="RGBA")


def item(name, a):
    save(f"textures/item/{name}.png", a)


def i_cutlet():
    a = item_art()
    a.ell(2.2, 14.1, 13.8, 15.6, fill=(0, 0, 0, 70))
    a.ell(.7, 4.8, 15.3, 14.8, fill=(246, 246, 240), outline=(116, 122, 134), w=.5)
    a.ell(1.4, 5.5, 14.6, 14.1, fill=(252, 252, 248), outline=(196, 210, 226), w=.35)
    a.ell(2.2, 6.2, 13.8, 13.4, outline=(206, 220, 236), w=.3)
    a.ell(3.2, 6.4, 10.9, 12.4, fill=(150, 88, 42), outline=(86, 46, 20), w=.55)
    a.ell(3.8, 6.9, 9.4, 9.9, fill=(196, 128, 68))
    a.ell(4.6, 7.4, 7.4, 8.8, fill=(214, 152, 92))
    for x, y in ((5, 10.2), (7.6, 8.4), (8.6, 10.8), (6.1, 11.3), (4.6, 9.2)):
        a.ell(x - .22, y - .22, x + .22, y + .22, fill=(108, 60, 26))
    a.ell(8.9, 8, 13.3, 12.2, fill=(248, 240, 208), outline=(186, 172, 128), w=.45)
    a.ell(9.4, 8.4, 12.6, 10.4, fill=(252, 246, 218))
    a.ell(9.9, 8.7, 11.9, 9.9, fill=(255, 226, 104))
    a.poly([(5.4, 6.2), (6.4, 4.6), (7.4, 6.2), (6.4, 6.7)], fill=(72, 152, 72),
           outline=(28, 88, 34), w=.25)
    a.line([(6.4, 4.8), (6.4, 6.4)], fill=(150, 208, 130), w=.18)
    item("cutlet", a)


def i_compote():
    a = item_art()
    a.ell(4.4, 14.2, 11.6, 15.7, fill=(0, 0, 0, 70))
    a.rrect(3.9, 4.0, 12.1, 14.7, 1.2, fill=(212, 230, 238), outline=(96, 126, 138), w=.5)
    a.rrect(4.7, 5.9, 11.3, 14.0, 1, fill=(148, 34, 30))
    a.rect(4.7, 5.9, 11.3, 6.9, fill=(190, 70, 56))
    for x, y in ((6.2, 8.6), (9.0, 9.7), (7.2, 11.9), (9.8, 12.3), (6.6, 10.4)):
        a.ell(x - .85, y - .85, x + .85, y + .85, fill=(96, 12, 18), outline=(56, 6, 10), w=.2)
        a.ell(x - .55, y - .55, x - .1, y - .1, fill=(222, 122, 112))
    a.ell(7.4, 13.0, 8.6, 14.1, fill=(120, 30, 24))       # слива на дне
    a.rect(5.4, 9.4, 10.6, 12.1, fill=(240, 232, 200), outline=(128, 108, 68), w=.28)
    a.rect(5.4, 10.3, 10.6, 10.9, fill=(176, 38, 34))
    a.rect(5.4, 11.3, 8.4, 11.7, fill=(80, 66, 54))
    a.rect(3.9, 2.5, 12.1, 4.2, fill=(158, 162, 170), outline=(68, 70, 78), w=.45)
    a.rect(4.3, 2.8, 11.7, 3.2, fill=(216, 220, 228))
    a.rect(4.3, 3.5, 11.7, 3.9, fill=(130, 134, 144))
    a.line([(5.1, 5.0), (5.1, 13.2)], fill=(255, 255, 255), w=.35)
    a.line([(10.9, 5.4), (10.9, 13.0)], fill=(226, 240, 246), w=.25)
    item("compote", a)


def i_sandwich():
    a = item_art()
    bread, dark = (224, 178, 106), (128, 84, 38)
    a.ell(1.6, 13.2, 14.4, 15.4, fill=(0, 0, 0, 60))
    a.rrect(2, 10.3, 14, 13.2, 1.2, fill=bread, outline=dark, w=.45)
    a.rect(2.2, 11.2, 13.8, 11.6, fill=(238, 202, 140))
    a.rect(2.3, 9.5, 13.7, 10.6, fill=(246, 214, 90))
    a.poly([(1.9, 8.7), (14.1, 8.7), (13, 10), (11, 9.4), (9, 10.2), (7, 9.4), (5, 10.2), (3, 9.4)],
           fill=(80, 170, 80), outline=(28, 98, 38), w=.28)
    a.poly([(2.4, 8.9), (6, 8.9), (4, 9.7)], fill=(120, 198, 110))
    a.ell(2.1, 6.2, 13.9, 9.7, fill=(230, 122, 120), outline=(148, 58, 58), w=.45)
    a.ell(2.7, 6.5, 9.4, 8.4, fill=(240, 150, 146))
    for x, y in ((5, 8), (8, 7.4), (11, 8.2), (6.6, 8.6)):
        a.ell(x - .35, y - .25, x + .35, y + .25, fill=(252, 206, 196))
    a.pie((1.5, 1.9, 14.5, 9), 180, 360, bread)
    a.pie((1.9, 2.3, 14.1, 8.6), 180, 360, (240, 200, 138))
    a.arc((1.5, 1.9, 14.5, 9), 180, 360, dark, .5)
    a.rect(1.5, 5.3, 14.5, 7, fill=bread)
    a.rect(1.5, 5.3, 14.5, 5.7, fill=(244, 206, 138))
    a.rect(1.5, 6.7, 14.5, 7, fill=(178, 128, 74))
    a.line([(1.5, 5.3), (1.5, 7)], fill=dark, w=.45); a.line([(14.5, 5.3), (14.5, 7)], fill=dark, w=.45)
    for x in (3.4, 6.2, 9.4, 12.2):
        a.ell(x - .3, 3.4, x + .3, 4.0, fill=(246, 218, 166))
    a.line([(4.6, 2.8), (8, 2.5)], fill=(250, 226, 178), w=.35)
    item("sandwich", a)


def i_soda():
    a = item_art()
    a.ell(4, 14.2, 12, 15.7, fill=(0, 0, 0, 70))
    a.poly([(3.9, 2.9), (12.1, 2.9), (11.1, 14.1), (4.9, 14.1)], fill=(204, 232, 242),
           outline=(96, 128, 140), w=.5)
    a.poly([(4.35, 5.1), (11.65, 5.1), (10.85, 13.7), (5.15, 13.7)], fill=(126, 214, 148))
    a.poly([(4.35, 5.1), (11.65, 5.1), (11.5, 6.7), (4.5, 6.7)], fill=(188, 240, 200))
    a.poly([(4.5, 6.7), (11.5, 6.7), (11.35, 8.2), (4.65, 8.2)], fill=(96, 186, 120))
    a.ell(4.35, 3.6, 11.65, 5.9, fill=(246, 254, 250), outline=(150, 190, 200), w=.3)
    for x, y in ((6, 9), (8, 11), (9.6, 8.6), (7, 12.4), (8.4, 7.4), (6.8, 10.2), (9, 12.8)):
        a.ell(x - .3, y - .3, x + .3, y + .3, fill=(244, 255, 248))
        a.ell(x - .3, y - .32, x - .1, y - .1, fill=(255, 255, 255))
    for x in (6.4, 8, 9.6):
        a.line([(x, 3.1), (x + (x - 8) * .16, 13.9)], fill=(152, 182, 194), w=.18)
    a.line([(4.75, 3.9), (5.35, 12.6)], fill=(255, 255, 255), w=.4)
    a.rect(4.7, 13.7, 11.3, 14.8, fill=(192, 198, 208), outline=(96, 102, 114), w=.35)
    a.rect(5.0, 13.9, 11.0, 14.3, fill=(226, 230, 238))
    item("soda", a)


def i_painting():
    a = item_art()
    a.rect(.8, 1.8, 15.2, 14.2, fill=(204, 164, 58), outline=(108, 74, 12), w=.55)
    a.rect(1.2, 2.2, 14.8, 13.8, outline=(240, 212, 112), w=.35)
    a.rect(1.6, 2.6, 14.4, 13.4, outline=(160, 120, 32), w=.25)
    a.rect(2.7, 3.7, 13.3, 12.3, fill=(120, 180, 226), outline=(110, 76, 14), w=.45)
    a.vgrad(2.7, 3.7, 13.3, 9, (106, 168, 226), (242, 226, 172))
    a.ell(9.3, 4.6, 11.9, 7.2, fill=(255, 240, 156))
    a.ell(9.0, 4.3, 12.2, 7.5, outline=(255, 224, 128), w=.2)
    a.poly([(2.7, 9.8), (6, 7.3), (9, 9.3), (13.3, 7.7), (13.3, 12.3), (2.7, 12.3)], fill=(72, 142, 82))
    a.poly([(2.7, 10.7), (7, 9.2), (13.3, 10.7), (13.3, 12.3), (2.7, 12.3)], fill=(52, 112, 62))
    a.poly([(2.7, 11.4), (6.6, 10.7), (13.3, 11.9), (13.3, 12.3), (2.7, 12.3)], fill=(40, 92, 52))
    a.line([(4.3, 10.1), (4.3, 7.3)], fill=(90, 60, 30), w=.28)
    a.poly([(4.3, 7.3), (6.3, 8), (4.3, 8.9)], fill=(176, 38, 34))
    a.line([(11.4, 8.6), (11.4, 6.4)], fill=(90, 60, 30), w=.22)
    a.ell(10.9, 5.6, 11.9, 6.6, fill=(46, 104, 54))
    a.rect(.8, 1.8, 15.2, 14.2, outline=(108, 74, 12), w=.45)
    a.tell(1.0, 1.9, 4.2, 4.4, (255, 255, 255), 60)
    item("soviet_painting", a)


# ================================================================ ЗАПУСК
def build(only=None):
    """Сгенерировать все текстуры (или только перечисленные группы: paintings, blocks, items)."""
    groups = {
        "paintings": (carpet, forest_morning, leader, cosmonaut, still_life,
                      poster_boltun, poster_plan, poster_drink, poster_light),
        "blocks": (lambda: radio_side(False), lambda: radio_side(True),
                   lambda: radio_front(False), lambda: radio_front(True),
                   mailbox_front, mailbox_side, soda_front, soda_side, bench, domino_top),
        "items": (i_cutlet, i_compote, i_sandwich, i_soda, i_painting),
    }
    for name, fns in groups.items():
        if only and name not in only:
            continue
        for fn in fns:
            fn()


if __name__ == "__main__":
    import sys
    build(set(sys.argv[1:]) or None)
    print("готово")
