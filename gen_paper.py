"""
Генератор текстур досье: бумага, глянцевая фотобумага, наклейка «Дело №».
По коду пользователя. В игру НЕ интегрирует — только PNG + превью.
"""
from PIL import Image, ImageDraw, ImageFilter
import numpy as np
import math, os

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "gen_out")
os.makedirs(OUT, exist_ok=True)

rng = np.random.default_rng(1959)


def noise(W, H, scale):
    r = rng.random((H // scale + 3, W // scale + 3)).astype(np.float32)
    im = Image.fromarray((r * 255).astype(np.uint8)).resize((W + scale * 2, H + scale * 2), Image.BICUBIC)
    return np.asarray(im, dtype=np.float32)[:H, :W] / 255.0 - 0.5


def gnoise(W, H, sigma, blur):
    g = rng.normal(0, 1, (H, W)).astype(np.float32)
    im = Image.fromarray(((g * 40) + 128).clip(0, 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(blur))
    return np.asarray(im, dtype=np.float32) / 255 - 0.5


# =================== бумага (рисуется кусками по всем модулям) ===================
W, H = 1024, 512
base_c = np.array([244, 235, 212], dtype=np.float32)
lum = 1 + 0.07 * noise(W, H, 240) + 0.06 * noise(W, H, 80) + 0.04 * noise(W, H, 22) + 0.30 * gnoise(W, H, 1, 0.5)
yy = np.arange(H, dtype=np.float32)[:, None]
lum += 0.010 * np.sin(yy * (2 * math.pi / 5.0) + 4 * noise(W, H, 60))          # едва заметные «верже»-линии
img = base_c[None, None, :] * lum[:, :, None]
img += noise(W, H, 130)[:, :, None] * np.array([8, 6, -10], dtype=np.float32)   # желтизна пятнами
img = np.clip(img, 0, 255)
paper = Image.fromarray(img.astype(np.uint8), "RGB").convert("RGBA")

# старческие пятна
blots = Image.new("RGBA", (W, H), (0, 0, 0, 0)); bd = ImageDraw.Draw(blots)
for _ in range(26):
    x, y = rng.integers(0, W), rng.integers(0, H); rx, ry = rng.integers(20, 90), rng.integers(14, 60)
    bd.ellipse([x - rx, y - ry, x + rx, y + ry], fill=(206, 168, 92, int(rng.integers(8, 20))))
paper.alpha_composite(blots.filter(ImageFilter.GaussianBlur(18)))

# волокна
fib = Image.new("RGBA", (W, H), (0, 0, 0, 0)); fd = ImageDraw.Draw(fib)
for _ in range(7000):
    x, y = rng.integers(0, W), rng.integers(0, H); L = rng.integers(5, 30); a = rng.uniform(0, math.tau)
    col = (255, 251, 238, int(rng.integers(26, 66))) if rng.random() < 0.55 else (150, 128, 92, int(rng.integers(16, 40)))
    fd.line([x, y, x + L * math.cos(a), y + L * math.sin(a)], fill=col, width=1)
for _ in range(36):   # синие «защитные» волоконца
    x, y = rng.integers(0, W), rng.integers(0, H); L = rng.integers(4, 9); a = rng.uniform(0, math.tau)
    fd.line([x, y, x + L * math.cos(a), y + L * math.sin(a)], fill=(62, 92, 172, 90), width=1)
for _ in range(22):   # красные
    x, y = rng.integers(0, W), rng.integers(0, H); L = rng.integers(4, 9); a = rng.uniform(0, math.tau)
    fd.line([x, y, x + L * math.cos(a), y + L * math.sin(a)], fill=(172, 52, 42, 80), width=1)
paper.alpha_composite(fib.filter(ImageFilter.GaussianBlur(0.45)))

# древесные вкрапления (дешёвая бумага)
sp = Image.new("RGBA", (W, H), (0, 0, 0, 0)); sd = ImageDraw.Draw(sp)
for _ in range(260):
    x, y = rng.integers(0, W), rng.integers(0, H); r = rng.choice([1, 1, 1, 2, 2, 3])
    sd.ellipse([x - r, y - r * 0.7, x + r, y + r * 0.7], fill=(112, 78, 42, int(rng.integers(55, 130))))
for _ in range(150):
    x, y = rng.integers(0, W), rng.integers(0, H); r = rng.choice([1, 2])
    sd.ellipse([x - r, y - r, x + r, y + r], fill=(222, 196, 140, int(rng.integers(50, 100))))
paper.alpha_composite(sp.filter(ImageFilter.GaussianBlur(0.4)))

# редкие пятна от чая
st = Image.new("RGBA", (W, H), (0, 0, 0, 0)); sd2 = ImageDraw.Draw(st)
for _ in range(5):
    cx, cy, R = rng.integers(60, W - 60), rng.integers(60, H - 60), rng.integers(14, 26)
    pts = [(cx + R * (1 + 0.06 * math.sin(t * 3)) * math.cos(t), cy + R * (1 + 0.06 * math.sin(t * 3)) * math.sin(t)) for t in np.linspace(0, math.tau, 60)]
    sd2.polygon(pts, fill=(150, 100, 40, 8)); sd2.line(pts + [pts[0]], fill=(130, 84, 32, 34), width=2)
paper.alpha_composite(st.filter(ImageFilter.GaussianBlur(1.1)))
paper.convert("RGB").save(os.path.join(OUT, "paper.png"), optimize=True)

# =================== фотобумага (124×156 = 62×78 ед.) ===================
pw, ph = 124, 156
pl = 1 + 0.015 * noise(pw, ph, 30) + 0.05 * gnoise(pw, ph, 1, 0.4)
pc = np.array([252, 250, 243], dtype=np.float32)
pimg = np.clip(pc[None, None, :] * pl[:, :, None], 0, 255)
photo = Image.fromarray(pimg.astype(np.uint8), "RGB").convert("RGBA")
gl = Image.new("RGBA", (pw, ph), (0, 0, 0, 0)); gd = ImageDraw.Draw(gl)
gd.polygon([(0, ph * 0.45), (pw, ph * 0.12), (pw, ph * 0.30), (0, ph * 0.66)], fill=(255, 255, 255, 38))   # глянцевый блик
photo.alpha_composite(gl.filter(ImageFilter.GaussianBlur(3)))
pd = ImageDraw.Draw(photo)
pd.rectangle([0, 0, pw - 1, ph - 1], outline=(206, 200, 184, 255), width=1)
photo.convert("RGB").save(os.path.join(OUT, "photo.png"), optimize=True)

# =================== наклейка «Дело №» (192×24) ===================
lw, lh = 192, 24
ll = 1 + 0.02 * noise(lw, lh, 12) + 0.05 * gnoise(lw, lh, 1, 0.4)
lc = np.array([250, 246, 232], dtype=np.float32)
label = Image.fromarray(np.clip(lc[None, None, :] * ll[:, :, None], 0, 255).astype(np.uint8), "RGB").convert("RGBA")
fl = Image.new("RGBA", (lw, lh), (0, 0, 0, 0)); fdl = ImageDraw.Draw(fl)
for _ in range(120):
    x, y = rng.integers(0, lw), rng.integers(0, lh); L = rng.integers(4, 14); a = rng.uniform(0, math.tau)
    fdl.line([x, y, x + L * math.cos(a), y + L * math.sin(a)], fill=(150, 128, 92, int(rng.integers(14, 36))), width=1)
label.alpha_composite(fl.filter(ImageFilter.GaussianBlur(0.4)))
ld = ImageDraw.Draw(label)
ld.line([0, 0, lw, 0], fill=(154, 138, 102, 255), width=2)
ld.line([0, lh - 1, lw, lh - 1], fill=(154, 138, 102, 255), width=2)
ld.line([0, 2, 0, lh - 2], fill=(190, 176, 140, 200), width=1)
ld.line([lw - 1, 2, lw - 1, lh - 2], fill=(190, 176, 140, 200), width=1)
label.convert("RGB").save(os.path.join(OUT, "label.png"), optimize=True)

# превью: кусок бумаги + фото + наклейка
prev = Image.new("RGB", (W + 40, H + 200), (120, 92, 56))
prev.paste(paper.convert("RGB"), (20, 20)); prev.paste(photo.convert("RGB"), (20, H + 40)); prev.paste(label.convert("RGB"), (180, H + 60))
prev.save(os.path.join(HERE, "paper_preview.png"))
for f in ("paper.png", "photo.png", "label.png"): print(f, os.path.getsize(os.path.join(OUT, f)) // 1024, "KB")
print("preview", os.path.join(HERE, "paper_preview.png"))