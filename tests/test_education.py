"""
Экзамены: банки вопросов и конспекты (`Exams.java`).

В игре обещано, что «все ответы можно найти в конспекте этапа» — игрок читает
конспект, затем отвечает. Поэтому тесты проверяют не только структуру данных
(4 разных варианта, без повторов), но и сверяют факты из вопросов с конспектом
и с константами геймплея (цены, стаж, число вопросов).
"""

import re

import javasrc

def enum_values(enum_name):
    """Имена констант перечисления из Education.java (порядок объявления)."""
    body = javasrc.method_body(javasrc.read_java("Education"), "enum " + enum_name)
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
    """Разобранный Exams.java: пулы вопросов и конспекты по группам."""

    def __init__(self):
        self.text = javasrc.read_java("Exams")
        stage_pool = javasrc.method_body(self.text, "static List<Q> pool(Education.Stage s")
        stage_lesson = javasrc.method_body(self.text, "static List<String> lesson(Education.Stage s")
        post_pool = javasrc.method_body(self.text, "static List<Q> pool(Education.Postgrad pg")
        post_lesson = javasrc.method_body(self.text, "static List<String> lesson(Education.Postgrad pg")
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
    education = javasrc.read_java("Education")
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
    currency = javasrc.int_constants(javasrc.read_java("Currency"))
    economy = javasrc.int_constants(javasrc.read_java("Economy"))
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
    jobs = javasrc.int_constants(javasrc.read_java("Jobs"))
    farcovshik = javasrc.int_constants(javasrc.read_java("Farcovshik"))
    education = javasrc.int_constants(javasrc.read_java("Education"))
    currency = javasrc.int_constants(javasrc.read_java("Currency"))
    economy = javasrc.int_constants(javasrc.read_java("Economy"))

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
    education = javasrc.int_constants(javasrc.read_java("Education"))
    array = re.search(r"POSTGRAD_FEE\s*=\s*\{([^}]*)\}",
                      javasrc.strip_comments(javasrc.read_java("Education")))
    fees = [int(v) for v in re.findall(r"\d+", array.group(1))]
    assert len(fees) == len(POSTGRAD), "POSTGRAD_FEE и Postgrad разошлись по длине"

    assert e.answer_number("Сколько стоит поступление в аспирантуру?") == fees[0]
    assert e.answer_number("Сколько стоит поступление в докторантуру?") == fees[1]
    assert e.answer_number("Сколько стоит поступление в докторантуру доктора?") == fees[2]
    assert education["COURSE_FEE"] > 0


def test_aspirant_exam_rules_described_in_lesson():
    """Конспект аспирантуры обязан называть те же число вопросов и проходной балл."""
    e = exams()
    education = javasrc.int_constants(javasrc.read_java("Education"))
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
