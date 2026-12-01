"""
Мини-разбор Java-исходников мода без JDK и без Minecraft на classpath.

Мод собирается только с Minecraft 1.21.1 (нужен Gradle + интернет), а тесты должны
запускаться везде, где есть python3 — поэтому тесты читают исходники как текст и
извлекают из них константы, методы и вызовы. Так проверяются настоящие значения из
кода, а не копии, которые расходятся с ним при первой же правке.
"""

import pathlib
import re

ROOT = pathlib.Path(__file__).resolve().parent.parent
JAVA_DIR = ROOT / "src/main/java"
MAIN_PKG = JAVA_DIR / "ru/sovietcraft"
RES_DIR = ROOT / "src/main/resources"
ASSETS = RES_DIR / "assets/sovietcraft"
DATA = RES_DIR / "data/sovietcraft"


# --------------------------------------------------------------- чтение файлов

def java_path(name):
    """Путь к java-файлу по имени класса: 'CityBuild' или 'blocks/BenchBlock'."""
    return MAIN_PKG / (name if name.endswith(".java") else name + ".java")


def read_java(name):
    path = java_path(name)
    if not path.exists():
        raise FileNotFoundError(f"нет файла {path}")
    return path.read_text(encoding="utf-8")


def read_java_family(name):
    """Файл класса и его соседи-домены: 'education/Education' → Education, EducationPanels, …

    Модуль режется на несколько классов по владельцам, и тесты контракта читают
    семейство целиком, чтобы поиск метода/текста не зависел от адреса переноса.
    """
    folder, _, base = name.rpartition("/")
    directory = MAIN_PKG / folder if folder else MAIN_PKG
    files = sorted(directory.glob(f"{base}*.java"), key=lambda f: (f.stem != base, f.stem))
    if not files:
        raise FileNotFoundError(f"нет файлов {directory}/{base}*.java")
    return "\n".join(f.read_text(encoding="utf-8") for f in files)


def strip_comments(text):
    """Убирает // и /* */ комментарии, не трогая строковые литералы."""
    out = []
    i, n = 0, len(text)
    while i < n:
        ch = text[i]
        nxt = text[i + 1] if i + 1 < n else ""
        if ch == '"' or ch == "'":
            quote = ch
            out.append(ch)
            i += 1
            while i < n:
                c = text[i]
                if c == "\\" and i + 1 < n:
                    out.append(text[i:i + 2])
                    i += 2
                    continue
                out.append(c)
                i += 1
                if c == quote:
                    break
        elif ch == "/" and nxt == "/":
            while i < n and text[i] != "\n":
                i += 1
        elif ch == "/" and nxt == "*":
            i += 2
            while i < n and not (text[i] == "*" and i + 1 < n and text[i + 1] == "/"):
                i += 1
            i += 2
        else:
            out.append(ch)
            i += 1
    return "".join(out)


# ------------------------------------------------------------------- константы

_INT_DECL = re.compile(
    r"\b(?:static\s+)?(?:final\s+)?(?:static\s+)?int\s+([A-Za-z_]\w*(?:\s*=\s*[^;,]+)?(?:\s*,\s*[A-Za-z_]\w*(?:\s*=\s*[^;,]+)?)*)\s*;")


def int_constants(text, extra=None):
    """
    Словарь целочисленных констант класса: `static final int A = 3, B, C = A * 2;`
    Значения считаются в порядке объявления, поддерживаются + - * / % и скобки.
    """
    env = dict(extra or {})
    clean = strip_comments(text)
    for m in _INT_DECL.finditer(clean):
        for part in m.group(1).split(","):
            part = part.strip()
            if "=" not in part:
                continue
            name, expr = part.split("=", 1)
            name = name.strip()
            try:
                env[name] = eval_int(expr.strip(), env)
            except ValueError:
                continue
    return env


def eval_int(expr, env):
    """Безопасно вычисляет целочисленное выражение с именами из env."""
    safe = {k: v for k, v in env.items() if isinstance(v, int)}
    py = expr.replace("Math.min", "min").replace("Math.max", "max")
    py = re.sub(r"(?<![\w.])(\d+)[lL]\b", r"\1", py)
    try:
        return int(eval(py, {"__builtins__": {}}, dict(safe)))  # noqa: S307 — только арифметика
    except Exception as exc:  # noqa: BLE001
        raise ValueError(f"не числовое выражение: {expr!r}") from exc


def int_array(text, name):
    """Двумерный или одномерный int-массив по имени поля: {{1,2},{3,4}} / {1,2,3}."""
    clean = strip_comments(text)
    m = re.search(r"\b" + re.escape(name) + r"\s*=\s*\{", clean)
    if not m:
        raise AssertionError(f"не нашёл массив {name}")
    start = clean.index("{", m.start())
    depth, i = 0, start
    while i < len(clean):
        if clean[i] == "{":
            depth += 1
        elif clean[i] == "}":
            depth -= 1
            if depth == 0:
                body = clean[start:i + 1]
                break
        i += 1
    else:
        raise AssertionError(f"не закрыт массив {name}")
    rows = re.findall(r"\{([^{}]*)\}", body)
    flat = [int(v) for v in re.findall(r"-?\d+", body)] if not rows else None
    if rows:
        return [[int(v) for v in re.findall(r"-?\d+", row)] for row in rows]
    return flat


# ---------------------------------------------------------------------- методы

def method_body(text, signature, clean=True):
    """
    Тело метода по фрагменту сигнатуры: method_body(src, "static BlockState surface(").
    Возвращает текст между внешними { } (без самих скобок).
    """
    src = strip_comments(text) if clean else text
    at = src.find(signature)
    if at < 0:
        raise AssertionError(f"не нашёл метод: {signature}")
    start = src.index("{", at)
    depth, i = 0, start
    while i < len(src):
        if src[i] == "{":
            depth += 1
        elif src[i] == "}":
            depth -= 1
            if depth == 0:
                return src[start + 1:i]
        i += 1
    raise AssertionError(f"не закрыт метод: {signature}")


def string_literals(chunk):
    """Все строковые литералы куска кода, в порядке появления."""
    return [m.group(1) for m in re.finditer(r'"((?:[^"\\]|\\.)*)"', chunk)]


def named_calls(chunk, names):
    """
    Вызовы вида `name(args)` для перечисленных имён: [(name, "a, b, c")].
    Скобки внутри аргументов (например `Blocks.STONE.defaultBlockState()`) учтены.
    """
    out = []
    clean = strip_comments(chunk)
    for name in names:
        for m in re.finditer(r"\b" + re.escape(name) + r"\s*\(", clean):
            open_at = clean.index("(", m.start())
            depth = 0
            for i in range(open_at, len(clean)):
                if clean[i] == "(":
                    depth += 1
                elif clean[i] == ")":
                    depth -= 1
                    if depth == 0:
                        out.append((name, clean[open_at + 1:i]))
                        break
    return out


def int_args(args):
    """Целые числа из строки аргументов вызова (минус может отделяться пробелом)."""
    return [int(v.replace(" ", "")) for v in re.findall(r"-?\s*\d+", args)]


def offsets(args):
    """
    Смещения относительно `cx`/`cz` в аргументах вызова: offsets("ow, cx - 7, g + 1, cz + 3")
    → {"x": [-7], "z": [3]}. Понимает `cx`, `cx - 7`, `cx + 10`.
    """
    found = {"x": [], "z": []}
    for axis, name in (("x", "cx"), ("z", "cz")):
        for m in re.finditer(r"\b" + name + r"\b(?:\s*([-+])\s*(\d+))?", args):
            value = 0 if m.group(2) is None else int(m.group(2))
            if m.group(1) == "-":
                value = -value
            found[axis].append(value)
    return found


def block_names(text):
    """Имена ванильных блоков, на которые ссылается файл: Blocks.NAME → NAME."""
    return set(re.findall(r"Blocks\.([A-Z][A-Z0-9_]*)", strip_comments(text)))


def registered_names(text):
    """Имена из register("name"), block("name"), registerSeat() и т. п."""
    return re.findall(r'\b(?:register|block|item)\(\s*"([a-z0-9_]+)"', strip_comments(text))


def json_dump(obj):
    import json
    return json.dumps(obj, ensure_ascii=False, indent=2, sort_keys=True)


# ------------------------------------------------------------- структуры мода

def palette_constants(text):
    """Имена констант палитры: `private static final BlockState NAME = s(Blocks...);`"""
    return re.findall(r"\bBlockState\s+([A-Z][A-Z0-9_]*)\s*=", strip_comments(text))


def parse_insts(text):
    """
    Общественные здания из `new Inst("label", bx, bz, w, d, floors, h, wall, ...)`.
    Возвращает список словарей (не SimpleNamespace — так проще печатать в отчётах).
    """
    clean = strip_comments(text)
    out = []
    for m in re.finditer(r"new Inst\(", clean):
        open_at = clean.index("(", m.start())
        close_at = open_at
        depth = 0
        for i in range(open_at, len(clean)):
            if clean[i] == "(":
                depth += 1
            elif clean[i] == ")":
                depth -= 1
                if depth == 0:
                    close_at = i
                    break
        args = [a.strip() for a in clean[open_at + 1:close_at].split(",")]
        if len(args) < 7:
            continue
        out.append({
            "label": args[0].strip('"'),
            "bx": int(args[1]),
            "bz": int(args[2]),
            "w": int(args[3]),
            "d": int(args[4]),
            "floors": int(args[5]),
            "h": int(args[6]),
        })
    if not out:
        raise AssertionError("не нашёл ни одного new Inst(...)")
    return out


def parse_house_sites(text):
    """Хрущёвки из CityGeometry.KHRUSH, представленные immutable HouseSite records."""
    clean = strip_comments(text)
    m = re.search(r"\bKHRUSH\s*=\s*List\.of\((.*?)\)\s*;", clean, re.S)
    if not m:
        raise AssertionError("не нашёл список KHRUSH в CityGeometry")
    sites = [(int(x), int(z)) for x, z in re.findall(
        r"new HouseSite\(\s*(-?\d+)\s*,\s*(-?\d+)\s*\)", m.group(1))]
    if not sites:
        raise AssertionError("не нашёл HouseSite(...) в CityGeometry.KHRUSH")
    return [list(site) for site in sites]


def parse_yard_placements(text):
    """
    Тестовые координаты площадок из `yardPlacementsForTest()`:
    [{"name": "dome", "x": -33, "z": 27, "w": 5, "d": 5}, ...]
    """
    clean = strip_comments(text)
    body = method_body(clean, "yardPlacementsForTest()", clean=False)
    out = []
    for m in re.finditer(r'new YardPlacement\("([^"]+)",\s*(-?\d+),\s*(-?\d+),\s*(\d+),\s*(\d+)\)', body):
        out.append({
            "name": m.group(1),
            "x": int(m.group(2)),
            "z": int(m.group(3)),
            "w": int(m.group(4)),
            "d": int(m.group(5)),
        })
    if not out:
        raise AssertionError("не нашёл new YardPlacement(...) в yardPlacementsForTest()")
    return out


def parse_town_house_placements(text):
    """Координаты домов посёлка из `townHousePlacementsForTest(cx, cz)`."""
    clean = strip_comments(text)
    body = method_body(clean, "townHousePlacementsForTest(", clean=False)
    out = []
    for m in re.finditer(r'new YardPlacement\("([^"]+)",\s*cx\s*([-+])\s*(\d+),\s*cz\s*([-+])\s*(\d+),\s*(\d+),\s*(\d+)\)', body):
        sx = 1 if m.group(2) == "+" else -1
        sz = 1 if m.group(4) == "+" else -1
        out.append({
            "name": m.group(1),
            "x": sx * int(m.group(3)),
            "z": sz * int(m.group(5)),
            "w": int(m.group(6)),
            "d": int(m.group(7)),
        })
    if not out:
        raise AssertionError("не нашёл new YardPlacement(...) в townHousePlacementsForTest()")
    return out


_ALL_JAVA = None


def all_java_text():
    """Текст всех java-файлов проекта без комментариев (для проверок связности)."""
    global _ALL_JAVA
    if _ALL_JAVA is None:
        _ALL_JAVA = "\n".join(strip_comments(p.read_text(encoding="utf-8"))
                              for p in sorted(JAVA_DIR.rglob("*.java")))
    return _ALL_JAVA
