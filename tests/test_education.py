"""
Экзамены: банк вопросов и уроков (`education/QuestionBank.java`) и конспекты (`education/LessonNotes.java`).

В игре обещано, что «все ответы можно найти в конспекте этапа» — игрок читает
конспект, затем отвечает. Поэтому тесты проверяют не только структуру данных
(4 разных варианта, без повторов), но и сверяют факты из вопросов с конспектом
и с константами геймплея (цены, стаж, число вопросов).
"""

import re

import javasrc

def enum_values(enum_name):
    """Имена констант перечисления из education/<Enum>.java (порядок объявления)."""
    body = javasrc.method_body(javasrc.read_java("education/" + enum_name), "enum " + enum_name)
    return re.findall(r"([A-Z][A-Z0-9_]+)\s*\(", body)


# UNI_2 — не свой конспект, а выбор факультета: вопросы берутся из MINING/AGRO/BUILD
STAGES = [s for s in enum_values("Stage") if s != "UNI_2"]
FACULTIES = enum_values("Faculty")
POSTGRAD = enum_values("Postgrad")

Q_PATTERN = re.compile(
    r'new Q\("((?:[^"\\]|\\.)*)",\s*"((?:[^"\\]|\\.)*)",\s*"((?:[^"\\]|\\.)*)",'
    r'\s*"((?:[^"\\]|\\.)*)",\s*"((?:[^"\\]|\\.)*)"\)')


def split_cases(body, labels_stream):
    """
    Делит тело switch по меткам `case X ->`. Возвращает [(label, text)] в порядке
    появления; на каждый следующий case текст обрывается.
    """
    text = re.sub(r"\s+", " ", body)
    marks = []
    for label in labels_stream:
        for m in re.finditer(r"\bcase " + re.escape(label) + r"\b", text):
            marks.append((m.start(), label))
    marks.sort()
    out = []
    for idx, (pos, label) in enumerate(marks):
        end = marks[idx + 1][0] if idx + 1 < len(marks) else len(text)
        out.append((label, text[pos:end]))
    return out


def questions(chunk):
    return [{"text": m.group(1), "right": m.group(2),
             "options": [m.group(2), m.group(3), m.group(4), m.group(5)]}
            for m in Q_PATTERN.finditer(chunk)]


def lessons(chunk):
    """Строки конспекта: все литералы, кроме тех, что внутри new Q(...)."""
    without_q = Q_PATTERN.sub("", chunk)
    return [line for line in javasrc.string_literals(without_q) if line.strip()]


class Exams:
    """Разобранный QuestionBank.java: пулы вопросов и конспекты по группам."""

    def __init__(self):
        self.text = javasrc.read_java("education/QuestionBank")
        notes = javasrc.read_java("education/LessonNotes")
        lesson_model = javasrc.strip_comments(javasrc.read_java("education/Lesson"))
        assert "public record Lesson(" in lesson_model
        stage_pool = javasrc.method_body(self.text, "static List<Q> pool(Stage s")
        stage_lesson = javasrc.method_body(notes, "static List<String> lesson(Stage s")
        post_pool = javasrc.method_body(self.text, "static List<Q> pool(Postgrad pg")
        post_lesson = javasrc.method_body(notes, "static List<String> lesson(Postgrad pg")
        course = javasrc.method_body(self.text, "static List<Q> coursePool(")

        stream = enum_values("Stage") + FACULTIES
        self.pools = {}
        self.lessons = {}
        for label, chunk in split_cases(stage_pool, stream):
            if label == "UNI_2":
                continue  # пусто: вопросы выбираются внутри switch по факультету
            self.pools[label] = questions(chunk)
        for label, chunk in split_cases(stage_lesson, stream):
            if label == "UNI_2":
                continue
            self.lessons[label] = lessons(chunk)
        for label, chunk in split_cases(post_pool, POSTGRAD):
            self.pools[label] = questions(chunk)
        for label, chunk in split_cases(post_lesson, POSTGRAD):
            self.lessons[label] = lessons(chunk)
        self.pools["COURSE"] = questions(course)

    def by_text(self, question_text):
        for group, pool in self.pools.items():
            for q in pool:
                if q["text"] == question_text:
                    return group, q
        raise AssertionError(f"нет вопроса {question_text!r}")

    def answer_number(self, question_text):
        _, q = self.by_text(question_text)
        nums = re.findall(r"-?\d+", q["right"])
        assert nums, f"в ответе на {question_text!r} нет числа: {q['right']!r}"
        return int(nums[0])


_EXAMS = None


def exams():
    global _EXAMS
    if _EXAMS is None:
        _EXAMS = Exams()
    return _EXAMS


def norm(text):
    text = text.lower().replace("ё", "е").replace("−", "-").replace("–", "-")
    return re.sub(r"\s+", " ", text)


# ------------------------------------------------------------------ структура

def test_every_stage_and_faculty_has_pool_and_lesson():
    e = exams()
    for label in STAGES + FACULTIES + POSTGRAD:
        assert e.pools.get(label), f"пустой банк вопросов для {label}"
        assert e.lessons.get(label), f"пустой конспект для {label}"
    assert e.pools.get("COURSE"), "пустой банк вопросов платных курсов"


def test_exam_pools_have_enough_questions():
    """
    Экзамен берёт первые QUESTIONS вопросов из пула: если их меньше, вопросы
    в интерфейсе закончатся раньше, а порог PASS_MARK станет недостижим.
    """
    education = javasrc.read_java_family("education/Education")
    consts = javasrc.int_constants(education)
    need, pass_mark = consts["QUESTIONS"], consts["PASS_MARK"]
    course_need = consts["COURSE_QUESTIONS"]
    assert 0 < pass_mark <= need, f"PASS_MARK={pass_mark} при QUESTIONS={need}"
    for label, pool in exams().pools.items():
        required = course_need if label == "COURSE" else need
        assert len(pool) >= required, (
            f"{label}: в пуле {len(pool)} вопросов, а экзамен спрашивает {required}")


def test_every_question_has_four_distinct_options():
    """
    Опции показываются кнопками, а верный ответ ищется через opts.indexOf(right):
    одинаковые варианты дали бы две равные кнопки и «неверный» верный ответ.
    """
    for group, pool in exams().pools.items():
        for q in pool:
            assert len(q["options"]) == 4, f"{group}: у вопроса {q['text']!r} не 4 варианта"
            assert all(o.strip() for o in q["options"]), f"{group}: пустой вариант в {q['text']!r}"
            assert len(set(q["options"])) == 4, (
                f"{group}: в вопросе {q['text']!r} повторяются варианты {q['options']}")


def test_questions_are_well_formed():
    for group, pool in exams().pools.items():
        seen = set()
        for q in pool:
            assert q["text"].strip().endswith("?"), f"{group}: не вопрос: {q['text']!r}"
            assert q["right"].strip(), f"{group}: у {q['text']!r} пустой верный ответ"
            assert q["text"] not in seen, f"{group}: дублирующийся вопрос {q['text']!r}"
            seen.add(q["text"])


def test_lessons_are_readable():
    for group, lines in exams().lessons.items():
        assert len(lines) >= 5, f"{group}: слишком короткий конспект ({len(lines)} строк)"
        for line in lines:
            assert line.strip(), f"{group}: пустая строка конспекта"
            assert len(line) <= 200, f"{group}: строка конспекта длиннее 200 символов"


# --------------------------------------------------- конспект ↔ вопросы

def test_exam_answers_are_present_in_lesson():
    """
    Обещание игры: ответ на каждый вопрос есть в конспекте этапа.
    Проверяем объективную часть — все числа из верного ответа должны быть в тексте.
    """
    e = exams()
    problems = []
    for group, pool in e.pools.items():
        if group == "COURSE":
            continue  # у курсов конспекта нет, там вопросы «на общие знания»
        lesson = norm(" ".join(e.lessons.get(group, [])))
        for q in pool:
            for number in re.findall(r"\d+", q["right"]):
                if number not in lesson:
                    problems.append(f"{group}: ответ {q['right']!r} на вопрос "
                                    f"{q['text']!r} — числа {number} нет в конспекте")
    assert not problems, "\n".join(problems)


def test_lesson_facts_match_game_constants():
    """Числа, названные в конспекте, должны совпадать с константами геймплея."""
    e = exams()
    lesson = norm(" ".join(e.lessons["SCHOOL_1"] + e.lessons["UNI_1"]))
    currency = javasrc.int_constants(javasrc.read_java("economy/Talons"))
    economy = javasrc.int_constants(javasrc.read_java("economy/Economy"))
    housing = javasrc.int_constants(javasrc.read_java("Housing"))

    assert f"талон на еду в магазине стоит {currency['TALON_PRICE']} рубля" in lesson
    assert f"паек выдается раз в сутки: {economy['DAILY_TALONS']} талонов" in lesson
    assert f"стоит {economy['DEFICIT_MIN']}-{economy['DEFICIT_MAX']} талонов" in lesson
    assert f"квартплата: {housing['RENT_SOLO']} р." in lesson
    assert f"{housing['RENT_COMMUNAL']} р. с каждого в коммуналке" in lesson
    assert f"после {housing['PENSION_DAYS']} суток" in norm(" ".join(e.lessons["SCHOOL_3"]))


def test_exam_answers_match_code_constants():
    """Ответы про цены и лимиты должны совпадать с константами классов."""
    e = exams()
    jobs = javasrc.int_constants(javasrc.read_java("work/Jobs"))
    farcovshik = javasrc.int_constants(javasrc.read_java("Farcovshik"))
    education = javasrc.int_constants(javasrc.read_java_family("education/Education"))
    currency = javasrc.int_constants(javasrc.read_java("economy/Talons"))
    economy = javasrc.int_constants(javasrc.read_java("economy/Economy"))

    assert e.answer_number("Сколько стоит пропуск в Незер у фарцовщика?") == farcovshik["PASS_COST"]
    assert e.answer_number("Сколько суток стажа нужно для очередного разряда?") == jobs["DAYS_PER_RANK"]
    assert e.answer_number("Максимальный разряд?") == jobs["MAX_RANK"]
    assert e.answer_number("Сколько рублей стоит талон в магазине?") == currency["TALON_PRICE"]
    assert e.answer_number("Сколько талонов выдают в паёк за сутки?") == economy["DAILY_TALONS"]
    assert e.answer_number("Сколько вопросов в экзамене на степень?") == education["QUESTIONS"]
    assert e.answer_number("Сколько нужно верных ответов?") == education["PASS_MARK"]
    assert e.answer_number("Сколько вопросов на курсах?") == education["COURSE_QUESTIONS"]
    assert e.answer_number("Сколько стоит курсы повышения квалификации?") == education["COURSE_FEE"]


def test_postgrad_prices_match_constants():
    """Поступление в аспирантуру/докторантуру стоит столько, сколько в POSTGRAD_FEE."""
    e = exams()
    education = javasrc.int_constants(javasrc.read_java_family("education/Education"))
    array = re.search(r"POSTGRAD_FEE\s*=\s*\{([^}]*)\}",
                      javasrc.strip_comments(javasrc.read_java_family("education/Education")))
    fees = [int(v) for v in re.findall(r"\d+", array.group(1))]
    assert len(fees) == len(POSTGRAD), "POSTGRAD_FEE и Postgrad разошлись по длине"

    assert e.answer_number("Сколько стоит поступление в аспирантуру?") == fees[0]
    assert e.answer_number("Сколько стоит поступление в докторантуру?") == fees[1]
    assert e.answer_number("Сколько стоит поступление в докторантуру доктора?") == fees[2]
    assert education["COURSE_FEE"] > 0


def test_aspirant_exam_rules_described_in_lesson():
    """Конспект аспирантуры обязан называть те же число вопросов и проходной балл."""
    e = exams()
    education = javasrc.int_constants(javasrc.read_java_family("education/Education"))
    lesson = norm(" ".join(e.lessons["ASPIRANT"]))
    assert f"экзамен: {education['QUESTIONS']} вопросов" in lesson
    assert f"нужно {education['PASS_MARK']} верных" in lesson


def test_diploma_topics_match_faculties():
    """У каждого факультета есть дипломный конспект про его же специальность."""
    e = exams()
    for faculty, title in (("MINING", "горное дело"), ("AGRO", "агрономия"), ("BUILD", "строительство")):
        lesson = norm(" ".join(e.lessons[faculty]))
        assert f"диплом: {title}" in lesson, (
            f"в конспекте {faculty} нет строки «Диплом: {title}»")


# ------------------------------------------------- реформа: реестр уроков

LESSON_BLOCK = None


def _balanced(text, start):
    depth = 0
    for i in range(start, len(text)):
        if text[i] == "(":
            depth += 1
        elif text[i] == ")":
            depth -= 1
            if depth == 0:
                return start, i
    raise AssertionError("не закрыт блок")


def lesson_blocks():
    """Тело List.of(...) поля LESSONS — последовательность new Lesson(...)."""
    global LESSON_BLOCK
    if LESSON_BLOCK is None:
        text = javasrc.strip_comments(javasrc.read_java("education/QuestionBank"))
        at = text.index("static final List<Lesson> LESSONS")
        start = text.index("(", at)
        _, end = _balanced(text, start)
        body = text[start + 1:end]
        out = []
        i = 0
        for m in re.finditer(r"new Lesson\(", body):
            s, e = _balanced(body, body.index("(", m.start()))
            out.append(body[s + 1:e])
        LESSON_BLOCK = out
    return LESSON_BLOCK


def split_top(chunk):
    """Делит верхние аргументы вызова по запятым (вне строк и вложенных скобок)."""
    args, depth, cur, i = [], 0, "", 0
    instr = False
    while i < len(chunk):
        ch = chunk[i]
        if instr:
            cur += ch
            if ch == "\\":
                cur += chunk[i + 1]
                i += 2
                continue
            if ch == '"':
                instr = False
            i += 1
            continue
        if ch == '"':
            instr = True
            cur += ch
            i += 1
            continue
        if ch == "(":
            depth += 1
        elif ch == ")":
            depth -= 1
        if ch == "," and depth == 0:
            args.append(cur)
            cur, i = "", i + 1
            continue
        cur += ch
        i += 1
    args.append(cur)
    return args


def scalar(arg):
    m = re.match(r'\s*"((?:[^"\\]|\\.)*)"\s*$', arg)
    if m:
        return m.group(1)
    m = re.match(r"\s*(\d+)\s*$", arg)
    return int(m.group(1)) if m else arg.strip()


def parse_lessons():
    out = []
    for chunk in lesson_blocks():
        args = split_top(chunk)
        assert len(args) == 6, f"Lesson с {len(args)} аргументами: {args[:1]}"
        lesson_id, title, teacher = scalar(args[0]), scalar(args[1]), scalar(args[2])
        number = scalar(args[3])
        note = [x for x in javasrc.string_literals(args[4]) if x.strip()]
        qs = questions(args[5])
        out.append({"id": lesson_id, "title": title, "teacher": teacher,
                    "number": number, "note": note, "questions": qs})
    return out


_LESSONS = None


def reform_lessons():
    global _LESSONS
    if _LESSONS is None:
        _LESSONS = parse_lessons()
    return _LESSONS


def test_lesson_registry_counts():
    ls = reform_lessons()
    school = [l for l in ls if l["id"].startswith("sch")]
    core = [l for l in ls if l["id"].startswith("uni-core-")]
    profile = [l for l in ls if re.match(r"uni-(min|agro|build)-", l["id"])]
    assert len(school) == 16, f"школьных уроков: {len(school)}"
    assert len(core) == 4, f"общих дисциплин: {len(core)}"
    assert len(profile) == 24, f"профильных уроков: {len(profile)}"
    assert len(ls) == 44
    # учебных мест: школа 16 + университет 3 этажа × (4 общих + 8 профильных)
    assert 16 + 3 * (4 + 8) == 52
    for prefix in ("uni-min-", "uni-agro-", "uni-build-"):
        assert len([l for l in profile if l["id"].startswith(prefix)]) == 8


def test_lesson_ids_unique_and_short():
    for l in reform_lessons():
        assert re.fullmatch(r"[a-z0-9-]+", l["id"]), l["id"]
        assert len(l["id"]) <= 32
    ids = [l["id"] for l in reform_lessons()]
    titles = [l["title"] for l in reform_lessons()]
    assert len(set(ids)) == len(ids), "повторяющиеся id уроков"
    assert len(set(titles)) == len(titles), "повторяющиеся названия уроков"


def test_every_teacher_has_two_or_four_lessons():
    for teacher in ["sch101", "sch102", "sch103", "sch104", "sch201", "sch202",
                    "uni102", "uni103", "uni202", "uni203", "uni302", "uni303"]:
        n = len([l for l in reform_lessons() if l["teacher"] == teacher])
        got = n
        assert got in (2, 4), f"{teacher}: {got} уроков"
    # у трёх кабинетов «общие науки» — четыре общих урока у каждого
    core = [l for l in reform_lessons() if l["teacher"] == "uni-core"]
    assert len(core) == 4


def test_lesson_notes_are_readable():
    for l in reform_lessons():
        assert 3 <= len(l["note"]) <= 5, f"{l['id']}: {len(l['note'])} строк конспекта"
        for line in l["note"]:
            assert line.strip(), f"{l['id']}: пустая строка конспекта"
            assert len(line) <= 200, f"{l['id']}: строка длиннее 200 символов"


def test_lesson_questions_are_well_formed():
    for l in reform_lessons():
        assert len(l["questions"]) >= 4, f"{l['id']}: пул меньше 4 вопросов"
        seen = set()
        for q in l["questions"]:
            assert q["text"].strip().endswith("?"), f"{l['id']}: не вопрос: {q['text']!r}"
            assert len(q["options"]) == 4
            assert len(set(q["options"])) == 4, f"{l['id']}: повтор вариантов в {q['text']!r}"
            assert q["text"] not in seen, f"{l['id']}: дубль вопроса {q['text']!r}"
            seen.add(q["text"])


def test_lesson_answers_are_present_in_note():
    problems = []
    for l in reform_lessons():
        note = norm(" ".join(l["note"]))
        for q in l["questions"]:
            for number in re.findall(r"\d+", q["right"]):
                if number not in note:
                    problems.append(f"{l['id']}: ответа {q['right']!r} (вопрос {q['text']!r}) нет в конспекте")
    assert not problems, "\n".join(problems)


def test_lesson_constants_match_spec():
    consts = javasrc.int_constants(javasrc.read_java_family("education/Education"))
    assert consts["LESSON_QUESTIONS"] == 2
    assert consts["LESSON_RETRY_FEE_SCHOOL"] == 2
    assert consts["LESSON_RETRY_FEE_UNI"] == 5
    assert consts["GENERAL_REWARD"] == 15
    assert consts["GENERAL_RATING"] == 5
    edu = javasrc.strip_comments(javasrc.read_java_family("education/Education"))
    assert "LESSON_RETRY_MS = 60_000" in edu


def test_lesson_teachers_have_rooms_in_city_geometry():
    rooms_text = javasrc.strip_comments(javasrc.read_java("city/CityGeometry"))
    _, end = _balanced(rooms_text, rooms_text.index("(", rooms_text.index("static final List<Room> ROOMS")))
    rooms = rooms_text[:end]
    found = re.findall(r'new Room\("([^"]+)"', rooms)
    teachers = {l["teacher"] for l in reform_lessons()}
    for t in (teachers - {"uni-core"}):
        assert t in found, f"у {t} нет кабинета в CityGeometry.ROOMS"
    # у трёх кабинетов общих наук должны быть комнаты
    for t in ("uni101", "uni201", "uni301"):
        assert t in found
    assert len(found) == len(set(found)), "кабинет привязан к двум преподавателям"


def test_lesson_migration_v8_exists():
    migration = javasrc.read_java("persistence/V7ToV8")
    profile_career = javasrc.read_java("player/Career")
    assert "lessons" in profile_career and "attempts" in profile_career
    assert "schoolStageLessons" in migration and "facultyLessons" in migration
    assert "v7 → v8" in migration
    assert "lessonsMissing()" in migration and "normalizeAfterLoad()" in migration
    migrations = javasrc.read_java("persistence/Migrations")
    assert "CURRENT_VERSION = 8" in migrations
    world = javasrc.read_java("core/SovietWorld")
    assert "state.version(Migrations.CURRENT_VERSION)" in world


def test_lesson_rooms_are_consistent():
    text = javasrc.strip_comments(javasrc.read_java("city/CityGeometry"))
    start = text.index("static final List<Room> ROOMS")
    _, end = _balanced(text, text.index("(", start))
    rooms = re.findall(
        r'new Room\("([^"]+)",\s*(SCHOOL|UNIVERSITY),\s*(\d+),\s*(\d+),\s*(\d+),\s*(\d+),\s*(\d+),\s*(\d+),\s*(\d+)\)',
        text[start:end])
    assert len(rooms) == 19, f"кабинетов: {len(rooms)}"
    insts = {i["label"]: i for i in javasrc.parse_insts(text)}
    bounds = {"SCHOOL": (insts["ШКОЛА №1"]["w"], insts["ШКОЛА №1"]["d"]),
              "UNIVERSITY": (insts["УНИВЕРСИТЕТ"]["w"], insts["УНИВЕРСИТЕТ"]["d"])}
    rects = []
    for teacher, inst, floor, x0, z0, x1, z1, tx, tz in rooms:
        floor, x0, z0, x1, z1, tx, tz = int(floor), int(x0), int(z0), int(x1), int(z1), int(tx), int(tz)
        w, d = bounds[inst]
        assert 0 <= x0 < x1 < w, f"{teacher}: x {x0}..{x1} вне здания"
        assert 0 <= z0 < z1 < d, f"{teacher}: z {z0}..{z1} вне здания"
        # место преподавателя — внутри своего кабинета, между лектерном (mx, z0) и столами
        assert x0 <= tx <= x1 and z0 <= tz <= z1, f"{teacher}: преподаватель вне кабинета"
        assert (tx, tz) != ((x0 + x1) // 2, z0), f"{teacher}: преподаватель стоит в лектерне"
        assert tz == z0 + 1, f"{teacher}: место у экрана, ортогонально ряду столов"
        assert floor in (0, 1, 2), f"{teacher}: этаж {floor}"
        rects.append((f"{inst}:{floor}", x0, z0, x1, z1, teacher))
    # прямоугольники не пересекаются внутри одного этажа
    for i in range(len(rects)):
        for j in range(i + 1, len(rects)):
            fa, ax0, az0, ax1, az1, ta = rects[i]
            fb, bx0, bz0, bx1, bz1, tb = rects[j]
            if fa != fb:
                continue
            overlap = not (ax1 < bx0 or bx1 < ax0 or az1 < bz0 or bz1 < az0)
            assert not overlap, f"{ta} и {tb} пересекаются"


def _reform_rooms():
    text = javasrc.strip_comments(javasrc.read_java("city/CityGeometry"))
    start = text.index("static final List<Room> ROOMS")
    _, end = _balanced(text, text.index("(", start))
    return re.findall(
        r'new Room\("([^"]+)",\s*(SCHOOL|UNIVERSITY),\s*(\d+),\s*(\d+),\s*(\d+),\s*(\d+),\s*(\d+),\s*(\d+),\s*(\d+)\)',
        text[start:end])


def _classroom_furniture(x0, z0, x1, z1):
    """Зеркало CityBuilder.classroom: лектерн и столы (локальные координаты)."""
    mx = (x0 + x1) // 2
    lectern = (mx, z0)
    desks = set()
    z = z0 + 2
    while z <= z1 - 1:
        x = x0 + 1
        while x <= x1 - 1:
            desks.add((x, z))
            x += 2
        z += 2
    return lectern, desks


def test_teacher_spots_clear_of_furniture_and_doors():
    text = javasrc.strip_comments(javasrc.read_java("city/CityGeometry"))
    insts = {i["label"]: i for i in javasrc.parse_insts(text)}
    bounds = {"SCHOOL": (insts["ШКОЛА №1"]["w"], insts["ШКОЛА №1"]["d"]),
              "UNIVERSITY": (insts["УНИВЕРСИТЕТ"]["w"], insts["УНИВЕРСИТЕТ"]["d"])}
    for teacher, inst, floor, x0, z0, x1, z1, tx, tz in _reform_rooms():
        floor, x0, z0, x1, z1, tx, tz = int(floor), int(x0), int(z0), int(x1), int(z1), int(tx), int(tz)
        lectern, desks = _classroom_furniture(x0, z0, x1, z1)
        assert (tx, tz) != lectern, f"{teacher}: место в лектерне"
        assert (tx, tz) not in desks, f"{teacher}: место в столе"
        # крылья здания: двери в двух колоннах x1=cx-5, x2=cx+5 на zA и zB
        w, d = bounds[inst]
        cx, zm = w // 2, d // 2
        zA, zB = zm // 2, (zm + d - 1) // 2
        doors = {(cx - 5, zA), (cx + 5, zA), (cx - 5, zB), (cx + 5, zB)}
        assert (tx, tz) not in doors, f"{teacher}: место в двери"
        # y преподавателя: этаж * высота + 1 (проверяется по instFloor y())
        assert tz >= z0 + 1, f"{teacher}: преподаватель не у передней стены"


def test_reform_teachers_are_wired_in_npcs():
    npcs = javasrc.strip_comments(javasrc.read_java("Npcs"))
    assert "NpcRegistry.teachers()" in npcs
    assert "isEducationTag" in npcs and "nearTeacher" in npcs and "teacherSpotLocal" in npcs
    assert "spawnEducation" in npcs

    registry = javasrc.strip_comments(javasrc.read_java("world/NpcRegistry"))
    kinds = javasrc.strip_comments(javasrc.read_java("education/NpcKind"))
    assert "NpcKind" in registry and "public String tag()" in kinds
    tag_ids = dict(re.findall(r'^\s*(\w+)\("([^"]+)"\)', kinds, re.M))
    teacher_kinds = re.findall(r'new Teacher\(NpcKind\.(\w+),', registry)
    teachers = [tag_ids[kind] for kind in teacher_kinds]
    assert len(teachers) == 19, f"преподавателей: {len(teachers)}"
    assert len(set(teachers)) == len(teachers)
    for teacher_id in teachers:
        tag = "sovietcraft_edu_" + teacher_id
        assert len(tag) <= 32, f"тег длиннее 32: {tag}"
    # те же 19 кабинетов, что и в CityGeometry.ROOMS
    room_teachers = {r[0] for r in _reform_rooms()}
    assert room_teachers == set(teachers), "NpcRegistry и CityGeometry.ROOMS расходятся"


def test_reform_world_extras_and_tags():
    city = javasrc.read_java("city/City")
    clean = javasrc.strip_comments(city)
    decor = javasrc.strip_comments(javasrc.read_java("city/CityDecor"))
    assert "EXTRAS_VERSION = 6" in clean
    assert "CityDecor.spawnEducationExtras" in clean
    assert "spawnEducationExtras" in decor
    assert "ROOM_LABEL_TAG" in decor and "FLOOR_LABEL_TAG" in decor
    for tag in re.findall(r'(ROOM_LABEL_TAG|FLOOR_LABEL_TAG) = "([^"]+)"', decor):
        assert len(tag[1]) <= 32
        assert tag[1].startswith("sovietcraft_")


def test_reform_actions_registered():
    actions = javasrc.strip_comments(javasrc.read_java("ui/Actions"))
    commands = javasrc.strip_comments(javasrc.read_java("ui/Command"))
    for case in ["lesson_start", "study_back", "study_teacher", "lesson_note", "answer", "exam_start"]:
        assert f'"{case}"' in commands, f"нет wire-команды {case}"
    assert "value.length() > 32" in commands
    # учебная навигация «назад» не требует близости преподавателя
    assert "case STUDY_BACK" in actions


def test_school_labels_match_floors():
    city = javasrc.strip_comments(javasrc.read_java("city/City") + javasrc.read_java("city/CityDecor"))
    for floor_text in ("1 ЭТАЖ", "2 ЭТАЖ", "АКТОВЫЙ ЗАЛ", "ДИРЕКТОР"):
        assert floor_text in city, floor_text


def test_reform_university_wired():
    npcs = javasrc.strip_comments(javasrc.read_java("Npcs"))
    spawn = re.search(r"static void spawnEducation\(.*?\n    \}", npcs, re.S).group(0)
    assert "startsWith(\"sch\")" not in spawn, "spawnEducation не должен быть школьным"
    assert "teacherSpotLocal" in spawn
    actions = javasrc.strip_comments(javasrc.read_java("ui/Actions"))
    assert "nearAnyDean" in actions, "поступление — только у декана"
    edu = javasrc.strip_comments(javasrc.read_java_family("education/Education"))
    assert "openUniversityPlaceholder" not in edu
    for marker in ("openDean", "openUniversityFloor", "openUniversityReform",
                   "Stage.UNI_2", "ENROLL_FEE", "EXAM_FEE", "facultyPassed"):
        assert marker in edu, marker
    # деканаты всех трёх этажей
    for dean in ("uni104", "uni204", "uni304"):
        assert f"case \"{dean}\"" in edu, dean
    city = javasrc.strip_comments(javasrc.read_java("city/City") + javasrc.read_java("city/CityDecor"))
    for label in ("ГОРНЫЙ ФАКУЛЬТЕТ", "АГРОНОМИЧЕСКИЙ ФАКУЛЬТЕТ", "СТРОИТЕЛЬНЫЙ ФАКУЛЬТЕТ", "ДЕКАНАТ"):
        assert label in city, label


def test_reform_common_course_is_shared():
    """Общие уроки имеют одинаковые id на трёх этажах и идут в зачёт факультета."""
    ls = reform_lessons()
    core_ids = [l["id"] for l in ls if l["id"].startswith("uni-core-")]
    assert core_ids == ["uni-core-1", "uni-core-2", "uni-core-3", "uni-core-4"]
    # все общие уроки преподаются тремя x01-кабинетами
    kinds = javasrc.strip_comments(javasrc.read_java("education/NpcKind"))
    for cab in ("uni101", "uni201", "uni301"):
        assert f'("{cab}")' in kinds
    exams = javasrc.strip_comments(javasrc.read_java("education/QuestionBank"))
    assert "CORE_TEACHERS" in exams and '"uni-core"' in exams


def test_reform_exam_gate_requires_lessons():
    edu = javasrc.strip_comments(javasrc.read_java_family("education/Education"))
    gate = re.search(r"if \(EducationPanels\.reformSchool\(c\)\) \{\s*boolean ok = switch \(st\)", edu)
    assert gate is not None, "в startExam нет реформ-гейта по урокам этапа"
    for case in ("SCHOOL_1 -> EducationLessons.schoolStagePassed(c, 1)", "UNI_2 ->",
                 "UNI_1 -> EducationLessons.allCorePassed(c)"):
        assert case in edu


def test_practice_constants_and_wired():
    edu = javasrc.strip_comments(javasrc.read_java_family("education/Education"))
    consts = javasrc.int_constants(javasrc.read_java_family("education/Education"))
    assert consts["PRACTICE_PLANKS"] == 8
    assert consts["LAB_COAL"] == 8 and consts["LAB_IRON_ORE"] == 4
    assert consts["LAB_WHEAT"] == 16 and consts["LAB_POTATO"] == 8
    assert consts["LAB_COBBLE"] == 32 and consts["LAB_GLASS"] == 16
    assert consts["DIPLOMA_PICKAXES"] == 3 and consts["DIPLOMA_BREAD"] == 3 and consts["DIPLOMA_GLASS"] == 3
    # «Труд» требует доски при старте
    assert '"sch102-2"' in edu and "OAK_PLANKS" in edu
    # декан выдаёт лабораторную и дипломную; допуск к дипломному экзамену — уроки + практика
    for marker in ("submitLab", "submitDiploma", "hasLab", "hasDiplomaWork", "profileLessonsDone"):
        assert marker in edu, marker
    # лаборатория — после профильных уроков, не в пятилетке
    assert "profileLessonsDone" in edu
    # UNI_2 допуск требует лабораторную и дипломную
    uni2 = re.search(r"case UNI_2 -> \{(.*?)\}", edu, re.S).group(1)
    assert "hasLab" in uni2 and "hasDiplomaWork" in uni2


def test_practice_actions_and_items():
    commands = javasrc.strip_comments(javasrc.read_java("ui/Command"))
    assert '"lab_submit"' in commands and '"diploma_submit"' in commands
    edu = javasrc.strip_comments(javasrc.read_java_family("education/Education"))
    for item in ("Items.COAL", "Items.IRON_ORE", "Items.WHEAT", "Items.POTATO",
                 "Items.COBBLESTONE", "Items.GLASS", "Items.IRON_PICKAXE", "Items.BREAD"):
        assert item in edu, item


def test_career_has_practice_fields():
    career = javasrc.strip_comments(javasrc.read_java("player/Career"))
    assert "private List<String> labs" in career
    assert "private List<String> diplomaWorks" in career
    assert "public boolean hasLab(String id)" in career
    assert "public void submitLab(String id)" in career
    assert "public boolean hasDiplomaWork(String id)" in career
    assert "public void submitDiplomaWork(String id)" in career
    assert "public void normalizeAfterLoad()" in career
