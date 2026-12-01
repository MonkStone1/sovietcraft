# Распутывание лапши: план рефакторинга SovietCraft

> Статус на 2026-12-01: **фазы 5, 6, 7 и 8 завершены.** Геометрия, шрифт,
> строительные операции, квартиры, транспорт и реестры домино разделены по доменным
> классам, UI/команды/сохранения собраны в `ui`, `net`, `persistence` и `core`,
> клиент разложен на мелкие классы, а зачистка убрала `@Deprecated`-фасады,
> `static`-коллекции и белые списки в тестах гигиены. Крупные классы разрезаны:
> `CityBuilder` 786 → 130, `DominoGame` 763 → 228, `Education` 1334 → 109
> (плюс домены рядом). Изменения сохраняют игровой процесс, wire-контракт
> и legacy-формат `sovietcraft_state.json`. Java-сборка проверяется в CI
> (`gradle build`: компиляция + `check` + jar): на ветке фазы 8 она зелёная.
>
> Уже перенесены часы/value-типы и профильные карьера, рейтинг, валюта,
> пайки, пятилетка, производство, часть жилья, образовательные сессии и
> временное состояние поездки. `Jobs` и `FiveYearPlan` находятся в доменных
> пакетах; команды UI типизированы, а сетевой payload по-прежнему состоит из
> `action` и `arg`. Учителя вынесены в реестр, счётчик нарушений КГБ профильный,
> очередь жилья — упорядоченные профильные записи, квартиры — реестр мира.
> Legacy-поля сохранения оставлены для совместимого чтения и записи.
>
> Как пользоваться: фазы идут строго по порядку, каждая — набор
> маленьких PR-ов с зелёными тестами. Не прыгать через фазы: фаза N
> опирается на абстракции из фазы N−1.

---

## 0. Коротко

| Сейчас | После рефакторинга |
|---|---|
| ~50 классов в одном пакете `ru.sovietcraft`, 12 607 строк | Пакеты по доменам: `core`, `player`, `economy`, `education`, `city`, `ui`, `persistence`, `client` |
| Всё — `public final class` со статическими методами и статическими `Map<UUID, …>` | Объекты с состоянием: `SovietWorld` (мир), `PlayerProfile` (игрок), сервисы-системы как экземпляры |
| Публичные мутабельные поля: `Careers.Career.stage`, `Brigade.B.members`, `Persistence.Data.*` | Инкапсуляция: приватные поля + методы с проверками (`profile.completeLesson(id)`, `flat.addResident(id)`) |
| Строки вместо типов: `Actions` — `switch` по строкам, должность/факультет/бригада — `String`, счётчики медалей — `String`-ключи | Типы: `enum Job/Faculty`, `sealed Command`, `Action` enum, `MedalCounter` enum, value-объекты `Money/Day/Rating` |
| `Party` — бог-утилита (рейтинг + инвентарь + чат + `exempt`), `Persistence.Data` — бог-DTO на 30+ полей | `Rating`, `Wallet/Inventory`, `Chat`, `PlayerAccess` — отдельные маленькие классы; `WorldState` — агрегат с подсостояниями |
| Скрытая оркестрация: `Economy.tick` дёргает `FivePlan/Subbotnik/Housing/Campaign.onNewDay` | Явный `DailyCycle` / шина событий: `world.events.publish(new DayStarted(day))` |
| UI смешан с логикой: каждый класс строит `Panel` и зовёт `Ui.send` | `PanelBuilder` + команды; сервисы возвращают `Panel`, отправкой занимается один `Ui` |
| Тесты — python, читают Java как текст и ломаются от любого переименования | Тесты обновляются в том же PR, что и переименование; постепенно — юнит-тесты на чистую логику без Minecraft |

Главное правило всего плана: **каждый шаг — поведение не меняется**.
Если PR меняет баланс, цены, тексты, геометрию города или формат
` sovietcraft_state.json` — это не рефакторинг, а фича, и ему место
в отдельном PR.

---

## 1. Диагноз: что именно «лапша»

Замерено по текущему дереву (`src/main/java`, 12 607 строк, 50 файлов
в одном пакете + `blocks/` + `client/`).

### 1.1. Глобальное статическое состояние

Почти каждый класс держит свои `private static final Map<UUID, …>`:

```
Party.RATING, Careers.MAP, Ledger.MAP, Housing.FLATS/HOME/FIRST_DAY/NAMES/… (7 карт),
Currency.SPEC_SOLD/BOUGHT, Economy.ISSUED/DEFICIT_BOUGHT, Education.SESSIONS/LESSON_RETRY/TRUANCY,
Kgb.PENDING/ANNOUNCED/RADIO_WARNED/DENOUNCER/DONOS_COOLDOWN/OFFENSES (6 карт),
FivePlan.PROGRESS, Brigade.MAP, Production.STATS/PROPOSED, Mail.BOXES/OPENED,
Bench.DAY/USED/TABLES/SESSION, Border.PASS_UNTIL/END_PENDING, Radio.RADIOS/HEARD, …
```

Следствия:

- состояние нельзя создать «для теста» или второго мира — оно одно на JVM;
- `Persistence.load/save` вынужден вручную перебирать 20+ подсистем
  (`Party.load(d); Housing.load(d); Economy.load(d); …`);
- легко забыть `reset()` при загрузке (сейчас это делается списком
  в `Persistence.load` — и список уже расходится с `save`: `Transport.reset()`
  вызывается дважды, `Radio.reset()`/`Education.reset()` без парного `save`).

### 1.2. Классы-боги

| Класс | Строк | Что внутри одновременно |
|---|---|---|
| `Education` | 1 379 | `enum Faculty/Stage/Postgrad`, сессия экзамена, уроки, аспирантура, курсы, шпаргалки, панели, экономика (цены), `TRUANCY` |
| `CityBuild` | 1 046 | константы геометрии, палитра блоков, пиксельный шрифт 3×5, построение зданий, тестовые хелперы `yardPlacementsForTest()` |
| `JournalScreen` (client) | 925 | раскладка, рендер, анимация, звуки, скролл, портрет, печать |
| `Exams` | 874 | конспекты (тексты), банки вопросов, `record Lesson/Q` — данные + доступ |
| `DominoGame` | 706 | правила, боты, сетка сукна, лобби, круги — при этом единственный настоящий объектно-ориентированный класс, но `Bench` хранит его в статических картах |
| `Transport` | 624 | вокзал, поезд, посёлок, билеты, панели, стройка |
| `PanelScreen` (client) | 615 | обычная панель + домино с drag-and-drop в одном экране |
| `City` | 531 | оркестрация стройки, шаги-`Runnable`, квартиры, достройки (`extras`), спавн, тики |
| `Housing` | 429 | квартиры, прописка, очередь, зарплата, квартплата, коммуналка, пенсия, соседи, ежедневный цикл |

### 1.3. Бог-утилиты и скрытые связи

- `Party` используется в **32 файлах** (608 перекрёстных ссылок на
  `Party./Careers./Currency./Ledger./Persistence.Data` суммарно).
  Внутри `Party` — рейтинг, инвентарь (`give/count/take`), чат
  (`say/bar`), `exempt()`, константы рейтинга. Любой класс, которому
  нужен чат, тянет за собой рейтинг и инвентарь.
- `Careers.Career` — публичный мешок полей (`stage`, `degrees`, `rank`,
  `seniority`, `reprimands`, `postgrad`, `lessons`, `attempts`, `labs`,
  `diplomaWorks`, `medals`, `counters`, …). Поля мутируют напрямую
  из `Jobs`, `Education`, `Brigade`, `Medals`, `JournalBuilder` —
  инварианты (например, `rank ∈ 1..6`) проверяются только в `load()`.
- `Persistence.Data` — мешок на ~30 полей от всех подсистем сразу.
  Добавить поле в подсистему = править общий DTO + `load` + `save` + миграции.
- Циклы: `Jobs → Education.Faculty`, `Education → Careers`, `Careers → Exams → Education`,
  `FivePlan → Jobs.multiplier → FivePlan.Resource`, `Currency → Economy.deficit*`,
  `Economy → Housing.daily → Jobs.daily → Currency/Ledger/Party`.
  Циклы не запрещены компилятором, потому что всё статическое, — и потому
  никто не видит, где границы доменов.

### 1.4. Строки вместо типов

- `Actions.handle(p, String action, String arg)` — 30+ строковых команд,
  `switch` на строках. Опечатка в строке = молчаливый `default -> {}`.
  Клиент и сервер связаны неявным контрактом строк.
- `Panel.Btn { label, action, arg, hint }` — та же проблема на стороне UI.
- Должность — `Careers.Career.job: String` (`Job.of(name)` с `try/catch`),
  факультет — `String`, бригада — `String` (имя как ключ в `Brigade.MAP`),
  медаль-счётчики — `Map<String,Integer>` с ключами `"plan200"`, `"spec"`,
  `"brigade_wins"`, `"hires"`… Опечатка в ключе = медаль никогда не начислится,
  и компилятор об этом не узнает.
- NPC — строковые теги (`"sovietcraft_school"`, `"sovietcraft_edu_sch101"`),
  `Npcs.near(p, tag)` сканирует сущности по тегу.

### 1.5. Смешение слоёв

- Логика + UI: `Brigade.open/create/join/leave` строят `Panel` и зовут `Ui.send`;
  `Education` строит панели экзаменов; `Transport.open` — панель вокзала.
  Сервис нельзя вызвать без клиента. *(Закрыто в фазе 6: службы возвращают `Panel`,
  отправляет оболочка.)*
- Логика + Minecraft: чистые правила (брак 5 %, разряд, цены) переплетены
  с `ServerPlayer`, `ItemStack`, `BlockPos`. Чистую логику нельзя
  протестировать без запуска игры.
- Сервер + клиент: `Panel`/`Journal` (DTO для Gson) лежат в серверном пакете
  и используются клиентом; клиентские экраны знают серверные классы
  (`JournalScreen` → `ModItems`, `ModSounds`).
- Время: `p.getServer().overworld().getDayTime() / 24000L` скопировано
  по десяткам мест; тик-гейты `getTickCount() % 20/40` — по всем `tick()`.
- `CityBuild` смешивает геометрию (нужна тестам), палитру, шрифт и стройку;
  `City` смешивает оркестрацию стройки и данные квартир.

### 1.6. Что при этом уже хорошо (не ломать)

- `DominoGame` — образец: экземпляр, инкапсуляция, `Phase` enum.
- `work.Job`, `education.Faculty/Stage/Postgrad`, `Medals.Medal`,
  `FiveYearPlan.Resource`, `Production.Good` — уже enum с данными.
- `Panel`/`Journal` как DTO + Gson, `Net` с `StreamCodec` — чистая граница сети.
- `Pen` (локальные координаты → блоки) — маленькая абстракция с одной задачей.
- Python-тесты ловят регрессии геометрии/ресурсов/констант без запуска игры.
- Javadoc у публичных типов уже обязателен (`test_code_hygiene.py`) — это
  готовый стандарт документирования.

---

## 2. Цели и не-цели

### Цели

1. Каждый класс — одна ответственность, читается сверху вниз за 1–2 минуты.
2. Состояние принадлежит объектам, а не статическим картам.
3. Правила (инварианты) живут внутри объектов, а не размазаны по вызывающим.
4. Зависимости идут в одну сторону: `client → dto/ui → domain → core`,
   обратных стрелок нет; циклов между пакетами нет.
5. Строковые контракты заменены типами там, где опечатка стоит дорого
   (команды, должности, счётчики, теги NPC).
6. Чистая логика тестируется без Minecraft.

### Не-цели (в рамках этого плана)

- Не менять геймплей, баланс, цены, тексты, геометрию города, текстуры.
- Не менять формат `sovietcraft_state.json` без отдельной миграции
  (версия файла — часть контракта; см. фазу 6).
- Не переписывать генераторы (`gen_*.py`) и ресурсы.
- Не вводить DI-фреймворк (Guice/Spring) и не тащить новые зависимости:
  достаточно ручной композиции в `SovietCraft.onInitialize()`.
- Не делать «идеальную» архитектуру за один раз: каждая фаза оставляет
  проект собирающимся и играбельным.

---

## 3. Принципы (правила, по которым проверяем каждый PR)

1. **Инкапсуляция вместо публичных полей.** Никаких `public int stage;`.
   Доступ — через методы, которые проверяют инвариант.
   Исключение: DTO для Gson/JSON (`Panel`, `Journal`, сохранённые данные) —
   у них поля публичные по контракту сериализации, и это помечается комментарием.
2. **Никакого мутабельного статического состояния**, кроме:
   - констант (`static final`);
   - одного корневого объекта мира, создаваемого в `onInitialize()`
     (см. `SovietWorld` ниже);
   - реестров Fabric/Minecraft (`ModBlocks`, `ModItems`, …), которые
     по контракту Fabric — статические.
3. **Tell, Don't Ask.** Вместо `if (c.rank < 6) c.rank++` — `c.promote()`.
   Вместо `if (flat.residents.size() >= 2)` — `flat.isCommunal()`.
4. **Value-объекты вместо примитивов и строк**, где у значения есть смысл:
   `Money` (рубли), `Day` (сутки), `Rating`, `Talon` (вид + количество),
   `CaseNo`, `FlatId`. Минимум — `Day` и `Money`, чтобы нельзя было
   сложить рубли с сутками.
5. **Полиморфизм вместо `switch` по строкам и `if`-лесенок**, где веток > 3:
   `Job`, `Faculty`, `Medal`, `Deficit`, `Teacher` уже enum — дать им
   поведение (`job.check(profile)`, `medal.progress(profile)`),
   а не держать поведение в отдельных `switch`-ах снаружи.
6. **Композиция вместо наследования** для систем: сервисы — маленькие
   классы с интерфейсом `System { void tick(World); void onDay(World, Day); }`,
   собираются списком в `SovietWorld`.
7. **События вместо скрытых вызовов.** Ежедневный цикл, дефицит, план,
   обыск КГБ — это события (`DayStarted`, `DeficitAnnounced`,
   `PlanSettled`), а не прямые вызовы `FivePlan.onNewDay()` из `Economy.tick`.
8. **Команды вместо строк.** `Action` — enum/sealed-тип; `Panel.Btn`
   хранит `Command`, а не `String action + String arg`.
9. **Один класс — один файл, один файл — один публичный тип**
   (уже проверяется тестом гигиены; распространить на приватные вложенные
   типы: `Session`, `Flat`, `B` — в свои файлы).
10. **Размер:** класс ≤ ~300 строк, метод ≤ ~40 строк, вложенность ≤ 3.
    Больше — кандидат на разделение (см. фазу 4).
11. **Имена — по-русски в комментариях, по-английски в коде** (как сейчас),
    но имена классов — существительные из домена (`Flat`, `Brigade`,
    `FiveYearPlan`), а не глаголы/аббревиатуры (`Housing`, `Kgb` → `KgbService`
    только если это сервис; доменный объект — без суффикса).
12. **Каждый публичный тип — с javadoc** (уже правило тестов; не ослаблять).

Запрещённые паттерны (ловит `test_code_hygiene.py` + ревью):

- `public` мутабельное поле вне DTO;
- `static` мутабельная карта/сет/лист вне `SovietWorld` и реестров Fabric;
- `switch`/`if` по строковым командам;
- `System.out`, `printStackTrace`, TODO без номера задачи;
- прямой доступ к чужому состоянию (`Careers.get(p).stage = …`).

---

## 4. Целевая архитектура

### 4.1. Дерево пакетов (как есть после фазы 8)

```
ru.sovietcraft
├── SovietCraft.java            // только bootstrap: регистрация + сборка мира
├── Mod*.java                   // реестры Fabric
├── core/
│   ├── SovietWorld.java        // агрегат-корень: системы, реестры, события, время
│   ├── GameClock.java, Day.java
│   ├── EventBus.java, events/  // publish/subscribe + DayStarted
│   ├── MoneyJournal.java       // журнал рублей (бывший Ledger)
│   ├── ProfileStore.java       // профили игроков по UUID
│   ├── PlayerAccess.java       // exempt(), имя, день — вместо Party.*
│   ├── HousingRegistry.java    // роль «чей это профиль/мир»
│   └── Chat.java, UssrCommand.java
├── player/
│   ├── PlayerProfile.java      // бывший Careers.Career, инкапсулированный
│   ├── Rating.java, Wallet.java, Ledger.java, Money.java
│   ├── Career.java, EducationState.java, HousingState.java
│   ├── RationState.java, PlanState.java, ProductionState.java
│   ├── KgbState.java, TransportState.java, CurrencyState.java
│   └── PersonalSession.java
├── economy/
│   ├── Economy.java            // паёк, дефицит, еда по талонам
│   ├── Currency.java, Talons.java, RawBuyer.java, Speculation.java
│   └── FiveYearPlan.java
├── education/
│   ├── Education.java          // фасад: константы и делегаты
│   ├── EducationLessons.java, EducationExams.java, EducationSession.java
│   ├── EducationPanels.java, EducationJournal.java, EducationRooms.java
│   ├── EducationDeans.java, EducationLabs.java
│   ├── Faculty.java, Stage.java, Postgrad.java, ExamSession.java
│   ├── Lesson.java, LessonNotes.java, QuestionBank.java
│   └── Teacher.java, NpcKind.java, SessionKind.java
├── work/
│   ├── Job.java                // enum + check/wage/perk
│   ├── Jobs.java               // отдел кадров: найм/увольнение/ежедневка
│   ├── Brigade.java, Brigades.java, BrigadeRegistry.java
│   └── Production.java
├── city/
│   ├── City.java               // оркестрация стройки и именные BuildStep
│   ├── CityPlan.java, BuildStep.java
│   ├── CityGeometry.java       // константы/координаты
│   ├── CityBuilder.java        // операции через Pen
│   ├── CityHouses.java, CityInstitutions.java, CityDecor.java
│   ├── CityGreenery.java, CityProps.java, CitySigns.java, CityYards.java
│   ├── CityFlats.java          // производный реестр квартир
│   ├── Font3x5.java, Pen.java
├── world/
│   ├── Transport.java, Station.java, Train.java, Town.java
│   ├── NpcRegistry.java
│   └── domino/
│       ├── DominoGame.java, DominoScoring.java, DominoTurns.java
│       ├── DominoBot.java, DominoSeats.java
│       ├── DominoTable.java, DominoTables.java
│       ├── DominoLobby.java, DominoSessions.java, DominoPanel.java
├── ui/
│   ├── Panel.java, PanelBuilder.java, RatingLabel.java
│   ├── Journal.java, JournalBuilder.java
│   ├── Ui.java                 // единственное место отправки панелей
│   ├── Command.java            // sealed-команды вместо строк
│   └── Actions.java            // диспетчер команд (без switch по строкам)
├── persistence/
│   ├── WorldState.java         // DTO файла
│   ├── JsonStateStore.java, LedgerEntry.java
│   └── Migration.java, Migrations.java, V6ToV7.java, V7ToV8.java
├── net/
│   ├── Net.java                // payloads (action/arg, контракт не менялся)
│   └── Hud.java
├── blocks/, client/            // client зависит только от ui/net
└── (корень)                    // Bench, Border, Canteen, Kgb, Mail, Npcs,
                                // Posters, Queue, Radio, Seat, Subbotnik, …
                                // — мир и NPC; статики ушли в реестры мира
```

> Фасады `FivePlan`, `Party`, `Careers`, `Ussr` и `Persistence.Data` удалены
> в фазе 8: сохранения читаются и пишутся через `persistence.WorldState`,
> деньги — через `core.MoneyJournal`, профили — через `core.ProfileStore`.

### 4.2. Ключевые абстракции

**`SovietWorld` — корень агрегата.** Один экземпляр на сервер.
Владеет всеми подсостояниями и системами; создаётся в `onInitialize()`,
передаётся в `tick`/`load`/`save`. Никаких статических карт вне него.

```java
public final class SovietWorld {
    private final GameClock clock;
    private final EventBus events;
    private final Map<UUID, PlayerProfile> profiles = new HashMap<>();
    private final Housing housing;
    private final Economy economy;
    private final FiveYearPlan plan;
    // … остальные системы
    public PlayerProfile profile(UUID id) { return profiles.computeIfAbsent(id, PlayerProfile::new); }
    public void tick(MinecraftServer server) { /* системы по списку */ }
    public void onDay(Day day) { events.publish(new DayStarted(day)); }
}
```

**`PlayerProfile` — инкапсулированный игрок.** Заменяет `Careers.Career` +
разбросанные карты `Party.RATING`, `Ledger.MAP`, `Housing.HOME/FIRST_DAY`,
`Currency.BOUGHT`, `Economy.ISSUED`, `FivePlan.PROGRESS`, `Production.STATS`,
`Kgb.OFFENSES`, `Mail`-счётчики и т.д. — всё, что индексируется `UUID`,
переезжает внутрь профиля (или в `Flat`/`Brigade`, если это не про игрока).

```java
public final class PlayerProfile {
    private final UUID id;
    private Rating rating = Rating.ZERO;
    private Career career = new Career();
    private final Ledger ledger = new Ledger();
    private final MedalBook medals = new MedalBook();
    private int caseNo;                       // 0 = не присвоен
    public void completeLesson(LessonId id) { career.completeLesson(id); }
    public boolean hasDegree(Faculty f) { return career.hasDegree(f); }
    // никаких public-полей
}
```

**`GameClock`.** Единственное место, знающее про `24000` и `getTickCount()`.

```java
public final class GameClock {
    public Day day(MinecraftServer server) { return Day.of(server.overworld().getDayTime() / 24000L); }
    public boolean every(MinecraftServer s, int ticks) { return s.getTickCount() % ticks == 0; }
}
```

**`EventBus` + события.** Заменяет скрытые вызовы `onNewDay` и прямые
связи «система дёргает другую». События — `record`-ы в `core.events`.

```java
public record DayStarted(Day day) {}
public record DeficitAnnounced(Deficit deficit, Day day) {}
public record PlanSettled(FiveYearPlan.Result result) {}
public record PlayerRegistered(UUID id, Day day) {}
```

**`Command` вместо строк.** `Actions` перестаёт быть `switch` по строкам:

```java
public sealed interface Command permits
    Command.Journal, Command.Study, Command.Answer, Command.JobApply, … {
    record Journal() implements Command {}
    record Study(String institution) implements Command {}
    record Answer(int index) implements Command {}
    // …
}
```

`Panel.Btn` хранит `Command` (сериализуется в JSON как сейчас — контракт
сети не меняется, меняется только серверная сторона). Диспетчер —
`Map<CommandType, Handler>` или `switch` по sealed-типу (исчерпывающий,
компилятор ловит пропущенные ветки).

**`PanelBuilder`.** Сервисы не конструируют `Panel` вручную и не зовут
`Ui.send`. Они возвращают `Panel` (или `PanelBuilder`), отправкой
занимается вызывающий код (диспетчер команд / обработчик взаимодействия).

**`StateStore` + миграторы.** `Persistence` распадается на:
`JsonStateStore` (файл, Gson, `.corrupt`, атомарная запись),
`WorldState` (DTO), `SovietWorld.load/save` (собирает состояние из систем),
и по одному мигратору на версию (`V6ToV7`, `V7ToV8`). Каждая система
реализует `void save(WorldState)` / `void load(WorldState)` как методы
экземпляра, а не статики.

### 4.3. Правила зависимостей

```
client ──► ui (DTO: Panel, Journal) ──► net
ui ──► domain (player/economy/education/…) ──► core
persistence ──► domain + core
blocks ──► core (Pen, GameClock) — не наоборот
domain ──✗──► client, domain ──✗──► persistence (только через WorldState DTO)
```

Проверяется тестом: python-тест на запрещённые импорты
(например, `client/` не импортирует `economy/`, `education/` и т.д.;
`domain` не импортирует `persistence`).

### 4.4. Пример «до → после» (профиль)

До (сейчас, `Careers` + прямые мутации из 10 файлов):

```java
Careers.Career c = Careers.get(p);
c.stage = 3; c.degrees.add("MINING"); c.rank = 6;   // инварианты — на совести вызывающих
```

После:

```java
PlayerProfile profile = world.profile(p.getUUID());
profile.career().graduate(Faculty.MINING);   // внутри: stage, degrees, lessons, миграции
profile.career().promote();                  // rank = min(6, rank + 1), с сообщением — снаружи
```

---

## 5. Карта миграции: класс за классом

| Сейчас | Становится | Фаза |
|---|---|---|
| `SovietCraft` (регистрация + тики + события в одном `onInitialize`) | `SovietCraft` (только регистрация) + `SovietWorld` (системы, тики, события) | 2 |
| `Party` (рейтинг+инвентарь+чат+exempt) | `player.Rating`, `player.Wallet`, `core.PlayerAccess` (+ `Chat`) | 1–2 |
| `Careers` + `Career` (публичные поля) | `player.PlayerProfile` + `player.Career` (приватные поля, методы) | 2 |
| `Currency` (цены + приёмка + талоны) | `economy.Currency` (цены/приёмка) + `economy.Talons` (покупка/лимиты) | 3 |
| `Ledger` | `player.Ledger` (почти без изменений, убрать статику) | 2 |
| `Economy` (паёк+дефицит+еда+оркестрация дня) | `economy.Economy` + `economy.Deficit` + `core.DayStarted` (оркестрация уходит в `SovietWorld`) | 3 |
| `FivePlan` | `economy.FiveYearPlan` + `FiveYearPlan.Resource` | 3 |
| `Education` (1 379 строк) | `education.Education` (фасад) + `ExamSession` + `Faculty/Stage/Postgrad` + панели в `education.ui` | 4 |
| `Exams` (874 строки данных) | `education.Lesson` + `QuestionBank` (данные) + `LessonNotes` (тексты) | 4 |
| `Jobs` + `Job` | `work.Job` (enum с поведением) + `work.Jobs` (сервис) | 3 |
| `Brigade` + `B` | `work.Brigade` (объект) + `work.Brigades` (реестр) | 3 |
| `Production` | `work.Production` + `work.Idea` | 3 |
| `Housing` + `Flat` | `housing.Housing` + `housing.Flat` (приватные поля) | 3 |
| `City` + `CityBuild` + `Pen` | `city.City` + `city.CityGeometry` + `city.CityBuilder` + `city.Font3x5` + `city.Pen` | 5 |
| `Transport` | `world.Transport` + `world.Town` (посёлок) + `world.Station` | 5 |
| `Kgb`, `Border`, `Farcovshik`, `Queue`, `Informer`, `Subbotnik`, `Campaign`, `Radio`, `Mail`, `Bench`, `Board`, `HonorRoll`, `Posters`, `Canteen`, `Watchman` | `world.*` / `services.*` — по одному сервису с интерфейсом `System`, без статики | 3–5 |
| `Npcs` + `Teacher` | `education.Teacher` + `world.NpcRegistry` (теги → enum `NpcKind`) | 4 |
| `Medals` + `Medal` | `player.MedalBook` + `player.Medal` (enum, `progress(profile)` внутри enum) | 2–3 |
| `Actions` (switch по строкам) | `ui.Command` (sealed) + `ui.Actions` (диспетчер) | 6 |
| `Panel` + `Ui` | `ui.Panel` + `ui.PanelBuilder` + `ui.Ui` | 6 |
| `Journal` + `JournalBuilder` | `ui.Journal` (DTO) + `ui.JournalBuilder` (собирает из `PlayerProfile`) | 6 |
| `Net`, `Hud` | `net.Net` (без изменений) + `net.Hud` | 6 |
| `Persistence` + `Data` + `FlatData` | `persistence.WorldState` + `JsonStateStore` + `migrators/*` | 6 |
| `DominoGame` | `world.domino.DominoGame` + `DominoTables`/`DominoSessions` (реестры мира) | 5 |
| `JournalScreen`, `PanelScreen` | `client.JournalScreen` + `client.panel.*` (панель / домино / кнопки — разные классы) | 7 |
| `ModBlocks/ModItems/ModSounds/ModEntities/ModBlockEntities`, `blocks/*` | без изменений (реестры Fabric) | — |
| `Ussr` | `core.UssrCommand` (команда — тонкий слой над сервисами) | 6 |
| `DataGenerators` | без изменений | — |

---

## 6. Поэтапный план

> В каждой фазе: цель → шаги → что не трогаем → проверка → риски.
> Фаза считается done, когда все проверки зелёные и поведение не изменилось
> (ручная проверка по README: J-окно, школа/вуз, работа, город, поезд, домино).

### Фаза 0. Заморозка и страховка (1–2 PR-а)

**Цель:** рефакторинг не должен ломать игру и тесты.

**Статус на 2026-12-01:** фаза в работе. До изменений `python3 tests/run_all.py`
прошёл: 116/116 тестов. `./gradlew build` выполнить не удалось: в checkout нет
Gradle Wrapper (`gradlew`), а `gradle` не установлен. Новые заборы в
`test_code_hygiene.py` пока предупреждают об известных нарушениях и блокируют
новые; исходный снимок забора — 50 приватных статических коллекций, 46 публичных
мутабельных полей и 2 межслойных импорта. Ручной запуск игры ещё не проверен.

1. Зафиксировать baseline: `python3 tests/run_all.py` и `./gradlew build`
   зелёные на чистом дереве; записать результат в PR-описание.
2. Добавить в `test_code_hygiene.py` тесты-«заборы» (сначала как
   `xfail`/предупреждения, потом как строгие):
   - нет новых `private static` мутабельных карт вне белого списка;
   - нет `public` мутабельных полей вне DTO (`Panel`, `Journal`, `Persistence.Data`);
   - нет импортов из `client/` в серверные пакеты и наоборот (кроме `ui` DTO).
3. Ввести в README раздел «Рефакторинг» со ссылкой на этот документ
   и правилом «один PR — одна фаза/один класс».
4. Запретить в ревью PR-ы, меняющие баланс/тексты/геометрию под видом рефакторинга.

**Проверка:** тесты зелёные, игра запускается, `/ussr` работает.
**Риск:** низкий. **Откат:** удалить заборы.

### Фаза 1. Фундамент без поведения: время, деньги, чат, value-объекты (3–4 PR-а)

**Цель:** убрать самые копируемые куски и ввести типы, на которые
потом встанут все остальные фазы.

**Статус на 2026-12-01:** созданы `core.Day`, `core.GameClock`, `player.Rating`,
`player.Money`, `player.Wallet`, `core.Chat` и `core.PlayerAccess`. Прямые
преобразования суток/времени суток и тик-гейты `% 20/40` переведены на
`GameClock`; `Party` хранит `Rating` и делегирует старые вспомогательные методы,
а `Currency`/`Ledger` получили Money-сигнатуры с совместимыми int-переходниками.
Целочисленный формат сохранения рейтинга не изменён. Старые вызовы пока получают
`Day.value()` на границе прежних API. Добавлены source-level тесты. Java-сборка
не проверена, потому что в среде нет JDK и Gradle.

1. `core.GameClock` + `core.Day` (record, `Day.of(long)`, `plusDays`).
   Заменить `getDayTime() / 24000L` на `clock.day(server)` по одному файлу за PR.
   Тик-гейты `% 20/40` — на `clock.every(server, n)`.
2. `player.Rating` (record-обёртка над `int` с `rank()`, порогами
   `STARVATION_THRESHOLD`/`CARD_RATING` из `Party`).
   `Party.get/add` делегируют в `Rating`-карту; публичное API `Party` не меняется.
3. `player.Wallet` (`give/take/count` из `Party`) + `core.Chat`
   (`say/bar` из `Party`) + `core.PlayerAccess.exempt()`.
   `Party` становится тонким фасадом, помеченным `@Deprecated`.
4. `player.Money` (рубли) — сначала только в `Currency`/`Ledger` сигнатурах,
   без смены логики.

**Не трогаем:** `Careers`, `Persistence`, `Actions`, UI.
**Проверка:** `run_all.py`, `checkOverlapJava`, ручной прогон дня/пайка/зарплаты.
**Риск:** средний (затрагивает много файлов) — поэтому по одному файлу за PR,
каждый PR собирается и тестируется отдельно.

### Фаза 2. Ядро мира: `SovietWorld` + `PlayerProfile` (5–6 PR-ов)

**Цель:** убить глобальные карты, индексированные `UUID`.

1. Создать `core.SovietWorld` (пустой, с `GameClock`, `EventBus`,
   `Map<UUID, PlayerProfile>`). `SovietCraft.onInitialize()` создаёт мир
   и передаёт его в тики/события. Старые статические вызовы пока остаются.
2. Создать `player.PlayerProfile` + `player.Career` с приватными полями
   и методами (`completeLesson`, `hasDegree`, `promote`, `addReprimand`, …).
   Перенести внутрь профиля то, что сейчас в `Careers.Career`.
   `Careers.get()` делегирует в `world.profile(id)`; прямые мутации полей
   заменяются методами по одному вызывающему за PR
   (`Jobs` → `Education` → `Brigade` → `Medals` → `JournalBuilder`).
3. Перенести в профиль: `Party.RATING`, `Ledger.MAP`, `Housing.HOME/FIRST_DAY/NAMES`,
   `Currency.BOUGHT/SPEC_SOLD`, `Economy.ISSUED/DEFICIT_BOUGHT`,
   `FivePlan.PROGRESS`, `Production.STATS/PROPOSED`, `Kgb.OFFENSES`,
   `Bench.DAY/USED`, `Posters.*`, `Subbotnik.PLANTED`, `Informer.LAST`,
   `Border.*`, `Farcovshik.NETHER_OK` — по одному владельцу за PR.
   Старые карты удаляются, когда последний читатель переехал.
4. `player.MedalBook`: счётчики `Map<String,Integer>` → `Map<MedalCounter,Integer>`,
   где `MedalCounter` — enum (`PLAN_200`, `SPEC`, `BRIGADE_WINS`, `HIRES`, …).
   Ключи-строки из сохранений маппятся в enum при загрузке (сделано в фазе 6: `persistence.V7ToV8`).
5. `SovietWorld.tick()` вызывает системы списком (порядок — как сейчас
   в `SovietCraft`); `Economy.tick` перестаёт дёргать `onNewDay` напрямую —
   вместо этого `SovietWorld` публикует `DayStarted`, на который подписаны
   `FiveYearPlan`, `Subbotnik`, `Housing`, `Campaign`.

**Не трогаем:** формат сохранений (старые `save/load` статики ещё живы,
но читают/пишут через профиль), UI, город.
**Проверка:** вход/выход, `/ussr save`, рестарт мира — прогресс не теряется;
`run_all.py` зелёный.
**Риск:** высокий — это сердце рефакторинга. Митигация: каждый PR —
один владелец состояния; после каждого PR — ручной рестарт мира.

### Фаза 3. Домены: экономика, работа, жильё (6–8 PR-ов)

**Цель:** развести боги и дать каждому домену один класс-сервис.

1. `economy`: `Economy` (паёк/еда) + `Deficit` (record + пул + `deficitItem/Price/Food`
   как методы) + `Currency` (цены скупки, приёмка сырья) + `Talons`
   (покупка талонов, лимиты). `Currency.shopInteraction` разбивается на
   `RawBuyer` (сырьё) и `Speculation` (дефицит) — две стратегии с общим интерфейсом.
2. `economy.FiveYearPlan`: `Resource` enum + `settle()` + `onBreak()`;
   `Brigade.settle` вызывается событием `PlanSettled`, а не напрямую.
3. `work`: `Job` (enum с `check(profile)`, `wageFor(profile)`, `perk()`,
   `requirements()` — поведение переезжает внутрь enum из `work.Job`),
   `Jobs` (сервис отдела кадров: `apply/quit/daily/addReprimand/addRank`),
   `Brigade` (объект с приватными полями; реестр `Brigades`),
   `Production` (`accept` + `Idea` + рацпредложения).
4. `housing`: `Flat` (приватные поля, `addResident/removeResident/isCommunal`),
   `Housing` (прописка/очередь/ежедневка разбивается на
   `Rent` (квартплата), `Utilities` (коммуналка), `Pension` (пенсия) —
   три маленьких сервиса с `onDay(profile)`).
5. `player.Medal`: `progress(profile)` переезжает внутрь enum
   (сейчас это `switch` в `Medals.progress` на 30+ веток) — каждая медаль
   отвечает за свой прогресс; `Medals.tick` становится `MedalBook.tick(world)`.

**Не трогаем:** образование, город, UI, сеть.
**Проверка:** зарплата/квартплата/пенсия, план и его итоги, бригада,
цех и брак, медали в J-окне.
**Риск:** средний. `Housing.daily` и `FivePlan.settle` — самые связные
методы; их разбивать последним внутри фазы, после `Job`/`Flat`.

### Фаза 4. Образование: самый большой узел (6–8 PR-ов)

**Цель:** `Education` 1 379 строк → фасад + маленькие классы.

1. Выделить enum-ы в файлы: `Faculty`, `Stage`, `Postgrad` (поведение —
   `title()`, `of(String)` — уже есть, просто переезжает).
2. `ExamSession` (бывший `Education.Session`): состояние экзамена —
   объект с методами `answer(index)`, `isExpired(clock)`, `title()`.
   `KIND_*` константы → enum `SessionKind` или подтипы сессии
   (`LessonSession`, `ExamSession`, `PostgradSession`, `CourseSession`).
3. `Exams` → `Lesson` (record: id/title/teacher/number/…) +
   `QuestionBank` (вопросы) + `LessonNotes` (тексты конспектов).
   Данные не меняются ни на символ — только переезжают.
4. `Teacher` (бывший `Npcs.Teacher`) + `NpcRegistry`:
   теги `"sovietcraft_edu_*"` → enum `NpcKind` с методом `tag()`;
   `near/nearTeacher/nearAnyDean` — методы реестра, а не статики `Npcs`.
5. `Education` остаётся фасадом (`open`, `startLesson`, `startExam`,
   `answer`, `chooseFaculty`, `submitLab/Diploma`, `enrollPostgrad`,
   `startCourses`, `cheat`, `neighborHint`, `notes`, `educationLines`)
   и делегирует в `ExamSession`/`QuestionBank`/`Career`.
   Панели экзаменов — в `education` (фаза 6 довела до `ui.PanelBuilder`/`ui.Command`).

**Не трогаем:** вопросы и конспекты (их проверяет `test_education.py` —
он должен остаться зелёным без правок, кроме путей импортов).
**Проверка:** `python3 tests/run_all.py education`, ручной прогон:
школа → вуз → диплом → аспирантура → курсы.
**Риск:** высокий по объёму, низкий по логике (данные не меняются).
Митигация: сначала enum-ы и `Teacher`, потом `ExamSession`, потом данные.

### Фаза 5. Город и мир: `City`/`CityBuild`/`Transport`/`Domino` (6–8 PR-ов)

**Цель:** отделить геометрию от стройки, стройку — от оркестрации.

**Статус на 2026-12-01:** фаза завершена. Геометрия вынесена в
`city.CityGeometry`, строительные операции и `Pen` — в `CityBuilder`/`city.Pen`,
шрифт с отдельной таблицей глифов — в `Font3x5`, а `City` хранит именованные
`BuildStep`. Производные квартиры принадлежат `CityFlats`; `Housing` использует
реестр мира. Транспорт разделён на `Station`, `Train`, `Town` с совместимым
`Transport`-фасадом. `DominoGame` перенесён без изменений логики, а столы и сессии
теперь хранятся в `DominoTables`/`DominoSessions` реестров мира. Python-регрессии
проходят; компиляция и ручная проверка в Minecraft требуют среды с Gradle и игрой.

1. `city.CityGeometry`: все константы (`X0/X1/Z0/Z1`, `KHRUSH`, `Inst`,
   `SCHOOL/UNIVERSITY/HR/SHOP/CANTEEN`, `ROOMS`, палитра) + чистые функции
   (`roomOf`, `teacherSpotLocal`, `insideRoom`, `yardPlacementsForTest`).
   Никакого `ServerLevel` и доступа к состоянию мира — только планировочные данные и декларативная палитра.
   `test_city_geometry.py` и `CityOverlapTest` продолжают работать
   (обновляются только пути/имена).
2. `city.Font3x5`: шрифт и `put()` — отдельный класс с тестом на полноту
   (все буквы из вывесок покрыты).
3. `city.CityBuilder`: `terraformRow/decor/khrushFloor/instFloor/…` —
   методы экземпляра с `Pen`; `City` хранит `state/ox/oy/oz/step`
   и список шагов. Шаги `Runnable` представлены `record BuildStep(name, action)`
   (для диагностики и тестов).
4. `city.CityFlats` (бывший `City.Apartment`): квартиры как объекты
   с `contains()`, `capacity()`; `Housing` работает с ними через интерфейс,
   а не через статический `City.apartments()`.
5. `world.Transport`: разделить на `Station` (вокзал/билеты),
   `Train` (рейс/таймер), `Town` (посёлок/стройка). `RETURN_AT` хранится
   в `PlayerProfile`; фасад `Transport` сохраняет прежние точки входа.
6. `world.domino`: `DominoGame` без изменений логики; таблицы и сессии вынесены
   в `DominoTables` (`Map<BlockPos, DominoGame>`) и `DominoSessions`
   (`Map<UUID, DominoGame>`), принадлежащие `SovietWorld`. `Panel.Domino` DTO
   перенесён в `ui` вместе с остальными DTO окон.

**Не трогаем:** ни одной координаты, ни одного блока. Геометрия —
поведение, а не деталь.
**Проверка:** `run_all.py city`, `checkOverlapJava`, новый мир с нуля
(город строится), `/ussr city upgrade`, поезд туда-обратно, домино за столом.
**Риск:** средний. Самый опасный — `City.tick` (автостарт, достройки);
его трогать только после `CityGeometry`/`CityBuilder`.

### Фаза 6. UI, команды, сеть, сохранения (6–8 PR-ов)

**Цель:** разорвать строковый контракт и собрать сохранения в один агрегат.

**Статус на 2026-12-01:** фаза завершена. `Net.ActionPayload` остался парой строк,
но кнопки собирает `ui.PanelBuilder` из `ui.Command`, а клиент разбирает нажатие тем же
`Command.parse` и отправляет `Net.payload(command)`; строковый `switch` по `b.action`
удалён. `Panel`, `Journal`, `Ui`, `JournalBuilder` живут в `ui`, `Net`/`Hud` — в `net`,
HUD и «Личное дело» читают `PlayerProfile` и мир. Сохранения разложены на
`persistence.WorldState` (подсостояния систем при прежнем плоском JSON и прежнем порядке
полей), `persistence.JsonStateStore` (файл/Gson/`.corrupt`/атомарная запись) и
миграторы `V6ToV7`/`V7ToV8`; загрузкой, сохранением и автосейвом управляет
`core.SovietWorld`. `/ussr` стал тонким `core.UssrCommand` с неизменным HELP-текстом.

Отправка окон вынесена в оболочку целиком: `Ui.send` не зовёт больше никто, кроме
самого `ui.Ui`; службы (`Education`, `Jobs`, `Brigades`, `Production`, `Mail`,
`Station`/`Train`/`Transport`, `Canteen`, `Watchman`) возвращают `Panel` или `null`,
а показывает его `Ui.show(player, panel)` из `ui.Actions`, `Npcs`, `MailboxBlock`,
`UssrCommand`, обработчиков взаимодействия и `Bench`. Доминошный стол сообщает об
изменениях через подписку (`DominoGame.presenter`, `refresh`, `forEachViewer`),
рассылку панелей по-прежнему делает оболочка. Переходный `TalonsPersistence` влит в
`economy.Talons` (`save/load(WorldState)`) и удалён; версия файла по-прежнему 8.
Регрессии: `python3 tests/run_all.py` — 164/164 (`tests/test_ui_commands.py` теперь
ловит и отправку панелей вне оболочки, и возврат `Panel` службами).
Java-сборка и ручной прогон в Minecraft не проверены: в среде нет JDK и Gradle.

1. `ui.Command` (sealed) + `ui.Actions` (диспетчер без `switch` по строкам).
   `Net.ActionPayload` на проводе не меняется (строка + arg),
   но сервер парсит её в `Command` в одном месте (`Command.parse(action, arg)`),
   а не в 30 ветках. Клиентские кнопки строят `Command`, а не строки.
2. `ui.PanelBuilder`: `text/button/close` с проверкой (пустой `action`
   без `Command` не компилируется). Сервисы возвращают `Panel`,
   `Ui.send` зовёт только диспетчер/обработчик.
3. `ui.JournalBuilder`: собирает `Journal` из `PlayerProfile` и сервисов,
   а не из статических `Careers/Education/Jobs/…`.
4. `net.Hud`: читает из профиля/мира, а не из `Party/Jobs` статиков.
5. `persistence`: `WorldState` (DTO, поля — подсостояния систем, а не плоский
   мешок), `JsonStateStore` (файл/Gson/`.corrupt`/атомарная запись —
   код из `Persistence` без изменений логики), `SovietWorld.save/load`
   (системы сами пишут/читают свои подсостояния), миграторы
   `V6ToV7`/`V7ToV8` (код миграций из `Careers.load` и др. — по одному классу).
   Версия файла не меняется; меняется только то, как она собирается.
6. `core.UssrCommand` (бывший `Ussr`): тонкий слой — парсит `/ussr`,
   зовёт сервисы, печатает результат. HELP-текст не меняется.

**Не трогаем:** JSON-контракты `Panel`/`Journal`/`HudPayload` на проводе,
формат файла сохранений, тексты панелей.
**Проверка:** все окна (J, школа, кадры, цех, вокзал, бригада, почта, домино),
`/ussr` и все подкоманды, рестарт мира с существующим сейвом v8.
**Риск:** высокий по связности (затрагивает всех). Митигация: сначала
`Command` + `PanelBuilder` без смены сервисов, потом сервисы по одному.

### Фаза 7. Клиент (4–5 PR-ов)

**Цель:** клиент зависит только от DTO, экраны — маленькие.

**Статус на 2026-12-01:** фаза завершена. `client.JournalScreen` (926 → 247 строк) больше не
рисует ничего сам: он держит состояние окна (страница, прокрутка, открытый конспект),
собирает модули и разбирает ввод, а всё остальное вынесено рядом —
`JournalLayout` (координаты модулей и палитра), `Paper` (лист, фотобумага, ярлык, папка,
масштабированный и переносимый текст), `LedgerView` (ведомость, скролл, подсказка обрезанной
записи), `NotesView` (список конспектов и всплывающее окно с прокруткой), `MedalGrid`
(сетка медалей, прогресс, страницы), `DossierView` (баланс, репутация, пятилетка,
образование, купоны, прописка), `HonorView` (доска почёта, транспорт, кампании),
`JournalChrome` (папка, вкладки, наклейка, портрет/ник/кнопки справа), `PortraitRenderer`
(пять видов по рейтингу) и `StampRenderer` (круглая печать). Звук, антиспам и анимации
открытия/закрытия/печати уехали в `client.fx.JournalFx` — экран только спрашивает у него
`stampPhase`, `rustle`, `flip` и `stamp`.

`client.PanelScreen` (610 → 114 строк) отвечает только за текст с прокруткой; общая рамка
(бумага, шапка, заголовок, строка прогресса, кнопки, разбор `Command.parse` →
`Net.payload`) живёт в `PanelFrame`, стол домино — в `DominoScreen` (сукно, рука,
drag-and-drop, строки игроков, анимация появления кости из `client.fx.DominoFx`),
а вся арифметика клеток — в `DominoLayout`: `fit` (подгонка панели под экран), `tileBox`,
`spanAt`, `orientAt`, `boardCells`, `handHits`, `canPlace` — статические функции без
Minecraft и без состояния, их можно проверять как формулы. `SovietCraftClient` открывает
`DominoScreen`, если в `Panel` пришло поле `domino`, и `PanelScreen` иначе — проводной
контракт от этого не изменился.

Клиент импортирует только `client`, `ui`, `net` и `Mod*`; единственное историческое
исключение — `SeatRenderer` → `Seat`, и оно по-прежнему в белом списке гигиены.
Пиксельные раскладки, тексты, звуки и wire-формат не менялись: все координаты перенесены
дословно, а `test_domino_layout.py` проверяет те же инварианты по новым адресам
(`DominoLayout`/`DominoScreen`/`PanelFrame`) плюс чистоту раскладки и геометрию `tileBox`.

1. `client.JournalScreen`: выделить `JournalLayout` (константы раскладки),
   `PortraitRenderer` (портрет по рейтингу), `StampRenderer` (печать),
   `MedalGrid` (медали/прогресс), `NotesView` (конспекты),
   `LedgerView` (ведомость/скролл). Экран только компонует их.
2. `client.PanelScreen`: разделить на `PanelScreen` (обычная панель),
   `DominoScreen` (сукно/рука/drag-and-drop), `DominoLayout`
   (расчёт клеток — чистые функции, тестируемые без Minecraft).
3. Клиентские зависимости: только `ui` DTO + `net` payloads + `Mod*`.
   Запрет импортов серверных доменов — тестом из фазы 0 (теперь строгим).
4. Звуковые микро-вариации и анимации — в `client.fx` (не смешивать с раскладкой).

**Не трогаем:** текстуры, звуки, раскладку в пикселях (её проверяют
`test_domino_layout.py` / `test_visual_regressions.py`).
**Проверка:** `run_all.py` (166 тестов), сверка каждого перенесённого `fill`/`blit` с прежним
кодом построчно. Ручной осмотр в Minecraft не выполнялся: в среде без JDK модуль
не запустить, компиляцию проверяет CI (`gradle build`).
**Риск:** низкий (клиент не влияет на серверную логику).

### Фаза 8. Зачистка и закрепление — **завершена**

1. **`@Deprecated`-фасады удалены.** `Party`, `Careers` и старый `Ledger` удалены
   вместе с перегрузками; деньги пишутся только через `core.MoneyJournal.add`,
   профили — через `core.ProfileStore`, запись ведомости — `persistence.LedgerEntry`
   (имена JSON-полей прежние). Поля `DominoGame.Pos`/`Tile` стали записями,
   `Player`, `Mail.Letter` и `Housing.Flat` закрыли поля аксессорами.
2. **Белый список в тестах гигиены удалён.** `LEGACY_PRIVATE_STATIC_COLLECTIONS`,
   `LEGACY_PUBLIC_MUTABLE_FIELDS`, `LEGACY_CLIENT_SERVER_IMPORTS` и хелпер
   `_no_new_legacy_findings` больше не существуют: любое нарушение роняет тест.
   Заодно 23 статические коллекции (`Bench`, `Border`, `Kgb`, `Mail`, `Posters`,
   `Queue`, `Radio`, `Farcovshik`, `Subbotnik`, `Informer`, `city/City`, `net/Hud`)
   переехали в реестры мира — `State` + `SovietWorld.registry(State.class, State::new)`.
3. **Строгие правила включены** (`tests/test_code_hygiene.py`):
   - класс ≤ 300 строк; в исключении только табличные данные — `city/CityGeometry`,
     `education/QuestionBank`, `persistence/WorldState`. `OVERSIZED` пуст:
     `CityBuilder` (786 → 130), `DominoGame` (763 → 228), `Education` (1334 → 109)
     разрезаны по доменам (см. §4); тест заодно требует убрать запись из `OVERSIZED`,
     если долг закрыт;
   - метод ≤ 40 строк — считается по парным скобкам и печатается предупреждением
     (сейчас 40 методов); превращать в запрет можно после разбора этих методов;
   - `public` мутабельных полей вне DTO нет;
   - `switch` по строковым wire-командам нет. Единственный нарушитель —
     `Canteen.buy` — переведён на `enum Dish` с `Dish.of(wire)`: строка от кнопки
     разбирается на границе, дальше идёт перечисление, протокол не изменился.
4. **Документация обновлена.** В README появились «Структура пакетов» (пакет →
   что внутри → правило), «Как добавить систему / медаль / должность» и новая
   таблица тестов; раздел «Рефакторинг» говорит о завершении фаз 5–8.
5. **JUnit — отдельная задача, не в этой фазе.** В среде нет JDK и Gradle, поэтому
   подключить зависимость и прогнать тесты нечем: нельзя проверить ни `build.gradle`,
   ни сами тесты. Кандидаты на чистую логику без Minecraft — `player/Rating`,
   `player/Career`, `client/DominoLayout`, `core/GameClock`, `ui/PanelBuilder`
   (все они не тянут `net.minecraft.*`, кроме подписи `ServerPlayer` в `Career` —
   его придётся отвязать от типа). Python-тесты остаются регрессионными.
   Пока этого не сделано, `build.gradle` не менялся.

**Итог фазы:** коммиты `b396727`, `56cd17d`, `de25c49`, `0c0a21c`, `fc6a53d`,
`7bafc9c`, `55100c9`, `d34e0d4`, `092f09a`, `1c07a80`, `00048e6`, `e776ca5`;
`python3 tests/run_all.py` — 169 тестов, 0 падений; `gradle build` в CI — зелёный
(компиляция всех 161 файла, `check` с `checkOverlap` и jar).

Локально JDK и Gradle нет, поэтому до первого прогона CI исходники проверялись
самодельными проверками: баланс скобок по всем файлам, разрешение каждого
`Класс.метод`/`game.поле`, отсутствие необъявленных вызовов. Ими найдены и исправлены
реальные поломки: лишняя скобка в `Economy` после удаления `@Deprecated`-тика,
невидимые после переноса `Housing.registerApartment`/`queuedIds`, испорченный
`Player.pips()`. Компилятор нашёл ещё одно, чего эти проверки не видят: повторный
модификатор `static static` в `city/CityProps` (`e776ca5`). Вывод компилятора
в песочницу не попадает, поэтому CI теперь публикует ошибки сборки комментарием
в PR (`.github/workflows/ci.yml`, шаг «Ошибки сборки в PR»).

---

## 7. Порядок и зависимости

```
Фаза 0 (заборы)
  └─ Фаза 1 (GameClock/Day/Rating/Wallet/Chat/Money)
       └─ Фаза 2 (SovietWorld + PlayerProfile + MedalBook + DayStarted)
            ├─ Фаза 3 (экономика/работа/жильё/медали) ──┐
            ├─ Фаза 4 (образование) ───────────────────┤
            └─ Фаза 5 (город/транспорт/домино) ────────┤
                                                          └─ Фаза 6 (команды/UI/сейвы)
                                                               └─ Фаза 7 (клиент)
                                                                    └─ Фаза 8 (зачистка)
```

Фазы 3–5 можно делать параллельно разными людьми/агентами,
если фаза 2 готова: у них нет пересечений, кроме `PlayerProfile`
(его API в фазе 2 фиксируется и не меняется внутри фаз 3–5).

Внутри фазы — всегда в этом порядке для каждого класса:

1. создать новый класс рядом со старым, без изменения вызывающих;
2. переключить одного вызывающего, прогнать тесты;
3. переключить остальных;
4. удалить старый код/фасад (или пометить `@Deprecated` до фазы 8).

---

## 8. Тестирование и защита от регрессий

| Что | Чем ловится |
|---|---|
| Геометрия города/посёлка, наложения | `tests/test_city_geometry.py`, `CityOverlapTest.java` (`checkOverlapJava`) — не трогать логику, только пути |
| Ресурсы ↔ регистрации, локали, звуки | `tests/test_resources.py` |
| Вопросы/конспекты/цены образования | `tests/test_education.py` — данные не меняются, только переезжают |
| Экономика: цены, лимиты, числа в README/docs | `tests/test_constants.py` — константы переезжают вместе с владельцами |
| Гигиена: импорты, javadoc, запрещённые API, заборы фазы 0 | `tests/test_code_hygiene.py` |
| Домино-раскладка, визуальные регрессии | `tests/test_domino_layout.py`, `test_visual_regressions.py`, `test_polish.py` |
| Чистая логика (фаза 8) | новые JUnit-тесты без Minecraft: `Rating`, `Career`, `DominoLayout`, `PanelBuilder`, `GameClock` |

Правила для каждого PR:

- `python3 tests/run_all.py` — зелёный (это и есть `./gradlew checkOverlap`);
- `./gradlew build` — зелёный (компиляция + `check`);
- если PR трогает `city.CityBuilder`/`city.CityGeometry` — ещё `./gradlew checkOverlapJava`;
- если PR трогает сохранения — ручной рестарт мира на сейве v8
  (старый сейв должен загрузиться, `/ussr save` должен записать валидный файл);
- PR-описание: фаза, классы, что удалено, как проверено в игре.

Python-тесты читают Java как текст: переименование класса/метода
обязательно сопровождается правкой тестов в том же PR
(пути в `javasrc.read_java("…")`, regex-ы в `test_*.py`).
Это не баг тестов, а часть контракта рефакторинга.

---

## 9. Метрики успеха (Definition of Done всего плана)

- [ ] Нет мутабельного статического состояния вне `SovietWorld`,
      реестров Fabric и констант (проверяется тестом).
- [ ] Нет `public` мутабельных полей вне DTO (`Panel`, `Journal`, `WorldState`).
- [ ] Нет `switch`/`if` по строковым командам; `Command` — sealed-тип.
- [ ] Каждый класс ≤ 300 строк (кроме дата-классов `CityGeometry`, `QuestionBank`).
- [ ] Нет циклов зависимостей между пакетами (проверяется тестом на импорты).
- [ ] `Careers.Career`, `Party`, `Persistence.Data` как мешки — удалены.
- [ ] Чистая логика (`Rating`, `Career`, `DominoLayout`, `PanelBuilder`)
      покрыта JUnit-тестами без Minecraft.
- [ ] `run_all.py`, `checkOverlapJava`, `build` — зелёные;
      ручной чек-лист README (J-окно, школа/вуз, работа, город, поезд,
      домино, рестарт мира) — пройден.
- [ ] README описывает структуру пакетов и как добавить новую систему.

Промежуточные метрики (следить после каждой фазы):

- число `private static` мутабельных карт (цель: 0 вне `SovietWorld`);
- число файлов > 300 строк (цель: только дата-классы);
- число перекрёстных ссылок `Party./Careers./…` (цель: 0 после фазы 8);
- число строковых команд в `Actions` (цель: 0 после фазы 6).

---

## 10. Риски и митигация

| Риск | Где | Митигация |
|---|---|---|
| Потеря прогресса / битый сейв | фазы 2, 6 | формат файла не меняется; миграторы — отдельные классы с тестами на v6/v7/v8; ручной рестарт на старом сейве в каждом PR фазы 6 |
| Сломалась геометрия города | фаза 5 | координаты не трогаем; `test_city_geometry.py` + `CityOverlapTest` в каждом PR; новый мир с нуля в ручной проверке |
| Сломалась экономика/баланс | фазы 1, 3 | константы переезжают вместе с владельцами, значения не меняются; `test_constants.py` + `test_education.py` |
| Python-тесты падают от переименований | все фазы | тесты правятся в том же PR; PR без зелёного `run_all.py` не принимается |
| PR становится огромным и неревьюящимся | все фазы | один PR — один класс/один владелец состояния; порядок из §7 |
| Потерян строковый контракт клиент↔сервер | фаза 6 | провод не меняется (`ActionPayload` — строка+arg); парсинг в `Command.parse` в одном месте; клиентские кнопки — через `Command` |
| Циклы пакетов при разделении | фазы 3–5 | правила §4.3 + тест на импорты с фазы 0; `PlayerProfile` API фиксируется в фазе 2 |
| Рефакторинг расползается в фичи | все фазы | §2 «не-цели»; ревью: PR меняет баланс/тексты/геометрию — отклонить |

---

## 11. Чек-лист первого PR (фаза 0, пример)

- [ ] `python3 tests/run_all.py` на чистом дереве — зелёный, результат в PR.
- [ ] `./gradlew build` на чистом дереве — зелёный.
- [ ] В `tests/test_code_hygiene.py` добавлены заборы (как `xfail` сначала):
  - мутабельные `static`-карты только из белого списка;
  - `public` мутабельные поля только в `Panel`/`Journal`/`Persistence.Data`;
  - `client/` не импортирует серверные домены.
- [ ] В README добавлен раздел «Рефакторинг» (ссылка сюда + правило
      «один PR — одна фаза/один класс»).
- [ ] Игра запускается, `/ussr` и J-окно работают (ручная проверка).

---

## Приложение A. Как добавить новую систему (после рефакторинга)

1. Создать пакет/класс сервиса с интерфейсом `System`
   (`tick(SovietWorld)`, при необходимости `onDay(Day)`, `save/load(WorldState)`).
2. Зарегистрировать в `SovietWorld` (один список систем).
3. Состояние игрока — в `PlayerProfile`, мира — в `SovietWorld`,
   файла — в `WorldState` (подсостояние, не плоское поле).
4. UI — через `PanelBuilder` + `Command`; отправка — через `Ui`.
5. События, которые нужны другим системам, — `record`-ы в `core.events`,
   а не прямые вызовы.
6. Тесты: python-регрессии при необходимости + JUnit на чистую логику.

## Приложение B. Как добавить новую медаль / должность / урок

- **Медаль:** значение в `player.Medal` + `progress(profile)` внутри enum +
  счётчик в `MedalBook` (enum-ключ, не строка). Тексты — в enum, как сейчас.
- **Должность:** значение в `work.Job` с `check/wage/perk/requirements`
  внутри enum. Никаких новых `switch`-ов снаружи.
- **Урок:** `Lesson` + вопросы в `QuestionBank` + текст в `LessonNotes`;
  привязка к преподавателю — через `Teacher`/`NpcRegistry`, не строкой.

## Приложение C. Глоссарий имён (чтобы не плодить синонимы)

| Было | Становится | Почему |
|---|---|---|
| `Party` | `Rating` + `Wallet` + `Chat` + `PlayerAccess` | `Party` не описывает ни рейтинг, ни инвентарь, ни чат |
| `Careers`/`Career` | `PlayerProfile`/`Career` | профиль — это всё про игрока, а не только карьера |
| `FivePlan` | `FiveYearPlan` | полное имя вместо аббревиатуры |
| `Kgb` | `Kgb` (сервис) или `StateSecurity` | оставить короткое, если класс — сервис; доменный объект — без суффикса |
| `Housing` | `Housing` (сервис) + `Flat` (объект) | сейчас одно имя на сервис и объект |
| `CityBuild` | `CityGeometry` + `CityBuilder` | геометрия ≠ стройка |
| `Exams` | `Lesson` + `QuestionBank` + `LessonNotes` | данные ≠ банк вопросов ≠ тексты |
| `Actions` | `Command` + `Actions` (диспетчер) | действия — это команды, у них должен быть тип |
| `Persistence.Data` | `WorldState` | это состояние мира, а не «данные» вообще |
| `Ussr` | `UssrCommand` | команда, а не домен |

---

*Документ создан как план. Реализация — по фазам §6, каждый шаг с зелёными
тестами и без изменения поведения. Вопросы по плану — в PR к этому файлу.*
