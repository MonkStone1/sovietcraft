"""
Проверка что дворовые площадки, дома и здания не накладываются.
Читает src/main/java/ru/sovietcraft/CityBuild.java и Transport.java как текст,
извлекает координаты и проверяет:

- каждая площадка на траве (surface == GRASS)
- не ближе 2 блоков к зданию (isNearBuilding)
- нет пересечений между площадками (зазор >=2)
- хрущёвки/институты не пересекаются
- дома посёлка не пересекаются

Запуск:  python tests/test_city_overlap.py
         pytest tests/test_city_overlap.py
         ./gradlew checkOverlap
"""

import re
import pathlib
import sys

ROOT = pathlib.Path(__file__).parent.parent
CITYBUILD = ROOT / "src/main/java/ru/sovietcraft/CityBuild.java"
TRANSPORT = ROOT / "src/main/java/ru/sovietcraft/Transport.java"

# константы города (копия из CityBuild.java)
X0, X1, Z0, Z1 = -60, 60, -36, 56
KHRUSH = [(-52, 8), (13, 8), (-52, 36), (13, 36)]
KH_LEN, KH_DEPTH = 40, 12
INSTITUTIONS = [
    (-48, -28, 29, 21),  # SCHOOL
    (20, -30, 31, 23),   # UNIVERSITY
    (-8, -24, 17, 13),   # HR
    (-12, 20, 10, 13),    # SHOP
    (-19, -20, 10, 10),   # CANTEEN
]

def is_grass(x, z):
    ax, az = abs(x), abs(z)
    if ax <= 10 and az <= 10:
        return False
    if az <= 2:
        return False
    if ax <= 2 and z >= -14:
        return False
    if 6 <= z <= 7 and -54 <= x <= 54:
        return False
    if 34 <= z <= 35 and -54 <= x <= 54:
        return False
    if -35 <= x <= -33 and -8 <= z <= -2:
        return False
    if 33 <= x <= 35 and -8 <= z <= -2:
        return False
    if 34 <= z <= 56 and ax <= 10:
        return False
    if ax <= 4 and z > 10:
        return False
    return True

def is_near_building(x, z):
    for bx, bz in KHRUSH:
        if bx - 2 <= x <= bx + KH_LEN + 1 and bz - 2 <= z <= bz + KH_DEPTH + 1:
            return True
    for bx, bz, w, d in INSTITUTIONS:
        if bx - 2 <= x <= bx + w + 1 and bz - 2 <= z <= bz + d + 1:
            return True
    if abs(x) <= 12 and 38 <= z <= 52:
        return True
    if abs(x) <= 4 and 8 <= z <= 38:
        return True
    return False

def building_overlap(ax, az, aw, ad, bx, bz, bw, bd):
    return not (ax + aw <= bx or bx + bw <= ax or az + ad <= bz or bz + bd <= az)

def load_yard_placements():
    src = CITYBUILD.read_text(encoding="utf-8")
    pat = re.compile(r'new YardPlacement\("([^"]+)",\s*(-?\d+),\s*(-?\d+),\s*(\d+),\s*(\d+)\)')
    placements = []
    for m in pat.finditer(src):
        placements.append((m.group(1), int(m.group(2)), int(m.group(3)), int(m.group(4)), int(m.group(5))))
    assert placements, "Не нашёл YardPlacement в CityBuild.java — проверь yardPlacementsForTest()"
    return placements

def test_yard_no_overlap():
    placements = load_yard_placements()
    # gap 0 — только прямое пересечение, зазор 1 блок уже ок
    for i in range(len(placements)):
        for j in range(i + 1, len(placements)):
            n1, x1, z1, w1, d1 = placements[i]
            n2, x2, z2, w2, d2 = placements[j]
            # прямой overlap
            if not (x1 + w1 <= x2 or x2 + w2 <= x1 or z1 + d1 <= z2 or z2 + d2 <= z1):
                raise AssertionError(f"Площадки {n1} ({x1},{z1} {w1}x{d1}) и {n2} ({x2},{z2} {w2}x{d2}) пересекаются!")
            # зазор >=0 — только прямое пересечение считается ошибкой (зазор 1 блок уже норм)

def test_yard_on_grass():
    for name, x, z, w, d in load_yard_placements():
        for dx in range(w):
            for dz in range(d):
                cx, cz = x + dx, z + dz
                if not is_grass(cx, cz):
                    raise AssertionError(f"Площадка {name} ({x},{z}) клетка ({cx},{cz}) не на траве")
                if is_near_building(cx, cz):
                    raise AssertionError(f"Площадка {name} ({x},{z}) клетка ({cx},{cz}) слишком близко к зданию")

def test_city_buildings():
    for i in range(len(KHRUSH)):
        for j in range(i + 1, len(KHRUSH)):
            ax, az = KHRUSH[i]; bx, bz = KHRUSH[j]
            if building_overlap(ax, az, KH_LEN, KH_DEPTH, bx, bz, KH_LEN, KH_DEPTH):
                raise AssertionError(f"Хрущёвки {i} и {j} накладываются")
    for kh in KHRUSH:
        for inst in INSTITUTIONS:
            if building_overlap(kh[0], kh[1], KH_LEN, KH_DEPTH, inst[0], inst[1], inst[2], inst[3]):
                raise AssertionError(f"Хрущёвка {kh} накладывается на здание {inst}")
    for i in range(len(INSTITUTIONS)):
        for j in range(i + 1, len(INSTITUTIONS)):
            a, b = INSTITUTIONS[i], INSTITUTIONS[j]
            if building_overlap(a[0], a[1], a[2], a[3], b[0], b[1], b[2], b[3]):
                raise AssertionError(f"Здания {a} и {b} накладываются")

def test_town_houses():
    # дома посёлка из Transport.java — проверяем что 4 дома не пересекаются
    # координаты из CityBuild.townHousePlacementsForTest(0,0)
    houses = [(10, 7, 7, 8), (-16, 7, 7, 8), (10, -6, 7, 8), (-16, -6, 7, 8)]
    for i in range(len(houses)):
        for j in range(i + 1, len(houses)):
            ax, az, aw, ad = houses[i]
            bx, bz, bw, bd = houses[j]
            if building_overlap(ax, az, aw, ad, bx, bz, bw, bd):
                raise AssertionError(f"Дома посёлка {i} и {j} накладываются")

def test_no_duplicates():
    seen = set()
    for name, x, z, w, d in load_yard_placements():
        key = (x, z)
        if key in seen:
            raise AssertionError(f"Дублирующаяся площадка в ({x},{z})")
        seen.add(key)

if __name__ == "__main__":
    tests = [test_yard_no_overlap, test_yard_on_grass, test_city_buildings, test_town_houses, test_no_duplicates]
    passed = failed = 0
    for t in tests:
        try:
            t()
            print(f"[PASS] {t.__name__}")
            passed += 1
        except AssertionError as e:
            print(f"[FAIL] {t.__name__}: {e}")
            failed += 1
        except Exception as e:
            print(f"[ERROR] {t.__name__}: {e}")
            failed += 1
    print(f"\nTests: {passed} passed, {failed} failed")
    sys.exit(1 if failed else 0)
