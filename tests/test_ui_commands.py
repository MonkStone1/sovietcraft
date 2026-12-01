"""
Фаза 6: типизированные команды кнопок и сборка «Личного дела»/HUD из профиля.

Тесты читают исходники и проверяют контракт: кнопки панелей строятся только через
`PanelBuilder` + `Command`, а на провод по-прежнему уходит пара строк action/arg.
"""

import re

import javasrc


def _call_arguments(text, open_paren_index):
    """Аргументы вызова: open_paren_index указывает на '('."""
    depth = 0
    args = []
    current = ""
    quote = None
    i = open_paren_index
    while i < len(text):
        char = text[i]
        if quote:
            current += char
            if char == "\\":
                current += text[i + 1]
                i += 2
                continue
            if char == quote:
                quote = None
        elif char in "\"'":
            quote = char
            current += char
        elif char in "([{":
            depth += 1
            if depth > 1:
                current += char
        elif char in ")]}":
            depth -= 1
            if depth == 0:
                args.append(current.strip())
                return args
            current += char
        elif char == "," and depth == 1:
            args.append(current.strip())
            current = ""
        else:
            current += char
        i += 1
    raise AssertionError("незакрытый вызов")


def _button_calls():
    """Все вызовы .button(...) в серверном коде: (файл, аргументы)."""
    for path in sorted(javasrc.JAVA_DIR.rglob("*.java")):
        text = javasrc.strip_comments(path.read_text(encoding="utf-8"))
        for match in re.finditer(r"\.button\s*\(", text):
            yield path, _call_arguments(text, match.end() - 1)


def test_panel_is_a_pure_json_dto():
    panel = javasrc.strip_comments(javasrc.read_java("ui/Panel"))
    assert "public Panel button(" not in panel, "кнопки собираются только через PanelBuilder"
    assert "public Panel text(" not in panel and "public Panel close(" not in panel
    # контракт провода: те же поля и их имена
    assert "public String label" in panel
    assert "public String action" in panel
    assert "public String arg" in panel
    assert "public static Panel fromJson(String json)" in panel


def test_every_panel_button_carries_a_typed_command():
    calls = list(_button_calls())
    assert calls, "в серверном коде должны быть кнопки панелей"
    for path, args in calls:
        assert len(args) >= 2, f"{path}: у кнопки нет команды"
        command = args[1]
        assert "Command.of(" in command, f"{path}: кнопка без типизированной команды: {command[:40]}"
        before = command.split("Command.of(", 1)[0]
        assert '"' not in before and "'" not in before, f"{path}: кнопка с сырым action: {command[:40]}"
        assert not re.search(r'\?\s*"[a-z_]+"', command), f"{path}: ветка с сырым action: {command[:40]}"
    for path in sorted(javasrc.JAVA_DIR.rglob("*.java")):
        if path.stem == "PanelBuilder":
            continue   # сам билдер и создаёт DTO
        text = javasrc.strip_comments(path.read_text(encoding="utf-8"))
        assert "new Panel(" not in text, f"{path}: панель строится только через PanelBuilder.of"


def test_panel_builder_converts_command_to_legacy_wire_names():
    builder = javasrc.strip_comments(javasrc.read_java("ui/PanelBuilder"))
    body = javasrc.method_body(builder, "public PanelBuilder button(String label, Command command, boolean enabled, String hint)")
    assert "Objects.requireNonNull(command" in body, "кнопка без команды должна падать сразу"
    assert "button.action = command.kind().wireName();" in body
    assert "button.arg = command.argument();" in body
    assert "public static PanelBuilder of(String title)" in builder
    assert "public Panel build()" in builder
    # строка прогресса — поле DTO, а не вызов метода
    assert "panel.progress = value;" in builder
    assert "public String progress;" in javasrc.strip_comments(javasrc.read_java("ui/Panel"))

    # switch-выражение внутри вызова билдера не должно «разрезаться» на операторы
    edu = javasrc.strip_comments(javasrc.read_java_family("education/Education"))
    assert ('pan.progress(switch (floor) { case 1 -> "Красный цвет этажа"; '
            'case 2 -> "Зелёный цвет этажа"; default -> "Синий цвет этажа"; }') in edu


def test_command_factories_protect_arguments_and_kinds():
    command = javasrc.strip_comments(javasrc.read_java("ui/Command"))
    assert "public static Command of(Kind kind)" in command
    assert "public static Command of(Kind kind, String argument)" in command
    single = javasrc.method_body(command, "public static Command of(Kind kind)")
    assert "kind.argumentRequired()" in single and "IllegalArgumentException" in single
    pair = javasrc.method_body(command, "public static Command of(Kind kind, String argument)")
    assert "new Argument(kind" in pair and "new Simple(kind)" in pair
    assert "public String wireName()" in command
    assert "public boolean argumentRequired()" in command


def test_wire_payload_keeps_string_pair_and_client_sends_commands():
    net = javasrc.strip_comments(javasrc.read_java("net/Net"))
    assert "record ActionPayload(String action, String arg)" in net
    assert "public static ActionPayload payload(Command command)" in net
    assert "new ActionPayload(command.kind().wireName(), command.argument())" in net
    assert "Command.parse(payload.action(), payload.arg())" in net

    screen = javasrc.strip_comments(javasrc.read_java("client/PanelScreen"))
    assert "private void onPressed(Panel.Btn b)" in screen
    frame = javasrc.strip_comments(javasrc.read_java("client/PanelFrame"))
    pressed = javasrc.method_body(frame, "static boolean press(Panel.Btn b)")
    assert "Command.parse(b.action" in pressed
    assert "switch (command.kind())" in pressed
    assert "switch (b.action)" not in frame + screen, "клиент не должен разбирать строки действий"
    assert "Net.payload(command)" in pressed

    client = javasrc.strip_comments(javasrc.read_java("client/SovietCraftClient"))
    assert "Net.payload(Command.of(Command.Kind.JOURNAL))" in client


def test_journal_is_built_from_profile_and_services():
    builder = javasrc.strip_comments(javasrc.read_java("ui/JournalBuilder"))
    assert "ru/sovietcraft/ui/JournalBuilder" not in builder  # sanity: это текст, а не путь
    assert "PlayerProfile profile = world.profile(id);" in builder
    assert "profile.rating().value()" in builder
    assert "for (ru.sovietcraft.player.Ledger.Entry e : profile.ledger().entries())" in builder
    assert "Job job = Job.of(c.job());" in builder
    assert "wageOf(job, c.rank())" in builder
    for static_service in ("Careers.", "Jobs.", "Brigades.of("):
        assert static_service not in builder, f"личное дело не должно зависеть от {static_service}"


def test_hud_reads_profile_instead_of_static_registries():
    hud = javasrc.strip_comments(javasrc.read_java("net/Hud"))
    assert "PlayerProfile profile = world.profile(p.getUUID());" in hud
    assert "profile.rating().value()" in hud
    assert "Job.of(profile.career().job())" in hud
    assert 'job == null ? "Ученик" : job.title()' in hud
    assert "Jobs." not in hud and "Party." not in hud


def test_ussr_command_is_thin_and_keeps_help_text():
    assert not javasrc.java_path("Ussr").exists(), "старый ru.sovietcraft.Ussr должен быть удалён"
    command = javasrc.strip_comments(javasrc.read_java("core/UssrCommand"))
    assert "public static void register(CommandDispatcher<CommandSourceStack> dispatcher)" in command
    for line in (
        "Как жить в Союзе:",
        "Клавиша J — «Личное дело»",
        "Школа → университет",
        "Присесть + клик по кровати пустой рукой — прописка",
        "Цех на площади",
        "Курсы и аспирантура",
    ):
        assert line in command, f"HELP потерял строку: {line}"
    for subcommand in ('"save"', '"npc"', '"brigade"', '"city"', '"build"', '"confirm"', '"upgrade"'):
        assert subcommand in command
    assert "SovietWorld.active().save(ctx.getSource().getServer());" in command
    assert "Persistence" not in command

    entry = javasrc.strip_comments(javasrc.read_java("SovietCraft"))
    assert "UssrCommand.register(dispatcher)" in entry


# ------------------------------------------------- §6: отправка живёт в оболочке

# Единственные места, где сервер показывает игроку окно.
SHELL_FILES = {
    "Ui.java", "Actions.java", "Npcs.java", "MailboxBlock.java",
    "Canteen.java", "Watchman.java", "UssrCommand.java", "Bench.java",
}


def test_only_the_shell_sends_panels():
    """Доменные службы собирают Panel, а на клиент его отправляет только оболочка."""
    for path in sorted(javasrc.JAVA_DIR.rglob("*.java")):
        text = javasrc.strip_comments(path.read_text(encoding="utf-8"))
        if path.name == "Ui.java":
            assert "ServerPlayNetworking.send(p, new Net.PanelPayload(panel.toJson()));" in text
            continue
        assert "new Net.PanelPayload(" not in text, f"{path.name}: панель уходит только через Ui"
        if path.name != "Hud.java":   # Hud — свой слой сети для строки статуса, а не панель
            assert "ServerPlayNetworking.send" not in text, f"{path.name}: сеть панелей — только в Ui"
        assert "Ui.send(" not in text, f"{path.name}: отправку делает Ui.show из оболочки"
        if "Ui.show(" in text:
            assert path.name in SHELL_FILES, f"{path.name}: отправка панели должна жить в оболочке"


def test_services_return_panels_instead_of_sending():
    """Служба возвращает Panel (или null), а как её показать, решает оболочка."""
    expected = {
        "education/Education": [
            "public static Panel open(", "public static Panel openTeacher(",
            "public static Panel openLessonNote(", "public static Panel studyBack(",
            "public static Panel startExam(", "public static Panel startLesson(",
            "public static Panel answer(", "public static Panel startCourses(",
            "public static Panel chooseFaculty(", "public static Panel enrollPostgrad(",
        ],
        "world/Station": ["public static Panel open(", "static Panel buyTalon("],
        "world/Train": ["public static Panel ride("],
        "world/Transport": ["public static Panel open(", "public static Panel ride("],
        "work/Jobs": ["public static Panel openHr(", "public static Panel apply(", "public static Panel quit("],
        "work/Brigades": ["public static Panel open(", "public static Panel create(",
                          "public static Panel join(", "public static Panel leave("],
        "work/Production": ["public static Panel open(", "public static Panel submitPlanGoods(",
                            "public static Panel propose("],
        "Mail": ["public static Panel openBox(", "public static Panel box(", "public static Panel list(",
                 "public static Panel read(", "public static Panel back("],
        "Canteen": ["public static Panel open(", "public static Panel buy("],
        "Watchman": ["public static Panel open(", "public static Panel buyCheatSheet("],
    }
    for name, signatures in expected.items():
        text = javasrc.strip_comments(javasrc.read_java(name))
        for signature in signatures:
            assert signature in text, f"{name}: служба должна вернуть окно — {signature}"


def test_domain_services_do_not_know_about_ui():
    """Ни импорта Ui, ни отправки: службы знают только свои Panel."""
    for name in ("education/Education", "world/Station", "world/Train", "world/Transport",
                 "work/Jobs", "work/Brigades", "work/Production", "Mail"):
        text = javasrc.strip_comments(javasrc.read_java(name))
        assert "ui.Ui" not in text, f"{name}: служба не должна знать про отправку окон"
        assert "Ui." not in text, f"{name}: служба не должна звать Ui"


def test_domino_table_reports_changes_to_the_shell():
    """DominoGame лишь сообщает об изменениях; панели игрокам рассылает Bench."""
    game = javasrc.strip_comments(javasrc.read_java("world/domino/DominoGame"))
    assert "public static void presenter(Consumer<DominoGame> sink)" in game
    assert "public void refresh()" in game
    assert "public void forEachViewer(BiConsumer<ServerPlayer, Panel> action)" in game
    assert "sendAll" not in game and "Ui." not in game
    assert "presenter.accept(this)" in javasrc.method_body(game, "public void refresh()")

    bench = javasrc.strip_comments(javasrc.read_java("Bench"))
    assert "DominoGame.presenter(g -> g.forEachViewer(Ui::send));" in bench
    assert "g.refresh();" in bench
