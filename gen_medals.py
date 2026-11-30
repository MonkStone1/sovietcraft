from PIL import Image
import math, os

OUT = "src/main/resources/assets/sovietcraft/textures/gui/medals"

def C(h):
    h = h.lstrip('#'); return tuple(int(h[i:i+2], 16) for i in (0, 2, 4)) + (255,)

TIERS = {  # fill, light, dark, outline
    "bronze": ("#C77D3A", "#E8A862", "#8A4F1E", "#4A2A10"),
    "silver": ("#C9CFD8", "#F2F5F9", "#8A929E", "#3A4048"),
    "gold":   ("#F2B90C", "#FFE680", "#C28F00", "#6B4A00"),
    "steel":  ("#7C8594", "#AEB6C2", "#4B5360", "#23272E"),
}
RIBBONS = {"green": ("#2E7D32", "#1B5E20"), "blue": ("#1E4E9E", "#123670"), "red": ("#D32F2F", "#8E1B1B"),
           "teal": ("#00897B", "#00574B"), "purple": ("#7B1FA2", "#4A148C"), "black": ("#37393D", "#1A1B1D")}

E = {
 "home":     ["...#...","..###..",".#####.","#######",".##.##.",".##.##.",".#####."],
 "school":   [".#####.",".#...#.",".#.#.#.",".#...#.",".#.#.#.",".#...#.",".#####."],
 "diploma":  ["...#...","..###..",".#####.","#######",".#####.","..###.#","......#"],
 "second":   [".#####.",".....#.",".....#.",".#####.",".#.....",".#.....",".#####."],
 "worker":   ["...#...",".#.#.#.","..###..","###.###","..###..",".#.#.#.","...#..."],
 "stakhanov":[".#####.",".#####.","...#...","...#...","...#...","...#...","...#..."],
 "shock":    [".#.#.#.",".#.#.#.","..###..","...#...","...#...","...#...","...#..."],
 "subbotnik":["..###..",".#####.","#######",".#####.","...#...","...#...","...#..."],
 "saver":    [".####..",".#...#.",".#...#.",".####..",".#.....","####...",".#....."],
 "clean":    [".......","......#",".....##","#...##.","##.##..",".###...","..#...."],
 "party":    ["######.","#######","#######","######.","#......","#......","#......"],
 "hero":     ["...#...","..###..","#######",".#####.","..###..",".##.##.",".#...#."],
 "snitch":   [".......","..###..",".#...#.","#..#..#",".#...#.","..###..","......."],
 "border":   [".......","...#...","....#..","#######","....#..","...#...","......."],
 "dealer":   ["#######","#######","###.###","###.###","##...##","##...##","##...##"],
 "exile":    ["#.#.#.#","#.#.#.#","#######","#.#.#.#","#.#.#.#","#.#.#.#","#.#.#.#"], "brigade":  [".#.#.#.","#######",".#####.","..###..",".#####.","##.#.##","#..#..#"],
 "rank":     ["..###..",".#####.","##.#.##",".#####.","..###..",".#####.","#######"],
 "senior":   ["...#...","..###..",".#####.","#######",".#####.","..#.#..",".#...#."],
 "postgrad": [".#####.","#.....#","#.###.#","#.#.#.#","#.###.#","#.....#",".#####."],
 "doctor":   ["#######","#..#..#","#.###.#","#.#.#.#","#.###.#","#..#..#","#######"],
 "rational": ["...#...","..###..",".#####.","#######","...#...","..###..",".#####."],
 "tram":     ["#######","#.....##","#.###..#","#.#.#..#","#.###..#","#.....##",".#####.."],
 "train":    ["..###..",".#####.","#######","#.#.#.#","#######",".#####.","..###.."],
 "congress": ["#######",".#####.","..###..","#######",".#.#.#.","#######",".#####."],
 "pension":  [".#####.","#.....#","#.###.#","#.#.#.#","#.###.#","#.....#",".#####."],
 "honor":    ["...#...","#######",".#####.","..###..",".#####.","#######","...#..."],
 "spec":     ["#.....#","##...##","###.###","#######","###.###","##...##","#.....#"],
 "queue":    [".#####.","#.....##","#.###..#","#.....##","#.###..#","#.....##",".#####.."],
 "util":     [".......","....##.","...##..","..##...",".##....","##.....","#......"],
}
# id: (tier, ribbon, emblem colour)
MEDALS = {
 "home": ("bronze","green","#2A1608"), "school": ("bronze","blue","#2A1608"),
 "diploma": ("silver","blue","#1F2A44"), "second": ("gold","blue","#5A1010"),
 "worker": ("bronze","red","#2A1608"), "stakhanov": ("gold","red","#5A1010"),
 "shock": ("silver","red","#7A1010"), "subbotnik": ("bronze","green","#1E3A12"),
 "saver": ("silver","green","#1F2A44"), "clean": ("silver","teal","#0F4A2A"),
 "party": ("silver","red","#C8102E"), "hero": ("gold","red","#C8102E"),
 "snitch": ("bronze","purple","#2A1608"), "border": ("silver","purple","#1F2A44"),
 "dealer": ("bronze","black","#1E2F5A"), "exile": ("steel","black","#D5DAE2"),
 "brigade": ("gold","red","#5A1010"), "rank": ("silver","blue","#1F2A44"),
 "senior": ("gold","green","#5A3A10"), "postgrad": ("silver","purple","#2A1608"),
 "doctor": ("gold","purple","#5A1010"), "rational": ("silver","teal","#0F4A2A"),
 "tram": ("bronze","blue","#2A1608"), "train": ("silver","blue","#1F2A44"),
 "congress": ("gold","red","#C8102E"), "pension": ("silver","green","#1F2A44"),
 "honor": ("gold","gold" if False else "red","#C8102E"), "spec": ("bronze","black","#1E2F5A"),
 "queue": ("bronze","green","#2A1608"), "util": ("silver","teal","#0F4A2A"),
}

def render(emblem, tier, ribbon, ecol, off):
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0)); px = im.load()
    if off:
        rc, rd = C("#3A3A42"), C("#2A2A30")
        fill, light, dark, outl = C("#3C3D44"), C("#55565E"), C("#2C2D33"), C("#1C1C20")
        ec = C("#8E8F99")
    else:
        rc, rd = C(RIBBONS[ribbon][0]), C(RIBBONS[ribbon][1])
        f, l, d, o = TIERS[tier]; fill, light, dark, outl = C(f), C(l), C(d), C(o)
        ec = C(ecol)
    strips = {0: [(4, 6), (9, 11)], 1: [(5, 7), (8, 10)], 2: [(6, 9)], 3: [(6, 9)]}
    for y, segs in strips.items():
        for a, b in segs:
            for x in range(a, b + 1): px[x, y] = rd if x == b else rc
    cx, cy = 7.5, 9.5
    for y in range(3, 16):
        for x in range(16):
            dd = math.hypot(x - cx, y - cy)
            if dd > 6.4: continue
            if dd > 5.5: px[x, y] = outl
            elif dd > 4.6: px[x, y] = light if (x - cx) + (y - cy) < 0 else dark
            else: px[x, y] = fill
    for j, row in enumerate(emblem):
        for i, ch in enumerate(row):
            if ch == '#': px[4 + i, 6 + j] = ec
    return im.resize((32, 32), Image.NEAREST)

for mid, (tier, ribbon, ecol) in MEDALS.items():
    render(E[mid], tier, ribbon, ecol, False).save(os.path.join(OUT, mid + ".png"))
    render(E[mid], tier, ribbon, ecol, True).save(os.path.join(OUT, mid + "_off.png"))

# превью: сверху цветные, снизу «пустые»
ids = list(MEDALS); S = 3
sheet = Image.new("RGBA", (len(ids) * (32 * S + 6) + 6, 2 * (32 * S + 6) + 6), C("#C49A5B"))
for i, mid in enumerate(ids):
    for r, suf in enumerate(("", "_off")):
        t = Image.open(os.path.join(OUT, mid + suf + ".png")).resize((32 * S, 32 * S), Image.NEAREST)
        sheet.alpha_composite(t, (6 + i * (32 * S + 6), 6 + r * (32 * S + 6)))
sheet.save("gen_out/medals_preview.png")
print(len(ids) * 2, "textures")
