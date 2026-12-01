"""
Раскладка домино на сукне: кости не налезают друг на друга, 2:1 идёт вдоль линии,
дубль ложится поперёк, цепочка не вылезает за зелёное поле.

Тест повторяет `DominoGame.layout()` и проверяет инварианты на случайных партиях:
запускать Minecraft для этого не нужно.
"""

import random
import re

import javasrc

DOUBLE = 3


def domino_source():
    """Состояние стола и его панель живут рядом: читаем оба файла как один."""
    return javasrc.strip_comments(javasrc.read_java("world/domino/DominoGame")
                                  + javasrc.read_java("world/domino/DominoPanel"))


def grid_size():
    src = domino_source()
    w = int(re.search(r"GRID_W\s*=\s*(\d+)", src).group(1))
    h = int(re.search(r"GRID_H\s*=\s*(\d+)", src).group(1))
    return w, h


def half(span):
    return {1: (-1, 0), -1: (1, 0), 2: (0, -1), -2: (0, 1)}.get(span, (0, 0))


def cells(tile):
    return 1 if tile[0] == tile[1] else 2


def layout(board, w, h):
    """Повторяет DominoGame.layout(): клетка, раскладка и порядок половин каждой кости.

    Дорожка фиксированная (ряды вплотную), цепочка центрируется по сукну.
    """
    coords, span, orient = [], [], []
    total = min(sum(cells(t) for t in board), w * h)
    path_len = w * h
    start = max(0, min(path_len - total, path_len // 2 - total // 2))
    if start % 2 and start + total < path_len:
        start += 1

    cell = start
    for t in board:
        row, col = cell // w, cell % w
        x = col if row % 2 == 0 else w - 1 - col
        y = min(h - 1, row)
        coords.append((x, y))
        if t[0] == t[1]:
            span.append(DOUBLE)
            orient.append(0)
        else:
            nxt = min(path_len - 1, cell + 1)
            nrow, ncol = nxt // w, nxt % w
            nx = ncol if nrow % 2 == 0 else w - 1 - ncol
            ny = min(h - 1, nrow)
            if ny > y:
                span.append(-2)
                orient.append(2)
            elif nx > x:
                span.append(-1)
                orient.append(0)
            else:
                span.append(1)
                orient.append(1)
        cell += cells(t)
    return coords, span, orient


def render(board, coords, span, orient, w, h):
    """Кладёт половины костей на сетку; возвращает поле или ошибку."""
    grid = [[None] * w for _ in range(h)]
    for i, (x, y) in enumerate(coords):
        sp, o = span[i], orient[i]
        a, b = board[i]
        first, second = (a, b) if o in (0, 2) else (b, a)
        if not (0 <= x < w and 0 <= y < h):
            return grid, ("за сукном", i, (x, y))
        if grid[y][x] is not None:
            return grid, ("клетка занята", i, (x, y))
        grid[y][x] = first
        if sp in (1, -1, 2, -2):
            dx, dy = half(sp)
            nx, ny = x + dx, y + dy
            if not (0 <= nx < w and 0 <= ny < h):
                return grid, ("вторая половина за сукном", i, (nx, ny))
            if grid[ny][nx] is not None:
                return grid, ("вторая половина налезла", i, (nx, ny))
            grid[ny][nx] = second
    return grid, None


def test_domino_grid_is_wide_enough_for_real_layout():
    w, h = grid_size()
    assert w >= 11 and 7 <= h <= 15, "сетка сукна должна вмещать несколько рядов цепочки"
    # кость 2:1 (две клетки) должна влезать в ряд на «обратном» проходе змейки
    assert w % 2 == 1 or w >= 10


def test_chain_tiles_never_overlap_on_the_table():
    w, h = grid_size()
    rnd = random.Random(20240130)
    for _ in range(400):
        n = rnd.randint(1, 22)
        board = [(rnd.randint(0, 6), rnd.randint(0, 6)) for _ in range(n)]
        coords, span, orient = layout(board, w, h)
        _, err = render(board, coords, span, orient, w, h)
        assert err is None, f"кости налезли друг на друга: {err} для {board}"


def test_chain_is_contiguous_when_it_fits_one_row():
    """Короткая цепочка ложится единой линией: соседние кости касаются клетками."""
    w, h = grid_size()
    board = [(1, 2), (2, 3), (3, 4), (4, 4)]
    coords, span, orient = layout(board, w, h)
    grid, err = render(board, coords, span, orient, w, h)
    assert err is None
    filled = [(x, y) for y in range(h) for x in range(w) if grid[y][x] is not None]
    assert len(filled) == 7, "три кости 2:1 и один дубль — семь клеток"
    # каждая следующая кость начинается там, где кончилась предыдущая
    for i in range(len(board) - 1):
        x1, y1 = coords[i]
        x2, y2 = coords[i + 1]
        assert abs(x1 - x2) + abs(y1 - y2) <= 2, "цепочка не должна рваться между рядами"


def test_first_tile_stays_near_the_centre_of_the_cloth():
    w, h = grid_size()
    board = [(3, 4)] + [(1, 1), (2, 5), (0, 3), (6, 2), (4, 1)] * 2
    coords, _, _ = layout(board, w, h)
    mid = len(coords) // 2
    x, y = coords[mid]
    assert abs(x - w // 2) <= 4, "середина цепочки должна быть у центра сукна"
    assert abs(y - h // 2) <= 2


def test_chain_stays_connected_through_row_turns():
    """На повороте ряда кость ложится вертикально, цепочка не рвётся."""
    w, h = grid_size()
    board = [(1, 2)] * 12
    coords, span, orient = layout(board, w, h)
    grid, err = render(board, coords, span, orient, w, h)
    assert err is None
    for i in range(len(coords) - 1):
        x1, y1 = coords[i]
        dx, dy = half(span[i]) if span[i] in (1, -1, 2, -2) else (0, 0)
        tail = (x1 + dx, y1 + dy) if (dx or dy) else (x1, y1)
        x2, y2 = coords[i + 1]
        assert abs(tail[0] - x2) + abs(tail[1] - y2) <= 1, (
            f"разрыв цепочки между костями {i} и {i + 1}: {coords[i]} → {coords[i + 1]}")


def test_doubles_lie_across_the_line():
    w, h = grid_size()
    board = [(3, 3)]
    _, span, _ = layout(board, w, h)
    assert span == [DOUBLE], "дубль должен лежать поперёк линии, отдельной раскладкой"


def test_regular_tiles_take_two_cells_along_the_line():
    w, h = grid_size()
    board = [(2, 5)]
    _, span, _ = layout(board, w, h)
    assert span[0] == -1, "кость 2:1 растянута вдоль ряда на две клетки"


def domino_layout_src():
    return javasrc.strip_comments(javasrc.read_java("client/DominoLayout"))


def domino_screen_src():
    return javasrc.strip_comments(javasrc.read_java("client/DominoScreen"))


def panel_frame_src():
    return javasrc.strip_comments(javasrc.read_java("client/PanelFrame"))


def test_server_sends_layout_and_client_draws_by_it():
    server = domino_source()
    assert "d.boardSpan.addAll(game.boardSpan)" in server
    assert "d.boardOrient.addAll(game.boardOrient)" in server
    panel = javasrc.read_java("ui/Panel")
    assert "List<Integer> boardSpan" in panel
    assert "List<Integer> boardOrient" in panel
    layout = domino_layout_src()
    assert "static int[] tileBox(" in layout and "static int spanAt(" in layout
    assert "case 3:" in layout, "клиент должен знать про дубль поперёк линии"
    assert "DominoLayout.tileBox(" in domino_screen_src(), "экран рисует по раскладке сервера"


def test_panel_buttons_stay_below_the_player_list():
    """Кнопки прибиты к низу панели: раньше они налезали на строки игроков на «Авто»."""
    frame = panel_frame_src()
    assert "int by = py + ph - DominoLayout.BOTTOM_PAD - buttonsH;" in frame
    assert "whlie" not in frame + domino_layout_src()
    # панель обязана ужимать поле, а не вылезать за экран
    layout = domino_layout_src()
    assert "while (ph > height - 8 && cell > MIN_CELL)" in layout
    head = layout.split("while (ph > height - 8")[0]
    assert "int handH" in head and "int playersH" in head, (
        "высота панели считается после руки и списка игроков")


def test_player_rows_and_buttons_do_not_overlap():
    screen = domino_screen_src()
    # тело заканчивается на playersY + playersH, кнопки начинаются ниже
    assert "playersY = handY + handH + 4" in screen
    layout = domino_layout_src()
    assert "BUTTONS_GAP" in layout and "BOTTOM_PAD" in layout
    body = javasrc.method_body(layout, "static Fit fit(")
    assert "playersH" in body.split("int ph =")[0], "список игроков учтён до высоты панели"


def test_domino_layout_is_pure_and_testable_without_minecraft():
    """Раскладку стола можно посчитать без клиента: ни графики, ни состояния."""
    layout = domino_layout_src()
    for forbidden in ("net.minecraft", "com.mojang", "GuiGraphics", "RenderSystem",
                      "Minecraft", "this."):
        assert forbidden not in layout, f"раскладка не должна зависеть от {forbidden}"
    for signature in ("static Fit fit(", "static int[] tileBox(", "static int spanAt(",
                      "static int orientAt(", "static List<int[]> boardCells(",
                      "static List<int[]> handHits(", "static boolean canPlace("):
        assert signature in layout, f"нет чистой функции {signature}"


def tile_box(cell, joint_x, joint_y, span):
    """Повторяет DominoLayout.tileBox(): рамка кости по клетке стыка."""
    if span == 1:
        return joint_x - cell, joint_y, cell * 2, cell
    if span == -1:
        return joint_x, joint_y, cell * 2, cell
    if span == 2:
        return joint_x, joint_y - cell, cell, cell * 2
    if span == -2:
        return joint_x, joint_y, cell, cell * 2
    if span == 3:
        h = max(cell + cell // 2, 10)
        return joint_x + cell // 8, joint_y - (h - cell) // 2, max(cell - cell // 4, 8), h
    return joint_x, joint_y, cell, cell


def test_tile_boxes_sit_on_the_line_and_double_stands_across_it():
    cell = 20
    jx, jy = 100, 100
    for span in (1, -1):
        x, y, w, h = tile_box(cell, jx, jy, span)
        assert (w, h) == (cell * 2, cell), "кость 2:1 вдоль ряда занимает две клетки по горизонтали"
        assert y == jy, "кость лежит в ряду стыка"
        assert x == jx - cell if span == 1 else x == jx, "половина кости смотрит от стыка"
    for span in (2, -2):
        x, y, w, h = tile_box(cell, jx, jy, span)
        assert (w, h) == (cell, cell * 2), "на повороте ряда кость стоит вертикально"
        assert x == jx, "кость стоит в колонке стыка"
        assert y == jy - cell if span == 2 else y == jy, "половина кости смотрит от стыка"
    # клетка стыка обязана попадать в рамку обычной кости
    for span in (0, 1, -1, 2, -2):
        x, y, w, h = tile_box(cell, jx, jy, span)
        assert x <= jx and x + w >= jx + cell and y <= jy and y + h >= jy + cell, (
            f"рамка span={span} не накрывает клетку стыка")
    x, y, w, h = tile_box(cell, jx, jy, 3)
    assert h > w, "дубль лежит поперёк линии"
    assert x >= jx and x + w <= jx + cell, "дубль уже клетки: он не вылезает на соседние кости"
    assert y <= jy and y + h >= jy + cell, "дубль накрывает клетку стыка по вертикали"
    assert abs(x - jx) <= cell // 8, "дубль стоит на стыке, а не в стороне"
    assert abs((y + h // 2) - jy) <= cell // 2, "дубль центрирован по клетке стыка"
