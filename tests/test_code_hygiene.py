"""
Гигиена исходников: то, что ловит IDE, но легко пропустить в ревью.

Здесь же зафиксированы API, которых нет в Minecraft 1.21.1 — именно на них
сборка уже падала (TextDisplay без setSeeThrough/setShadow, HALF у «короткой»
травы). Тест не даст вернуть их обратно.
"""

import re

import javasrc

JAVA_FILES = sorted(javasrc.JAVA_DIR.rglob("*.java"))

# API, которого нет в 1.21.1 (или которое устарело) — повторять не нужно
BANNED = [
    (r"\.setSeeThrough\s*\(", "у Display.TextDisplay в 1.21.1 нет setSeeThrough()"),
    (r"\.setShadow\s*\(", "у Display.TextDisplay в 1.21.1 нет setShadow()"),
    (r"TallGrassBlock\s*\.\s*HALF", "Blocks.TALL_GRASS — это DoublePlantBlock, а не TallGrassBlock"),
    (r"\.isSolid\s*\(\s*\)", "BlockStateBase.isSolid() устарел: используйте canOcclude()/isAir()"),
    (r"new\s+Integer\s*\(", "new Integer(...) устарел"),
    (r"new\s+Double\s*\(", "new Double(...) устарел"),
]

DEBUG = [
    (r"System\.out\.", "в моде логирование идёт через LOG, а не System.out"),
    (r"System\.err\.", "в моде логирование идёт через LOG, а не System.err"),
    (r"\.printStackTrace\s*\(", "используйте LOG.error(..., e)"),
    (r"\bTODO\b|\bFIXME\b|\bXXX\b", "незакрытая заметка TODO/FIXME в коде"),
]


def sources():
    for path in JAVA_FILES:
        yield path, path.read_text(encoding="utf-8")


def test_every_java_file_has_package_matching_path():
    for path, text in sources():
        rel = path.relative_to(javasrc.JAVA_DIR).as_posix()
        folder = rel.rsplit("/", 1)[0]
        expected = folder.replace("/", ".")
        m = re.search(r"^package\s+([\w.]+)\s*;", text, re.M)
        assert m, f"{rel}: нет объявления package"
        assert m.group(1) == expected, (
            f"{rel}: package {m.group(1)} не совпадает с путём ({expected})")


def test_public_class_name_matches_file_name():
    for path, text in sources():
        m = re.search(r"^public\s+(?:final\s+|abstract\s+)?(?:class|record|enum|interface)\s+(\w+)",
                      text, re.M)
        if not m:
            continue
        assert m.group(1) == path.stem, (
            f"{path.name}: публичный тип {m.group(1)} должен называться как файл")


def test_public_classes_are_documented():
    """У каждого публичного класса/записи/перечисления должна быть подсказка в /** */."""
    for path, text in sources():
        for m in re.finditer(r"(?:^/\*\*(?:.|\n)*?\*/\s*)?^public\s+(?:final\s+)?(?:class|record|enum|interface)\s+(\w+)",
                             text, re.M):
            head = m.group(0)
            assert head.lstrip().startswith("/**"), (
                f"{path.name}: у публичного типа {m.group(1)} нет javadoc-описания")


def test_no_unused_imports():
    for path, text in sources():
        body = "\n".join(line for line in text.split("\n") if not line.startswith("import "))
        for line in text.split("\n"):
            m = re.match(r"import\s+(?:static\s+)?([\w.]+);", line)
            if not m or m.group(1).endswith("*"):
                continue
            name = m.group(1).split(".")[-1]
            assert re.search(r"\b" + re.escape(name) + r"\b", body), (
                f"{path.name}: неиспользуемый импорт {m.group(1)}")


def test_no_unused_private_members():
    """Приватные методы и константы, на которые никто не ссылается, — мёртвый код."""
    texts = {path: javasrc.strip_comments(path.read_text(encoding="utf-8"))
             for path in JAVA_FILES}
    everything = "\n".join(texts.values())
    patterns = [
        (r"^\s*private\s+(?:static\s+)?(?:final\s+)?[\w<>\[\], .?]+\s+(\w+)\s*\(", "метод"),
        (r"^\s*private\s+static\s+final\s+[\w<>\[\], .?]+\s+(\w+)\s*=", "константа"),
        (r"^\s*private\s+final\s+[\w<>\[\], .?]+\s+(\w+)\s*[=;]", "поле"),
    ]
    problems = []
    for path, text in texts.items():
        for pattern, kind in patterns:
            for m in re.finditer(pattern, text, re.M):
                name = m.group(1)
                if len(re.findall(r"\b" + name + r"\b", everything)) <= 1:
                    problems.append(f"{path.name}: неиспользуемый приватный {kind} {name}")
    assert not problems, "\n".join(problems)


def test_banned_apis_are_not_used():
    problems = []
    for path, text in sources():
        code = javasrc.strip_comments(text)
        for pattern, why in BANNED:
            for m in re.finditer(pattern, code):
                line = code[:m.start()].count("\n") + 1
                problems.append(f"{path.name}:{line}: {m.group(0).strip()} — {why}")
    assert not problems, "\n".join(problems)


def test_no_debug_output_left():
    problems = []
    for path, text in sources():
        code = javasrc.strip_comments(text)
        for pattern, why in DEBUG:
            for m in re.finditer(pattern, code):
                line = code[:m.start()].count("\n") + 1
                problems.append(f"{path.name}:{line}: {m.group(0)} — {why}")
    assert not problems, "\n".join(problems)


def test_sources_use_spaces_and_no_bom():
    for path, text in sources():
        assert not text.startswith("\ufeff"), f"{path.name}: BOM в начале файла"
        assert "\t" not in text, f"{path.name}: табуляция вместо пробелов"
        assert text.endswith("\n"), f"{path.name}: нет перевода строки в конце"
        assert "\r" not in text, f"{path.name}: CRLF вместо LF"


def test_translatable_keys_exist_in_lang():
    """Если в коде появится Component.translatable("…"), ключ должен быть в локалях."""
    import json
    langs = {}
    for code in ("ru_ru", "en_us"):
        langs[code] = json.loads((javasrc.ASSETS / "lang" / f"{code}.json").read_text(encoding="utf-8"))
    for path, text in sources():
        for m in re.finditer(r'translatable\(\s*"([^"]+)"', text):
            key = m.group(1)
            for code, table in langs.items():
                assert key in table, f"{path.name}: нет перевода {key} в {code}.json"


def test_registrations_are_initialised():
    """Все модули регистрации должны вызываться из SovietCraft.onInitialize()."""
    init = javasrc.method_body(javasrc.read_java("SovietCraft"), "public void onInitialize(")
    for module in ("ModBlocks", "ModBlockEntities", "ModSounds", "ModItems", "ModEntities"):
        assert f"{module}.init()" in init or f"{module}.registerAttributes()" in init, (
            f"{module} не инициализируется в SovietCraft.onInitialize()")
