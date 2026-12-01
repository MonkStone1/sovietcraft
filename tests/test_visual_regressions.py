"""Регрессии генерации и моделей, выявленные по скриншотам.

Проверки исходников не заменяют запуск Minecraft, но защищают конкретные
инварианты в окружении без JDK и зависимостей Fabric.
"""
import json
import re

import javasrc
from test_city_geometry import city, box, overlap


def test_dome_uses_footprint_corner_not_center():
    body = javasrc.method_body(javasrc.read_java("city/CityBuilder"), "private void dome(")
    assert re.search(r"ox\s*\+=\s*2\s*;", body)
    assert re.search(r"oz\s*\+=\s*2\s*;", body)
    assert "dx = -2" in body and "dx <= 2" in body
    assert "dz = -2" in body and "dz <= 2" in body


def test_farcovshik_spawn_is_clear_of_lamp_and_playgrounds():
    source = javasrc.read_java("city/City")
    m = re.search(r'Farcovshik\.spawnAt\(ow,\s*w\((-?\d+),\s*1,\s*(-?\d+)\)\)', source)
    assert m
    x, z = map(int, m.groups())
    assert (x, z) != (32, 23)  # фонарь на прежней точке
    assert city().surface(x, z) == "GRASS"
    assert not city().near_building(x, z)
    for p in city().yard:
        assert not overlap(box(x, z, 1, 1), box(p['x'], p['z'], p['w'], p['d'])), p


def test_roof_covers_house_and_slopes_face_across_it():
    body = javasrc.method_body(javasrc.read_java("world/Town"), "private static void niceHouse(")
    assert re.search(r'for \(int dx = 0; dx < w; dx\+\+\) for \(int dz = 0; dz < d; dz\+\+\)\s*ow\.setBlock\(m\.set\(x \+ dx, y \+ 3, z \+ dz\), roof, 2\)', body)
    assert 'StairBlock.FACING, Direction.EAST' in body
    assert 'StairBlock.FACING, Direction.WEST' in body
    assert 'z + d + dz2), Blocks.FARMLAND' in body
    assert 'z + d + dz2), Blocks.WHEAT' in body
    assert 'Blocks.GLASS_PANE.defaultBlockState()' not in body


def test_small_wall_props_are_non_occluding_and_have_shapes():
    mod = javasrc.read_java("ModBlocks")
    for name, cls in [('RADIO', 'RadioBlock'), ('MAILBOX', 'MailboxBlock')]:
        assert re.search(rf'{name}\s*=.*new {cls}\(props\(.*?\)\.noOcclusion\(\)\)', mod)
        source = (javasrc.ROOT / f'src/main/java/ru/sovietcraft/blocks/{cls}.java').read_text()
        assert 'VoxelShape getShape(' in source
        for direction in ('EAST', 'SOUTH', 'WEST'):
            assert f'case {direction} -> Block.box(' in source


def test_prop_front_textures_are_not_cropped_or_obscured():
    root = javasrc.ROOT / 'src/main/resources/assets/sovietcraft/models/block'
    for name in ('radio', 'radio_on', 'mailbox'):
        model = json.loads((root / f'{name}.json').read_text())
        assert len(model['elements']) == 1
        assert model['elements'][0]['faces']['north']['uv'] == [0, 0, 16, 16]


def test_letters_fit_roof_and_rows_do_not_overlap():
    body = javasrc.method_body(javasrc.read_java('city/CityBuilder'), 'public void instBlockLabel(')
    assert 'in == CANTEEN || in == SHOP' in body
    assert 'baseY + 6' in body
    assert '"ШКОЛА"' in body and '"КАДР"' in body
    for text, width in [('ШКОЛА', 29), ('КАДР', 17), ('УНИВЕР', 31), ('СИТЕТ', 31)]:
        assert 4 * len(text) - 1 <= width - 2


def test_connected_geometry_is_updated_when_placed():
    source = javasrc.read_java('city/Pen')
    assert 'Block.updateFromNeighbourShapes(state, level, pos)' in source
    assert 'level.setBlock(pos, state, 3)' in source
    for block in ('FenceBlock', 'IronBarsBlock', 'WallBlock'):
        assert f'instanceof {block}' in source


def test_town_trees_have_clear_footprints_and_do_not_replace_blocks():
    transport = javasrc.read_java('world/Town')
    body = javasrc.method_body(transport, 'private static void ensureTown(')
    m = re.search(r'for \(int\[\] offset : new int\[\]\[\] \{(.*?)\}\)', body, re.S)
    assert m
    trees = [(int(x), int(z)) for x, z in re.findall(r'\{\s*(-?\d+)\s*,\s*(-?\d+)\s*\}', m.group(1))]
    assert len(trees) == 4
    # Кроны 5×5 не заходят на корпуса домов и вокзал; и газон, и крона внутри площадки.
    obstacles = [box(h['x'], h['z'], h['w'], h['d']) for h in city().town]
    obstacles += [box(-7, -16, 15, 9), box(-13, -13, 5, 5)]  # вокзал и бак башни
    for x, z in trees:
        canopy = box(x - 2, z - 2, 5, 5)
        assert all(-24 <= n <= 25 for n in canopy)
        assert all(not overlap(canopy, b) for b in obstacles), (x, z)
    tree = javasrc.method_body(transport, 'private static void smallTree(')
    assert 'if (!ow.getBlockState(m.set(x, y + dy, z)).isAir()) return;' in tree
    assert tree.index('isAir()) return;') < tree.index('Blocks.OAK_LOG.defaultBlockState()')


def test_house_roof_tiers_have_support():
    body = javasrc.method_body(javasrc.read_java('world/Town'), 'private static void niceHouse(')
    assert 'roof = Blocks.SPRUCE_PLANKS.defaultBlockState()' in body
    assert 'for (int dx = 2; dx <= 4; dx++)' in body
    assert 'm.set(x + dx, y + 4, z + dz), Blocks.SPRUCE_PLANKS.defaultBlockState()' in body
    assert 'm.set(x + 3, y + 5, z + dz), Blocks.SPRUCE_PLANKS.defaultBlockState()' in body


def test_soda_machine_halves_are_one_image_and_non_occluding():
    root = javasrc.ROOT / 'src/main/resources/assets/sovietcraft/models/block'
    for half, uv in [('upper', [0, 0, 16, 8]), ('lower', [0, 8, 16, 16])]:
        model = json.loads((root / f'soda_machine_{half}.json').read_text())
        assert len(model['elements']) == 1
        assert model['elements'][0]['faces']['north']['uv'] == uv
    mod = javasrc.read_java('ModBlocks')
    assert re.search(r'SODA_MACHINE\s*=.*new SodaBlock\(props\(.*?\)\.noOcclusion\(\)\)', mod)
    soda = (javasrc.ROOT / 'src/main/java/ru/sovietcraft/blocks/SodaBlock.java').read_text()
    assert 'Block.box(2, 0, 2, 14, 16, 14)' in soda


def test_yard_equipment_avoids_lamps_and_benches():
    c = city()
    lamps = [(x, z) for x in range(-60, 61, 8) if abs(x) > 12 for z in (-4, 4)]
    lamps += [(x, z) for z in range(16, 53, 8) for x in (-4, 4)]
    lamps += [(-9, -9), (9, -9), (-9, 9), (9, 9), (-32, 23), (-14, 23), (14, 23), (32, 23), (0, -6), (-34, -5), (35, -5), (0, 22)]
    benches = [(kh[0] + sec * c.c('KH_PITCH') + dx + part, kh[1] + c.c('KH_DEPTH') + 1)
               for kh in c.khru for sec in range(c.c('KH_SECTIONS')) for dx in (4, 8) for part in (0, 1)]
    for p in c.yard:
        footprint = box(p['x'], p['z'], p['w'], p['d'])
        for x, z in lamps + benches:
            assert not overlap(footprint, box(x, z, 1, 1)), (p, x, z)
