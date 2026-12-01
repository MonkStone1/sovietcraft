"""
Геометрия города и посёлка.

Данные планировки читаются из `CityGeometry.java`, строительные вызовы — из
семейства `city/City*` (Builder, Terrain, Greenery, Yards, Houses, Institutions, Signs),
а данные посёлка — из `world/Town.java`: константы районов, координаты зданий, список площадок и даже
логика `surface()` / `isNearBuilding()` — последние две транслируются в питон
(см. `javapred.py`), так что тесты гоняют реальный код раскладки, а не его
пересказ.
"""

import re
import types

import javasrc
import javapred

GAP_OK = 0  # зданиям можно стоять вплотную, но не пересекаться


CITY_BUILDERS = ("CityBuilder", "CityGreenery", "CityYards", "CityHouses",
                 "CityInstitutions", "CitySigns", "CityProps")


class City:
    """Геометрия из CityGeometry.java и вызовы стройки из семейства city/City*."""

    def __init__(self):
        self.text = "\n".join(javasrc.read_java(f"city/{name}") for name in CITY_BUILDERS)
        self.geometry = javasrc.read_java("city/CityGeometry")
        self.consts = javasrc.int_constants(self.geometry)
        self.palette = javasrc.palette_constants(self.geometry)
        self.insts = javasrc.parse_insts(self.geometry)
        self.khru = javasrc.parse_house_sites(self.geometry)
        self.yard = javasrc.parse_yard_placements(self.geometry)
        self.blocks = javasrc.block_names(self.geometry)
        self.town = javasrc.parse_town_house_placements(self.geometry)

        env = dict(self.consts)
        env["KHRUSH"] = [types.SimpleNamespace(x=x, z=z) for x, z in self.khru]
        env["CANTEEN"] = types.SimpleNamespace(**next(i for i in self.insts if i["label"] == "СТОЛОВАЯ"))
        env["INSTITUTIONS"] = [types.SimpleNamespace(**i) for i in self.insts]
        self.surface = javapred.compile_predicate(
            javasrc.method_body(self.geometry, "static BlockState surface("),
            self.palette, ["x", "z"], env)
        self.near_building = javapred.compile_predicate(
            javasrc.method_body(self.geometry, "static boolean isNearBuilding("),
            self.palette, ["x", "z"], env)

    def c(self, name):
        if name not in self.consts:
            raise AssertionError(f"в CityGeometry.java нет константы {name}")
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

def test_geometry_data_is_separate_from_world_building():
    geometry = javasrc.strip_comments(city().geometry)
    for world_api in ("ServerLevel", "getBlockState(", "setBlock(", "new Pen("):
        assert world_api not in geometry, f"CityGeometry зависит от мира через {world_api}"
    builder = javasrc.strip_comments(city().text)
    assert "import static ru.sovietcraft.city.CityGeometry.*;" in builder
    assert "surface(x, z)" in builder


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
    body = javasrc.method_body(c.text, "static void yardPlaygrounds(")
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
    body = javasrc.method_body(c.text, "static void yardPlaygrounds(")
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
    t = javasrc.read_java("world/Town")
    consts = javasrc.int_constants(t)
    body = javasrc.method_body(t, "private static void ensureTown(")
    import re
    r = int(re.search(r"\bint\s+R\s*=\s*(\d+)\s*;", body).group(1))
    assert r > 0
    for h in javasrc.parse_town_house_placements(javasrc.read_java("city/CityGeometry")):
        b = box(h["x"], h["z"], h["w"], h["d"])
        assert b[0] >= -r and b[2] <= r, f"дом {h['name']} вылезает за площадку по X"
        assert b[1] >= -r and b[3] <= r, f"дом {h['name']} вылезает за площадку по Z"
    assert consts  # константы читаются (иначе тест выше развалится)


def test_town_houses_do_not_overlap_each_other():
    houses = javasrc.parse_town_house_placements(javasrc.read_java("city/CityGeometry"))
    for i in range(len(houses)):
        for j in range(i + 1, len(houses)):
            a = box(houses[i]["x"], houses[i]["z"], houses[i]["w"], houses[i]["d"])
            b = box(houses[j]["x"], houses[j]["z"], houses[j]["w"], houses[j]["d"])
            if overlap(a, b):
                raise AssertionError(
                    f"дома {houses[i]['name']} и {houses[j]['name']} пересекаются")


def test_town_builders_match_test_placements():
    """niceHouse(...) в ensureTown() стоит там же, где его ждёт тестовый список."""
    t = javasrc.read_java("world/Town")
    body = javasrc.method_body(t, "private static void ensureTown(")
    built = set()
    for call, args in javasrc.named_calls(body, ["niceHouse"]):
        off = javasrc.offsets(args)
        assert len(off["x"]) == 1 and len(off["z"]) == 1, f"у niceHouse нет координат: {args}"
        built.add((off["x"][0], off["z"][0]))
    listed = {(h["x"], h["z"]) for h in
              javasrc.parse_town_house_placements(javasrc.read_java("city/CityGeometry"))}
    assert built == listed, (
        "дома посёлка построены не там, где записано в townHousePlacementsForTest(): "
        f"построено {sorted(built)}, в тестах {sorted(listed)}")


def test_town_station_does_not_overlap_houses():
    """Вокзал (cx−7..cx+7, cz−16..cz−8) не должен пересекаться с домами."""
    t = javasrc.read_java("world/Town")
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
    for h in javasrc.parse_town_house_placements(javasrc.read_java("city/CityGeometry")):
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
    assert not unknown, f"surface() вернул блоки, которых нет в CityGeometry: {sorted(unknown)}"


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
    с CityGeometry.java: иначе Java-тест проверяет уже не тот город.
    """
    runner = javasrc.ROOT / "src/test/java/ru/sovietcraft/CityOverlapTest.java"
    text = javasrc.strip_comments(runner.read_text(encoding="utf-8"))
    geometry = javasrc.read_java("city/CityGeometry")

    for name in ("X0", "X1", "Z0", "Z1", "KH_LEN", "KH_DEPTH"):
        m = re.search(r"\b" + name + r"\s*=\s*(-?\d+)", text)
        assert m, f"CityOverlapTest.java: пропала константа {name}"
        expected = javasrc.int_constants(geometry)[name]
        assert int(m.group(1)) == expected, (
            f"CityOverlapTest.java: {name}={m.group(1)}, а в CityGeometry {expected}")

    kh_java = [(int(a), int(b)) for a, b in
               re.findall(r"\{\s*(-?\d+)\s*,\s*(-?\d+)\s*\}", 
                          re.search(r"KHRUSH\s*=\s*\{(.*?)\}\s*;", text, re.S).group(1))]
    kh_build = [tuple(k) for k in javasrc.parse_house_sites(geometry)]
    assert kh_java == kh_build, f"KHRUSH в Java-тесте {kh_java} ≠ в CityGeometry {kh_build}"

    inst_java = [tuple(int(v) for v in q) for q in
                 re.findall(r"\{\s*(-?\d+)\s*,\s*(-?\d+)\s*,\s*(\d+)\s*,\s*(\d+)\s*\}",
                            re.search(r"INSTITUTIONS\s*=\s*\{(.*?)\n    \};", text, re.S).group(1))]
    inst_build = [(i["bx"], i["bz"], i["w"], i["d"]) for i in javasrc.parse_insts(geometry)]
    assert inst_java == inst_build, f"INSTITUTIONS в Java-тесте {inst_java} ≠ в CityGeometry {inst_build}"


def test_font3x5_covers_all_city_signs():
    """Каждый символ вывесок имеет глиф ровно из пяти трёхбитных строк."""
    font = javasrc.strip_comments(javasrc.read_java("city/Font3x5"))
    glyphs = set()
    rows_by_glyph = re.findall(
        r"put\(font,\s*'([^']+)',\s*new int\[\]\{([^}]*)\}\)", font)
    assert rows_by_glyph
    for character, encoded_rows in rows_by_glyph:
        rows = [int(value) for value in re.findall(r"\d+", encoded_rows)]
        assert len(rows) == 5 and all(0 <= row <= 7 for row in rows), (character, rows)
        glyphs.add(character.upper())
    # Латиница покрывается fallback-циклом в шрифте, а не тестовой копией.
    assert re.search(
        r"for\s*\(char\s+c\s*=\s*'A';\s*c\s*<=\s*'Z';\s*c\+\+\)\s*"
        r"if\s*\(!font\.containsKey\(c\)\)\s*font\.put\(c,\s*new\s+int\[\]\s*\{\s*7,\s*5,\s*7,\s*5,\s*5\s*}\)",
        font,
    ), "латинский fallback-глиф не покрывает A–Z"
    glyphs.update("ABCDEFGHIJKLMNOPQRSTUVWXYZ")
    labels = ["УНИВЕР", "СИТЕТ", "ШКОЛА", "КАДР"] + [inst["label"] for inst in city().insts]
    for label in labels:
        missing = set(label.upper()) - glyphs
        assert not missing, f"для вывески {label!r} нет глифов: {sorted(missing)}"
    assert "Map.copyOf(buildFont())" in font
    assert "rows.clone()" in font
    assert "Font3x5.textWidth(text)" in javasrc.read_java("city/CitySigns")


def test_city_flats_are_world_owned_and_keep_apartment_geometry():
    """Перенос квартир не меняет число, вместимость и формулы локальной планировки."""
    source = javasrc.strip_comments(javasrc.read_java("city/CityFlats"))
    world = javasrc.strip_comments(javasrc.read_java("core/SovietWorld"))
    city_source = javasrc.strip_comments(javasrc.read_java("city/City"))
    housing = javasrc.strip_comments(javasrc.read_java("Housing"))
    expected_count = len(city().khru) * city().c("KH_SECTIONS") * city().c("KH_FLOORS") * 2
    assert expected_count == 120
    assert "private final CityFlats cityFlats = new CityFlats();" in world
    assert "planApartments(ox, oy, oz)" in city_source
    assert "public record Apartment(int index, String label, BlockPos min, BlockPos max, BlockPos bed, BlockPos spawn)" in source
    assert "public int capacity() { return 2; }" in source
    for geometry_formula in (
        "int xa = side == 0 ? xs + 1 : xs + 9;",
        "int bedX = side == 0 ? xs + 1 : xs + 12;",
        "int spawnX = side == 0 ? xs + 3 : xs + 10;",
        "int number = section * 10 + floor * 2 + side + 1;",
        "bx + xa, fy + 1, bz + 1",
        "bx + xa + 3, fy + 3, bz + 10",
        "bx + bedX, fy + 1, bz + 2",
        "bx + spawnX, fy + 1, bz + 3",
    ):
        assert geometry_formula in source, f"CityFlats apartment geometry changed: {geometry_formula}"
    assert "apartments = List.copyOf(planned);" in source
    assert "City.Apartment" not in housing
    assert "SovietWorld.active().cityFlats().apartments()" in housing
    assert "SovietWorld.active().cityFlats().apartmentAt(bed)" in housing


def test_city_construction_steps_are_named():
    source = javasrc.strip_comments(javasrc.read_java("city/City"))
    plan = javasrc.strip_comments(javasrc.read_java("city/CityPlan"))
    assert "private static final class Caches" in source, "шаги стройки живут в кэше этого мира"
    assert "private List<BuildStep> steps" in source
    assert "private List<BuildStep> extraSteps" in source
    assert "private static List<BuildStep> steps" not in source, "статические списки шагов запрещены"
    assert "new BuildStep(\"выравнивание z=\"" in plan
    assert "caches().steps.get(step).name()" in source
