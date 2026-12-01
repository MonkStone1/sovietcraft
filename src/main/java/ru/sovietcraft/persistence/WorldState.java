package ru.sovietcraft.persistence;


import ru.sovietcraft.Mail;
import ru.sovietcraft.player.Career;
import ru.sovietcraft.Ledger;
import ru.sovietcraft.work.Brigade;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Состояние мира в формате файла {@code sovietcraft_state.json}.
 *
 * <p>JSON-контракт не меняется: все поля остаются плоскими и с прежними именами.
 * Подсостояния систем сгруппированы в секции-представления ({@link HousingSection},
 * {@link EconomySection}, …): система пишет и читает только своё подсостояние,
 * поэтому «плоский мешок» больше не является публичным API хранилища.</p>
 */
public final class WorldState {
    // Порядок полей повторяет прежний Persistence.Data: файл остаётся байт-в-байт совместимым.
    private Map<String, Integer> rating = new HashMap<>();

    private int nextFlatId = 1;
    private List<Flat> flats = new ArrayList<>();
    private Map<String, Long> firstDay = new HashMap<>();
    private Map<String, String> names = new HashMap<>();

    private Map<String, Long> issued = new HashMap<>();
    private long currentDay = -1;
    private String deficit = null;

    private String planResource = null;
    private String planGood = null;
    private long planStart = -1;
    private Map<String, Integer> planProgress = new HashMap<>();

    private boolean subbotnikActive = false;
    private Map<String, List<Long>> planted = new HashMap<>();

    private Map<String, Integer> offenses = new HashMap<>();
    private Map<String, long[]> bought = new HashMap<>();
    private Map<String, int[]> deficitBought = new HashMap<>();
    private Map<String, Career> careers = new HashMap<>();

    private int version = 0;
    private int cityState = 0;
    private int cityX, cityY, cityZ, cityStep;
    private List<String> assigned = new ArrayList<>();

    private Map<String, List<Ledger.Entry>> ledger = new HashMap<>();
    private int nextCase = 1;
    private int planNo = 0;

    private List<String> housingQueue = new ArrayList<>();

    private Map<String, Brigade> brigades = new HashMap<>();
    private Map<String, int[]> productionStats = new HashMap<>();
    private Map<String, List<String>> proposed = new HashMap<>();

    private Map<Integer, List<Mail.Letter>> mail = new HashMap<>();
    private Map<String, Long> benchDay = new HashMap<>();
    private Map<String, Integer> benchCount = new HashMap<>();
    private Map<String, Long> posterDay = new HashMap<>();
    private int cityExtras = 0;

    private int lastCongress = 0;
    private int lastReform;
    private int townVersion;
    private int stationVersion;
    private int trainX, trainY, trainZ;

    private final transient RatingsSection ratings = new RatingsSection();
    private final transient HousingSection housing = new HousingSection();
    private final transient EconomySection economy = new EconomySection();
    private final transient PlanSection plan = new PlanSection();
    private final transient SubbotnikSection subbotnik = new SubbotnikSection();
    private final transient KgbSection kgb = new KgbSection();
    private final transient CareersSection careersSection = new CareersSection();
    private final transient LedgerSection ledgerSection = new LedgerSection();
    private final transient BrigadesSection brigadesSection = new BrigadesSection();
    private final transient ProductionSection production = new ProductionSection();
    private final transient CampaignSection campaign = new CampaignSection();
    private final transient MailSection mailSection = new MailSection();
    private final transient BenchSection bench = new BenchSection();
    private final transient PostersSection posters = new PostersSection();
    private final transient CitySection city = new CitySection();

    /** Одна квартира в прежнем формате сохранения: имена полей менять нельзя. */
    public static final class Flat {
        public int id, x, y, z;
        public int capacity = 5;
        public String label;
        public List<String> residents = new ArrayList<>();

        /** Конструктор для Gson. */
        public Flat() { }
    }

    /** Секция рейтинга: по одному числу на игрока. */
    public final class RatingsSection {
        private RatingsSection() { }
        /** Карта рейтингов в формате сохранения. */
        public Map<String, Integer> map() { return rating; }
    }

    /** Секция жилья: квартиры, первые сутки прописки и очередь. */
    public final class HousingSection {
        private HousingSection() { }
        /** Следующий свободный идентификатор квартиры. */
        public int nextFlatId() { return nextFlatId; }
        /** Задаёт следующий идентификатор квартиры. */
        public void nextFlatId(int value) { nextFlatId = value; }
        /** Все квартиры мира. */
        public List<Flat> flats() { return flats; }
        /** Первые сутки прописки по игрокам. */
        public Map<String, Long> firstDay() { return firstDay; }
        /** Сохранённые имена жильцов. */
        public Map<String, String> names() { return names; }
        /** Кто получал ордер. */
        public List<String> assigned() { return assigned; }
        /** Очередь на жильё в порядке подачи. */
        public List<String> queue() { return housingQueue; }
    }

    /** Секция экономики: пайки, дефицит и лимиты покупок. */
    public final class EconomySection {
        private EconomySection() { }
        /** День последней выдачи пайка по игрокам. */
        public Map<String, Long> issued() { return issued; }
        /** Номер текущих суток мира. */
        public long currentDay() { return currentDay; }
        /** Запоминает текущие сутки. */
        public void currentDay(long value) { currentDay = value; }
        /** Идентификатор дефицитного товара дня. */
        public String deficit() { return deficit; }
        /** Запоминает дефицитный товар дня. */
        public void deficit(String value) { deficit = value; }
        /** Купленный дефицит: {день, количество}. */
        public Map<String, int[]> deficitBought() { return deficitBought; }
        /** Купленные талоны по игрокам. */
        public Map<String, long[]> bought() { return bought; }
    }

    /** Секция пятилетки: задача, сроки и личный прогресс. */
    public final class PlanSection {
        private PlanSection() { }
        /** Ресурс текущей задачи. */
        public String resource() { return planResource; }
        /** Задаёт ресурс текущей задачи. */
        public void resource(String value) { planResource = value; }
        /** Подтип изделий для задачи GOODS. */
        public String good() { return planGood; }
        /** Задаёт подтип изделий. */
        public void good(String value) { planGood = value; }
        /** Сутки объявления задачи. */
        public long start() { return planStart; }
        /** Задаёт сутки объявления задачи. */
        public void start(long value) { planStart = value; }
        /** Личный прогресс по игрокам. */
        public Map<String, Integer> progress() { return planProgress; }
        /** Номер пятилетки. */
        public int number() { return planNo; }
        /** Задаёт номер пятилетки. */
        public void number(int value) { planNo = value; }
    }

    /** Секция субботника: активность и посадки. */
    public final class SubbotnikSection {
        private SubbotnikSection() { }
        /** Идёт ли субботник. */
        public boolean active() { return subbotnikActive; }
        /** Задаёт активность субботника. */
        public void active(boolean value) { subbotnikActive = value; }
        /** Посаженные саженцы по игрокам. */
        public Map<String, List<Long>> planted() { return planted; }
    }

    /** Секция КГБ: нарушения по игрокам. */
    public final class KgbSection {
        private KgbSection() { }
        /** Счётчик нарушений по игрокам. */
        public Map<String, Integer> offenses() { return offenses; }
    }

    /** Секция карьер: уроки, степени и номера дел. */
    public final class CareersSection {
        private CareersSection() { }
        /** Карьеры по идентификаторам игроков. */
        public Map<String, Career> map() { return careers; }
        /** Следующий номер дела. */
        public int nextCase() { return nextCase; }
        /** Задаёт следующий номер дела. */
        public void nextCase(int value) { nextCase = value; }
    }

    /** Секция журнала рублей. */
    public final class LedgerSection {
        private LedgerSection() { }
        /** Записи журнала по игрокам. */
        public Map<String, List<Ledger.Entry>> map() { return ledger; }
    }

    /** Секция бригад. */
    public final class BrigadesSection {
        private BrigadesSection() { }
        /** Бригады по названиям. */
        public Map<String, Brigade> map() { return brigades; }
    }

    /** Секция цеха: приёмка и рацпредложения. */
    public final class ProductionSection {
        private ProductionSection() { }
        /** Статистика приёмки по игрокам. */
        public Map<String, int[]> stats() { return productionStats; }
        /** Внедрённые рацпредложения по игрокам. */
        public Map<String, List<String>> proposed() { return proposed; }
    }

    /** Секция кампаний: съезды и реформы. */
    public final class CampaignSection {
        private CampaignSection() { }
        /** Номер пятилетки последнего съезда. */
        public int lastCongress() { return lastCongress; }
        /** Задаёт номер последнего съезда. */
        public void lastCongress(int value) { lastCongress = value; }
        /** Сутки последних реформ. */
        public int lastReform() { return lastReform; }
        /** Задаёт сутки последних реформ. */
        public void lastReform(int value) { lastReform = value; }
    }

    /** Секция почты: письма по номерам квартир. */
    public final class MailSection {
        private MailSection() { }
        /** Ящики с письмами. */
        public Map<Integer, List<Mail.Letter>> boxes() { return mail; }
    }

    /** Секция лавочки: дни и маски полученных бонусов. */
    public final class BenchSection {
        private BenchSection() { }
        /** День последних бонусов по игрокам. */
        public Map<String, Long> days() { return benchDay; }
        /** Маска полученных за день бонусов. */
        public Map<String, Integer> counts() { return benchCount; }
    }

    /** Секция плакатов. */
    public final class PostersSection {
        private PostersSection() { }
        /** День последнего бонуса по игрокам. */
        public Map<String, Long> days() { return posterDay; }
    }

    /** Секция города, посёлка и поезда. */
    public final class CitySection {
        private CitySection() { }
        /** Состояние стройки: 0 нет, 1 строится, 2 готов, 3 пропущен. */
        public int state() { return cityState; }
        /** Задаёт состояние стройки. */
        public void state(int value) { cityState = value; }
        /** Координата X начала города. */
        public int x() { return cityX; }
        /** Задаёт координату X. */
        public void x(int value) { cityX = value; }
        /** Координата Y начала города. */
        public int y() { return cityY; }
        /** Задаёт координату Y. */
        public void y(int value) { cityY = value; }
        /** Координата Z начала города. */
        public int z() { return cityZ; }
        /** Задаёт координату Z. */
        public void z(int value) { cityZ = value; }
        /** Номер шага стройки. */
        public int step() { return cityStep; }
        /** Задаёт номер шага стройки. */
        public void step(int value) { cityStep = value; }
        /** Версия достроек города. */
        public int extras() { return cityExtras; }
        /** Задаёт версию достроек. */
        public void extras(int value) { cityExtras = value; }
        /** Версия постройки посёлка. */
        public int townVersion() { return townVersion; }
        /** Задаёт версию посёлка. */
        public void townVersion(int value) { townVersion = value; }
        /** Версия постройки вокзала. */
        public int stationVersion() { return stationVersion; }
        /** Задаёт версию вокзала. */
        public void stationVersion(int value) { stationVersion = value; }
        /** Координата X поезда. */
        public int trainX() { return trainX; }
        /** Задаёт координату X поезда. */
        public void trainX(int value) { trainX = value; }
        /** Координата Y поезда. */
        public int trainY() { return trainY; }
        /** Задаёт координату Y поезда. */
        public void trainY(int value) { trainY = value; }
        /** Координата Z поезда. */
        public int trainZ() { return trainZ; }
        /** Задаёт координату Z поезда. */
        public void trainZ(int value) { trainZ = value; }
    }

    /** Версия формата файла. */
    public int version() { return version; }
    /** Задаёт версию формата файла. */
    public void version(int value) { version = value; }
    /** Мир создан до появления города. */
    public boolean isLegacyPreCity() { return version < 6; }

    /** Подсостояние рейтинга. */
    public RatingsSection ratings() { return ratings; }
    /** Подсостояние жилья. */
    public HousingSection housing() { return housing; }
    /** Подсостояние экономики. */
    public EconomySection economy() { return economy; }
    /** Подсостояние пятилетки. */
    public PlanSection plan() { return plan; }
    /** Подсостояние субботника. */
    public SubbotnikSection subbotnik() { return subbotnik; }
    /** Подсостояние КГБ. */
    public KgbSection kgb() { return kgb; }
    /** Подсостояние карьер. */
    public CareersSection careers() { return careersSection; }
    /** Подсостояние журнала рублей. */
    public LedgerSection ledger() { return ledgerSection; }
    /** Подсостояние бригад. */
    public BrigadesSection brigades() { return brigadesSection; }
    /** Подсостояние цеха. */
    public ProductionSection production() { return production; }
    /** Подсостояние кампаний. */
    public CampaignSection campaign() { return campaign; }
    /** Подсостояние почты. */
    public MailSection mail() { return mailSection; }
    /** Подсостояние лавочки. */
    public BenchSection bench() { return bench; }
    /** Подсостояние плакатов. */
    public PostersSection posters() { return posters; }
    /** Подсостояние города и транспорта. */
    public CitySection city() { return city; }

    /** Заполняет отсутствующие в старом файле коллекции, как это делала прежняя загрузка. */
    public void normalizeCollections() {
        if (rating == null) rating = new HashMap<>();
        if (flats == null) flats = new ArrayList<>();
        if (firstDay == null) firstDay = new HashMap<>();
        if (names == null) names = new HashMap<>();
        if (issued == null) issued = new HashMap<>();
        if (planProgress == null) planProgress = new HashMap<>();
        if (planted == null) planted = new HashMap<>();
        if (offenses == null) offenses = new HashMap<>();
        if (bought == null) bought = new HashMap<>();
        if (careers == null) careers = new HashMap<>();
        if (assigned == null) assigned = new ArrayList<>();
        if (ledger == null) ledger = new HashMap<>();
        if (housingQueue == null) housingQueue = new ArrayList<>();
        if (mail == null) mail = new HashMap<>();
        if (benchDay == null) benchDay = new HashMap<>();
        if (benchCount == null) benchCount = new HashMap<>();
        if (posterDay == null) posterDay = new HashMap<>();
        if (brigades == null) brigades = new HashMap<>();
        if (productionStats == null) productionStats = new HashMap<>();
        if (proposed == null) proposed = new HashMap<>();
        if (deficitBought == null) deficitBought = new HashMap<>();
    }
}
