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

# Переходный «забор»: текущее легаси предупреждается, а новые нарушения уже
# блокируются. По мере переноса состояния удалять элементы из этих baseline-set;
# после фазы 8 удалить сами наборы и сделать проверки безусловно строгими.
COLLECTION_TYPES = re.compile(
    r"\b(?:Map|Set|List|Collection|Queue|Deque|NavigableMap|NavigableSet|"
    r"SortedMap|SortedSet|BlockingQueue|ConcurrentMap|ConcurrentHashMap|"
    r"HashMap|LinkedHashMap|IdentityHashMap|WeakHashMap|TreeMap|HashSet|"
    r"LinkedHashSet|TreeSet|ArrayList|LinkedList|ArrayDeque|Vector|Stack)\b"
)
IMMUTABLE_COLLECTION_FACTORY = re.compile(
    r"^\s*(?:(?:java\.util\.)?(?:Map|Set|List)\s*\.\s*"
    r"(?:of|ofEntries|copyOf)|(?:java\.util\.)?Collections\s*\.\s*"
    r"(?:emptyMap|emptySet|emptyList|singleton(?:List|Map|Set)?|"
    r"unmodifiable(?:Collection|List|Set|Map)))\b"
)
PUBLIC_FIELD_DECLARATION = re.compile(
    r"^\s*public\s+(?P<modifiers>(?:(?:static|final|volatile|transient)\s+)*)"
    r"(?P<type>[A-Za-z_$][\w.$]*(?:\s*<[^;=]+?>)?(?:\s*\[\])*)"
    r"\s+(?P<declarators>[^;]+);"
)

# DTO и реестры, которым разрешено пересекать клиентско-серверную границу.
DTO_SOURCE_FILES = {"Panel.java", "Journal.java", "WorldState.java"}
FABRIC_REGISTRY_CLASSES = {
    "ModBlocks", "ModBlockEntities", "ModEntities", "ModItems", "ModSounds",
}
FABRIC_REGISTRY_IMPORTS = {f"ru.sovietcraft.{name}" for name in FABRIC_REGISTRY_CLASSES}


def _split_top_level_commas(text):
    """Разделяет список полей, не принимая запятые в generics/вызовах за разделители."""
    chunks = []
    start = 0
    angle = paren = bracket = brace = 0
    quote = None
    escaped = False
    for i, char in enumerate(text):
        if quote:
            if escaped:
                escaped = False
            elif char == "\\":
                escaped = True
            elif char == quote:
                quote = None
            continue
        if char in ('"', "'"):
            quote = char
        elif char == "<":
            angle += 1
        elif char == ">" and angle:
            angle -= 1
        elif char == "(":
            paren += 1
        elif char == ")" and paren:
            paren -= 1
        elif char == "[":
            bracket += 1
        elif char == "]" and bracket:
            bracket -= 1
        elif char == "{":
            brace += 1
        elif char == "}" and brace:
            brace -= 1
        elif char == "," and not (angle or paren or bracket or brace):
            chunks.append(text[start:i].strip())
            start = i + 1
    chunks.append(text[start:].strip())
    return chunks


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
        for m in re.finditer(r"(?:^/\*\*(?:.|\n)*?\*/\s*)?(?:^@[\w.$]+(?:\([^\n]*\))?\s*)*^public\s+(?:final\s+)?(?:class|record|enum|interface)\s+(\w+)",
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


def _private_static_mutable_collections():
    findings = set()
    for path, text in sources():
        rel = path.relative_to(javasrc.MAIN_PKG).as_posix()
        lines = javasrc.strip_comments(text).splitlines()
        i = 0
        while i < len(lines):
            if not re.match(r"^\s*private\s+static\b", lines[i]):
                i += 1
                continue

            statement = lines[i]
            while ";" not in statement and i + 1 < len(lines):
                # A method signature or a nested type is not a field: do not consume its body.
                head = statement.split("=", 1)[0]
                if "(" in head or "{" in head or "}" in head:
                    break
                i += 1
                statement += " " + lines[i].strip()
            if ";" not in statement:
                i += 1
                continue
            statement = statement.split(";", 1)[0]
            declarators = _split_top_level_commas(statement)
            if not declarators:
                i += 1
                continue

            first_head = declarators[0].split("=", 1)[0].strip()
            if "(" in first_head or not COLLECTION_TYPES.search(first_head):
                i += 1
                continue
            is_final = bool(re.search(r"\bfinal\b", first_head))
            for declarator in declarators:
                head, has_initializer, initializer = declarator.partition("=")
                match = re.search(r"([A-Za-z_$][\w$]*)\s*$", head.strip())
                if not match:
                    continue
                if (is_final and has_initializer
                        and IMMUTABLE_COLLECTION_FACTORY.match(initializer.strip())):
                    continue
                findings.add(f"{rel}:{match.group(1)}")
            i += 1
    return findings


def _public_mutable_fields():
    findings = set()
    for path, text in sources():
        rel = path.relative_to(javasrc.MAIN_PKG).as_posix()
        if path.name in DTO_SOURCE_FILES or path.stem in FABRIC_REGISTRY_CLASSES:
            continue
        code = javasrc.strip_comments(text)
        for line in code.splitlines():
            match = PUBLIC_FIELD_DECLARATION.match(line)
            if not match:
                continue
            field_type = match.group("type").replace(" ", "")
            modifiers = (match.group("modifiers") or "").split()
            is_collection = bool(COLLECTION_TYPES.search(field_type))
            is_array = "[" in field_type
            if "final" in modifiers and not (is_collection or is_array):
                continue
            declarators = match.group("declarators")
            if "(" in declarators.split("=", 1)[0]:
                continue
            for declarator in _split_top_level_commas(declarators):
                head = declarator.split("=", 1)[0].strip()
                name = re.match(r"([A-Za-z_$][\w$]*)", head)
                if name:
                    findings.add(f"{rel}:{name.group(1)}")
    return findings


def _is_allowed_client_import(imported):
    if imported.startswith(("ru.sovietcraft.client.", "ru.sovietcraft.ui.", "ru.sovietcraft.net.")):
        return True
    return imported in FABRIC_REGISTRY_IMPORTS


def _cross_layer_imports():
    findings = set()
    for path, text in sources():
        rel = path.relative_to(javasrc.MAIN_PKG).as_posix()
        in_client = rel.startswith("client/")
        code = javasrc.strip_comments(text)
        for match in re.finditer(r"^\s*import\s+(?:static\s+)?([^;]+);", code, re.M):
            imported = match.group(1).strip().removesuffix(".*")
            is_client_import = (imported == "ru.sovietcraft.client"
                                or imported.startswith("ru.sovietcraft.client."))
            if in_client:
                if imported.startswith("ru.sovietcraft.") and not _is_allowed_client_import(imported):
                    findings.add(f"{rel}:{imported}")
            elif is_client_import:
                findings.add(f"{rel}:{imported}")
    return findings


# ------------------------------------------------------- размеры классов и методов

# Классы-данные: их длина — это таблицы, дробление ничего не улучшает.
DATA_CLASSES = {"city/CityGeometry", "education/QuestionBank", "persistence/WorldState"}

# Долги по размеру, которые ещё не разобраны. Список только сокращается:
# как только класс уложился в бюджет, строку нужно удалить (тест это проверит).
OVERSIZED = {
    "education/Education": 1334,
    "city/CityBuilder": 786,
    "world/domino/DominoGame": 763,
}
CLASS_LINE_BUDGET = 300
METHOD_LINE_BUDGET = 40

METHOD_DECLARATION = re.compile(
    r"^[ \t]*(?:(?:public|protected|private|static|final|abstract|synchronized|native|strictfp|default)\s+)*"
    r"(?:<[^>]+>\s+)?[\w.$<>\[\], ?]+\s+(?P<name>\w+)\s*\([^;{}]*\)\s*(?:throws [\w., ]+)?\{",
    re.M,
)


def _class_key(path):
    return path.relative_to(javasrc.MAIN_PKG).with_suffix("").as_posix()


def _class_lengths():
    return {_class_key(path): len(text.splitlines()) for path, text in sources()}


def _method_lengths():
    """Длины методов по эвристике: от строки объявления до парной закрывающей скобки."""
    found = []
    for path, text in sources():
        code = javasrc.strip_comments(text)
        for match in METHOD_DECLARATION.finditer(code):
            start = code.count("\n", 0, match.start()) + 1
            depth, i = 0, code.index("{", match.start())
            while i < len(code):
                if code[i] == "{":
                    depth += 1
                elif code[i] == "}":
                    depth -= 1
                    if depth == 0:
                        break
                i += 1
            end = code.count("\n", 0, i) + 1
            found.append((_class_key(path), match.group("name"), end - start + 1))
    return found


def test_classes_fit_line_budget():
    """Класс — не свалка: 300 строк, кроме табличных данных и ещё не разобранных долгов."""
    lengths = _class_lengths()
    over = []
    for key, length in sorted(lengths.items()):
        if key in DATA_CLASSES:
            continue
        limit = OVERSIZED.get(key, CLASS_LINE_BUDGET)
        if length > limit:
            over.append(f"{key}.java: {length} строк (бюджет {limit})")
    assert not over, "классы толще бюджета:\n  " + "\n  ".join(over)
    stale = [f"{key}: {length} <= {OVERSIZED[key]}" for key, length in lengths.items()
             if key in OVERSIZED and length <= CLASS_LINE_BUDGET]
    assert not stale, "долг закрыт — уберите из OVERSIZED:\n  " + "\n  ".join(stale)


def test_methods_fit_line_budget():
    """Метод длиннее 40 строк — сигнал разрезать. Пока предупреждение, не запрет."""
    long_methods = [f"{key}.java:{name} — {length} строк"
                    for key, name, length in _method_lengths() if length > METHOD_LINE_BUDGET]
    if long_methods:
        print("  [warn] длинные методы (бюджет %d строк): %d" % (METHOD_LINE_BUDGET, len(long_methods)))
        for item in long_methods[:10]:
            print("         ", item)
        if len(long_methods) > 10:
            print("          … и ещё %d" % (len(long_methods) - 10))


def test_no_switch_over_string_commands():
    """Полезная нагрузка кнопок разбирается перечислением, а не switch по строке.

    Ключи контента (id преподавателя, тег места, название плаката) — это данные мира,
    их разбор живёт рядом с данными; а вот wire-команды от клиента проходят через
    ui/Command и обязаны превращаться в перечисление на границе.
    """
    offenders = []
    for path, text in sources():
        code = javasrc.strip_comments(text)
        for match in re.finditer(r"switch\s*\(\s*(\w+)\s*\)", code):
            name = match.group(1)
            if not re.fullmatch(r"(?:cmd|command|action|wire|payload|arg)", name):
                continue
            if re.search(rf"\bString\s+{re.escape(name)}\b", code):
                offenders.append(f"{_class_key(path)}.java: switch ({name})")
    assert not offenders, "switch по строковым командам:\n  " + "\n  ".join(offenders)


def test_no_private_static_mutable_collections():
    """Глобальных коллекций нет: состояние систем живёт в профилях и реестрах мира."""
    found = sorted(_private_static_mutable_collections())
    assert not found, "private static mutable collections:\n  " + "\n  ".join(found)


def test_no_public_mutable_fields_outside_dtos():
    """Публичные поля-мешки запрещены; исключение — только DTO и реестры Fabric."""
    found = sorted(_public_mutable_fields())
    assert not found, "public mutable fields outside DTOs:\n  " + "\n  ".join(found)


def test_no_client_server_cross_layer_imports():
    """Клиент зависит только от client/ui/net/Mod*; серверные классы клиенту недоступны."""
    found = sorted(_cross_layer_imports())
    assert not found, "client/server imports:\n  " + "\n  ".join(found)
