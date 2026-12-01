"""Регрессии для новых простых value-объектов ядра (без запуска Minecraft)."""

import re

import javasrc


def test_day_is_an_immutable_value_record():
    source = javasrc.strip_comments(javasrc.read_java("core/Day"))
    assert re.search(r"public\s+record\s+Day\s*\(\s*long\s+value\s*\)", source)
    assert "public static Day of(long value)" in source
    assert "public Day plusDays(long days)" in source
    assert "return new Day(value + days);" in source


def test_game_clock_owns_day_and_tick_conversions():
    source = javasrc.strip_comments(javasrc.read_java("core/GameClock"))
    assert source.count("24_000L") == 2
    assert "Day.of(server.overworld().getDayTime() / 24_000L)" in source
    assert "server.overworld().getDayTime() % 24_000L" in source
    assert "server.getTickCount() % ticks == 0" in source


def test_mail_passes_typed_day_to_its_storage_method():
    body = javasrc.method_body(javasrc.read_java("Mail"), "public static void sendTo(")
    assert "new GameClock().day(p.getServer())" in body
    assert "send(apt, day.value(), from, subject, body);" in body
    assert "getDayTime()" not in body


def test_day_and_tick_conversions_are_centralized():
    day_pattern = re.compile(r"\.getDayTime\(\)\s*/\s*24_?000L")
    tick_pattern = re.compile(r"\.getTickCount\(\)\s*%\s*(?:20|40)\b")
    for path in javasrc.JAVA_DIR.rglob("*.java"):
        if path.relative_to(javasrc.MAIN_PKG).as_posix() == "core/GameClock.java":
            continue
        source = javasrc.strip_comments(path.read_text(encoding="utf-8"))
        assert "getDayTime()" not in source, f"{path.name}: прямой доступ ко времени мира вне GameClock"
        assert not day_pattern.search(source), f"{path.name}: прямое преобразование суток вне GameClock"
        assert not tick_pattern.search(source), f"{path.name}: прямой тик-гейт 20/40 вне GameClock"


def test_rating_is_a_value_object_owned_by_the_profile():
    rating = javasrc.strip_comments(javasrc.read_java("player/Rating"))
    assert "public record Rating(int value)" in rating
    assert "STARVATION_THRESHOLD = -30" in rating
    assert "CARD_RATING = 80" in rating
    assert "public Rating plus(int delta)" in rating
    rank = javasrc.method_body(rating, "public static String rank(int rating)")
    for threshold in ("rating <= STARVATION_THRESHOLD", "rating < 0", "rating < 30", "rating < CARD_RATING"):
        assert threshold in rank

    store = javasrc.strip_comments(javasrc.read_java("core/ProfileStore"))
    assert "profile.hasStoredRating()" in javasrc.method_body(store, "saveRatings(WorldState")
    assert "d.ratings().map().put(profile.id().toString(), profile.rating().value());" in store
    assert "restoreRating(new Rating(value))" in javasrc.method_body(store, "loadRatings(WorldState")
    profile = javasrc.strip_comments(javasrc.read_java("player/PlayerProfile"))
    assert "private Rating rating;" in profile
    assert "public Rating rating()" in profile
    assert "public void changeRating(int delta)" in profile
    assert "public void restoreRating(Rating value)" in profile


def test_legacy_facades_are_gone_and_apis_live_in_their_packages():
    """Фаза 8: Party/Careers/Ledger удалены, а их работу делают core/player."""
    for name in ("Party", "Careers", "Ledger"):
        assert not javasrc.java_path(name).exists(), f"переходный фасад {name} должен быть удалён"
    access = javasrc.strip_comments(javasrc.read_java("core/PlayerAccess"))
    assert "public static boolean exempt(ServerPlayer player)" in access
    chat = javasrc.strip_comments(javasrc.read_java("core/Chat"))
    assert "public static void say(" in chat and "public static void bar(" in chat
    wallet = javasrc.strip_comments(javasrc.read_java("player/Wallet"))
    for signature in ("public static void give(", "public static int count(", "public static boolean take("):
        assert signature in wallet, f"нет {signature} в player/Wallet"
    assert "@Deprecated" not in javasrc.strip_comments(javasrc.read_java("core/MoneyJournal"))


def test_money_is_a_ruble_value_and_is_exposed_by_currency_apis():
    money = javasrc.strip_comments(javasrc.read_java("player/Money"))
    assert "public record Money(int rubles)" in money
    assert "public static Money of(int rubles)" in money
    assert "public Money plus(int amount)" in money
    assert "public Money minus(int amount)" in money

    currency = javasrc.strip_comments(javasrc.read_java("economy/Currency"))
    assert "give(ServerPlayer player, Money amount)" in currency
    assert "balanceMoney(ServerPlayer player)" in currency
    assert "Money.of(Wallet.count(player, ModItems.RUBLE))" in currency
    assert "Speculation.trySell(player, stack)" in currency
    assert "RawBuyer.sell(player, stack)" in currency
    journal = javasrc.strip_comments(javasrc.read_java("core/MoneyJournal"))
    body = javasrc.method_body(journal, "public static void add(ServerPlayer p, String text, Money amount)")
    assert "new GameClock().day(p.getServer())" in body, "день записи берётся из игровых часов"
    assert ".profile(p.getUUID()).ledger().add(day, text, amount);" in body
    assert "add(ServerPlayer p, String text, int amount)" not in journal, "целочисленной перегрузки нет"
    assert "give(ServerPlayer player, int amount)" not in currency


def test_world_owns_ticks_and_publishes_daily_event_in_legacy_order():
    world = javasrc.strip_comments(javasrc.read_java("core/SovietWorld"))
    tick = javasrc.method_body(world, "public void tick(MinecraftServer server)")
    systems = ["City.tick(server);", "Economy.tick(server, this::startDay);", "Queue.tick(server);",
               "Border.tick(server);", "Kgb.tick(server);", "Farcovshik.tick(server);",
               "Npcs.tick(server);", "Bench.tick();", "Transport.tick(server);", "Radio.tick(server);",
               "Board.tick(server);", "HonorRoll.tick(server);", "Hud.tick(server);",
               "Medals.tick(server);", "autosave(server);"]
    positions = [tick.index(call) for call in systems]
    assert positions == sorted(positions)

    constructor = javasrc.method_body(world, "public SovietWorld()")
    listeners = ["FiveYearPlan.onNewDay", "Subbotnik.onNewDay", "Housing.onNewDay", "Campaign.onNewDay"]
    assert [constructor.index(listener) for listener in listeners] == sorted(
        constructor.index(listener) for listener in listeners
    )
    economy = javasrc.strip_comments(javasrc.read_java("economy/Economy"))
    assert "onDayStarted.accept(Day.of(day));" in javasrc.method_body(
        economy, "public static void tick(MinecraftServer server, Consumer<Day> onDayStarted)"
    )
    entry = javasrc.strip_comments(javasrc.read_java("core/events/DayStarted"))
    assert "public record DayStarted(Day day)" in entry


def test_world_profiles_own_career_and_rating_state():
    world = javasrc.strip_comments(javasrc.read_java("core/SovietWorld"))
    assert "Map<UUID, PlayerProfile> profiles" in world
    assert "profiles.computeIfAbsent(id, PlayerProfile::new)" in world

    profile = javasrc.strip_comments(javasrc.read_java("player/PlayerProfile"))
    assert "private Rating rating;" in profile
    assert "private Career career;" in profile
    assert "public Career career()" in profile
    career = javasrc.strip_comments(javasrc.read_java("player/Career"))
    assert "private int stage;" in career and "private List<String> lessons" in career
    assert "public int stage()" in career
    assert "public boolean completeLesson(String id)" in career
    assert "public void submitLab(String id)" in career
    assert "public int incrementCounter(String id)" in career

    store = javasrc.strip_comments(javasrc.read_java("core/ProfileStore"))
    assert "private static final Map" not in store, "состояние хранится в профилях, а не в статике"
    assert "world.profile(UUID.fromString(e.getKey())).restoreCareer(c);" in store
    assert "profile.hasCareer()" in javasrc.method_body(store, "saveCareers(WorldState")

    ledger = javasrc.strip_comments(javasrc.read_java("player/Ledger"))
    assert "private final List<Entry> entries" in ledger
    assert "MAX_ENTRIES = 40" in ledger
    assert "entries.add(0, new Entry((int) day.value(), text, amount.rubles()));" in ledger
    assert "public List<Entry> entries()" in ledger


def test_currency_limits_belong_to_player_profiles_and_keep_the_v8_shape():
    profile = javasrc.strip_comments(javasrc.read_java("player/PlayerProfile"))
    assert "private final CurrencyState currency = new CurrencyState();" in profile
    assert "public CurrencyState currency()" in profile

    state = javasrc.strip_comments(javasrc.read_java("player/CurrencyState"))
    assert "recordTalonPurchase(Day day)" in state
    assert "recordSpeculativeSale(Day day, int requested, int dailyLimit)" in state
    assert "new long[]{purchaseDay, talonsBought}" in state
    assert "restorePurchases(long[] record)" in state

    talons = javasrc.strip_comments(javasrc.read_java("economy/Talons"))
    assert "profile.currency()" in talons
    assert "profile.currency().savedPurchases()" in talons
    assert "currency().restorePurchases(record)" in talons
    assert "public static void save(WorldState data)" in talons
    assert "public static void load(WorldState data)" in talons
    assert "data.economy().bought()" in talons, "записи лимита лежат в снимке мира"
    assert not javasrc.java_path("TalonsPersistence").exists(), "переходный адаптер влит в economy.Talons"


def test_ration_limits_and_daily_issuance_live_on_the_player_profile():
    profile = javasrc.strip_comments(javasrc.read_java("player/PlayerProfile"))
    assert "private final RationState ration = new RationState();" in profile
    assert "public RationState ration()" in profile

    state = javasrc.strip_comments(javasrc.read_java("player/RationState"))
    assert "wasIssued(Day day)" in state and "recordIssued(Day day)" in state
    assert "prepareDeficitPurchase(Day day)" in state
    assert "recordDeficitPurchase(Day day)" in state
    assert "savedDeficitPurchases()" in state and "restoreDeficitPurchases(int[] record)" in state

    economy = javasrc.strip_comments(javasrc.read_java("economy/Economy"))
    assert "private static final Map<UUID, Long> ISSUED" not in economy
    assert "private static final Map<UUID, int[]> DEFICIT_BOUGHT" not in economy
    assert "ration.recordIssued(today);" in economy
    assert "state.savedDeficitPurchases()" in economy


def test_five_year_plan_progress_lives_in_profile_and_keeps_legacy_save_map():
    profile = javasrc.strip_comments(javasrc.read_java("player/PlayerProfile"))
    assert "private final PlanState plan = new PlanState();" in profile
    assert "public PlanState plan()" in profile

    state = javasrc.strip_comments(javasrc.read_java("player/PlanState"))
    assert "addProgress(int amount)" in state
    assert "hasProgressRecord()" in state
    assert "restore(int value)" in state

    plan = javasrc.strip_comments(javasrc.read_java("economy/FiveYearPlan"))
    assert "private static final Map<UUID, Integer> PROGRESS" not in plan
    assert "profile.plan().reset()" in plan
    assert "profile.plan().progress()" in plan
    assert "d.plan().progress().put(profile.id().toString(), profile.plan().progress())" in plan
    assert "plan().restore(value)" in plan


def test_production_counters_and_ideas_live_in_the_player_profile():
    profile = javasrc.strip_comments(javasrc.read_java("player/PlayerProfile"))
    assert "private final ProductionState production = new ProductionState();" in profile
    assert "public ProductionState production()" in profile

    state = javasrc.strip_comments(javasrc.read_java("player/ProductionState"))
    prepare = javasrc.method_body(state, "public void prepareDay(long value)")
    assert "acceptedToday = 0;" in prepare and "batchProgress = 0;" in prepare
    assert "defects = 0;" not in prepare, "брак накапливается до выговора и не сбрасывается на рассвете"
    assert "savedStats()" in state and "restoreStats(int[] saved)" in state
    assert "hasIdea(String title)" in state and "addIdea(String title)" in state

    production = javasrc.strip_comments(javasrc.read_java("work/Production"))
    assert "private static final Map<UUID, int[]> STATS" not in production
    assert "private static final Map<UUID, Set<String>> PROPOSED" not in production
    assert "state.addAccepted(accepted);" in production
    assert "state.resetDefects();" in production
    assert ".production().addIdea(idea.title());" in production


def test_action_payload_parses_to_sealed_commands_without_wire_changes():
    command = javasrc.strip_comments(javasrc.read_java("ui/Command"))
    assert "sealed interface Command permits Command.Simple, Command.Argument" in command
    parse = javasrc.method_body(command, "public static Optional<Command> parse(String action, String arg)")
    assert "action.length() > 32" in parse and "value.length() > 32" in parse
    assert "new Argument(kind, value)" in parse and "new Simple(kind)" in parse

    actions = javasrc.strip_comments(javasrc.read_java("ui/Actions"))
    assert "switch (command.kind())" in actions
    assert "switch (action)" not in actions
    net = javasrc.strip_comments(javasrc.read_java("net/Net"))
    assert "record ActionPayload(String action, String arg)" in net
    assert "Command.parse(payload.action(), payload.arg())" in net


def test_housing_personal_state_is_profile_owned_with_legacy_fields_persisted():
    profile = javasrc.strip_comments(javasrc.read_java("player/PlayerProfile"))
    assert "private final HousingState housing = new HousingState();" in profile
    assert "public HousingState housing()" in profile

    state = javasrc.strip_comments(javasrc.read_java("player/HousingState"))
    assert "registerIn(int value)" in state and "unregister()" in state
    assert "recordFirstDay(long day)" in state and "restoreFirstDay(long day)" in state
    assert "orderAssigned()" in state and "requestLeaveConfirmation(long tick)" in state

    housing = javasrc.strip_comments(javasrc.read_java("Housing"))
    for legacy in ("HOME", "FIRST_DAY", "NAMES", "LEAVE_CONFIRM", "ASSIGNED"):
        assert f" {legacy} " not in housing, f"Housing.{legacy} должна быть частью PlayerProfile"
    assert "state(u).registerIn(f.id);" in housing
    assert "resident.hasFirstDay()" in housing
    assert "d.housing().firstDay().put(profile.id().toString(), resident.firstDay())" in housing
    assert "resident.markOrderAssigned()" in housing
    assert "profile.housing().reset()" in javasrc.method_body(housing, "static void load(")
    assert "resident.enqueueForHousing(order)" in housing
    assert "if (!resident.isQueuedForHousing())" in housing


def test_housing_queue_is_profile_owned_and_flats_are_world_owned():
    profile = javasrc.strip_comments(javasrc.read_java("player/PlayerProfile"))
    assert "private final HousingState housing = new HousingState();" in profile

    state = javasrc.strip_comments(javasrc.read_java("player/HousingState"))
    assert "isQueuedForHousing()" in state
    assert "enqueueForHousing(long order)" in state
    assert "clearHousingQueue()" in state

    world = javasrc.strip_comments(javasrc.read_java("core/SovietWorld"))
    assert "private final HousingRegistry housingRegistry = new HousingRegistry();" in world
    assert "public HousingRegistry housingRegistry()" in world
    assert "housingRegistry.reset(1);" in javasrc.method_body(world, "public void resetProfiles()")
    registry = javasrc.strip_comments(javasrc.read_java("core/HousingRegistry"))
    assert "private final Map<Integer, Housing.Flat> flats" in registry
    assert "allocateFlatId()" in registry
    assert "reset(int savedNextId)" in registry

    housing = javasrc.strip_comments(javasrc.read_java("Housing"))
    assert "HOUSING_QUEUE" not in housing and "FLATS" not in housing
    assert "registry().flats()" in housing
    assert "for (UUID id : HousingQueue.queuedIds()) d.housing().queue().add(id.toString())" in housing


def test_kgb_offense_count_is_profile_owned_and_keeps_legacy_save_map():
    profile = javasrc.strip_comments(javasrc.read_java("player/PlayerProfile"))
    assert "private final KgbState kgb = new KgbState();" in profile
    assert "public KgbState kgb()" in profile

    state = javasrc.strip_comments(javasrc.read_java("player/KgbState"))
    assert "recordOffense()" in state
    assert "resetOffenses()" in state
    assert "restoreOffenses(int value)" in state

    kgb = javasrc.strip_comments(javasrc.read_java("Kgb"))
    assert "OFFENSES" not in kgb
    assert "profile(id).kgb().recordOffense()" in kgb
    assert "state.hasOffenseRecord()" in kgb
    assert "d.kgb().offenses().put(profile.id().toString(), state.offenses())" in kgb
    assert "kgb().restoreOffenses(count)" in kgb
    state = javasrc.strip_comments(javasrc.read_java("persistence/WorldState"))
    assert "private Map<String, Integer> offenses" in state
    assert "public Map<String, Integer> offenses()" in state


def test_profile_state_loaders_clear_existing_state_before_restore():
    economy = javasrc.strip_comments(javasrc.read_java("economy/Economy"))
    assert "profile.ration().reset()" in javasrc.method_body(economy, "public static void load(")

    plan = javasrc.strip_comments(javasrc.read_java("economy/FiveYearPlan"))
    assert "profile.plan().reset()" in javasrc.method_body(plan, "public static void load(")

    talons = javasrc.strip_comments(javasrc.read_java("economy/Talons"))
    assert "profile.currency().reset()" in javasrc.method_body(talons, "public static void load(WorldState data)")

    production = javasrc.strip_comments(javasrc.read_java("work/Production"))
    assert "reset();" in javasrc.method_body(production, "static void load(")

    kgb = javasrc.strip_comments(javasrc.read_java("Kgb"))
    assert "profile.kgb().reset()" in javasrc.method_body(kgb, "static void load(")


def test_brigades_are_world_owned_and_keep_legacy_save_shape():
    world = javasrc.strip_comments(javasrc.read_java("core/SovietWorld"))
    assert "Map<Class<?>, Object> registries" in world
    assert "public <T> T registry(Class<T> type, Supplier<? extends T> factory)" in world
    assert "registries.clear();" in javasrc.method_body(world, "public void resetProfiles()")

    registry = javasrc.strip_comments(javasrc.read_java("work/BrigadeRegistry"))
    assert "private final Map<String, Brigade> brigades = new LinkedHashMap<>();" in registry
    assert "public Map<String, Brigade> snapshot()" in registry

    brigade = javasrc.strip_comments(javasrc.read_java("work/Brigade"))
    for declaration in ("private String name", "private UUID leader", "private Set<String> members",
                        "private int rating", "private int wins"):
        assert declaration in brigade
    assert "public List<String> members()" in brigade
    assert "public String name()" in brigade

    brigades = javasrc.strip_comments(javasrc.read_java("work/Brigades"))
    assert "SovietWorld.active().registry(BrigadeRegistry.class, BrigadeRegistry::new)" in brigades
    assert "d.brigades().map().putAll(registry().snapshot())" in brigades
    assert "public static void save(WorldState d)" in brigades
    state = javasrc.strip_comments(javasrc.read_java("persistence/WorldState"))
    assert "Map<String, Brigade> brigades" in state
    assert "public Map<String, Brigade> map()" in state
    world = javasrc.strip_comments(javasrc.read_java("core/SovietWorld"))
    assert "Brigades.load(state)" in world and "Brigades.save(state)" in world


def test_education_session_and_retry_state_belong_to_player_profiles():
    profile = javasrc.strip_comments(javasrc.read_java("player/PlayerProfile"))
    assert "private final EducationState education = new EducationState();" in profile
    assert "public EducationState education()" in profile

    state = javasrc.strip_comments(javasrc.read_java("player/EducationState"))
    assert "private PersonalSession activeSession;" in state
    assert "lessonRetryAt(String lessonId)" in state
    assert "recordTruancy(long day)" in state

    session = javasrc.strip_comments(javasrc.read_java("education/ExamSession"))
    assert "implements PersonalSession" in session
    assert "isExpired(long now)" in session
    assert "boolean answer(int choice)" in session
    assert "SessionKind kind()" in session

    education = javasrc.strip_comments(javasrc.read_java_family("education/Education"))
    assert "SESSIONS" not in education and "LESSON_RETRY =" not in education and "TRUANCY =" not in education
    assert "profile(id).education().activeSession()" in education


def test_transport_return_deadline_is_profile_owned():
    profile = javasrc.strip_comments(javasrc.read_java("player/PlayerProfile"))
    assert "private final TransportState transport = new TransportState();" in profile
    assert "public TransportState transport()" in profile

    state = javasrc.strip_comments(javasrc.read_java("player/TransportState"))
    assert "returnAtTick = -1" in state
    assert "public void depart(long returnAtTick)" in state
    assert "public void returnToCity()" in state

    transport = javasrc.strip_comments(javasrc.read_java("world/Transport"))
    assert "RETURN_AT" not in transport
    assert "Train.ride(player, argument)" in transport
    train = javasrc.strip_comments(javasrc.read_java("world/Train"))
    assert ".transport().depart(" in train
    tick = javasrc.method_body(train, "public static void tick(")
    assert "for (var profile : SovietWorld.active().profiles())" in tick
    assert "server.getPlayerList().getPlayer(profile.id())" in tick
    assert "travel.returnToCity();" in tick


def test_transport_is_split_without_renaming_legacy_save_fields():
    facade = javasrc.strip_comments(javasrc.read_java("world/Transport"))
    station = javasrc.strip_comments(javasrc.read_java("world/Station"))
    train = javasrc.strip_comments(javasrc.read_java("world/Train"))
    town = javasrc.strip_comments(javasrc.read_java("world/Town"))
    data = javasrc.strip_comments(javasrc.read_java("persistence/WorldState"))

    assert "Station.ensureStation(server)" in facade
    assert "Town.ensureTownReady(server)" in facade
    for old_entry_point in (
        "open(ServerPlayer player)",
        "ride(ServerPlayer player, String argument)",
        "tick(MinecraftServer server)",
        "ensureStation(MinecraftServer server)",
        "ensureTownReady(MinecraftServer server)",
        "journalLines(ServerPlayer player)",
        "reset()",
        "save(WorldState data)",
        "load(WorldState data)",
    ):
        assert old_entry_point in facade, f"Transport facade lost {old_entry_point}"
    for old_constant in (
        "TRAIN_FARE_TALON = Train.TRAIN_FARE_TALON",
        "TRAIN_FARE_RUBLE = Train.TRAIN_FARE_RUBLE",
        "TRAIN_DAYS = Train.TRAIN_DAYS",
        "TRAIN_STAY_TICKS = Train.TRAIN_STAY_TICKS",
        "TRAIN_DISTANCE = Train.TRAIN_DISTANCE",
        "STATION_Z = Station.STATION_Z",
        "TALON_PRICE = Station.TALON_PRICE",
        "TALON_DAILY = Station.TALON_DAILY",
    ):
        assert old_constant in facade, f"Transport facade lost constant {old_constant}"
    assert "Town.TRAIN_DISTANCE" not in train  # the train keeps the existing 1200-block rule
    assert "TRAIN_DISTANCE = 1200" in train
    assert "private static void niceHouse(" in town and "Station.building(" in town
    assert "STATION_VERSION = 4" in station and "TOWN_VERSION = 4" in town
    for field in ("townVersion", "stationVersion", "trainX", "trainY", "trainZ"):
        assert re.search(r"\b" + field + r"\b", data), f"legacy JSON field {field} was removed"
    assert "data.city().townVersion(townVersion);" in town
    assert "data.city().stationVersion(stationVersion);" in station


def test_domino_table_and_session_registries_belong_to_the_world():
    tables = javasrc.strip_comments(javasrc.read_java("world/domino/DominoTables"))
    sessions = javasrc.strip_comments(javasrc.read_java("world/domino/DominoSessions"))
    bench = javasrc.strip_comments(javasrc.read_java("Bench"))
    world = javasrc.strip_comments(javasrc.read_java("core/SovietWorld"))

    assert "private final Map<BlockPos, DominoGame> tables = new HashMap<>();" in tables
    assert "private final Map<UUID, DominoGame> sessions = new HashMap<>();" in sessions
    assert "registry(DominoTables.class, DominoTables::new)" in bench
    assert "registry(DominoSessions.class, DominoSessions::new)" in bench
    assert "private static final Map<BlockPos, DominoGame> TABLES" not in bench
    assert "private static final Map<UUID, DominoGame> SESSION" not in bench
    assert "registries.clear();" in world
