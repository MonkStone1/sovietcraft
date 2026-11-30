"""
Генератор глянцевой фотобумаги для модуля «фото» в досье.
Делает:
  1) textures/gui/photo_paper.png  — тайл глянцевой фотобумаги (можно тайлить/растягивать)
  2) photo_preview.png             — превью: как это будет смотреться в деле
В игру НЕ интегрирует.
"""
from PIL import Image, ImageDraw, ImageFilter
import math, random, os

HERE = os.path.dirname(os.path.abspath(__file__))
OUT_TEX = os.path.join(HERE, "gen_out")
os.makedirs(OUT_TEX, exist_ok=True)

random.seed(1959)  # детерминированно


def clamp(v, a=0, b=255):
    return max(a, min(b, int(v)))


def grain_layer(w, h, amount=10):
    """Мелкое зерно фотобумаги — монохромный шум."""
    im = Image.new("L", (w, h))
    px = im.load()
    for y in range(h):
        for x in range(w):
            px[x, y] = clamp(128 + random.gauss(0, amount), 0, 255)
    return im


def make_photo_paper(w, h, seed=1959):
    """Глянцевая фотобумага: холодный белый, зерно, диагональные блики, тонкая рамка."""
    random.seed(seed)
    base = Image.new("RGB", (w, h), (247, 247, 243))
    px = base.load()

    # лёгкая холодно-тёплая неоднородность (фотобумага не идеально ровная)
    for y in range(h):
        for x in range(w):
            r, g, b = px[x, y]
            n = random.gauss(0, 3)
            # чуть теплее к низу, чуть холоднее к верху
            warm = (y / h) * 4
            px[x, y] = (clamp(r + n + warm), clamp(g + n + warm * 0.5), clamp(b + n - warm * 0.3))

    # зерно
    g = grain_layer(w, h, 9)
    base = Image.composite(Image.new("RGB", (w, h), (255, 255, 255)), base, g.point(lambda v: int(v * 0.06)))

    # диагональные глянцевые блики (specular)
    gloss = Image.new("L", (w, h), 0)
    gp = gloss.load()
    bands = [(0.18, 0.10, 70), (0.55, 0.06, 45), (0.82, 0.14, 55)]
    for y in range(h):
        for x in range(w):
            u = (x / w) * 0.7 + (y / h) * 0.3  # диагональная координата
            v = 0
            for c, wid, amp in bands:
                d = abs(u - c)
                if d < wid:
                    v += amp * (1 - d / wid) ** 2
            gp[x, y] = clamp(v, 0, 255)
    gloss = gloss.filter(ImageFilter.GaussianBlur(1.2))
    white = Image.new("RGB", (w, h), (255, 255, 255))
    base = Image.composite(white, base, gloss)

    # тонкая светлая рамка-кант по краю (как у отпечатанного фото)
    d = ImageDraw.Draw(base)
    d.rectangle([0, 0, w - 1, h - 1], outline=(225, 225, 218))
    d.rectangle([1, 1, w - 2, h - 2], outline=(252, 252, 249))

    return base


def placeholder_portrait(w, h):
    """Заглушка-портрет, чтобы превью читалось как фотография (в игре тут скин игрока)."""
    im = Image.new("RGB", (w, h), (150, 156, 150))
    px = im.load()
    # фон-градиент
    for y in range(h):
        t = y / h
        r = int(170 - 60 * t); g = int(176 - 60 * t); b = int(168 - 58 * t)
        for x in range(w):
            px[x, y] = (r, g, b)
    d = ImageDraw.Draw(im)
    cx = w // 2
    # плечи
    d.ellipse([cx - w // 3, h - h // 4, cx + w // 3, h + h // 3], fill=(70, 78, 66))
    # шея
    d.rectangle([cx - 6, h // 2 - 4, cx + 6, h // 2 + 12], fill=(196, 150, 116))
    # лицо
    fy = h // 3
    d.ellipse([cx - 18, fy - 6, cx + 18, fy + 34], fill=(210, 168, 132))
    # ушанка
    d.rectangle([cx - 20, fy - 12, cx + 20, fy - 2], fill=(116, 102, 90))
    d.rectangle([cx - 20, fy - 2, cx + 20, fy + 2], fill=(147, 133, 122))
    d.rectangle([cx - 22, fy - 2, cx - 16, fy + 16], fill=(116, 102, 90))
    d.rectangle([cx + 16, fy - 2, cx + 22, fy + 16], fill=(116, 102, 90))
    # глаза
    d.rectangle([cx - 11, fy + 10, cx - 3, fy + 13], fill=(40, 30, 20))
    d.rectangle([cx + 3, fy + 10, cx + 11, fy + 13], fill=(40, 30, 20))
    # звезда на шапке
    d.regular_polygon((cx, fy - 7, 4), n_sides=5, rotation=0, fill=(200, 16, 46))
    return im


def compose_preview():
    """Собирает превью: модуль фото на папке досье + увеличенный образец бумаги."""
    S = 6  # масштаб
    PW, PH = 62, 78          # размеры модуля портрета в игре
    ox, oy = 40, 40          # отступы холста
    W, H = ox * 2 + PW * S, oy * 2 + PH * S + 120

    canvas = Image.new("RGB", (W, H), (94, 64, 32))     # тёмно-коричневый фон стола
    d = ImageDraw.Draw(canvas)

    # «папка» — картонная подложка
    d.rectangle([ox - 20, oy - 20, ox + PW * S + 20, oy + PH * S + 20], fill=(196, 154, 91))
    d.rectangle([ox - 20, oy - 20, ox + PW * S + 20, oy - 14], fill=(216, 181, 116))

    # фотобумага
    paper = make_photo_paper(PW * S, PH * S)
    canvas.paste(paper, (ox, oy))

    # белая рамка-поле (margen) вокруг фото
    m = 5 * S // 2 + 3
    d.rectangle([ox, oy, ox + PW * S - 1, oy + PH * S - 1], outline=(252, 252, 249), width=m)

    # фото-область внутри рамки
    fx, fy = ox + m, oy + m
    fw, fh = PW * S - 2 * m, PH * S - 2 * m
    portrait = placeholder_portrait(fw, fh)
    canvas.paste(portrait, (fx, fy))

    # глянцевый блик поверх фото (диагональный)
    gloss = Image.new("L", (fw, fh), 0)
    gp = gloss.load()
    for y in range(fh):
        for x in range(fw):
            u = (x / fw) * 0.7 + (y / fh) * 0.3
            v = 0
            for c, wid, amp in [(0.25, 0.10, 90), (0.7, 0.07, 70)]:
                dd = abs(u - c)
                if dd < wid:
                    v += amp * (1 - dd / wid) ** 2
            gp[x, y] = clamp(v)
    gloss = gloss.filter(ImageFilter.GaussianBlur(2))
    white = Image.new("RGB", (fw, fh), (255, 255, 255))
    photo_glossed = Image.composite(white, portrait, gloss)
    canvas.paste(photo_glossed, (fx, fy))

    # скрепка сверху
    d.rectangle([ox + PW * S // 2 - 4, oy - 12, ox + PW * S // 2 + 4, oy + 10], outline=(142, 149, 158), width=3)

    # подпись
    try:
        from PIL import ImageFont
        f = ImageFont.truetype("C:/Windows/Fonts/arial.ttf", 20)
        fs = ImageFont.truetype("C:/Windows/Fonts/arial.ttf", 15)
    except Exception:
        f = fs = None
    d.text((ox, H - 92), "Глянцевая фотобумага — модуль «ФОТО»", fill=(240, 230, 200), font=f)
    d.text((ox, H - 64), "белое поле-рамка, диагональные блики, мелкое зерно, холодный оттенок",
           fill=(210, 200, 175), font=fs)
    d.text((ox, H - 42), "в игре вместо заглушки будет скин игрока (как сейчас)",
           fill=(180, 170, 150), font=fs)

    path = os.path.join(HERE, "photo_preview.png")
    canvas.save(path)

    # отдельный тайл бумаги (для будущего использования)
    make_photo_paper(64, 64).save(os.path.join(OUT_TEX, "photo_paper.png"))
    print("saved", path)
    print("tile", os.path.join(OUT_TEX, "photo_paper.png"))


if __name__ == "__main__":
    compose_preview()