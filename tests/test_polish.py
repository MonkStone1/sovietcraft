"""
Этап F (полировка, `docs/education-reform.md` §10/§12): звонок, стенд «Расписание»,
вахтёр, прогулы, шпаргалка, подсказка соседа, доска отличников, медали
«Отличник» и «Полиглот». Студенческого билета нет намеренно (§10: «лучше не делать»).
"""

import json
import re

import javasrc

ASSETS = javasrc.ASSETS


def _clean(name):
    if name == "Actions":
        name = "ui/Actions"
    return javasrc.strip_comments(javasrc.read_java(name))


def _json(path):
    return json.loads(path.read_text(encoding="utf-8"))


# ------------------------------------------------------------------ звонок

def test_bell_registered_and_played():
    mod = _clean("ModSounds")
    assert re.search(r'BELL\s*=\s*register\("bell"', mod), "ModSounds не регистрирует bell"
    sounds = _json(ASSETS / "sounds.json")
    assert "bell" in sounds, "события bell нет в sounds.json"
    assert sounds["bell"].get("subtitle") == "subtitles.sovietcraft.bell"
    assert (ASSETS / "sounds" / "bell.ogg").exists(), "нет sounds/bell.ogg"
    edu = javasrc.strip_comments(javasrc.read_java_family("education/Education"))
    assert edu.count("ModSounds.BELL") >= 2, "звонок должен звучать в начале и в конце урока"
    for code in ("ru_ru", "en_us"):
        assert "subtitles.sovietcraft.bell" in _json(ASSETS / "lang" / f"{code}.json")


# ------------------------------------------------- вахтёр и шпаргалка (P2)

def test_watchman_registered_spawned_and_wired():
    mod = _clean("ModEntities")
    assert re.search(r'WATCHMAN\s*=\s*register\("watchman"', mod), "нет сущности watchman"
    assert "WATCHMAN, SovietNpc.createAttributes()" in mod
    wm = _clean("Watchman")
    assert "CHEATSHEET_PRICE = 5" in wm, "шпаргалка стоит 5 рублей"
    assert "spawnAt" in wm and "onUseEntity" in wm
    # вахтёра ставит стройка/достройка города, вход он не блокирует
    city = _clean("city/City") + _clean("city/CityDecor")
    assert "Watchman.spawnAt" in city
    actions = _clean("Actions")
    commands = _clean("ui/Command")
    assert 'case CHEAT_BUY' in actions and "Watchman.buyCheatSheet" in actions
    assert '"cheat_buy"' in commands
    main = _clean("SovietCraft")
    assert "Watchman::onUseEntity" in main
    client = javasrc.strip_comments(
        (javasrc.MAIN_PKG / "client/SovietCraftClient.java").read_text(encoding="utf-8"))
    assert "WATCHMAN" in client, "у клиента нет рендерера watchman"
    for code in ("ru_ru", "en_us"):
        assert "entity.sovietcraft.watchman" in _json(ASSETS / "lang" / f"{code}.json")


def test_cheatsheet_item_complete():
    items = _clean("ModItems")
    assert re.search(r'CHEATSHEET\s*=\s*register\("cheatsheet"', items), "предмет cheatsheet не зарегистрирован"
    assert (ASSETS / "textures" / "item" / "cheatsheet.png").exists()
    model = _json(ASSETS / "models" / "item" / "cheatsheet.json")
    assert model["textures"]["layer0"] == "sovietcraft:item/cheatsheet"
    for code in ("ru_ru", "en_us"):
        assert "item.sovietcraft.cheatsheet" in _json(ASSETS / "lang" / f"{code}.json")


def test_cheatsheet_button_and_kgb_risk():
    edu = javasrc.strip_comments(javasrc.read_java_family("education/Education"))
    # кнопка появляется только если шпаргалка в кармане
    assert "Wallet.count(p, ModItems.CHEATSHEET)" in edu
    assert "Command.of(Kind.CHEAT)" in edu
    body = javasrc.method_body(javasrc.read_java("education/EducationSession"), "static void cheat(")
    assert "Wallet.take(p, ModItems.CHEATSHEET, 1)" in body, "шпаргалка не тратится"
    assert "0.25f" in body, "риск КГБ должен быть 25 %"
    assert "Kgb.schedule" in body
    actions = _clean("Actions")
    commands = _clean("ui/Command")
    assert 'case CHEAT' in actions and "Education.cheat" in actions
    assert '"cheat"' in commands


def test_neighbor_hint_is_multiplayer_only():
    edu = javasrc.strip_comments(javasrc.read_java_family("education/Education"))
    assert "Command.of(Kind.NEIGHBOR)" in edu
    body = javasrc.method_body(javasrc.read_java("education/EducationSession"), "static void neighborHint(")
    assert "SessionKind.LESSON" in body, "подсказка только в уроке"
    assert "neighborHelper" in body
    # награды нет: рубли и предметы не начисляются и не списываются
    assert "Party.take" not in body and "Party.give" not in body and "Currency.give" not in body
    helper = javasrc.method_body(javasrc.read_java("education/EducationSession"), "static ServerPlayer neighborHelper(")
    assert "o == p" in helper, "подсказывать может только другой игрок"
    assert ".hasLesson(lessonId)" in helper, "сосед должен был сдать этот урок"
    assert "inLessonRoom" in helper, "сосед должен быть в той же аудитории"
    actions = _clean("Actions")
    commands = _clean("ui/Command")
    assert 'case NEIGHBOR' in actions and "Education.neighborHint" in actions
    assert '"neighbor"' in commands


# -------------------------------------------------------------- прогулы

def test_truancy_counts_three_per_day():
    edu = javasrc.strip_comments(javasrc.read_java_family("education/Education"))
    assert "recordTruancy" in edu
    body = javasrc.method_body(javasrc.read_java("education/EducationLabs"), "static void recordTruancy(")
    assert "new GameClock().day(p.getServer()).value()" in body, "счётчик по игровым суткам"
    assert "education().recordTruancy(day)" in body
    state = javasrc.strip_comments(javasrc.read_java("player/EducationState"))
    assert "truancyDay != day" in state, "счётчик сбрасывается каждый день"
    assert "++truancyCount == 3" in state, "замечание ровно на третьем прогуле"
    assert "changeRating(-1)" in body, "минус 1 рейтинга"
    # вызов при уходе с урока (не экзамена)
    answer = javasrc.method_body(javasrc.read_java("education/EducationExams"), "static Panel answer(")
    assert "recordTruancy(p)" in answer


# ----------------------------------------------------- стенд «Расписание»

def test_schedule_stand_wired():
    city = _clean("city/City") + _clean("city/CityDecor")
    assert "SCHEDULE_LABEL_TAG" in city
    assert "SCHEDULE_TEXT" in city and "РАСПИСАНИЕ ЗАНЯТИЙ" in city
    assert re.search(r'SCHEDULE_LABEL_TAG\s*=\s*"sovietcraft_', city), "тег стенда должен начинаться с sovietcraft_"
    tag = re.search(r'SCHEDULE_LABEL_TAG\s*=\s*"([^"]+)"', city).group(1)
    assert len(tag) <= 32
    # стенд перечисляет и школу, и вуз
    for needle in ("101", "204", "104, 204, 304", "конструкции"):
        assert needle in city


# ------------------------------------------------------ доска отличников

def test_honor_roll_wired():
    hr = _clean("HonorRoll")
    assert 'TAG = "sovietcraft_honor_roll"' in hr
    assert len("sovietcraft_honor_roll") <= 32
    assert "topCareersByLessons(3)" in hr, "топ-3 по урокам строится по профилям мира"
    assert "new GameClock().day(server).value()" in hr, "обновление раз в игровые сутки"
    city = _clean("city/City") + _clean("city/CityDecor")
    assert "HonorRoll.spawnOrUpdate" in city, "доска создаётся при достройке города"
    world = _clean("core/SovietWorld")
    assert "HonorRoll.tick(server)" in world
    assert "topCareersByLessons(int limit)" in world and "lessonCount()" in world


# -------------------------------------------- медали «Отличник» и «Полиглот»

def test_excellent_and_polyglot_medals():
    medals = _clean("Medals")
    assert re.search(r'EXCELLENT\("Отличник"[^)]*44\)', medals), "«Отличник» — все 44 урока"
    assert re.search(r'POLYGLOT\("Полиглот"[^)]*3\)', medals), "«Полиглот» — три диплома"
    assert "case EXCELLENT" in medals and "case POLYGLOT" in medals
    assert "c.attemptsFor(id, 1)" in medals, "«Отличник» считается по попыткам"
    assert "c.degreeCount()" in medals


def test_career_keeps_player_name_for_honor_roll():
    world = _clean("core/SovietWorld")
    assert "career.setName(player.getGameProfile().getName());" in world


# ------------------------------------------------------------ docs (§11.3)

def test_readme_and_progression_updated():
    readme = (javasrc.ROOT / "README.md").read_text(encoding="utf-8")
    assert "## Образование" in readme
    assert "44 уникальных урока" in readme, "в README должно быть 44, не 52 урока"
    assert "52 урока" not in readme
    assert "education-reform.md" in readme
    prog = (javasrc.ROOT / "docs" / "progression.md").read_text(encoding="utf-8")
    assert "по одному на факультет" in prog, "в progression.md осталось «три диплома — максимум» без пояснения"
    assert "docs/education-reform.md" in prog
