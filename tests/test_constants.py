"""
Согласованность констант: числа одного модуля не должны противоречить другому
и документации. Ошибки тут не ломают сборку — они просто делают экономику
бессмысленной (дефицит дешевле обычной еды, премия меньше штрафа и т. п.).
"""

import re

import javasrc


def ints(cls):
    return javasrc.int_constants(javasrc.read_java(cls))


def int_array(cls, name):
    text = javasrc.strip_comments(javasrc.read_java(cls))
    m = re.search(name + r"\s*=\s*\{([^}]*)\}", text)
    assert m, f"{cls}: не найден массив {name}"
    return [int(v) for v in re.findall(r"-?\d+", m.group(1))]


def test_ranks_and_seniority_bonus_make_sense():
    jobs = ints("work/Jobs")
    assert 1 <= jobs["MAX_RANK"] <= 10, "разрядов должно быть немного"
    assert jobs["DAYS_PER_RANK"] > 0 and jobs["REPRIMAND_LIMIT"] > 0

    days = int_array("work/Jobs", "SENIORITY_BONUS_DAYS")
    pay = int_array("work/Jobs", "SENIORITY_BONUS_PAY")
    assert len(days) == len(pay), "выслуга: дни и премии разной длины"
    assert days == sorted(days) and len(set(days)) == len(days), "дни выслуги должны расти"
    assert pay == sorted(pay) and len(set(pay)) == len(pay), "премии за выслугу должны расти"
    assert days[0] >= jobs["DAYS_PER_RANK"], (
        "первая премия за выслугу раньше первого повышения разряда")


def test_talons_and_deficit_are_consistent():
    cur, eco = ints("economy/Talons"), ints("economy/Economy")
    assert cur["TALON_PRICE"] > 0 and eco["DAILY_TALONS"] > 0
    assert eco["DAILY_TALONS"] >= cur["TALON_DAILY_LIMIT"], (
        "пайка должно хватать хотя бы на дневной лимит талонов")
    assert 0 < eco["DEFICIT_MIN"] <= eco["DEFICIT_MAX"]
    assert eco["DEFICIT_MIN"] > 1, "дефицит не может стоить как обычная еда (1 талон)"
    assert eco["DEFICIT_LIMIT"] > 0, "в одни руки должно попадать хоть что-то"


def test_production_norms_are_consistent():
    prod = ints("work/Production")
    assert 0 < prod["BRK_PERCENT"] < 100
    assert prod["GOST_NORM"] > 0 and prod["BATCH"] > 0
    assert prod["BRK_LIMIT"] <= prod["BATCH"], "выговор раньше, чем набралась партия"
    assert prod["BATCH_PAY"] > 0


def test_education_fees_and_thresholds():
    edu = ints("education/Education")
    fees = int_array("education/Education", "POSTGRAD_FEE")

    assert 0 < edu["PASS_MARK"] <= edu["QUESTIONS"], "проходной балл выше числа вопросов"
    assert 0 < edu["COURSE_QUESTIONS"] < edu["QUESTIONS"], "курсы не сложнее экзамена"
    assert edu["ENROLL_FEE"] > 0 and edu["EXAM_FEE"] > 0 and edu["COURSE_FEE"] > 0
    assert edu["EXAM_FEE"] <= edu["ENROLL_FEE"], "пересдача дороже поступления"
    assert edu["REQUIRED_RATING"] > 0

    assert len(fees) == 3 and fees == sorted(fees) and len(set(fees)) == len(fees), (
        "POSTGRAD_FEE: три ступени, каждая дороже предыдущей")
    assert fees[0] >= edu["ENROLL_FEE"], "аспирантура дешевле обычного поступления"


def test_farcovshik_exchange_rate_is_plausible():
    """Фарцовщик продаёт за изумруды и за рубли «по грабительскому курсу»."""
    far = ints("Farcovshik")
    assert far["PASS_COST"] > 0 and far["JEANS_COST"] > 0
    assert far["PASS_RUBLES"] > 0 and far["JEANS_RUBLES"] > 0

    for emeralds, rubles, what in ((far["PASS_COST"], far["PASS_RUBLES"], "пропуск"),
                                   (far["JEANS_COST"], far["JEANS_RUBLES"], "джинсы")):
        rate = rubles / emeralds
        assert 7 <= rate <= 9, (
            f"{what}: {rubles} р. за {emeralds} изумрудов — курс {rate:.1f} р. за изумруд, "
            "а договаривались о «грабительских» восьми")


def test_housing_rent_is_consistent():
    housing = ints("Housing")
    assert housing["RENT_SOLO"] > housing["RENT_COMMUNAL"] > 0, (
        "комната в коммуналке должна быть дешевле отдельной квартиры")
    assert housing["PENSION_DAYS"] > 0


def test_readme_numbers_match_code():
    """README обещает игроку конкретные цены — они должны совпадать с константами."""
    readme = (javasrc.ROOT / "README.md").read_text(encoding="utf-8")
    far = ints("Farcovshik")
    m = re.search(r"пропуск в Незер за (\d+) изумруд\w* \(с приседанием — джинсы за (\d+)\)", readme)
    assert m, "в README пропала строка про фарцовщика"
    assert int(m.group(1)) == far["PASS_COST"], "README: цена пропуска разошлась с кодом"
    assert int(m.group(2)) == far["JEANS_COST"], "README: цена джинсов разошлась с кодом"

    prog = (javasrc.ROOT / "docs" / "progression.md").read_text(encoding="utf-8")
    m = re.search(r"Пропуск за (\d+) изумруд", prog)
    assert m and int(m.group(1)) == far["PASS_COST"], (
        "docs/progression.md: цена пропуска разошлась с Farcovshik.PASS_COST")


def test_deficit_prices_stay_in_documented_range():
    """
    Цены пула дефицита задаются у каждого товара, а DEFICIT_MIN/MAX описывают
    допустимый коридор: именно его называют конспект и подсказки в магазине.
    """
    eco = ints("economy/Economy")
    prices = [int(v) for v in re.findall(r"new Deficit\(\s*Items\.\w+\s*,\s*(\d+)", javasrc.read_java("economy/Economy"))]
    assert prices, "не разобрал пул дефицита"
    for price in prices:
        assert eco["DEFICIT_MIN"] <= price <= eco["DEFICIT_MAX"], (
            f"товар по {price} талонов выходит за коридор "
            f"{eco['DEFICIT_MIN']}–{eco['DEFICIT_MAX']} (DEFICIT_MIN/MAX)")


# Константы, которые живут только как договорённость и проверяются тестами:
UNUSED_OK = {
    ("economy/Economy", "DEFICIT_MIN"),   # коридор цен дефицита — см. test_deficit_prices_stay_in_documented_range
    ("economy/Economy", "DEFICIT_MAX"),
}


def test_every_constant_is_used():
    """Константа, на которую никто не ссылается, — забытая настройка."""
    everything = javasrc.all_java_text()
    for cls in ("work/Jobs", "economy/Talons", "economy/Economy", "work/Production", "education/Education", "Housing",
                "Kgb", "Farcovshik"):
        text = javasrc.strip_comments(javasrc.read_java(cls))
        for m in re.finditer(r"^    public static final \w+(?:\[\])? (\w+) =", text, re.M):
            name = m.group(1)
            if (cls, name) in UNUSED_OK:
                continue
            # объявление + хотя бы одно обращение
            assert len(re.findall(r"\b" + name + r"\b", everything)) > 1, (
                f"{cls}.{name} нигде не используется")
