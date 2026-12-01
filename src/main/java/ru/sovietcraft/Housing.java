package ru.sovietcraft;

import ru.sovietcraft.core.MoneyJournal;
import ru.sovietcraft.persistence.WorldState;

import ru.sovietcraft.city.City;
import ru.sovietcraft.city.CityFlats;
import ru.sovietcraft.work.Jobs;

import ru.sovietcraft.economy.Currency;

import ru.sovietcraft.core.HousingRegistry;
import ru.sovietcraft.core.SovietWorld;

import ru.sovietcraft.player.HousingState;
import ru.sovietcraft.player.PlayerProfile;
import ru.sovietcraft.player.Money;

import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.PlayerAccess;
import ru.sovietcraft.player.Wallet;

import ru.sovietcraft.core.GameClock;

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
        private final Set<UUID> residents = new LinkedHashSet<>();

        Flat(int id, BlockPos pos, int capacity, String label) {
            this.id = id; this.pos = pos; this.capacity = capacity; this.label = label;
        }

        /** Возвращает жильцов только для чтения. */
        public Set<UUID> residents() { return Collections.unmodifiableSet(residents); }

        /** Сколько человек прописано. */
        public int size() { return residents.size(); }

        /** Есть ли свободные места. */
        public boolean isEmpty() { return residents.isEmpty(); }

        /** Прописан ли игрок в этой квартире. */
        public boolean has(UUID id) { return residents.contains(id); }

        /** Прописывает игрока. */
        public void join(UUID id) { residents.add(id); }

        /** Выписывает игрока. */
        public void leave(UUID id) { residents.remove(id); }
    }

    public static final int APT_ID_BASE = 100000;
    public static final int REG_FEE = 5;
    public static final int RENT_SOLO = 8;
    public static final int RENT_COMMUNAL = 4;
    public static final int MAX_RESIDENTS = 5;
    public static final int JOIN_RADIUS = 16;
    public static final int WELCOME_RUBLES = 30;

    private static final int UTILITIES_TALONS = 1;   // коммунальные услуги ЖЭКа, раз в 3 дня
    private static final int UTILITIES_PERIOD = 3;
    public static final int PENSION_DAYS = 1000;   // 1000 суток в Союзе
    public static final int PENSION_PERIOD = 30;   // выплата раз в 30 суток
    public static final int PENSION_PAY = 100;

    private static HousingState state(UUID id) {
        return SovietWorld.active().profile(id).housing();
    }

    private static HousingRegistry registry() {
        return SovietWorld.active().housingRegistry();
    }

    public static Flat flatOf(UUID id) {
        Integer flatId = state(id).flatId();
        return flatId == null ? null : registry().flat(flatId);
    }
    public static boolean registered(ServerPlayer p) { return flatOf(p.getUUID()) != null; }
    public static boolean isCommunal(ServerPlayer p) {
        Flat f = flatOf(p.getUUID());
        return f != null && f.size() >= 2;
    }
    public static boolean sameFlat(ServerPlayer a, ServerPlayer b) {
        Flat f = flatOf(a.getUUID());
        return f != null && f == flatOf(b.getUUID());
    }

    /** Первый день игрока в Союзе: подъёмные и «временная регистрация» на сутки. */
    public static void noteSeen(ServerPlayer p, long day) {
        if (state(p.getUUID()).recordFirstDay(day)) {
            Currency.give(p, Money.of(WELCOME_RUBLES));
            MoneyJournal.add(p, "Подъёмные", Money.of(WELCOME_RUBLES));
            String tail = City.isLegacy()
                ? " Пропишитесь: присядьте и кликните по своей кровати пустой рукой (пошлина " + REG_FEE
                  + " р.). Без прописки со второго дня нет ни зарплаты, ни пайка."
                : " Жилплощадь выдаётся автоматически (ордер придёт, как только достроят город).";
            Chat.say(p, "Добро пожаловать в Союз! Выданы подъёмные: " + WELCOME_RUBLES + " р." + tail
                + " Личное дело — клавиша J; работу дают в отделе кадров.", ChatFormatting.GOLD);
        }
    }

    public static boolean canReceiveRation(ServerPlayer p, long day) {
        return registered(p) || state(p.getUUID()).isFirstDay(day);
    }

    /** Сколько суток игрок живёт в Союзе (для пенсии и медали «Пенсионер»). */
    public static int daysInUnion(ServerPlayer p) {
        var resident = state(p.getUUID());
        if (!resident.hasFirstDay()) return 0;
        long day = new GameClock().day(p.getServer()).value();
        return (int) Math.max(0, day - resident.firstDay());
    }

    /** Ежедневно: зарплата, квартплата, соседские неприятности. */
    public static void daily(ServerPlayer p) {
        Flat f = flatOf(p.getUUID());
        if (f == null) return;

        Jobs.daily(p);              // стаж, разряд, премии, выговоры
        Jobs.checkDismissal(p);
        int wage = Jobs.wageFor(p);
        int rent = f.size() == 1 ? RENT_SOLO : RENT_COMMUNAL;
        if (wage > 0) {
            Currency.give(p, Money.of(wage));
            MoneyJournal.add(p, "Зарплата", Money.of(wage));
            Chat.say(p, "Зарплата (" + Jobs.titleOf(p) + "): " + wage + " р.", ChatFormatting.YELLOW);
        } else {
            Chat.say(p, "Вы пока ученик без должности: зарплата не положена. Идите в отдел кадров (личное дело — клавиша J).", ChatFormatting.RED);
        }
        Posters.dailyPlan(p);   // плакат «Выполним пятилетку досрочно!»
        if (Wallet.take(p, ModItems.RUBLE, rent)) {
            MoneyJournal.add(p, "Квартплата", Money.of(-rent));
            Mail.sendTo(p, "ЖЭК", "Квитанция", "Квартплата " + rent + " р. Уплачено.");
            Chat.say(p, "Квартплата списана: " + rent + " р.", ChatFormatting.YELLOW);
        } else {
            Mail.sendTo(p, "ЖЭК", "Квитанция", "Квартплата " + rent + " р. Задолженность! Рейтинг снижен.");
            SovietWorld.active().profile(p.getUUID()).changeRating(-3);
            Chat.say(p, "Задолженность по квартплате! Соседи недовольны, рейтинг снижен.", ChatFormatting.RED);
        }

        // ЖЭК: коммунальные услуги (вода, свет) — раз в несколько дней, за талоны.
        long day = new GameClock().day(p.getServer()).value();
        if (day % UTILITIES_PERIOD == 0) {
            if (Wallet.take(p, ModItems.TALON, UTILITIES_TALONS)) {
                Medals.inc(p, "utilities");
                Chat.say(p, "ЖЭК: коммунальные услуги оплачены (" + UTILITIES_TALONS + " талон).", ChatFormatting.GRAY);
            } else {
                SovietWorld.active().profile(p.getUUID()).changeRating(-1);
                Chat.say(p, "ЖЭК: нет талонов на коммуналку. Отключили воду, соседи недовольны.", ChatFormatting.RED);
            }
        }

        // Пенсия: 1000 суток в Союзе, выплата раз в 30 суток.
        if (daysInUnion(p) >= PENSION_DAYS && day % PENSION_PERIOD == 0) {
            Currency.give(p, Money.of(PENSION_PAY));
            MoneyJournal.add(p, "Пенсия", Money.of(PENSION_PAY));
            Chat.say(p, "Пенсия ветерана: " + PENSION_PAY + " р. Спасибо за долгий труд.", ChatFormatting.GOLD);
        }

        if (f.size() >= 2 && p.getRandom().nextFloat() < 0.25f && Wallet.take(p, ModItems.TALON, 1)) {
            Chat.say(p, "У вас пропал талон с общей кухни. Подозрение падает на соседей...", ChatFormatting.RED);
            List<UUID> others = new ArrayList<>(f.residents());
            others.remove(p.getUUID());
            Collections.shuffle(others);
            for (UUID u : others) {
                ServerPlayer o = p.getServer().getPlayerList().getPlayer(u);
                if (o != null) {
                    Wallet.give(o, new ItemStack(ModItems.TALON));
                    Chat.say(o, "На кухне вам попался чужой талон. Совесть молчит.", ChatFormatting.GRAY);
                    break;
                }
            }
        }
    }

    // ---------------------------------------------------------------- ордер

    /** Новому жителю города выдаётся квартира (сначала свободная, иначе подселение) и он отправляется домой. */
    public static void assignIfNeeded(ServerPlayer p) {
        UUID id = p.getUUID();
        var resident = state(id);
        if (PlayerAccess.exempt(p) || resident.orderAssigned() || p.level().dimension() != Level.OVERWORLD) return;
        if (registered(p)) { resident.markOrderAssigned(); return; }

        CityFlats.Apartment best = null;
        for (CityFlats.Apartment a : SovietWorld.active().cityFlats().apartments()) {
            Flat f = registry().flat(APT_ID_BASE + a.index());
            int n = f == null ? 0 : f.size();
            if (n == 0) { best = a; break; }
            if (best == null && n < a.capacity()) best = a;
        }
        if (best == null) {
            enqueue(p);
            return;
        }
        if (!registerApartment(p, best, true)) return;
        resident.markOrderAssigned();

        ServerLevel ow = p.getServer().overworld();
        BlockPos s = best.spawn();
        p.teleportTo(ow, s.getX() + 0.5, s.getY(), s.getZ() + 0.5, 0f, 0f);
        Chat.say(p, "Вам выдан ордер на жилплощадь: " + best.label() + ". Вы начинаете дома. "
            + "Школа, университет и отдел кадров — на площади, ищите надписи над входами.", ChatFormatting.GOLD);
    }

    // ------------------------------------------------------------- очередь

    /** Нет свободного жилья — ставим в очередь (по времени подачи). */
    private static void enqueue(ServerPlayer p) {
        UUID id = p.getUUID();
        if (state(id).isQueuedForHousing()) {
            Chat.say(p, "Вы уже стоите в очереди на квартиру (место " + queuePosition(id) + ").", ChatFormatting.YELLOW);
            return;
        }
        if (registered(p)) return;
        state(id).enqueueForHousing(nextQueueOrder());
        state(id).markOrderAssigned();   // чтобы assignIfNeeded не дёргал очередь каждый тик
        Chat.say(p, "Свободного жилья нет. Вы поставлены на очередь на квартиру (место "
            + queuePosition(id) + "). Ордер придёт, как только освободится жилплощадь.", ChatFormatting.YELLOW);
    }

    private static long nextQueueOrder() {
        long next = 0;
        for (var profile : SovietWorld.active().profiles()) {
            var housing = profile.housing();
            if (housing.isQueuedForHousing()) next = Math.max(next, housing.queueOrder() + 1);
        }
        return next;
    }

    private static List<UUID> queuedIds() {
        List<PlayerProfile> queued = new ArrayList<>();
        for (var profile : SovietWorld.active().profiles())
            if (profile.housing().isQueuedForHousing()) queued.add(profile);
        queued.sort(java.util.Comparator.comparingLong(profile -> profile.housing().queueOrder()));
        List<UUID> ids = new ArrayList<>(queued.size());
        for (var profile : queued) ids.add(profile.id());
        return ids;
    }

    private static int queuePosition(UUID id) {
        if (!state(id).isQueuedForHousing()) return -1;
        int position = 1;
        for (UUID queued : queuedIds()) {
            if (queued.equals(id)) return position;
            position++;
        }
        return -1;
    }

    /** Ежедневно: раздаём освободившиеся квартиры первым в очереди. */
    public static void onNewDay(MinecraftServer server, long day) {
        List<UUID> queue = queuedIds();
        if (queue.isEmpty()) return;
        for (UUID id : queue) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null) continue;   // офлайн — ждёт
            if (registered(p)) { state(id).clearHousingQueue(); continue; }

            CityFlats.Apartment best = null;
            for (CityFlats.Apartment a : SovietWorld.active().cityFlats().apartments()) {
                Flat f = registry().flat(APT_ID_BASE + a.index());
                int n = f == null ? 0 : f.size();
                if (n == 0) { best = a; break; }
                if (best == null && n < a.capacity()) best = a;
            }
            if (best == null) break;   // жилья всё ещё нет — ждём следующего дня
            if (!registerApartment(p, best, true)) continue;
            state(id).clearHousingQueue();
            state(id).markOrderAssigned();
            Medals.inc(p, "queue");
            Mail.sendTo(p, "ЖЭК", "Ордер", "Подошла очередь. Квартира: " + best.label() + ".");
            Radio.sayTo(p, "queue-" + id + "-" + day, "Подошла ваша очередь на жилплощадь.");
            ServerLevel ow = server.overworld();
            BlockPos s = best.spawn();
            p.teleportTo(ow, s.getX() + 0.5, s.getY(), s.getZ() + 0.5, 0f, 0f);
            Chat.say(p, "Подошла ваша очередь! Выдан ордер: " + best.label() + ". Добро пожаловать домой.", ChatFormatting.GOLD);
        }
    }

    // -------------------------------------------------------------- прописка

    private static boolean registerApartment(ServerPlayer p, CityFlats.Apartment apt, boolean free) {
        int fid = APT_ID_BASE + apt.index();
        Flat f = registry().flat(fid);
        if (f != null && f.size() >= f.capacity) {
            Chat.say(p, "Жилплощадь исчерпана: в этой квартире уже " + f.capacity + " жильца.", ChatFormatting.RED);
            return false;
        }
        if (!free && !Wallet.take(p, ModItems.RUBLE, REG_FEE)) {
            Chat.say(p, "Госпошлина за прописку: " + REG_FEE + " р.", ChatFormatting.RED);
            return false;
        }
        if (!free) MoneyJournal.add(p, "Прописка", Money.of(-REG_FEE));
        boolean joined = f != null && !f.isEmpty();
        if (f == null) {
            f = new Flat(fid, apt.bed(), apt.capacity(), apt.label());
            registry().put(f);
        }
        f.join(p.getUUID());
        state(p.getUUID()).registerIn(fid);
        state(p.getUUID()).clearHousingQueue();
        state(p.getUUID()).setName(p.getGameProfile().getName());
        BlockPos s = apt.spawn();
        p.setRespawnPosition(Level.OVERWORLD, s, 0f, true, false);

        if (joined) {
            Chat.say(p, "Вы прописаны в коммуналке: " + apt.label() + " (жильцов: " + f.size()
                + "). Квартплата " + RENT_COMMUNAL + " р., но соседи следят друг за другом. "
                + "Донос на соседа: присесть и кликнуть по нему листом бумаги.", ChatFormatting.GREEN);
        } else if (!free) {
            Chat.say(p, "Вы прописаны: " + apt.label() + ". Квартплата " + RENT_SOLO + " р./сутки.", ChatFormatting.GREEN);
        }
        return true;
    }

    public static void register(ServerPlayer p, BlockPos bed) {
        if (p.level().dimension() != Level.OVERWORLD) {
            Chat.say(p, "Прописка оформляется только в Верхнем мире.", ChatFormatting.RED);
            return;
        }
        if (registered(p)) {
            Chat.say(p, "Вы уже прописаны.", ChatFormatting.RED);
            return;
        }
        CityFlats.Apartment apt = SovietWorld.active().cityFlats().apartmentAt(bed);
        if (apt != null) {
            registerApartment(p, apt, false);
            return;
        }

        // вне города: жильцы одной округи делят «дом»
        Flat target = null;
        for (Flat f : registry().flats()) {
            if (f.id < APT_ID_BASE && f.pos.distSqr(bed) <= JOIN_RADIUS * JOIN_RADIUS) { target = f; break; }
        }
        if (target != null && target.size() >= target.capacity) {
            Chat.say(p, "Жилплощадь исчерпана: в доме уже " + target.capacity + " жильцов.", ChatFormatting.RED);
            return;
        }
        if (!Wallet.take(p, ModItems.RUBLE, REG_FEE)) {
            Chat.say(p, "Госпошлина за прописку: " + REG_FEE + " р.", ChatFormatting.RED);
            return;
        }
        MoneyJournal.add(p, "Прописка", Money.of(-REG_FEE));
        boolean joined = target != null;
        if (!joined) {
            target = new Flat(registry().allocateFlatId(), bed, MAX_RESIDENTS,
                "частный дом (" + bed.getX() + ", " + bed.getY() + ", " + bed.getZ() + ")");
            registry().put(target);
        }
        target.join(p.getUUID());
        state(p.getUUID()).registerIn(target.id);
        state(p.getUUID()).clearHousingQueue();
        state(p.getUUID()).setName(p.getGameProfile().getName());

        if (joined) {
            Chat.say(p, "Вы прописаны в коммуналке: " + target.label + " (жильцов: " + target.size()
                + "). Квартплата теперь " + RENT_COMMUNAL + " р., но соседи следят друг за другом.", ChatFormatting.GREEN);
        } else {
            Chat.say(p, "Вы прописаны: " + target.label + ". Квартплата " + RENT_SOLO + " р./сутки.", ChatFormatting.GREEN);
        }
    }

    public static boolean unregister(ServerPlayer p) {
        Flat f = flatOf(p.getUUID());
        if (f == null) return false;
        f.leave(p.getUUID());
        state(p.getUUID()).unregister();
        if (f.isEmpty() && f.id < APT_ID_BASE) registry().remove(f.id);
        return true;
    }

    public static String describe(ServerPlayer p) {
        Flat f = flatOf(p.getUUID());
        if (f == null) {
            if (state(p.getUUID()).isQueuedForHousing())
                return "Прописка: очередь на квартиру (место " + queuePosition(p.getUUID()) + ")";
            return "Прописка: отсутствует (присядьте и кликните по кровати пустой рукой)";
        }
        List<String> names = new ArrayList<>();
        for (UUID u : f.residents()) {
            String name = state(u).name();
            names.add(name == null ? "неизвестный" : name);
        }
        String kind = f.size() == 1 ? "отдельная" : "коммуналка";
        int rent = f.size() == 1 ? RENT_SOLO : RENT_COMMUNAL;
        return "Прописка: " + f.label + " [" + f.pos.getX() + ", " + f.pos.getY() + ", " + f.pos.getZ() + "] ("
            + kind + "; жильцы: " + String.join(", ", names) + "). Квартплата " + rent + " р./сутки";
    }

    /** Присесть + ПКМ по кровати пустой рукой: прописка; если уже прописан — выписка по повторному клику. */
    public static InteractionResult onUseBlock(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !player.isShiftKeyDown() || !player.getMainHandItem().isEmpty())
            return InteractionResult.PASS;
        if (level.isClientSide || !(player instanceof ServerPlayer sp) || PlayerAccess.exempt(sp)
            || !level.getBlockState(hit.getBlockPos()).is(BlockTags.BEDS))
            return InteractionResult.PASS;

        Flat f = flatOf(sp.getUUID());
        if (f == null) {
            register(sp, hit.getBlockPos());
            return InteractionResult.SUCCESS;
        }
        long now = sp.getServer().getTickCount();
        var resident = state(sp.getUUID());
        if (resident.leaveConfirmed(now)) {
            resident.clearLeaveConfirmation();
            unregister(sp);
            Chat.say(sp, "Вы выписаны. Без прописки нет зарплаты и пайка.", ChatFormatting.YELLOW);
        } else {
            resident.requestLeaveConfirmation(now);
            Chat.say(sp, "Вы прописаны: " + f.label + ". Чтобы выписаться, повторите то же самое в течение 10 секунд.", ChatFormatting.YELLOW);
        }
        return InteractionResult.SUCCESS;
    }

    // ------------------------------------------------------------ сохранение

    public static void save(WorldState d) {
        d.housing().nextFlatId(registry().nextFlatId());
        for (Flat f : registry().flats()) {
            WorldState.Flat fd = new WorldState.Flat();
            fd.id = f.id;
            fd.x = f.pos.getX();
            fd.y = f.pos.getY();
            fd.z = f.pos.getZ();
            fd.capacity = f.capacity;
            fd.label = f.label;
            for (UUID u : f.residents()) fd.join(u.toString());
            d.housing().flats().add(fd);
        }
        for (var profile : SovietWorld.active().profiles()) {
            var resident = profile.housing();
            if (resident.hasFirstDay()) d.housing().firstDay().put(profile.id().toString(), resident.firstDay());
            if (resident.name() != null) d.housing().names().put(profile.id().toString(), resident.name());
            if (resident.orderAssigned()) d.housing().assigned().add(profile.id().toString());
        }
        for (UUID id : queuedIds()) d.housing().queue().add(id.toString());
    }

    public static void load(WorldState d) {
        for (var profile : SovietWorld.active().profiles()) profile.housing().reset();
        registry().reset(d.housing().nextFlatId());
        for (WorldState.Flat fd : d.housing().flats()) {
            String label = fd.label != null ? fd.label : "квартира №" + fd.id;
            Flat f = new Flat(fd.id, new BlockPos(fd.x, fd.y, fd.z), Math.max(1, fd.capacity), label);
            for (String s : fd.residents) {
                UUID u = UUID.fromString(s);
                f.join(u);
                state(u).registerIn(f.id);
            }
            registry().put(f);
            registry().ensureNextFlatIdAfter(f.id);
        }
        d.housing().firstDay().forEach((id, day) -> state(UUID.fromString(id)).restoreFirstDay(day));
        d.housing().names().forEach((id, name) -> state(UUID.fromString(id)).setName(name));
        for (String id : d.housing().assigned()) state(UUID.fromString(id)).markOrderAssigned();
        long order = 0;
        for (String id : d.housing().queue()) {
            HousingState resident = state(UUID.fromString(id));
            if (!resident.isQueuedForHousing()) resident.enqueueForHousing(order);
            order++;
        }
    }

    /** Две строки для модуля «Прописка» в личном деле. */
    public static List<String> journalLines(ServerPlayer p) {
        Flat f = flatOf(p.getUUID());
        if (f == null) {
            if (state(p.getUUID()).isQueuedForHousing())
                return List.of("Очередь на квартиру", "Место " + queuePosition(p.getUUID()) + " · ждите ордер");
            return List.of("Не прописан", "Присядьте и кликните по кровати пустой рукой");
        }
        int rent = f.size() == 1 ? RENT_SOLO : RENT_COMMUNAL;
        return List.of(f.label, "[" + f.pos.getX() + ", " + f.pos.getY() + ", " + f.pos.getZ() + "] · жильцов: "
            + f.size() + " · квартплата " + rent + " р./сут.");
    }
}
