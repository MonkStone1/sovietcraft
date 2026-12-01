package ru.sovietcraft;

import ru.sovietcraft.core.MoneyJournal;
import ru.sovietcraft.persistence.WorldState;

import ru.sovietcraft.economy.FiveYearPlan;

import ru.sovietcraft.core.SovietWorld;

import ru.sovietcraft.player.Money;

import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.PlayerAccess;

import ru.sovietcraft.core.GameClock;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.Painting;
import net.minecraft.world.entity.decoration.PaintingVariant;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Советские картины и плакаты (датапак-варианты {@code painting_variant}).
 * «Болтун» — срыв наказуем; «Пятилетка» в своей квартире раз в сутки напоминает задачу и даёт +1 рейтинга.
 */
public final class Posters {
    public static final String BOLTUN = "poster_boltun", PLAN = "poster_plan";
    public static final List<String> ALL = List.of("carpet", "bear", "leader", "cosmonaut", "still_life",
        "poster_boltun", "poster_plan", "poster_drink", "poster_light");

    private static final long TEAR_COOLDOWN_TICKS = 20L * 60 * 10;   // не чаще раза в 10 минут
    /** Состояние системы в этом мире: раньше жило в статических картах. */
    private static final class State {
        private final Map<UUID, Long> tear = new HashMap<>();
        private final Map<UUID, Long> planDay = new HashMap<>();   // последний день бонуса «Пятилетки»
        private final Map<UUID, Integer> selected = new HashMap<>();   // выбор в руке (−1 — случайный)
    }

    private static State state() {
        return SovietWorld.active().registry(State.class, State::new);
    }

    private Posters() { }

    // ------------------------------------------------------------------ создание

    @Nullable
    public static Holder<PaintingVariant> holder(ServerLevel level, String name) {
        try {
            Registry<PaintingVariant> reg = level.registryAccess().registryOrThrow(Registries.PAINTING_VARIANT);
            Optional<Holder.Reference<PaintingVariant>> h = reg.getHolder(ResourceKey.create(Registries.PAINTING_VARIANT,
                ResourceLocation.fromNamespaceAndPath(SovietCraft.MOD_ID, name)));
            return h.orElse(null);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Картина по имени; null, если варианта нет или она не помещается на стену. */
    @Nullable
    public static Painting make(ServerLevel level, BlockPos airPos, Direction facing, String name) {
        Holder<PaintingVariant> v = holder(level, name);
        if (v == null) return null;
        Painting p = new Painting(level, airPos, facing, v);
        return p.survives() ? p : null;
    }

    /** Повесить картину (используется генерацией города). */
    public static boolean hang(ServerLevel level, BlockPos airPos, Direction facing, String name) {
        Painting p = make(level, airPos, facing, name);
        if (p == null) return false;
        level.addFreshEntity(p);
        return true;
    }

    @Nullable
    private static String nameOf(Entity e) {
        if (!(e instanceof Painting p)) return null;
        return p.getVariant().unwrapKey().map(k -> k.location().getPath()).orElse(null);
    }

    // --------------------------------------------------------------- предмет

    /** Предмет «Картина»: ПКМ по стене — повесить; присесть + ПКМ — выбрать следующую по кругу. */
    public static final class PaintingItem extends Item {
        public PaintingItem(Properties props) { super(props); }

        private static void cycle(Player pl) {
            int cur = state().selected.getOrDefault(pl.getUUID(), -1);
            int next = (cur + 1) % ALL.size();
            state().selected.put(pl.getUUID(), next);
            if (pl instanceof ServerPlayer sp) Chat.bar(sp, "Выбрана картина: " + title(ALL.get(next)));
        }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            if (player.isShiftKeyDown()) {
                if (!level.isClientSide) cycle(player);
                return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
            }
            return super.use(level, player, hand);
        }

        @Override
        public InteractionResult useOn(UseOnContext ctx) {
            Player pl = ctx.getPlayer();
            if (pl == null) return InteractionResult.FAIL;
            if (pl.isShiftKeyDown()) {
                if (!ctx.getLevel().isClientSide) cycle(pl);
                return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
            }
            Direction face = ctx.getClickedFace();
            if (face.getAxis().isVertical()) return InteractionResult.FAIL;
            if (ctx.getLevel().isClientSide) return InteractionResult.SUCCESS;
            ServerLevel sl = (ServerLevel) ctx.getLevel();
            BlockPos pos = ctx.getClickedPos().relative(face);
            int sel = state().selected.getOrDefault(pl.getUUID(), -1);
            String name = sel >= 0 ? ALL.get(sel) : ALL.get(sl.random.nextInt(ALL.size()));
            Painting p = make(sl, pos, face, name);
            if (p == null && sel < 0) {   // случайная не влезла — пробуем самые маленькие
                for (String n : List.of("poster_drink", "poster_light", "poster_boltun")) {
                    p = make(sl, pos, face, n);
                    if (p != null) break;
                }
            }
            if (p == null) {
                Chat.bar((ServerPlayer) pl, "Тут не повесить: нужна ровная свободная стена.");
                return InteractionResult.FAIL;
            }
            sl.addFreshEntity(p);
            if (!pl.getAbilities().instabuild) ctx.getItemInHand().shrink(1);
            return InteractionResult.CONSUME;
        }
    }

    private static String title(String name) {
        return switch (name) {
            case "carpet" -> "Настенный ковёр";
            case "bear" -> "Утро в сосновом лесу";
            case "leader" -> "Портрет вождя";
            case "cosmonaut" -> "Первый в космосе";
            case "still_life" -> "Гранёный стакан и хлеб";
            case "poster_boltun" -> "«Болтун — находка для шпиона!»";
            case "poster_plan" -> "«Выполним пятилетку досрочно!»";
            case "poster_drink" -> "«Не пей!»";
            default -> "«Береги свет!»";
        };
    }

    // ---------------------------------------------------------- срыв «Болтуна»

    /** Удар по картине: если это «Болтун» — срыв агитации. */
    public static InteractionResult onAttack(Player player, Level level, InteractionHand hand, Entity entity,
                                             @Nullable EntityHitResult hit) {
        if (level.isClientSide || !(player instanceof ServerPlayer sp) || PlayerAccess.exempt(sp)) return InteractionResult.PASS;
        if (!BOLTUN.equals(nameOf(entity))) return InteractionResult.PASS;

        MinecraftServer server = sp.getServer();
        long now = server.getTickCount();
        Long last = state().tear.get(sp.getUUID());
        if (last != null && now - last < TEAR_COOLDOWN_TICKS) return InteractionResult.PASS;   // защита от абуза
        state().tear.put(sp.getUUID(), now);

        SovietWorld.active().profile(sp.getUUID()).changeRating(-2);
        MoneyJournal.add(sp, "Срыв агитации", Money.of(0));
        Chat.say(sp, "Вы сорвали агитплакат! Рейтинг −2. Кто-то мог это видеть...", ChatFormatting.RED);
        Kgb.tip(server, sp);

        Housing.Flat f = Housing.flatOf(sp.getUUID());
        if (f != null) {
            for (UUID u : f.residents()) {
                ServerPlayer o = server.getPlayerList().getPlayer(u);
                if (o != null && o != sp) Chat.say(o, "Кто-то сорвал агитацию в вашей квартире.", ChatFormatting.GRAY);
            }
            if (Housing.isCommunal(sp) && sp.getRandom().nextFloat() < 0.05f) {
                Chat.say(sp, "Сосед по коммуналке уже пишет на вас донос...", ChatFormatting.DARK_RED);
                Kgb.schedule(server, sp, 200);
            }
        }
        return InteractionResult.PASS;   // сама картина ломается как обычно
    }

    // ------------------------------------------------------ плакат «Пятилетка»

    /** Раз в сутки: «Выполним пятилетку досрочно!» в квартире (не дальше 16 блоков от кровати). */
    public static void dailyPlan(ServerPlayer p) {
        Housing.Flat f = Housing.flatOf(p.getUUID());
        if (f == null || PlayerAccess.exempt(p)) return;
        ServerLevel ow = p.getServer().overworld();
        AABB box = new AABB(f.pos).inflate(16);
        List<Painting> found = ow.getEntitiesOfClass(Painting.class, box, e -> PLAN.equals(nameOf(e)));
        if (found.isEmpty()) return;

        long day = new GameClock().day(p.getServer()).value();
        Long last = state().planDay.get(p.getUUID());
        if (last != null && last == day) return;
        state().planDay.put(p.getUUID(), day);

        String target = FiveYearPlan.targetText();
        if (FiveYearPlan.progressOf(p.getUUID()) > 0) {
            SovietWorld.active().profile(p.getUUID()).changeRating(1);
            Chat.say(p, "Плакат на стене: «Выполним пятилетку досрочно!» Задача: " + (target == null ? "—" : target)
                + ". Вы в деле — рейтинг +1.", ChatFormatting.GOLD);
        } else {
            Chat.say(p, "Плакат напоминает: план не выполняется. Задача: " + (target == null ? "—" : target) + ".",
                ChatFormatting.YELLOW);
        }
    }

    // --------------------------------------------------------------- сохранение

    public static void reset() { state().tear.clear(); state().planDay.clear(); }

    public static void save(WorldState d) {
        d.posters().days().clear();
        state().planDay.forEach((k, v) -> d.posters().days().put(k.toString(), v));
    }

    public static void load(WorldState d) {
        reset();
        d.posters().days().forEach((k, v) -> state().planDay.put(UUID.fromString(k), v));
    }
}
