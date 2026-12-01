package ru.sovietcraft.core;

import ru.sovietcraft.Careers;
import ru.sovietcraft.Ledger;
import ru.sovietcraft.Mail;
import ru.sovietcraft.Party;
import ru.sovietcraft.Posters;
import ru.sovietcraft.TalonsPersistence;
import ru.sovietcraft.education.Education;
import ru.sovietcraft.work.Brigades;
import ru.sovietcraft.work.Production;

import ru.sovietcraft.net.Hud;

import ru.sovietcraft.Campaign;
import ru.sovietcraft.city.City;
import ru.sovietcraft.city.CityFlats;
import ru.sovietcraft.economy.Economy;
import ru.sovietcraft.Farcovshik;
import ru.sovietcraft.economy.FiveYearPlan;
import ru.sovietcraft.HonorRoll;
import ru.sovietcraft.Housing;
import ru.sovietcraft.Kgb;
import ru.sovietcraft.Npcs;
import ru.sovietcraft.Queue;
import ru.sovietcraft.Radio;
import ru.sovietcraft.Subbotnik;
import ru.sovietcraft.world.Transport;
import ru.sovietcraft.Board;
import ru.sovietcraft.Bench;
import ru.sovietcraft.Border;
import ru.sovietcraft.Medals;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import ru.sovietcraft.core.events.DayStarted;
import ru.sovietcraft.persistence.JsonStateStore;
import ru.sovietcraft.persistence.Migrations;
import ru.sovietcraft.persistence.WorldState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.function.Supplier;
import ru.sovietcraft.player.Career;
import ru.sovietcraft.player.PlayerProfile;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Корень агрегата одного мира: часы, события, профили игроков и порядок системных тиков. */
public final class SovietWorld {
    private static volatile SovietWorld active;

    private final GameClock clock = new GameClock();
    private final EventBus events = new EventBus();
    private final HousingRegistry housingRegistry = new HousingRegistry();
    private final CityFlats cityFlats = new CityFlats();
    private final Map<Class<?>, Object> registries = new HashMap<>();
    private final Map<UUID, PlayerProfile> profiles = new HashMap<>();
    private static final int AUTOSAVE_TICKS = 6000; // 5 минут, как в прежнем Persistence
    private static final Logger LOG = LoggerFactory.getLogger("sovietcraft");

    private int nextCase = 1;
    private MinecraftServer tickingServer;
    private boolean loaded;

    /** Создаёт корень мира и подписывает ежедневные системы в исходном порядке. */
    public SovietWorld() {
        events.subscribe(DayStarted.class, event -> FiveYearPlan.onNewDay(tickingServer, event.day().value()));
        events.subscribe(DayStarted.class, event -> Subbotnik.onNewDay(tickingServer, event.day().value()));
        events.subscribe(DayStarted.class, event -> Housing.onNewDay(tickingServer, event.day().value()));
        events.subscribe(DayStarted.class, event -> Campaign.onNewDay(tickingServer, event.day().value()));
    }

    /** Устанавливает единственный корень, созданный Fabric bootstrap. */
    public static void install(SovietWorld world) {
        active = Objects.requireNonNull(world);
    }

    /** Возвращает корень, установленный точкой входа Fabric. */
    public static SovietWorld active() {
        SovietWorld world = active;
        if (world == null) throw new IllegalStateException("SovietWorld has not been installed");
        return world;
    }

    /** Возвращает часы мира. */
    public GameClock clock() {
        return clock;
    }

    /** Возвращает шину событий мира. */
    public EventBus events() {
        return events;
    }

    /** Возвращает мировой реестр квартир и жилых домов. */
    public HousingRegistry housingRegistry() {
        return housingRegistry;
    }

    /** Возвращает рассчитанные квартиры городской планировки для этого мира. */
    public CityFlats cityFlats() {
        return cityFlats;
    }

    /** Возвращает или создаёт типизированный реестр, принадлежащий этому миру. */
    public <T> T registry(Class<T> type, Supplier<? extends T> factory) {
        return type.cast(registries.computeIfAbsent(type, ignored -> factory.get()));
    }

    /** Возвращает или создаёт профиль игрока. */
    public PlayerProfile profile(UUID id) {
        return profiles.computeIfAbsent(id, PlayerProfile::new);
    }

    /** Присваивает номер дела при первом входе и обновляет сохранённое имя игрока. */
    public void ensureCase(ServerPlayer player) {
        Career career = profile(player.getUUID()).career();
        if (career.caseNo() == 0) career.setCaseNo(nextCaseNumber());
        career.setName(player.getGameProfile().getName());
    }

    /** Возвращает лучших по числу сданных уроков для доски почёта. */
    public List<Career> topCareersByLessons(int limit) {
        return profiles.values().stream()
            .filter(PlayerProfile::hasCareer)
            .map(PlayerProfile::career)
            .filter(career -> career.lessonCount() > 0)
            .sorted(java.util.Comparator.comparingInt(Career::lessonCount).reversed()
                .thenComparingInt(Career::caseNo))
            .limit(Math.max(0, limit))
            .toList();
    }

    /** Возвращает снимок известных профилей, не раскрывая изменяемую карту. */
    public Collection<PlayerProfile> profiles() {
        return List.copyOf(profiles.values());
    }

    /** Сбрасывает профили перед загрузкой другого мира в том же процессе. */
    public void resetProfiles() {
        profiles.clear();
        housingRegistry.reset(1);
        cityFlats.clear();
        registries.clear();
        nextCase = 1;
    }

    /** Возвращает следующий номер дела и увеличивает последовательность. */
    public int nextCaseNumber() {
        return nextCase++;
    }

    /** Возвращает значение нумератора для сохранения. */
    public int nextCaseValue() {
        return nextCase;
    }

    /** Сохраняет следующее значение нумератора после загрузки. */
    public void setNextCaseNumber(int value) {
        nextCase = Math.max(1, value);
    }

    /** Выполняет системы в том же порядке, в каком они работали в Fabric tick callback. */
    public void tick(MinecraftServer server) {
        tickingServer = server;
        City.tick(server);
        Economy.tick(server, this::startDay);
        Queue.tick(server);
        Border.tick(server);
        Kgb.tick(server);
        Farcovshik.tick(server);
        Npcs.tick(server);
        Bench.tick();
        Transport.tick(server);
        Radio.tick(server);
        Board.tick(server);
        HonorRoll.tick(server);
        Hud.tick(server);
        Medals.tick(server);
        autosave(server);
    }

    /** Загружает состояние мира из файла, применяет миграции и раздаёт подсостояния системам. */
    public void load(MinecraftServer server) {
        WorldState state = JsonStateStore.load(server).orElseGet(SovietWorld::freshState);
        Migrations.apply(state);

        resetProfiles();
        try {
            Party.load(state);
            Housing.load(state);
            Economy.load(state);
            FiveYearPlan.load(state);
            Subbotnik.load(state);
            Kgb.load(state);
            TalonsPersistence.load(state);
            Careers.load(state);
            Ledger.load(state);
            Brigades.load(state);
            Production.load(state);
            Campaign.load(state);
            Transport.load(state);
            Mail.load(state);
            Bench.load(state);
            Posters.load(state);
            Radio.reset();
            Education.reset();
            Hud.reset();
            Npcs.reset();
            City.load(state);
            Queue.reset();
            Border.reset();
            Farcovshik.reset();
            Transport.reset();
        } catch (RuntimeException e) {
            LOG.error("SovietCraft: ошибка при разборе состояния", e);
        }
        loaded = true;
        LOG.info("SovietCraft: состояние загружено ({} прописок-квартир, {} игроков в рейтинге)",
            state.housing().flats().size(), state.ratings().map().size());
    }

    /** Собирает подсостояния систем и записывает файл мира; до загрузки ничего не пишет. */
    public void save(MinecraftServer server) {
        if (!loaded) return;
        WorldState state = freshState();
        Party.save(state);
        Housing.save(state);
        Economy.save(state);
        FiveYearPlan.save(state);
        Subbotnik.save(state);
        Kgb.save(state);
        TalonsPersistence.save(state);
        Careers.save(state);
        Ledger.save(state);
        Brigades.save(state);
        Production.save(state);
        Campaign.save(state);
        Transport.save(state);
        Mail.save(state);
        Bench.save(state);
        Posters.save(state);
        City.save(state);
        JsonStateStore.save(server, state);
    }

    /** Сохраняет мир при остановке сервера и освобождает радиостанции. */
    public void onStopping(MinecraftServer server) {
        save(server);
        Radio.clearAll();
        loaded = false;
    }

    /** Новое состояние мира всегда записывается в актуальной версии файла. */
    private static WorldState freshState() {
        WorldState state = new WorldState();
        state.version(Migrations.CURRENT_VERSION);
        return state;
    }

    /** Автосохранение раз в пять минут. */
    private void autosave(MinecraftServer server) {
        if (server.getTickCount() % AUTOSAVE_TICKS == 0) save(server);
    }

    /** Публикует ежедневное событие с сохранением порядка подписок. */
    private void startDay(Day day) {
        events.publish(new DayStarted(day));
    }
}
