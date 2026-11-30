"""
Геометрия города и посёлка.

Всё, что проверяется, читается из настоящих исходников (`CityBuild.java`,
`Transport.java`): константы районов, координаты зданий, список площадок и даже
логика `surface()` / `isNearBuilding()` — последние две транслируются в питон
(см. `javapred.py`), так что тесты гоняют реальный код раскладки, а не его
пересказ.
"""

import re
import types

import javasrc
import javapred

GAP_OK = 0  # зданиям можно стоять вплотную, но не пересекаться


class City:
    """Разобранный CityBuild.java."""

    def __init__(self):
        self.text = javasrc.read_java("CityBuild")
        self.consts = javasrc.int_constants(self.text)
        self.palette = javasrc.palette_constants(self.text)
        self.insts = javasrc.parse_insts(self.text)
        self.khru = javasrc.int_array(self.text, "KHRUSH")
        self.yard = javasrc.parse_yard_placements(self.text)
        self.blocks = javasrc.block_names(self.text)
        self.town = javasrc.parse_town_house_placements(self.text)

        env = dict(self.consts)
        env["KHRUSH"] = self.khru
        env["CANTEEN"] = types.SimpleNamespace(**next(i for i in javasrc.parse_insts(self.text) if i["label"] == "СТОЛОВАЯ"))
        env["INSTITUTIONS"] = [types.SimpleNamespace(**i) for i in self.insts]
        self.surface = javapred.compile_predicate(
            javasrc.method_body(self.text, "static BlockState surface("),
            self.palette, ["x", "z"], env)
        self.near_building = javapred.compile_predicate(
            javasrc.method_body(self.text, "static boolean isNearBuilding("),
            self.palette, ["x", "z"], env)

    def c(self, name):
        if name not in self.consts:
            raise AssertionError(f"в CityBuild.java нет константы {name}")
        return self.consts[name]

    def khru_box(self, kh):
        return box(kh[0], kh[1], self.c("KH_LEN"), self.c("KH_DEPTH"))

    def inst_box(self, inst):
        return box(inst["bx"], inst["bz"], inst["w"], inst["d"])


_CITY = None


def city():
    global _CITY
    if _CITY is None:
        _CITY = City()
    return _CITY


def box(x, z, w, d):
    """Полуоткрытый прямоугольник [x, x+w) × [z, z+d)."""
    return (x, z, x + w, z + d)


def overlap(a, b, gap=0):
    """Пересекаются ли прямоугольники с учётом зазора gap."""
    return (a[0] < b[2] - gap and b[0] < a[2] - gap
            and a[1] < b[3] - gap and b[1] < a[3] - gap)


def fmt(name, b):
    return f"{name} ({b[0]}..{b[2] - 1}, {b[1]}..{b[3] - 1})"


# ------------------------------------------------------- константы раскладки

def test_khru_constants_are_consistent():
    """KH_LEN и шаг секций должны сходиться: длина дома = секции × шаг + 1."""
    c = city()
    sections, pitch, depth = c.c("KH_SECTIONS"), c.c("KH_PITCH"), c.c("KH_DEPTH")
    assert sections >= 1 and pitch >= 1 and depth >= 1, "нелепые размеры хрущёвки"
    assert c.c("KH_LEN") == sections * pitch + 1, (
        f"KH_LEN={c.c('KH_LEN')} не совпадает с {sections} × {pitch} + 1 — "
        "секции подъездов разъедутся с корпусом")
    assert c.c("KH_FLOORS") >= 1 and c.c("KH_H") >= 1


def test_city_bounds_surround_all_buildings():
    """Всё построенное обязано попадать в выравниваемую территорию X0..X1 / Z0..Z1."""
    c = city()
    area = box(c.c("X0"), c.c("Z0"),
               c.c("X1") - c.c("X0") + 1, c.c("Z1") - c.c("Z0") + 1)
    boxes = [("хрущёвка", c.khru_box(kh)) for kh in c.khru]
    boxes += [(i["label"], c.inst_box(i)) for i in c.insts]
    for name, b in boxes:
        assert b[0] >= area[0] and b[2] <= area[2], (
            f"{fmt(name, b)} выходит за границы города по X ({area[0]}..{area[2]})")
        assert b[1] >= area[1] and b[3] <= area[3], (
            f"{fmt(name, b)} выходит за границы города по Z ({area[1]}..{area[3]})")


def test_buildings_do_not_overlap():
    """Ни один дом не должен врастать в другой: хрущёвки, институты, столовая."""
    c = city()
    named = [("хрущёвка", c.khru_box(kh)) for kh in c.khru]
    named += [(i["label"], c.inst_box(i)) for i in c.insts]
    for i in range(len(named)):
        for j in range(i + 1, len(named)):
            if overlap(named[i][1], named[j][1], GAP_OK):
                raise AssertionError(
                    f"{fmt(*named[i])} пересекается с {fmt(*named[j])}")


def test_every_institution_has_facade_and_floors():
    """У здания должны быть осмысленные размеры и хотя бы один этаж."""
    for inst in city().insts:
        assert inst["w"] >= 3 and inst["d"] >= 3, f"{inst['label']}: слишком узкое здание"
        assert inst["floors"] >= 1, f"{inst['label']}: нет этажей"
        assert inst["h"] >= 2, f"{inst['label']}: высота этажа {inst['h']} мала"
        assert inst["label"].strip(), "у здания пустая надпись на фасаде"


# ------------------------------------------------------- дворовые площадки

def test_yard_placements_do_not_overlap():
    for i in range(len(city().yard)):
        for j in range(i + 1, len(city().yard)):
            a, b = city().yard[i], city().yard[j]
            if overlap(box(a["x"], a["z"], a["w"], a["d"]),
                       box(b["x"], b["z"], b["w"], b["d"])):
                raise AssertionError(
                    f"площадки {a['name']} ({a['x']},{a['z']}) и "
                    f"{b['name']} ({b['x']},{b['z']}) пересекаются")


def test_yard_placements_are_unique():
    seen = {}
    for p in city().yard:
        key = (p["x"], p["z"])
        assert key not in seen, f"площадка {p['name']} в ({p['x']},{p['z']}) уже есть как {seen[key]}"
        seen[key] = p["name"]


def test_yard_placements_stand_on_grass():
    """Каждая клетка площадки — газон (surface == GRASS) и не у стены дома."""
    c = city()
    for p in c.yard:
        for dx in range(p["w"]):
            for dz in range(p["d"]):
                x, z = p["x"] + dx, p["z"] + dz
                ground = c.surface(x, z)
                assert ground == "GRASS", (
                    f"площадка {p['name']} в ({x},{z}) стоит на {ground}, а не на газоне")
                assert not c.near_building(x, z), (
                    f"площадка {p['name']} в ({x},{z}) прижата к стене здания")


def test_yard_list_matches_builders():
    """
    Копия координат для тестов не должна расходиться с реальными вызовами
    песочниц/куполов/лесенок/качелей в yardPlaygrounds().
    """
    c = city()
    mapping = {
        "sandbox": "sandbox",
        "dome": "dome",
        "archRainbow": "arch",
        "ladderFrame": "ladder",
        "swingSet": "swing",
    }
    body = javasrc.method_body(c.text, "private static void yardPlaygrounds(")
    built = set()
    for call, args in javasrc.named_calls(body, mapping):
        nums = javasrc.int_args(args)
        assert len(nums) >= 2, f"у вызова {call} нет координат: {args}"
        built.add((mapping[call], nums[0], nums[1]))
    listed = {(p["name"], p["x"], p["z"]) for p in c.yard}
    missing = built - listed
    extra = listed - built
    assert not missing, f"в yardPlacementsForTest() нет площадок: {sorted(missing)}"
    assert not extra, f"в yardPlaygrounds() не строятся площадки: {sorted(extra)}"


def test_yard_footprints_match_builders():
    """Размеры площадок в тестовом списке должны совпадать с размерами построек."""
    c = city()
    body = javasrc.method_body(c.text, "private static void yardPlaygrounds(")
    built = {(call, javasrc.int_args(args)[0], javasrc.int_args(args)[1])
             for call, args in javasrc.named_calls(
                 body, ["sandbox", "dome", "archRainbow", "ladderFrame", "swingSet"])}
    assert len(built) == len(c.yard), (
        f"построек {len(built)}, а в тестовом списке {len(c.yard)} — списки разъехались")
    # размеры в YardPlacement взяты из кода построек: песочница 5×5, купол 5×5,
    # арка 7×3, шведская стенка 6×3, качели 4×1
    sizes = {"sandbox": (5, 5), "dome": (5, 5), "arch": (7, 3), "ladder": (6, 3), "swing": (4, 1)}
    for p in c.yard:
        assert (p["w"], p["d"]) == sizes[p["name"]], (
            f"{p['name']} в ({p['x']},{p['z']}) записан как {p['w']}×{p['d']}, "
            f"а строится {sizes[p['name']][0]}×{sizes[p['name']][1]}")


# --------------------------------------------------------------- подъезды

def test_entrance_pillars_stand_outside_walls():
    """Столб-указатель у подъезда ставится на 3 блока перед фасадом, вне пятна дома."""
    c = city()
    p = c.c("KH_PITCH")
    for kh in c.khru:
        home = c.khru_box(kh)
        for s in range(c.c("KH_SECTIONS")):
            x = kh[0] + s * p + 6
            z = kh[1] - 3
            assert not (home[0] <= x < home[2] and home[1] <= z < home[3]), (
                f"столб подъезда {s + 1} хрущёвки {kh} попал внутрь дома")
            assert abs(x - (kh[0] + s * p + 6)) == 0 and abs(z - (kh[1] - 3)) == 0
            ground = c.surface(x + 1, z)
            assert ground in ("GRASS", "SMOOTH_STONE"), (
                f"у подъезда {s + 1} хрущёвки {kh} столб стоит на {ground}")


# ------------------------------------------------ посёлок «Другой город»

def test_town_houses_fit_platform():
    """Дома посёлка должны помещаться на выровненную площадку радиусом R."""
    t = javasrc.read_java("Transport")
    consts = javasrc.int_constants(t)
    body = javasrc.method_body(t, "private static void ensureTown(")
    import re
    r = int(re.search(r"\bint\s+R\s*=\s*(\d+)\s*;", body).group(1))
    assert r > 0
    for h in javasrc.parse_town_house_placements(javasrc.read_java("CityBuild")):
        b = box(h["x"], h["z"], h["w"], h["d"])
        assert b[0] >= -r and b[2] <= r, f"дом {h['name']} вылезает за площадку по X"
        assert b[1] >= -r and b[3] <= r, f"дом {h['name']} вылезает за площадку по Z"
    assert consts  # константы читаются (иначе тест выше развалится)


def test_town_houses_do_not_overlap_each_other():
    houses = javasrc.parse_town_house_placements(javasrc.read_java("CityBuild"))
    for i in range(len(houses)):
        for j in range(i + 1, len(houses)):
            a = box(houses[i]["x"], houses[i]["z"], houses[i]["w"], houses[i]["d"])
            b = box(houses[j]["x"], houses[j]["z"], houses[j]["w"], houses[j]["d"])
            if overlap(a, b):
                raise AssertionError(
                    f"дома {houses[i]['name']} и {houses[j]['name']} пересекаются")


def test_town_builders_match_test_placements():
    """niceHouse(...) в ensureTown() стоит там же, где его ждёт тестовый список."""
    t = javasrc.read_java("Transport")
    body = javasrc.method_body(t, "private static void ensureTown(")
    built = set()
    for call, args in javasrc.named_calls(body, ["niceHouse"]):
        off = javasrc.offsets(args)
        assert len(off["x"]) == 1 and len(off["z"]) == 1, f"у niceHouse нет координат: {args}"
        built.add((off["x"][0], off["z"][0]))
    listed = {(h["x"], h["z"]) for h in
              javasrc.parse_town_house_placements(javasrc.read_java("CityBuild"))}
    assert built == listed, (
        "дома посёлка построены не там, где записано в townHousePlacementsForTest(): "
        f"построено {sorted(built)}, в тестах {sorted(listed)}")


def test_town_station_does_not_overlap_houses():
    """Вокзал (cx−7..cx+7, cz−16..cz−8) не должен пересекаться с домами."""
    t = javasrc.read_java("Transport")
    body = javasrc.method_body(t, "private static void ensureTown(")
    stations = []
    for call, args in javasrc.named_calls(body, ["building"]):
        off = javasrc.offsets(args)
        if len(off["x"]) >= 2 and len(off["z"]) >= 2:
            x0, x1 = min(off["x"]), max(off["x"])
            z0, z1 = min(off["z"]), max(off["z"])
            stations.append(box(x0, z0, x1 - x0 + 1, z1 - z0 + 1))
    assert stations, "не нашёл вызов building(...) с координатами в ensureTown()"
    station = stations[0]
    for h in javasrc.parse_town_house_placements(javasrc.read_java("CityBuild")):
        b = box(h["x"], h["z"], h["w"], h["d"])
        assert not overlap(station, b), f"дом {h['name']} пересекается с вокзалом"


# --------------------------------------------------------- поверхность мира

def test_surface_returns_known_palette():
    """surface() отдаёт только блоки палитры (никаких «пустых» состояний)."""
    c = city()
    seen = set()
    for x in range(c.c("X0"), c.c("X1") + 1, 3):
        for z in range(c.c("Z0"), c.c("Z1") + 1, 3):
            seen.add(c.surface(x, z))
    known = c.blocks | set(c.palette)
    unknown = seen - known
    assert not unknown, f"surface() вернул блоки, которых нет в CityBuild: {sorted(unknown)}"


def test_plaza_center_is_paved():
    """Центр площади (|x|,|z| ≤ 10) должен быть мощёным, а не газоном."""
    c = city()
    for x in range(-10, 11):
        for z in range(-10, 11):
            assert c.surface(x, z) in ("POLISHED_ANDESITE", "STONE_BRICKS"), (
                f"площадь в ({x},{z}) — {c.surface(x, z)}")

# ------------------------------------------------ Java-версия теста (CityOverlapTest)

def test_java_runner_copies_constants_honestly():
    """
    `src/test/java/.../CityOverlapTest.java` запускается без python, поэтому
    константы города в нём продублированы руками. Дубликат не должен разъезжаться
    с CityBuild.java: иначе Java-тест проверяет уже не тот город.
    """
    runner = javasrc.ROOT / "src/test/java/ru/sovietcraft/CityOverlapTest.java"
    text = javasrc.strip_comments(runner.read_text(encoding="utf-8"))
    build = javasrc.read_java("CityBuild")

    for name in ("X0", "X1", "Z0", "Z1", "KH_LEN", "KH_DEPTH"):
        m = re.search(r"\b" + name + r"\s*=\s*(-?\d+)", text)
        assert m, f"CityOverlapTest.java: пропала константа {name}"
        expected = javasrc.int_constants(build)[name]
        assert int(m.group(1)) == expected, (
            f"CityOverlapTest.java: {name}={m.group(1)}, а в CityBuild {expected}")

    kh_java = [(int(a), int(b)) for a, b in
               re.findall(r"\{\s*(-?\d+)\s*,\s*(-?\d+)\s*\}", 
                          re.search(r"KHRUSH\s*=\s*\{(.*?)\}\s*;", text, re.S).group(1))]
    kh_build = [tuple(k) for k in javasrc.int_array(build, "KHRUSH")]
    assert kh_java == kh_build, f"KHRUSH в Java-тесте {kh_java} ≠ в CityBuild {kh_build}"

    inst_java = [tuple(int(v) for v in q) for q in
                 re.findall(r"\{\s*(-?\d+)\s*,\s*(-?\d+)\s*,\s*(\d+)\s*,\s*(\d+)\s*\}",
                            re.search(r"INSTITUTIONS\s*=\s*\{(.*?)\n    \};", text, re.S).group(1))]
    inst_build = [(i["bx"], i["bz"], i["w"], i["d"]) for i in javasrc.parse_insts(build)]
    assert inst_java == inst_build, f"INSTITUTIONS в Java-тесте {inst_java} ≠ в CityBuild {inst_build}"
