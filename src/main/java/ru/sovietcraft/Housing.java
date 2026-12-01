package ru.sovietcraft;

import ru.sovietcraft.core.MoneyJournal;
import ru.sovietcraft.persistence.WorldState;

import ru.sovietcraft.city.CityFlats;


import ru.sovietcraft.core.HousingRegistry;
import ru.sovietcraft.core.SovietWorld;

import ru.sovietcraft.player.HousingState;
import ru.sovietcraft.player.Money;

import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.PlayerAccess;
import ru.sovietcraft.player.Wallet;


import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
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

    static HousingState state(UUID id) {
        return SovietWorld.active().profile(id).housing();
    }

    static HousingRegistry registry() {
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


    /** Сколько суток игрок живёт в Союзе (для пенсии и медали «Пенсионер»). */

    /** Ежедневно: зарплата, квартплата, соседские неприятности. */

    // ---------------------------------------------------------------- ордер

    /** Событие нового дня: очередь жилья двигает HousingQueue, слушатель остаётся здесь. */
    public static void onNewDay(MinecraftServer server, long day) { HousingQueue.onNewDay(server, day); }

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
            HousingQueue.enqueue(p);
            return;
        }
        if (!HousingQueue.registerApartment(p, best, true)) return;
        resident.markOrderAssigned();

        ServerLevel ow = p.getServer().overworld();
        BlockPos s = best.spawn();
        p.teleportTo(ow, s.getX() + 0.5, s.getY(), s.getZ() + 0.5, 0f, 0f);
        Chat.say(p, "Вам выдан ордер на жилплощадь: " + best.label() + ". Вы начинаете дома. "
            + "Школа, университет и отдел кадров — на площади, ищите надписи над входами.", ChatFormatting.GOLD);
    }

    // ------------------------------------------------------------- очередь

    /** Нет свободного жилья — ставим в очередь (по времени подачи). */




    /** Ежедневно: раздаём освободившиеся квартиры первым в очереди. */

    // -------------------------------------------------------------- прописка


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
            HousingQueue.registerApartment(p, apt, false);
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
        for (UUID id : HousingQueue.queuedIds()) d.housing().queue().add(id.toString());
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
}
