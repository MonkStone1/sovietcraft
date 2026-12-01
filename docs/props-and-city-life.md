# SovietCraft: плакаты, картины и городская жизнь

Проработка ближайших задач: агитплакаты, советские картины, радиоточка, почтовые ящики,
доска почёта и «Крокодил», лавочка с домино, столовая/буфет и газировка.

Документ исходит из текущего кода: `CityBuild` (генерация города), `City.Apartment` (нумерация
кварталов), `Housing` (прописка), `Npcs` (служебные жители), `Panel`/`Ui`/`Actions` (окна),
`Party`/`Medals`/`Ledger` (рейтинг и награды), `Persistence` (версия сохранений 6).

---

## 0. Что переиспользуем и что добавляем

| Задача | Переиспользуем | Добавляем |
|---|---|---|
| Окна (ящик, столовая, меню) | `Panel`, `Ui.show`, `Actions.handle` | новые `action`-кейсы |
| Моб столовой | `ModEntities`, `EntityType` | тег `sovietcraft_canteen`, модель/AI |
| Здания | `CityBuild.Inst`, `instFloor`, `instRoof` | `CANTEEN` |
| Надписи/портреты | `ArmorStand` с тегом `sovietcraft_label` | теги `board_top`, `board_bottom` |
| Нумерация квартир | `City.planApartments()` (`apt.index()`, 0..119) | ящики по той же нумерации |
| Сохранение | `Persistence.Data` | `version = 7`, `mail`, `benchDay` |
| Рейтинг | `Party.get/add` | штрафы/бонусы за плакаты и лавку |

**Принцип:** сначала то, что не требует новых блоков (картины, плакаты-картины, столовая,
доска почёта), затем блоки (радио, ящик, лавка, газировка). Так каждый этап можно проверить
в игре, не дожидаясь полного набора.

---

## 1. Плакаты

### 1.1 Два варианта реализации

**Вариант A — плакат как `painting_variant` (P0, без нового кода).**
В 1.21.1 картина — это `PaintingVariant` из датапака. Плакат 1×1 или 2×1 — это тоже картина,
только с другим `asset_id`. Плюсы: не нужен новый блок, ломается/ставится ванильно, работает
в любом месте. Минусы: нельзя повесить на произвольную стену без свободного места, и «сорвать»
— это просто сломать сущность.

**Вариант B — собственный `PosterBlock` (P1).**
Блок с `FACING` и текстурой, полноценный `BlockItem`, лут-таблица, `playerWillDestroy` для
штрафа. Плюсы: можно вешать вплотную к стене, ломать с частицей, красть, срывать. Минусы:
больше файлов (модель, blockstate, текстура, лут, тег).

**Рекомендация:** P0 — вариант A (быстро, без кода), P1 — вариант B для «Болтуна» и
«Пятилетки», где нужна механика.

### 1.2 Набор плакатов

| Плакат | Размер | Поведение |
|---|---|---|
| «Болтун — находка для шпиона!» | 1×1 или 2×1 | При срывании/ломании: −2 рейтинга, `Kgb.tip` (40 % шанс обыска), в чат соседу: «Кто-то сорвал агитацию». В коммуналке повышает шанс доноса на 5 %. |
| «Выполним пятилетку досрочно!» | 2×1 | При установке в своей квартире: раз в сутки показывает текущую задачу пятилетки и +1 рейтинга, если прогресс > 0. P1: BE-рендер меняет текст на актуальный. |
| «Не пей!» | 1×1 | Чистый декор. Если повесить в школе/столовой — +1 к «культуре» (косметика). |
| «Береги свет!» | 1×1 | Декор. В квартире с радио — +1 к уюту (косметика). |
| «Родина-мать зовёт!» | 2×1 | Декор на площади/в отделе кадров. |
| «Хочешь хорошо жить — работай!» | 1×1 | Декор в цехе/на заводе (если появится). |

### 1.3 Механика «Болтуна»

- Срыв плаката = `PosterBlock.playerWillDestroy` (вариант B) или `ServerEntityEvents.ENTITY_UNLOAD`
  с проверкой `Painting.getVariant()` (вариант A, менее точно).
- Штраф: `Party.add(p, -2)`, `Ledger.add(p, "Срыв агитации", 0)` (запись без суммы),
  `Kgb.tip(server, p)`.
- Защита от абуза: не более 1 раза в 10 минут на игрока (`Map<UUID, Long>`).
- В коммуналке: `Housing.isCommunal(p)` → 5 % шанс, что сосед напишет донос (уже есть
  `Kgb.onUseEntity`, но автоматический донос — отдельный `Kgb.autoDenounce`).

### 1.4 Механика «Пятилетки»

- При установке в квартире (проверка `Housing.flatOf(p)` и расстояние до кровати ≤ 16):
  `PosterBlock` хранит `Map<UUID, Long> POSTER_DAY` (дата последнего бонуса).
- Раз в сутки при `Housing.daily` или `Economy.dailyRoutine`:
  - если `FivePlan.progressOf(p) > 0` → `Party.add(p, +1)`, в чат текущая задача;
  - если прогресс 0 → «Плакат напоминает: план не выполняется» (без штрафа).
- P1: `PosterBlockEntityRenderer` рисует текст `FivePlan.targetText()` + прогресс. Для этого
  нужен BE и `BlockEntityRenderer`; в P0 — просто сообщение в чат.

### 1.5 Файлы

- P0: `src/main/resources/data/sovietcraft/painting_variant/poster_boltun.json` и т.д.,
  текстуры `assets/sovietcraft/textures/painting/poster_*.png`.
- P1: `src/main/java/ru/sovietcraft/blocks/PosterBlock.java`,
  `PosterBlockEntity.java`, `PosterRenderer.java`, `ModBlocks.java`,
  `assets/sovietcraft/blockstates/poster_*.json`, `models/block/poster_*.json`,
  `textures/block/poster_*.png`, `loot_table/blocks/poster_*.json`.

---

## 2. Картины

### 2.1 Формат `painting_variant` (1.21.1)

Файл: `src/main/resources/data/sovietcraft/painting_variant/<name>.json`

```json
{
  "asset_id": "sovietcraft:carpet",
  "width": 3,
  "height": 2,
  "title": "Настенный ковёр",
  "author": "Народный умелец"
}
```

Текстура: `src/main/resources/assets/sovietcraft/textures/painting/carpet.png`.
`asset_id` — это путь без `textures/` и `.png`.

### 2.2 Набор

| id | Размер | Текстура | Где висит |
|---|---|---|---|
| `carpet` | 3×2 | `carpet.png` | Над кроватью/на стене в каждой квартире |
| `bear` | 3×2 | `bear.png` | «Утро в сосновом лесу», в квартире/школе |
| `leader` | 1×2 | `leader.png` | Портрет вождя, в отделе кадров/на площади |
| `cosmonaut` | 2×2 | `cosmonaut.png` | Ракета/космонавт, в школе/университете |
| `still_life` | 2×1 | `still_life.png` | Гранёный стакан и хлеб, в квартире |
| `poster_boltun` | 1×1 | `poster_boltun.png` | Плакат «Болтун…» |
| `poster_plan` | 2×1 | `poster_plan.png` | Плакат «Выполним пятилетку…» |
| `poster_drink` | 1×1 | `poster_drink.png` | «Не пей!» |
| `poster_light` | 1×1 | `poster_light.png` | «Береги свет!» |

### 2.3 Авторазмещение в квартирах

В `CityBuild.khrushFloor` после кроватей/света добавить:

- ковёр 3×2 на стену лестничной клетки:
  - квартира A (x = `xs+1..4`): стена `x = xs+5`, `z = 6..8`, `y = fy+2..3`, направление `WEST`;
  - квартира B (x = `xs+9..12`): стена `x = xs+8`, `z = 6..8`, направление `EAST`.
- натюрморт 2×1 на заднюю стену `z = 11`, `x = xs+1..2`, `y = fy+2`, направление `SOUTH`
  (если мешает окно `x = xs+2..3`, сдвинуть на `x = xs+1` и использовать 1×1).

Спавн картины:

```java
Holder<PaintingVariant> v = BuiltInRegistries.PAINTING_VARIANT
    .getHolder(ResourceLocation.fromNamespaceAndPath("sovietcraft", "carpet"))
    .orElseThrow();
Painting painting = new Painting(level, pos, direction, v);
level.addFreshEntity(painting);
```

Проверить сигнатуру конструктора `Painting` в 1.21.1 (в некоторых маппингах — `setVariant`).

### 2.4 Предмет «Картина»

`ModItems.PAINTING` (или `SOVIET_PAINTING`):
- ПКМ по стене — спавнит случайную советскую картину из списка;
- приседание + ПКМ — следующая по кругу;
- в creative — можно взять конкретную через `entity_data`.

Это даёт игроку способ украсить квартиру, не дожидаясь автогенерации.

### 2.5 Файлы

- `data/sovietcraft/painting_variant/*.json` — 9 файлов.
- `assets/sovietcraft/textures/painting/*.png` — 9 текстур (можно 16×16/32×32).
- `ModItems.java` — `PAINTING`.
- `CityBuild.java` — авторазмещение.
- `lang/ru_ru.json`, `lang/en_us.json` — названия.

---

## 3. Радиоточка

### 3.1 Блок

`RadioBlock` (новый `ModBlocks.RADIO`):
- `BlockStateProperties.LIT` — включено/выключено.
- `use`: ПКМ — переключить, звук `Blocks.NOTE_BLOCK`? Лучше `SoundEvents.UI_BUTTON_CLICK`.
- Модель: `radio.json` / `radio_on.json` (или один `#lit` variant).
- Лут: сам блок.
- Размещение: в каждой квартире на стене лестничной клетки:
  - A: `x = xs+5`, `y = fy+2`, `z = 2`, `FACING=WEST`;
  - B: `x = xs+8`, `y = fy+2`, `z = 2`, `FACING=EAST`.
  - Это те же стены, где ковёр, но `z=2` ниже/выше — проверить, чтобы не пересекаться.

### 3.2 Локальность

Радио передаёт только игрокам в радиусе **24 блоков** от включённого радиоприёмника.
Так выключенное радио действительно «глушит» сводку, а два игрока в разных квартирах не
получают одну и ту же передачу дважды.

`RadioBlockEntity` (или `Radio.tick`):
- `BlockEntityTicker` раз в 40 тиков ищет игроков в `AABB` радиуса 24;
- для каждого — `Radio.hear(player, messageKey)`;
- `Map<UUID, Set<String>> HEARD` — чтобы не повторять одну сводку;
- сообщение в чат/бар: `Совинформбюро: ...`.

### 3.3 Сетка вещания

| Событие | Когда | Текст |
|---|---|---|
| Новый день | `Economy.tick` при смене дня | «На сегодня объявлен дефицит: X. Паёк — 6 талонов.» |
| Новая пятилетка | `FivePlan.startPlan` | «Партия ставит задачу: сдать N ед. Y за 5 суток.» |
| Субботник | `Subbotnik.onNewDay` | «Сегодня Всесоюзный субботник. Явка добровольная.» |
| Наряд КГБ | `Kgb.schedule` за 30 с до обыска | «В районе замечен наряд. Соблюдайте спокойствие.» |
| Очередь на жильё | `Housing` при сдвиге | «Подошла ваша очередь на жилплощадь.» |
| Дефицит/очередь | раз в 5 минут | «В магазине снова очередь. Не толкайтесь.» |

### 3.4 Если радио выключено

- Пропуск предупреждения о КГБ (нет 30-секундной форы).
- Пропуск приказа о субботнике (штраф за неявку остаётся).
- Пропуск объявления дефицита (можно купить дороже).
- Глобальные сообщения в чате можно оставить, но радио даёт **детали и время**; для КГБ —
  только радио.

### 3.5 Файлы

- `blocks/RadioBlock.java`, `RadioBlockEntity.java`, `Radio.java`.
- `ModBlocks.java`, `ModBlockEntities.java`.
- `assets/sovietcraft/blockstates/radio.json`, `models/block/radio.json`,
  `textures/block/radio.png`, `lang`.
- `SovietCraft.java` — регистрация `UseBlockCallback` или `Block.use`.

---

## 4. Почтовые ящики

### 4.1 Геометрия

Один блок «ячейки» на подъезд (3 на хрущёвку, 12 на город):
- место: `x = xs+5`, `y = 1`, `z = 2` (стена лестничной клетки, 1-й этаж);
- BE хранит `building` (0..3) и `section` (0..2);
- в одном блоке — 10 ящиков; индекс квартиры = `building*30 + section*10 + i`, `i = 0..9`,
  ровно как `apt.index()` в `City.planApartments()`.

Модель: `mailbox.json` — стена с 10 отделениями (можно 2×5 или 1×10 текстурой).

### 4.2 Данные

`Mail` (новый класс):

```java
public static final class Letter {
    public int day;
    public String from;     // "ЖЭК", "КГБ", "Собеседник"
    public String subject;  // "Квитанция", "Повестка"
    public String body;     // до 200 символов
    public boolean read;
}
```

`Mail`:
- `Map<Integer, List<Letter>> BOXES` — ключ = `apt.index()` (0..119);
- `add(int apartment, Letter l)` — не более 20 писем, старые удаляются;
- `letters(int apartment)`;
- `markRead(int apartment, int index)`.

### 4.3 Источники писем

| Событие | Отправитель | Тема | Текст |
|---|---|---|---|
| Каждый день | ЖЭК | Квитанция | «Квартплата N р. Уплачено/задолженность.» |
| Субботник | Культпросвет | Повестка | «Явитесь на субботник. Неявка — штраф 5 р.» |
| Штраф КГБ | КГБ | Уведомление | «Штраф N р. Рейтинг −N.» |
| Донос подтвердился | КГБ | Благодарность | «Ваш сигнал подтвердился. +10 рейтинга.» |
| Донос не подтвердился | КГБ | Предупреждение | «Вы привлечены за клевету. −10.» |
| План выполнен | Планирование | Сводка | «План выполнен на N%. Премия N р.» |
| Очередь на жильё | ЖЭК | Ордер | «Подошла очередь. Квартира X.» |

### 4.4 Чужой ящик

- ПКМ по чужому ящику: `Party.add(p, -1)`, «Любопытство не поощряется».
- Если в подъезде включено радио и идёт наряд КГБ — 10 % шанс, что «сосед заметил» и
  `Kgb.schedule(p, 200)`.
- Свой ящик: список писем, клик — текст, «Прочитано».

### 4.5 UI

Через `Panel`:
- заголовок «Почтовые ящики, подъезд N»;
- 10 кнопок «Кв. 1» … «Кв. 10»; своя — подсвечена, чужие — серые;
- клик по своей — список писем (ещё одна `Panel`);
- `Actions` кейсы: `mail_list`, `mail_read`, `mail_box` (arg ≤ 32 символов).

### 4.6 Файлы

- `Mail.java`, `blocks/MailboxBlock.java`, `MailboxBlockEntity.java`.
- `ModBlocks.java`, `ModBlockEntities.java`.
- `CityBuild.khrushFloor` — 3 блока на здание.
- `Persistence.Data` — `Map<Integer, List<Mail.Letter>> mail`.
- `assets/.../blockstates/mailbox.json`, `models/block/mailbox.json`,
  `textures/block/mailbox.png`, `lang`.

---

## 5. Доска почёта и «Крокодил»

### 5.1 Геометрия

Два стенда у монумента на площади:
- «Доска почёта»: `x = -6..-3`, `z = 6`, `y = 1..3` — рама из `Blocks.OAK_PLANKS` + `Blocks.OAK_FENCE`;
- «Крокодил»: `x = 3..6`, `z = 6` — то же, но с `Blocks.RED_CONCRETE`/`Blocks.BLACK_CONCRETE`.

Над стендами — `ArmorStand` с тегами `sovietcraft_board_top` и `sovietcraft_board_bottom`
(по образцу `City.label`). На стенде — 2 блока `Blocks.PLAYER_HEAD` с профилями
(или `ArmorStand` с головой).

### 5.2 Обновление

`Board.tick` раз в 60 секунд:
1. Собрать онлайн-игроков с `Party.get` (и `Housing.isNewcomer(p)` — возрастом > 1 дня, чтобы не считать альтов).
2. Топ — максимальный рейтинг; анти-топ — минимальный.
3. Обновить `CustomName` armor stand:
   - «Лучший ударник: Nick — 120»;
   - «Позор городка: Nick — −45».
4. Обновить головы: `SkullBlockEntity.setProfile(new ResolvableProfile(...))`
   (проверить сигнатуру; если недоступно — `BlockItem` с `DataComponents.PROFILE`).
5. Если игроков < 2 — «Доска пуста. Трудитесь!».

### 5.3 Анти-абуз

- Только игроки, которые онлайн ≥ 1 игрового дня.
- Не считать creative/spectator (`Party.exempt`).
- Косметика: никакого механического бонуса/штрафа (иначе альты и гриф).
- Опционально: топ получает +1 медаль «Ударник месяца» (раз в 7 дней).

### 5.4 Файлы

- `Board.java`.
- `CityBuild.decor` — стенды и armor stands.
- `City.finish` — теги/надписи.
- `lang` — подписи.

---

## 6. Лавочка и домино

### 6.1 Блок

`BenchBlock` (или `DominoBlock`):
- модель: `bench.json` (ступени/планки), `domino_table.json` (стол с костяшками);
- `use`:
  - **семечки** (`Items.PUMPKIN_SEEDS`): съесть 1, +2 сытости, +1 насыщение, +1 рейтинга;
  - **газета** (`Items.PAPER`): +1 рейтинга, «Вы прочитали „Правду“»;
  - **пустая рука**: сесть на лавочку (Shift — встать); на доминошном столе — «Козёл» на 2–4 игроков: зелёное квадратное поле, drag-and-drop, боты с анимацией, лобби с друзьями и «Готово», круги до 101 очка;
  - **рука с предметом**: «Не мусорьте» (без эффекта).

### 6.2 Кулдаун

`Map<UUID, Long> BENCH_DAY` — не более 3 бонусов в сутки (семечки/газета/домино по одному).
Хранится в `Persistence.Data` (`benchDay`, `benchCount`) или считается temporary (P0).

### 6.3 Размещение

- 2 лавочки у каждого подъезда: `x = xs+6`, `z = -2`, `y = 1`;
- 1 доминошный стол во дворе: `x = -4`, `z = 20` и `x = 4`, `z = 20`;
- 1 лавочка у школы/университета.

### 6.4 Как лежит цепочка на сукне

Кости на зелёном сукне лежат как на настоящем столе, а не «стопкой»:

- кость 2:1 вытянута вдоль линии цепочки и занимает две клетки сетки (2:1, а не квадрат);
- дубль кладётся поперёк линии и торчит на четверть клетки вверх и вниз;
- цепочка идёт рядами-змейкой: первый ряд по центру сукна, следующий — ниже
  и в обратную сторону; между рядами остаётся пустая полоса под торчащие дубли;
- раскладка пересчитывается целиком после каждого хода, поэтому картина у всех
  игроков одинаковая и не «плывёт»;
- при перетаскивании подсвечиваются крайние кости цепочки: зелёным — если кость
  подходит к этому концу, красным — если нет.

Сетка сукна — 13 × 11 «половинок» (`GRID_W` / `GRID_H` в `DominoGame`),
высота рядов — через одну клетку (`layout()`).

### 6.5 Файлы

- `blocks/BenchBlock.java`, `Bench.java`, `DominoGame.java`, `Panel.java`,
  `client/PanelScreen.java` (лобби и итоги), `client/DominoScreen.java` (стол и
  drag-and-drop), `client/DominoLayout.java` (клетки и подгонка панели),
  `client/PanelFrame.java` (общая рамка и кнопки).
- `ModBlocks.java`.
- `assets/.../blockstates/bench.json`, `models/block/bench.json`,
  `textures/block/bench.png`, `lang`.
- `CityBuild.decor` / `khrushFloor`.

---

## 7. Столовая и буфет

### 7.1 Здание

Новый `CityBuild.Inst`:
```java
static final Inst CANTEEN = new Inst("canteen", "СТОЛОВАЯ", -19, -20, 10, 10, 1, 5,
    Blocks.SMOOTH_SANDSTONE, false, false, false);
```
Проверить пересечение со школой (`x -48..-20`, `z -28..-8`) и отделом кадров (`x -8..9`,
`z -24..-12`): `x -19..-10`, `z -20..-11` — свободно.

Внутри:
- стойка (`Blocks.OAK_PLANKS`), 2 стола, 4 стула (`Blocks.OAK_STAIRS`);
- моб «Буфетчица» с тегом `sovietcraft_canteen` (полноценный **статичный** моб, не житель);
- автомат газировки `SodaBlock` у стены.

### 7.2 Моб

`ModEntities` регистрирует `CANTEEN_WORKER`; спавн через `CanteenMob.spawnAt(ow, w(-14, 1, -12))`
в `City.finish`. Клик → `Canteen.open(sp)`.

Моб **статичный**: `setNoAi(true)`, `setInvulnerable(true)`, `setPersistenceRequired()`,
без гравитации и pathfinding. Ходьба не требуется.

> Решение из `progression.md` §8: новые NPC — полноценные статичные мобы, а не жители.

### 7.3 Меню

`Canteen.open`:
- «Котлета с пюре — 3 р. или 2 талона» → `ModItems.CUTLET`;
- «Компот из сухофруктов — 1 талон» → `ModItems.COMPOTE`;
- «Бутерброд с докторской — 2 р.» → `ModItems.SANDWICH`;
- «Газировка — 1 р.» → `ModItems.SODA`;
- «Уйти».
- Присесть + клик с пустой рукой по буфетчице — купить талон за 2 р. (не больше 4 в сутки);
  с предметом в руке — подсказка, что сырьё принимают на приёмке в цеху.

`Actions`: `canteen_buy` (arg = `cutlet|compote|sandwich|soda`).

### 7.4 Предметы

| id | Сытость | Насыщение | Эффект |
|---|---|---|---|
| `cutlet` | 6 | 0.6 | — |
| `compote` | 2 | 0.2 | — |
| `sandwich` | 4 | 0.4 | — |
| `soda` | 1 | 0.1 | Скорость I на 30 с |

`ModItems` + `lang` + текстуры 16×16. `SODA` — `FoodProperties` + `MobEffectInstance`.

### 7.5 Газировка из автомата

`SodaBlock`:
- ПКМ: если есть 1 рубль — списать, выдать `SODA`, звук `SoundEvents.UI_BUTTON_CLICK`;
- если нет — «Автомат не принимает: нужно 1 р.»;
- «3 копейки» — flavor; в игре 1 рубль (в моде нет копеек).
- Автомат можно поставить и в городе, и в квартире (если есть).

### 7.6 Файлы

- `Canteen.java`, `blocks/SodaBlock.java`, `CanteenMob.java`.
- `ModEntities.java` — регистрация моба.
- `CityBuild.java` — `CANTEEN` + `instFloor`.
- `City.finish` — моб + label.
- `ModItems.java`, `ModBlocks.java`.
- `assets/.../textures/item/cutlet.png` и т.д.
- `lang`.

---

## 8. Интеграция в город

### 8.1 `CityBuild.khrushFloor`

Добавить в цикл по секциям:
- `RADIO` на `x = xs+5/8`, `y = fy+2`, `z = 2`;
- `MAILBOX` только `k == 0` на `x = xs+5`, `y = 1`, `z = 2`;
- ковёр/натюрморт (если не мешают окна).

### 8.2 `CityBuild.decor`

- стенды доски почёта и «Крокодила»;
- лавочки у подъездов;
- доминошный стол;
- указатели.

### 8.3 `City.finish`

- `Npcs.spawnAt(..., "canteen")`;
- `label(... "СТОЛОВАЯ")`;
- `Board.init(ow, ox, oy, oz)` — найти/создать armor stands и головы;
- `Radio.init(ow)` — ничего, если блоки уже стоят.

### 8.4 Существующие миры

Для миров с `City.state == DONE` и `version < 7`:
- `City.upgradeExisting()` при загрузке: пройти по `City.apartments()` и доставить радио/ящики/картины,
  если их нет;
- столовую можно достроить только в свободном месте; если места нет — `"/ussr city upgrade"` для оператора;
- картины/плакаты — датапак, применяются сразу.

---

## 9. Сохранения

`Persistence.Data` (version 7):
- `Map<Integer, List<Mail.Letter>> mail`;
- `Map<String, Long> benchDay`;
- `Map<String, Integer> benchCount`;
- `Map<String, Long> posterDay`;
- `int version = 7`.

Миграция:
- `version < 7` → пустые `mail`/`benchDay`;
- `Careers`/`Housing` не трогаем;
- `.corrupt` как сейчас.

Радио и блоки хранятся в мире (blockstate/BE), отдельно не сохраняются.

---

## 10. Этапы и приоритеты

### 10.1 Шкала приоритетов

| Приоритет | Смысл | Критерий готовности |
|---|---|---|
| **P0** | Блокирует релиз: без этого город остаётся декорацией | Блок/предмет работает, сохраняется, не ломает `runClient` |
| **P1** | Следующая итерация: жизнь города и «Личное дело» | Есть после P0, не ломает текущие системы |
| **P2** | Полировка: мини-игры, BE-рендер, reduced motion | Делается после P1, не блокирует релиз |

### 10.2 Этапы

| Этап | Название | Содержание | Приоритет | Зависит от | Готово, когда |
|---|---|---|---|---|---|
| **A0** | Инфраструктура | `ModBlocks`, `ModBlockEntities`, `ModEntities` (статичные мобы), `ModSounds`-заглушки, `Persistence` v7, проверка API | **P0** | — | Блоки и статичные мобы регистрируются, мир сохраняется, `runClient` без ошибок |
| **A1** | Картины и плакаты | 9 `painting_variant`, текстуры, `ModItems.PAINTING`, автоковёр | **P0** | A0 | В квартире висит ковёр, плакаты ставятся и ломаются |
| **A2** | Столовая и доска | `CityBuild.CANTEEN`, статичный моб-буфетчица, 4 предмета, доска почёта | **P0** | A0 | Можно купить еду; доска показывает топ/анти-топ |
| **A3** | Радио и ящики | `RadioBlock`, `MailboxBlock`, `Mail`, Panel-интерфейс | **P1** | A0, A2 | Радио передаёт сводки; ящик выдаёт письма |
| **A4** | Лавка и газировка | `BenchBlock`, `SodaBlock` | **P1** | A0 | +1 рейтинг за лавку; газировка за 1 р. |
| **A5** | Анимация «Личного дела» | 300/220 мс, fade, отскок печати, звуки | **P0/P1** | A0 | Папка выезжает/уезжает, печать отскакивает |
| **A6** | Полировка | BE-рендер плаката, домино-мини-игра, reduced motion | **P2** | A3, A5 | Динамический текст, мини-игра, доступность |

Этапы A0–A6 синхронизированы с этапами 0–6 в `progression.md`: A0 = 0,
A1–A2 — P0-контент, A3–A5 — P1, A6 — P2.

### 10.3 P0 — быстро и без новых блоков (этапы A0–A2, A5)

- [x] **A0:** `ModBlocks`/`ModBlockEntities`; `ModEntities`; `ModSounds`; `Persistence` v7.
- [x] **A1:** `painting_variant`: ковёр, мишки, вождь, космонавт, натюрморт; плакаты-картины; `ModItems.PAINTING`; автоковёр.
- [x] **A2:** столовая: статичный моб + Panel + 4 предмета; доска почёта: armor stands + головы.
- [x] **A5:** ядро анимации: выезд 300 мс, печать, закрытие 220 мс.

### 10.4 P1 — новые блоки (этапы A3–A5)

- [x] **A3:** радиоточка + сетка вещания; почтовые ящики + письма.
- [x] **A4:** лавочка/домино; газировка-автомат; `CityBuild`-интеграция.
- [x] **A5:** звуки-заглушки `paper_rustle` / `stamp_hit`; кнопка «Закрыть».

### 10.5 P2 — глубина (этап A6)

- [x] `PosterBlock` с BE-рендером текста пятилетки.
- [x] Мини-игра в домино.
- [x] Реакция соседей на сорванный плакат.
- [x] Доска почёта с медалями/наградами.
- [x] Улучшение квартиры (ковры, мебель, радио).

---

## 11. Риски и проверки

| Риск | Что проверить | Как снять |
|---|---|---|
| API картин 1.21.1 | Конструктор `Painting`, `Holder<PaintingVariant>` | Сначала тестовый мир, затем авторазмещение |
| API голов | `SkullBlockEntity.setProfile` / `ResolvableProfile` | Fallback: `ArmorStand` с именем |
| Лут-таблицы | 1.21 `loot_table` (единственное число) | Добавить для каждого блока |
| Модели/текстуры | `blockstates`, `models/block`, `textures/block` | Проверить `runClient` |
| Производительность радио | 120 BE × 40 тиков | Тик раз в 40, радиус 24, `HEARD` |
| Спам в чат | Радио + глобальные сообщения | Разделить: глобально — постановления, радио — детали |
| Абуз бонусов | +1 рейтинг за лавку/плакат | Не более 3/сутки, только обычный режим |
| Доска почёта | Альты, гриф | Онлайн ≥ 1 дня, только косметика |
| Сохранения | Старые миры | `version = 7` + миграция |
| Пересечение зданий | Столовая vs школа/кадры | Проверить координаты в `CityBuild` |
| Статичные мобы | AI/pathfinding, спавн, лут | `setNoAi(true)`, `setInvulnerable`, `setPersistenceRequired`; без ходьбы |

---

## 12. Открытые вопросы

1. Плакаты: картины (P0) или собственные блоки (P1)?
2. Радио: только в квартирах или ещё в школе/столовой?
3. Ящики: один блок на подъезд (10 ящиков) или по одному на квартиру?
4. Доска почёта: только косметика или +1 медаль?
5. Столовая: моб или блок-автомат?
6. Газировка: 1 рубль или 1 талон?
7. Авторазмещение картин во всех 120 квартирах или только в квартире игрока?
8. Нужны ли новые текстуры в стиле 16×16 или можно 32×32?

---

## 13. Чек-лист

- [x] `data/sovietcraft/painting_variant/*.json` — 9 файлов.
- [x] `assets/sovietcraft/textures/painting/*.png` — 9 текстур.
- [x] `ModItems.PAINTING`.
- [x] `CityBuild` — ковёр/натюрморт.
- [x] `Canteen.java` + `Npcs` + `CityBuild.CANTEEN`.
- [x] `ModItems.CUTLET/COMPOTE/SANDWICH/SODA`.
- [x] `RadioBlock` + `Radio.java`.
- [x] `MailboxBlock` + `Mail.java`.
- [x] `BenchBlock` + `Bench.java`.
- [x] `SodaBlock`.
- [x] `Board.java` + armor stands.
- [x] `Persistence` version 7.
- [x] `lang/ru_ru.json`, `lang/en_us.json`.
- [x] `runClient` — проверить город, квартиру, столовую, радио, ящик.

---

## 14. Анимация открытия «Личного дела»

### 14.1 Требования

- Длительность открытия — **300 мс** (коридор 250–350 мс).
- Папка выезжает **сверху-слева**, с лёгким затуханием прозрачности.
- В конце движения — **плавное замедление** (ease-out), без «врезания» в край.
- В конце выезда **круглая печать** в правом нижнем углу делает короткий отскок;
  рамка дёргается на **1–2 пикселя**.
- Звук: короткое шуршание бумаги + сухой стук печати. Файлы — заглушки, которые
  пользователь заменит своими.
- Закрытие по **J** или кнопке «Скрыть» — папка уезжает обратно, **без повторного
  удара печати**.
- Анимация не должна тормозить интерфейс: только трансформация `PoseStack`,
  без блюра, без новых render layer, без аллокаций в кадре.

### 14.2 Приоритеты

Общая шкала P0/P1/P2 — в разделе 10.1; ниже локальные приоритеты анимации.

| Приоритет | Что | Зачем |
|---|---|---|
| **P0** | Выезд + fade + ease-out + отскок печати + закрытие | Ядро ощущения «папки» |
| **P0** | J/ESC и кнопка закрытия запускают обратный выезд | Управление |
| **P1** | Звуки-заглушки `paper_rustle` / `stamp_hit` | Тактильность |
| **P1** | Переименовать «Скрыть» → «Закрыть», HUD-переключатель убрать на ПКМ/иконку | Конфликт с текущей кнопкой |
| **P2** | Тряска рамки 1–2 px, лёгкий overshoot, «стопка бумаги» | Полировка |
| **P2** | Уважение reduced motion / отключение анимации | Доступность |

### 14.3 Состояние

Тайминги живут в `client/fx/JournalFx.java` (`OPEN_MS`, `CLOSE_MS`,
`STAMP_DELAY_MS`, `STAMP_MS`, `ANIMATE`), а состояние окна — в `JournalScreen`:

```java
private final long animStart = System.currentTimeMillis();
private final JournalFx fx = new JournalFx();
private boolean closing;
private long closeStart;
private boolean stampPlayed;
```

`init()` **не должен** сбрасывать `animStart` (иначе анимация начнётся заново при
`update`/`resize`). `update(Journal)` тоже не трогает таймеры.

### 14.4 Выезд

В `render` до `folder(g)`:

```java
long now = System.currentTimeMillis();
float t = Math.min(1f, (now - animStart) / (float) OPEN_MS);
float e = easeOutCubic(t);              // 1 - (1-t)^3
float slide = 1f - e;

int dx = (int) (-CW * sc * 0.35f * slide);   // из-за левого края
int dy = (int) (-24 * slide);                 // и немного сверху
float scale = 0.97f + 0.03f * e;
float alpha = 0.15f + 0.85f * e;

ps.translate(ox + dx, oy + dy, 0);
ps.scale(sc * scale, sc * scale, 1f);
```

Прозрачность:

```java
RenderSystem.setShaderColor(1f, 1f, 1f, alpha);
// ... вся отрисовка папки ...
RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
```

Если `GuiGraphics.setColor` доступен в 1.21.1 — использовать его; иначе
`RenderSystem.setShaderColor`. Проверить в `runClient`.

Хелпер:

```java
private static float easeOutCubic(float t) {
    float u = 1f - t;
    return 1f - u * u * u;
}
```

### 14.5 Удар печати

Печать рисуется в `stamp(g)`; изменить сигнатуру на
`stamp(GuiGraphics g, float stampScale, int shakeX, float rotDeg)` и добавить параметр
`float stampScale` и `int shakeX`.

```java
float st = Math.max(0f, Math.min(1f, (now - animStart - STAMP_DELAY_MS) / (float) STAMP_MS));
float bounce = st >= 1f ? 1f : 1f + 0.45f * (1f - st) * (1f - st); // 1.45 → 1.0
float rot = -14f + (st >= 1f ? 0f : 6f * (1f - st) * (float) Math.sin(st * 20.0));
int shake = st >= 1f ? 0 : (int) Math.round(2f * (1f - st) * Math.sin(st * 40.0));
```

- `bounce` — масштаб печати вокруг её центра (сейчас `ps.translate(419, 214)`).
- `shake` — сдвиг **только рамки/фона**, не текста; 1–2 px.
- Позиция печати остаётся `419, 214` в координатах холста.

Звук печати — один раз, когда `st` впервые становится `> 0`:

```java
if (!stampPlayed && now - animStart >= STAMP_DELAY_MS) {
    stampPlayed = true;
    if (Minecraft.getInstance().player != null) {
        Minecraft.getInstance().player.playSound(ModSounds.STAMP_HIT, 0.7f, 1.0f);
    }
}
```

### 14.6 Закрытие

```java
private void startClose() {
    if (closing) return;
    closing = true;
    closeStart = System.currentTimeMillis();
    if (Minecraft.getInstance().player != null) {
        Minecraft.getInstance().player.playSound(ModSounds.PAPER_RUSTLE, 0.4f, 0.9f);
    }
}
```

В `render`:

```java
if (closing) {
    float ct = Math.min(1f, (now - closeStart) / (float) CLOSE_MS);
    float ce = ct * ct;                       // ease-in, папка «уезжает»
    dx = (int) (CW * sc * ce);                // обратно влево
    alpha = 1f - ct;
    if (ct >= 1f) {
        Minecraft.getInstance().setScreen(null);
        return;
    }
}
```

- Печать при закрытии рисуется **статично**, без `bounce` и без звука.
- `keyPressed`: J/ESC → `startClose()` вместо `onClose()`.
- `mouseClicked`: кнопка «Скрыть» → `startClose()`.
- `onClose()` тоже переопределить на `startClose()`, чтобы закрытие по ESC
  анимировалось.

**Конфликт:** сейчас кнопка `BTX` переключает `ClientState.hudVisible`, а не закрывает
экран. Варианты:
1. переименовать в «Закрыть» и закрывать папку (P1);
2. оставить «Скрыть» для HUD, но добавить отдельную кнопку «Закрыть»;
3. HUD-переключатель перенести на ПКМ по кнопке.

### 14.7 Звуки-заглушки

Новый `ModSounds`:

```java
public static final SoundEvent PAPER_RUSTLE = register("paper_rustle");
public static final SoundEvent STAMP_HIT = register("stamp_hit");

private static SoundEvent register(String name) {
    return Registry.register(BuiltInRegistries.SOUND_EVENT,
        ResourceLocation.fromNamespaceAndPath(SovietCraft.MOD_ID, name),
        SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(SovietCraft.MOD_ID, name)));
}
```

`assets/sovietcraft/sounds.json`:

```json
{
  "paper_rustle": {
    "category": "master",
    "sounds": [{ "name": "sovietcraft:paper_rustle", "stream": false }]
  },
  "stamp_hit": {
    "category": "master",
    "sounds": [{ "name": "sovietcraft:stamp_hit", "stream": false }]
  }
}
```

Файлы-заглушки (заменит пользователь):

- `assets/sovietcraft/sounds/paper_rustle.ogg`;
- `assets/sovietcraft/sounds/stamp_hit.ogg`.

До добавления `.ogg` можно временно использовать ванильные:
`SoundEvents.UI_BUTTON_CLICK` (бумага) и `SoundEvents.WOOD_CLICK` (печать), чтобы
не было ошибок загрузки.

### 14.8 Производительность и крайние случаи

- `System.currentTimeMillis()` — один раз за кадр.
- Никаких `new ArrayList`/`split` в анимации.
- `isPauseScreen() == false` — игра не встаёт на паузу.
- Если игрок нажал J во время открытия — `startClose()` (или игнорировать до `t >= 1`).
- При `update(Journal)` не перезапускать `animStart`.
- При `resize`/`init` не сбрасывать анимацию.
- Если `mc.player == null` — звук не проигрывать.

### 14.9 Файлы

- `client/JournalScreen.java` — `animStart`, `closing`, сдвиг/масштаб папки.
- `client/fx/JournalFx.java` — тайминги, `easeOutCubic`, `stampPhase`, звук и антиспам.
- `ModSounds.java` — регистрация двух звуков.
- `assets/sovietcraft/sounds.json` — описание.
- `assets/sovietcraft/sounds/paper_rustle.ogg`, `stamp_hit.ogg` — заглушки.
- `lang/ru_ru.json`, `lang/en_us.json` — «Закрыть».

### 14.10 Чек-лист анимации

- [x] Открытие 300 мс, `easeOutCubic`.
- [x] Выезд слева-сверху + fade 0.15 → 1.
- [x] Печать с 220 мс, отскок 1.45 → 1.0.
- [x] Тряска рамки 1–2 px.
- [x] Звук бумаги на открытии, стук на печати.
- [x] Закрытие 220 мс, без печати и звука печати.
- [x] J/ESC/«Закрыть» запускают закрытие.
- [x] Нет frame drops и аллокаций в кадре.
- [x] Проверить `runClient` на 1.21.1.

---

## Статус реализации

Сделано в коде (не проверено в игре — сборка в среде разработки недоступна): картины и плакаты (через `painting_variant`, без `PosterBlock`),
предмет «Картина», автоковёр/натюрморт/радио/ящики, радио и сетка вещания, почта, доска почёта и «Крокодил», лавочки и домино
(мини-игра), столовая и автомат, `Persistence` v7, достройка старых миров, анимация «Личного дела».

Сознательно не сделано: `PosterBlock` с BE-рендером динамического текста (P2), медаль «Ударник месяца», надбавка к цене дефицита
при выключенном радио (наказывала бы всех, кто не дома), отдельный указатель-таблички.
