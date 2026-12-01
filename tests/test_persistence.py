"""
Фаза 6: сохранения собраны в агрегат — WorldState (подсостояния систем),
JsonStateStore (файл/Gson/.corrupt/атомарная запись) и миграторы V6ToV7/V7ToV8.

Главная проверка — имена и порядок полей JSON не изменились, поэтому сейвы v8
читаются старым файлом без конвертации.
"""

import re

import javasrc

LEGACY_FIELDS = [
    "rating", "nextFlatId", "flats", "firstDay", "names",
    "issued", "currentDay", "deficit",
    "planResource", "planGood", "planStart", "planProgress",
    "subbotnikActive", "planted",
    "offenses", "bought", "deficitBought", "careers",
    "version", "cityState", "cityX", "cityY", "cityZ", "cityStep", "assigned",
    "ledger", "nextCase", "planNo",
    "housingQueue",
    "brigades", "productionStats", "proposed",
    "mail", "benchDay", "benchCount", "posterDay", "cityExtras",
    "lastCongress", "lastReform", "townVersion", "stationVersion", "trainX", "trainY", "trainZ",
]


def test_world_state_keeps_legacy_json_field_order():
    state = javasrc.strip_comments(javasrc.read_java("persistence/WorldState"))
    body = state[state.index("public final class WorldState {"):]
    body = body[:body.index("private final transient RatingsSection")]
    fields = []
    for line in body.splitlines():
        match = re.match(r"\s*private (?!final transient)([\w<>,\[\]\. ]+?)\s+([^;]+);\s*(//.*)?$", line)
        if not match:
            continue
        for declarator in match.group(2).split(","):
            words = re.findall(r"[A-Za-z_]\w*", declarator.split("=")[0])
            if words:
                fields.append(words[-1])
    assert fields == LEGACY_FIELDS, f"имена/порядок полей JSON изменились: {fields}"


def test_world_state_is_split_into_transient_sections():
    state = javasrc.strip_comments(javasrc.read_java("persistence/WorldState"))
    sections = {
        "ratings": "RatingsSection", "housing": "HousingSection", "economy": "EconomySection",
        "plan": "PlanSection", "subbotnik": "SubbotnikSection", "kgb": "KgbSection",
        "careers": "CareersSection", "ledger": "LedgerSection", "brigades": "BrigadesSection",
        "production": "ProductionSection", "campaign": "CampaignSection", "mail": "MailSection",
        "bench": "BenchSection", "posters": "PostersSection", "city": "CitySection",
    }
    for accessor, section in sections.items():
        assert f"private final transient {section} {accessor}" in state, f"нет секции {section}"
        assert re.search(rf"public {section} {accessor}\(\)", state), f"нет доступа к {section}"
    # секции не попадают в JSON
    assert state.count(" final transient ") == len(sections)
    for root_field in LEGACY_FIELDS:
        assert not re.search(rf"^\s*public [\w<>,\[\]\. ]+ {root_field}\s*[;=]", state, re.M), \
            f"поле {root_field} не должно быть публичным"
    assert "public void normalizeCollections()" in state


def test_json_store_keeps_file_name_recovery_and_atomic_write():
    store = javasrc.strip_comments(javasrc.read_java("persistence/JsonStateStore"))
    assert 'FILE_NAME = "sovietcraft_state.json"' in store
    assert 'FILE_NAME + ".corrupt"' in store
    assert 'FILE_NAME + ".tmp"' in store
    assert "StandardCopyOption.ATOMIC_MOVE" in store
    assert "StandardCopyOption.REPLACE_EXISTING" in store
    assert "AtomicMoveNotSupportedException" in store, "откат при файловой системе без атомарного переименования"
    assert "setPrettyPrinting()" in store
    assert "Optional<WorldState> load(MinecraftServer server)" in store
    assert "void save(MinecraftServer server, WorldState state)" in store
    assert "LoggerFactory.getLogger(\"sovietcraft\")" in store


def test_migrations_chain_keeps_file_version_8():
    migrations = javasrc.strip_comments(javasrc.read_java("persistence/Migrations"))
    assert "CURRENT_VERSION = 8" in migrations
    assert "List.of(new V6ToV7(), new V7ToV8())" in migrations
    assert "if (state.version() > step.fromVersion()) continue;" in migrations
    body = javasrc.method_body(migrations, "public static void apply(WorldState state)")
    assert body.index("normalizeCollections") < body.index("step.apply(state)")

    v6 = javasrc.strip_comments(javasrc.read_java("persistence/V6ToV7"))
    assert "return 6;" in v6
    assert "state.city().state(City.SKIPPED);" in v6
    assert "if (state.version() < 6)" in v6, "город пропускается только у миров до v6"

    v7 = javasrc.strip_comments(javasrc.read_java("persistence/V7ToV8"))
    assert "return 7;" in v7
    assert "schoolStageLessons" in v7 and "facultyLessons" in v7
    # порядок важен: lessonsMissing() проверяется до normalizeAfterLoad(), иначе уроки не мигрируют
    body = javasrc.method_body(v7, "public void apply(WorldState state)")
    assert body.index("lessonsMissing()") < body.index("normalizeAfterLoad()")
    assert "c.setStage(4);" in body


def test_world_owns_loading_and_saving_of_substates():
    world = javasrc.strip_comments(javasrc.read_java("core/SovietWorld"))
    assert "public void load(MinecraftServer server)" in world
    assert "public void save(MinecraftServer server)" in world
    assert "public void onStopping(MinecraftServer server)" in world
    assert "JsonStateStore.load(server).orElseGet(SovietWorld::freshState)" in world
    assert "Migrations.apply(state);" in world
    assert "JsonStateStore.save(server, state);" in world
    assert "AUTOSAVE_TICKS = 6000" in world

    tick = javasrc.method_body(world, "public void tick(MinecraftServer server)")
    assert tick.rstrip().endswith("autosave(server);")

    load = javasrc.method_body(world, "public void load(MinecraftServer server)")
    save = javasrc.method_body(world, "public void save(MinecraftServer server)")
    order = ["Party", "Housing", "Economy", "FiveYearPlan", "Subbotnik", "Kgb", "TalonsPersistence",
             "Careers", "Ledger", "Brigades", "Production", "Campaign", "Transport", "Mail", "Bench",
             "Posters"]
    load_positions = [load.index(f"{name}.load(state)") for name in order]
    assert load_positions == sorted(load_positions), "порядок загрузки систем изменился"
    save_positions = [save.index(f"{name}.save(state)") for name in order]
    assert save_positions == sorted(save_positions), "порядок сохранения систем изменился"
    resets = ["Radio.reset();", "Education.reset();", "Hud.reset();", "Npcs.reset();", "City.load(state);",
              "Queue.reset();", "Border.reset();", "Farcovshik.reset();", "Transport.reset();"]
    assert [load.index(call) for call in resets] == sorted(load.index(call) for call in resets)
    assert "if (!loaded) return;" in save

    assert not javasrc.java_path("Persistence").exists(), "монолитный Persistence больше не нужен"
    entry = javasrc.strip_comments(javasrc.read_java("SovietCraft"))
    assert "SERVER_STARTED.register(world::load);" in entry
    assert "SERVER_STOPPING.register(world::onStopping);" in entry


def test_hevy_systems_write_only_their_own_substate():
    expected = {
        "Housing": "housing()",
        "economy/Economy": "economy()",
        "economy/FiveYearPlan": "plan()",
        "work/Production": "production()",
        "work/Brigades": "brigades()",
        "Party": "ratings()",
        "Kgb": "kgb()",
        "Ledger": "ledger()",
        "Mail": "mail()",
        "Bench": "bench()",
        "Posters": "posters()",
        "Subbotnik": "subbotnik()",
        "Campaign": "campaign()",
        "city/City": "city()",
        "Careers": "careers()",
    }
    for path, section in expected.items():
        text = javasrc.strip_comments(javasrc.read_java(path))
        for method in ("save(WorldState", "load(WorldState"):
            body = javasrc.method_body(text, method)
            assert f"d.{section}" in body or f"data.{section}" in body, f"{path} пишет не своё подсостояние"
