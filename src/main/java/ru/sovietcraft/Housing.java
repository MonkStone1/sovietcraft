package ru.sovietcraft;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;

import java.util.*;

/** Прописка и квартиры. В городе квартира = жилплощадь хрущёвки (вместимость — число кроватей); вне города — по старой схеме. */
public final class Housing {
    public static final class Flat {
        public final int id;
        public final BlockPos pos;
        public final int capacity;
        public final String label;
        public final Set<UUID> residents = new LinkedHashSet<>();
        Flat(int id, BlockPos pos, int capacity, String label) {
            this.id = id; this.pos = pos; this.capacity = capacity; this.label = label;
        }
    }

    public static final int APT_ID_BASE = 100000;
    public static final int REG_FEE = 5;
    public static final int RENT_SOLO = 8;
    public static final int RENT_COMMUNAL = 4;
    public static final int MAX_RESIDENTS = 5;
    public static final int JOIN_RADIUS = 16;
    public static final int WELCOME_RUBLES = 30;

    private static int nextId = 1;
    private static final Map<Integer, Flat> FLATS = new HashMap<>();
    private static final Map<UUID, Integer> HOME = new HashMap<>();
    private static final Map<UUID, Long> FIRST_DAY = new HashMap<>();
    private static final Map<UUID, String> NAMES = new HashMap<>();
    private static final Map<UUID, Long> LEAVE_CONFIRM = new HashMap<>();
    private static final Set<UUID> ASSIGNED = new HashSet<>();   // кому уже выдавали ордер
    private static final Map<UUID, Long> HOUSING_QUEUE = new LinkedHashMap<>();   // очередь на жильё: UUID → день подачи
    private static final int UTILITIES_TALONS = 1;   // коммунальные услуги ЖЭКа, раз в 3 дня
    private static final int UTILITIES_PERIOD = 3;
    public static final int PENSION_DAYS = 1000;   // 1000 суток в Союзе
    public static final int PENSION_PERIOD = 30;   // выплата раз в 30 суток
    public static final int PENSION_PAY = 100;

    public static Flat flatOf(UUID id) {
        Integer f = HOME.get(id);
        return f == null ? null : FLATS.get(f);
    }
    public static boolean registered(ServerPlayer p) { return flatOf(p.getUUID()) != null; }
    public static boolean isCommunal(ServerPlayer p) {
        Flat f = flatOf(p.getUUID());
        return f != null && f.residents.size() >= 2;
    }
    public static boolean sameFlat(ServerPlayer a, ServerPlayer b) {
        Flat f = flatOf(a.getUUID());
        return f != null && f == flatOf(b.getUUID());
    }

    /** Первый день игрока в Союзе: подъёмные и «временная регистрация» на сутки. */
    public static void noteSeen(ServerPlayer p, long day) {
        if (FIRST_DAY.putIfAbsent(p.getUUID(), day) == null) {
            Currency.give(p, WELCOME_RUBLES);
            Ledger.add(p, "Подъёмные", WELCOME_RUBLES);
            String tail = City.isLegacy()
                ? " Пропишитесь: присядьте и кликните по своей кровати пустой рукой (пошлина " + REG_FEE
                  + " р.). Без прописки со второго дня нет ни зарплаты, ни пайка."
                : " Жилплощадь выдаётся автоматически (ордер придёт, как только достроят город).";
            Party.say(p, "Добро пожаловать в Союз! Выданы подъёмные: " + WELCOME_RUBLES + " р." + tail
                + " Личное дело — клавиша J; работу дают в отделе кадров.", ChatFormatting.GOLD);
        }
    }

    public static boolean canReceiveRation(ServerPlayer p, long day) {
        return registered(p) || FIRST_DAY.getOrDefault(p.getUUID(), -1L) == day;
    }

    /** Сколько суток игрок живёт в Союзе (для пенсии и медали «Пенсионер»). */
    public static int daysInUnion(ServerPlayer p) {
        Long first = FIRST_DAY.get(p.getUUID());
        if (first == null) return 0;
        long day = p.getServer().overworld().getDayTime() / 24000L;
        return (int) Math.max(0, day - first);
    }

    /** Ежедневно: зарплата, квартплата, соседские неприятности. */
    public static void daily(ServerPlayer p) {
        Flat f = flatOf(p.getUUID());
        if (f == null) return;

        Jobs.daily(p);              // стаж, разряд, премии, выговоры
        Jobs.checkDismissal(p);
        int wage = Jobs.wageFor(p);
        int rent = f.residents.size() == 1 ? RENT_SOLO : RENT_COMMUNAL;
        if (wage > 0) {
            Currency.give(p, wage);
            Ledger.add(p, "Зарплата", wage);
            Party.say(p, "Зарплата (" + Jobs.titleOf(p) + "): " + wage + " р.", ChatFormatting.YELLOW);
        } else {
            Party.say(p, "Вы пока ученик без должности: зарплата не положена. Идите в отдел кадров (личное дело — клавиша J).", ChatFormatting.RED);
        }
        Posters.dailyPlan(p);   // плакат «Выполним пятилетку досрочно!»
        if (Party.take(p, ModItems.RUBLE, rent)) {
            Ledger.add(p, "Квартплата", -rent);
            Mail.sendTo(p, "ЖЭК", "Квитанция", "Квартплата " + rent + " р. Уплачено.");
            Party.say(p, "Квартплата списана: " + rent + " р.", ChatFormatting.YELLOW);
        } else {
            Mail.sendTo(p, "ЖЭК", "Квитанция", "Квартплата " + rent + " р. Задолженность! Рейтинг снижен.");
            Party.add(p, -3);
            Party.say(p, "Задолженность по квартплате! Соседи недовольны, рейтинг снижен.", ChatFormatting.RED);
        }

        // ЖЭК: коммунальные услуги (вода, свет) — раз в несколько дней, за талоны.
        long day = p.getServer().overworld().getDayTime() / 24000L;
        if (day % UTILITIES_PERIOD == 0) {
            if (Party.take(p, ModItems.TALON, UTILITIES_TALONS)) {
                Medals.inc(p, "utilities");
                Party.say(p, "ЖЭК: коммунальные услуги оплачены (" + UTILITIES_TALONS + " талон).", ChatFormatting.GRAY);
            } else {
                Party.add(p, -1);
                Party.say(p, "ЖЭК: нет талонов на коммуналку. Отключили воду, соседи недовольны.", ChatFormatting.RED);
            }
        }

        // Пенсия: 1000 суток в Союзе, выплата раз в 30 суток.
        if (daysInUnion(p) >= PENSION_DAYS && day % PENSION_PERIOD == 0) {
            Currency.give(p, PENSION_PAY);
            Ledger.add(p, "Пенсия", PENSION_PAY);
            Party.say(p, "Пенсия ветерана: " + PENSION_PAY + " р. Спасибо за долгий труд.", ChatFormatting.GOLD);
        }

        if (f.residents.size() >= 2 && p.getRandom().nextFloat() < 0.25f && Party.take(p, ModItems.TALON, 1)) {
            Party.say(p, "У вас пропал талон с общей кухни. Подозрение падает на соседей...", ChatFormatting.RED);
            List<UUID> others = new ArrayList<>(f.residents);
            others.remove(p.getUUID());
            Collections.shuffle(others);
            for (UUID u : others) {
                ServerPlayer o = p.getServer().getPlayerList().getPlayer(u);
                if (o != null) {
                    Party.give(o, new ItemStack(ModItems.TALON));
                    Party.say(o, "На кухне вам попался чужой талон. Совесть молчит.", ChatFormatting.GRAY);
                    break;
                }
            }
        }
    }

    // ---------------------------------------------------------------- ордер

    /** Новому жителю города выдаётся квартира (сначала свободная, иначе подселение) и он отправляется домой. */
    public static void assignIfNeeded(ServerPlayer p) {
        UUID id = p.getUUID();
        if (Party.exempt(p) || ASSIGNED.contains(id) || p.level().dimension() != Level.OVERWORLD) return;
        if (registered(p)) { ASSIGNED.add(id); return; }

        City.Apartment best = null;
        for (City.Apartment a : City.apartments()) {
            Flat f = FLATS.get(APT_ID_BASE + a.index());
            int n = f == null ? 0 : f.residents.size();
            if (n == 0) { best = a; break; }
            if (best == null && n < a.capacity()) best = a;
        }
        if (best == null) {
            enqueue(p);
            return;
        }
        if (!registerApartment(p, best, true)) return;
        ASSIGNED.add(id);

        ServerLevel ow = p.getServer().overworld();
        BlockPos s = best.spawn();
        p.teleportTo(ow, s.getX() + 0.5, s.getY(), s.getZ() + 0.5, 0f, 0f);
        Party.say(p, "Вам выдан ордер на жилплощадь: " + best.label() + ". Вы начинаете дома. "
            + "Школа, университет и отдел кадров — на площади, ищите надписи над входами.", ChatFormatting.GOLD);
    }

    // ------------------------------------------------------------- очередь

    /** Нет свободного жилья — ставим в очередь (по времени подачи). */
    private static void enqueue(ServerPlayer p) {
        UUID id = p.getUUID();
        if (HOUSING_QUEUE.containsKey(id)) {
            Party.say(p, "Вы уже стоите в очереди на квартиру (место " + queuePosition(id) + ").", ChatFormatting.YELLOW);
            return;
        }
        if (registered(p)) return;
        long day = p.getServer().overworld().getDayTime() / 24000L;
        HOUSING_QUEUE.put(id, day);
        ASSIGNED.add(id);   // чтобы assignIfNeeded не дёргал очередь каждый тик
        Party.say(p, "Свободного жилья нет. Вы поставлены на очередь на квартиру (место "
            + queuePosition(id) + "). Ордер придёт, как только освободится жилплощадь.", ChatFormatting.YELLOW);
    }

    private static int queuePosition(UUID id) {
        int pos = 1;
        for (UUID u : HOUSING_QUEUE.keySet()) { if (u.equals(id)) return pos; pos++; }
        return -1;
    }

    /** Ежедневно: раздаём освободившиеся квартиры первым в очереди. */
    public static void onNewDay(MinecraftServer server, long day) {
        if (HOUSING_QUEUE.isEmpty()) return;
        for (UUID id : new ArrayList<>(HOUSING_QUEUE.keySet())) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null) continue;   // офлайн — ждёт
            if (registered(p)) { HOUSING_QUEUE.remove(id); continue; }

            City.Apartment best = null;
            for (City.Apartment a : City.apartments()) {
                Flat f = FLATS.get(APT_ID_BASE + a.index());
                int n = f == null ? 0 : f.residents.size();
                if (n == 0) { best = a; break; }
                if (best == null && n < a.capacity()) best = a;
            }
            if (best == null) break;   // жилья всё ещё нет — ждём следующего дня
            if (!registerApartment(p, best, true)) continue;
            HOUSING_QUEUE.remove(id);
            ASSIGNED.add(id);
            Medals.inc(p, "queue");
            Mail.sendTo(p, "ЖЭК", "Ордер", "Подошла очередь. Квартира: " + best.label() + ".");
            Radio.sayTo(p, "queue-" + id + "-" + day, "Подошла ваша очередь на жилплощадь.");
            ServerLevel ow = server.overworld();
            BlockPos s = best.spawn();
            p.teleportTo(ow, s.getX() + 0.5, s.getY(), s.getZ() + 0.5, 0f, 0f);
            Party.say(p, "Подошла ваша очередь! Выдан ордер: " + best.label() + ". Добро пожаловать домой.", ChatFormatting.GOLD);
        }
    }

    // -------------------------------------------------------------- прописка

    private static boolean registerApartment(ServerPlayer p, City.Apartment apt, boolean free) {
        int fid = APT_ID_BASE + apt.index();
        Flat f = FLATS.get(fid);
        if (f != null && f.residents.size() >= f.capacity) {
            Party.say(p, "Жилплощадь исчерпана: в этой квартире уже " + f.capacity + " жильца.", ChatFormatting.RED);
            return false;
        }
        if (!free && !Party.take(p, ModItems.RUBLE, REG_FEE)) {
            Party.say(p, "Госпошлина за прописку: " + REG_FEE + " р.", ChatFormatting.RED);
            return false;
        }
        if (!free) Ledger.add(p, "Прописка", -REG_FEE);
        boolean joined = f != null && !f.residents.isEmpty();
        if (f == null) {
            f = new Flat(fid, apt.bed(), apt.capacity(), apt.label());
            FLATS.put(fid, f);
        }
        f.residents.add(p.getUUID());
        HOME.put(p.getUUID(), fid);
        HOUSING_QUEUE.remove(p.getUUID());
        NAMES.put(p.getUUID(), p.getGameProfile().getName());
        BlockPos s = apt.spawn();
        p.setRespawnPosition(Level.OVERWORLD, s, 0f, true, false);

        if (joined) {
            Party.say(p, "Вы прописаны в коммуналке: " + apt.label() + " (жильцов: " + f.residents.size()
                + "). Квартплата " + RENT_COMMUNAL + " р., но соседи следят друг за другом. "
                + "Донос на соседа: присесть и кликнуть по нему листом бумаги.", ChatFormatting.GREEN);
        } else if (!free) {
            Party.say(p, "Вы прописаны: " + apt.label() + ". Квартплата " + RENT_SOLO + " р./сутки.", ChatFormatting.GREEN);
        }
        return true;
    }

    public static void register(ServerPlayer p, BlockPos bed) {
        if (p.level().dimension() != Level.OVERWORLD) {
            Party.say(p, "Прописка оформляется только в Верхнем мире.", ChatFormatting.RED);
            return;
        }
        if (registered(p)) {
            Party.say(p, "Вы уже прописаны.", ChatFormatting.RED);
            return;
        }
        City.Apartment apt = City.apartmentAt(bed);
        if (apt != null) {
            registerApartment(p, apt, false);
            return;
        }

        // вне города: жильцы одной округи делят «дом»
        Flat target = null;
        for (Flat f : FLATS.values()) {
            if (f.id < APT_ID_BASE && f.pos.distSqr(bed) <= JOIN_RADIUS * JOIN_RADIUS) { target = f; break; }
        }
        if (target != null && target.residents.size() >= target.capacity) {
            Party.say(p, "Жилплощадь исчерпана: в доме уже " + target.capacity + " жильцов.", ChatFormatting.RED);
            return;
        }
        if (!Party.take(p, ModItems.RUBLE, REG_FEE)) {
            Party.say(p, "Госпошлина за прописку: " + REG_FEE + " р.", ChatFormatting.RED);
            return;
        }
        Ledger.add(p, "Прописка", -REG_FEE);
        boolean joined = target != null;
        if (!joined) {
            target = new Flat(nextId++, bed, MAX_RESIDENTS,
                "частный дом (" + bed.getX() + ", " + bed.getY() + ", " + bed.getZ() + ")");
            FLATS.put(target.id, target);
        }
        target.residents.add(p.getUUID());
        HOME.put(p.getUUID(), target.id);
        HOUSING_QUEUE.remove(p.getUUID());
        NAMES.put(p.getUUID(), p.getGameProfile().getName());

        if (joined) {
            Party.say(p, "Вы прописаны в коммуналке: " + target.label + " (жильцов: " + target.residents.size()
                + "). Квартплата теперь " + RENT_COMMUNAL + " р., но соседи следят друг за другом.", ChatFormatting.GREEN);
        } else {
            Party.say(p, "Вы прописаны: " + target.label + ". Квартплата " + RENT_SOLO + " р./сутки.", ChatFormatting.GREEN);
        }
    }

    public static boolean unregister(ServerPlayer p) {
        Flat f = flatOf(p.getUUID());
        if (f == null) return false;
        f.residents.remove(p.getUUID());
        HOME.remove(p.getUUID());
        if (f.residents.isEmpty() && f.id < APT_ID_BASE) FLATS.remove(f.id);
        return true;
    }

    public static String describe(ServerPlayer p) {
        Flat f = flatOf(p.getUUID());
        if (f == null) {
            if (HOUSING_QUEUE.containsKey(p.getUUID()))
                return "Прописка: очередь на квартиру (место " + queuePosition(p.getUUID()) + ")";
            return "Прописка: отсутствует (присядьте и кликните по кровати пустой рукой)";
        }
        List<String> names = new ArrayList<>();
        for (UUID u : f.residents) names.add(NAMES.getOrDefault(u, "неизвестный"));
        String kind = f.residents.size() == 1 ? "отдельная" : "коммуналка";
        int rent = f.residents.size() == 1 ? RENT_SOLO : RENT_COMMUNAL;
        return "Прописка: " + f.label + " [" + f.pos.getX() + ", " + f.pos.getY() + ", " + f.pos.getZ() + "] ("
            + kind + "; жильцы: " + String.join(", ", names) + "). Квартплата " + rent + " р./сутки";
    }

    /** Присесть + ПКМ по кровати пустой рукой: прописка; если уже прописан — выписка по повторному клику. */
    public static InteractionResult onUseBlock(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !player.isShiftKeyDown() || !player.getMainHandItem().isEmpty())
            return InteractionResult.PASS;
        if (level.isClientSide || !(player instanceof ServerPlayer sp) || Party.exempt(sp)
            || !level.getBlockState(hit.getBlockPos()).is(BlockTags.BEDS))
            return InteractionResult.PASS;

        Flat f = flatOf(sp.getUUID());
        if (f == null) {
            register(sp, hit.getBlockPos());
            return InteractionResult.SUCCESS;
        }
        long now = sp.getServer().getTickCount();
        Long until = LEAVE_CONFIRM.get(sp.getUUID());
        if (until != null && now <= until) {
            LEAVE_CONFIRM.remove(sp.getUUID());
            unregister(sp);
            Party.say(sp, "Вы выписаны. Без прописки нет зарплаты и пайка.", ChatFormatting.YELLOW);
        } else {
            LEAVE_CONFIRM.put(sp.getUUID(), now + 200);
            Party.say(sp, "Вы прописаны: " + f.label + ". Чтобы выписаться, повторите то же самое в течение 10 секунд.", ChatFormatting.YELLOW);
        }
        return InteractionResult.SUCCESS;
    }

    // ------------------------------------------------------------ сохранение

    static void save(Persistence.Data d) {
        d.nextFlatId = nextId;
        for (Flat f : FLATS.values()) {
            Persistence.FlatData fd = new Persistence.FlatData();
            fd.id = f.id;
            fd.x = f.pos.getX();
            fd.y = f.pos.getY();
            fd.z = f.pos.getZ();
            fd.capacity = f.capacity;
            fd.label = f.label;
            for (UUID u : f.residents) fd.residents.add(u.toString());
            d.flats.add(fd);
        }
        FIRST_DAY.forEach((k, v) -> d.firstDay.put(k.toString(), v));
        NAMES.forEach((k, v) -> d.names.put(k.toString(), v));
        for (UUID u : ASSIGNED) d.assigned.add(u.toString());
        for (UUID u : HOUSING_QUEUE.keySet()) d.housingQueue.add(u.toString());
    }

    static void load(Persistence.Data d) {
        FLATS.clear();
        HOME.clear();
        FIRST_DAY.clear();
        NAMES.clear();
        LEAVE_CONFIRM.clear();
        ASSIGNED.clear();
        HOUSING_QUEUE.clear();
        nextId = Math.max(1, d.nextFlatId);
        for (Persistence.FlatData fd : d.flats) {
            String label = fd.label != null ? fd.label : "квартира №" + fd.id;
            Flat f = new Flat(fd.id, new BlockPos(fd.x, fd.y, fd.z), Math.max(1, fd.capacity), label);
            for (String s : fd.residents) {
                UUID u = UUID.fromString(s);
                f.residents.add(u);
                HOME.put(u, f.id);
            }
            FLATS.put(f.id, f);
            if (f.id < APT_ID_BASE) nextId = Math.max(nextId, f.id + 1);
        }
        d.firstDay.forEach((k, v) -> FIRST_DAY.put(UUID.fromString(k), v));
        d.names.forEach((k, v) -> NAMES.put(UUID.fromString(k), v));
        for (String s : d.assigned) ASSIGNED.add(UUID.fromString(s));
        if (d.housingQueue != null) for (String s : d.housingQueue) HOUSING_QUEUE.put(UUID.fromString(s), 0L);
    }

    /** Две строки для модуля «Прописка» в личном деле. */
    public static List<String> journalLines(ServerPlayer p) {
        Flat f = flatOf(p.getUUID());
        if (f == null) {
            if (HOUSING_QUEUE.containsKey(p.getUUID()))
                return List.of("Очередь на квартиру", "Место " + queuePosition(p.getUUID()) + " · ждите ордер");
            return List.of("Не прописан", "Присядьте и кликните по кровати пустой рукой");
        }
        int rent = f.residents.size() == 1 ? RENT_SOLO : RENT_COMMUNAL;
        return List.of(f.label, "[" + f.pos.getX() + ", " + f.pos.getY() + ", " + f.pos.getZ() + "] · жильцов: "
            + f.residents.size() + " · квартплата " + rent + " р./сут.");
    }
}
