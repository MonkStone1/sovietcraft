package ru.sovietcraft.economy;

import ru.sovietcraft.persistence.WorldState;

import ru.sovietcraft.Campaign;
import ru.sovietcraft.Canteen;
import ru.sovietcraft.Housing;
import ru.sovietcraft.Ledger;
import ru.sovietcraft.ModItems;
import ru.sovietcraft.Radio;
import ru.sovietcraft.Subbotnik;
import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.Day;
import ru.sovietcraft.core.GameClock;
import ru.sovietcraft.core.PlayerAccess;
import ru.sovietcraft.core.SovietWorld;
import ru.sovietcraft.player.Money;
import ru.sovietcraft.player.PlayerProfile;
import ru.sovietcraft.player.RationState;
import ru.sovietcraft.player.Rating;
import ru.sovietcraft.player.Wallet;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** Карточная система: талоны трёх видов, ежедневный паёк, зарплата, дефицит. */
public final class Economy {
    public static final int DAILY_TALONS = 6;
    public static final int DEFICIT_LIMIT = 2;      // не больше двух дефицитных товаров в одни руки
    public static final int DEFICIT_MIN = 3;
    public static final int DEFICIT_MAX = 8;

    /** Дефицитная позиция: товар, цена в талонах, продовольственный ли он. */
    public record Deficit(Item item, int price, boolean food) { }

    private static final List<Deficit> DEFICIT_POOL = List.of(
        new Deficit(Items.BREAD, 3, true), new Deficit(Items.COOKED_BEEF, 5, true),
        new Deficit(Items.COOKED_PORKCHOP, 5, true), new Deficit(Items.APPLE, 3, true),
        new Deficit(Items.COOKIE, 3, true), new Deficit(Items.GOLDEN_CARROT, 6, true),
        new Deficit(Items.BAKED_POTATO, 3, true), new Deficit(Items.COOKED_CHICKEN, 4, true),
        new Deficit(Items.COOKED_SALMON, 5, true), new Deficit(Items.COOKED_MUTTON, 4, true),
        new Deficit(Items.PUMPKIN_PIE, 5, true), new Deficit(Items.CAKE, 8, true),
        new Deficit(Items.MELON_SLICE, 3, true), new Deficit(Items.SWEET_BERRIES, 3, true),
        new Deficit(Items.CARROT, 3, true), new Deficit(Items.POTATO, 3, true),
        new Deficit(Items.COAL, 3, false), new Deficit(Items.IRON_INGOT, 5, false),
        new Deficit(Items.BOOK, 4, false), new Deficit(Items.PAPER, 3, false),
        new Deficit(Items.STONE_PICKAXE, 5, false), new Deficit(Items.IRON_PICKAXE, 8, false),
        new Deficit(Items.TORCH, 3, false), new Deficit(Items.GLASS, 4, false),
        new Deficit(Items.BUCKET, 6, false), new Deficit(Items.LANTERN, 6, false),
        new Deficit(Items.SADDLE, 8, false), new Deficit(Items.NAME_TAG, 8, false),
        new Deficit(Items.LEATHER, 4, false), new Deficit(Items.FLINT, 3, false),
        new Deficit(Items.COBBLESTONE, 3, false));

    private static Deficit deficit = DEFICIT_POOL.get(0);
    private static long currentDay = -1;

    public static Item deficitItem() { return deficit.item(); }
    public static int deficitPrice() { return deficit.price(); }
    public static boolean deficitFood() { return deficit.food(); }
    public static int deficitBoughtToday(UUID id) {
        RationState state = SovietWorld.active().profile(id).ration();
        return state.deficitBought(Day.of(currentDay));
    }

    public static void tick(MinecraftServer server, Consumer<Day> onDayStarted) {
        if (!new GameClock().every(server, 20)) return;
        ServerLevel ow = server.overworld();
        long day = new GameClock().day(server).value();

        if (day != currentDay) {
            currentDay = day;
            deficit = DEFICIT_POOL.get(ow.random.nextInt(DEFICIT_POOL.size()));
            server.getPlayerList().broadcastSystemMessage(
                Component.literal("В магазин «выбросили» дефицит: ").withStyle(ChatFormatting.GOLD)
                    .append(deficit.item().getDescription())
                    .append(Component.literal(" (по " + deficit.price() + " тал., в одни руки не больше "
                        + DEFICIT_LIMIT + ")")), false);
            Radio.say(server, "day" + day, "На сегодня объявлен дефицит: " + deficit.item().getDescription().getString()
                + " (по " + deficit.price() + " тал.). Паёк — " + DAILY_TALONS + " талонов.");
            onDayStarted.accept(Day.of(day));
        }

        Day today = Day.of(day);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            RationState ration = SovietWorld.active().profile(p.getUUID()).ration();
            if (ration.wasIssued(today)) continue;
            ration.recordIssued(today);
            dailyRoutine(p, day);
        }
    }

    /** @deprecated Tick-цикл мира публикует ежедневное событие через {@link ru.sovietcraft.core.SovietWorld}. */
    @Deprecated
    public static void tick(MinecraftServer server) {
        tick(server, day -> {
            FiveYearPlan.onNewDay(server, day.value());
            Subbotnik.onNewDay(server, day.value());
            Housing.onNewDay(server, day.value());
            Campaign.onNewDay(server, day.value());
        });
    }

    private static void dailyRoutine(ServerPlayer p, long day) {
        if (PlayerAccess.exempt(p)) return;
        Housing.noteSeen(p, day);   // подъёмные новичку
        Housing.daily(p);           // зарплата, квартплата, соседи

        if (!Housing.canReceiveRation(p, day)) {
            Chat.say(p, "Продовольственный паёк не выдан: вы не прописаны (присядьте и кликните по кровати пустой рукой).", ChatFormatting.RED);
            return;
        }
        if (SovietWorld.active().profile(p.getUUID()).rating().value() <= Rating.STARVATION_THRESHOLD) {
            Chat.say(p, "Продовольственный паёк не выдан: ваш партийный рейтинг слишком низок.", ChatFormatting.RED);
            return;
        }
        Wallet.give(p, new ItemStack(ModItems.TALON, DAILY_TALONS));
        Chat.say(p, "Получен паёк: " + DAILY_TALONS + " продовольственных талонов. Дубликаты не выдаются.", ChatFormatting.YELLOW);
    }

    /** Еда только по талонам. Дефицитный продукт стоит дороже и не больше двух штук в руки. */
    public static InteractionResultHolder<ItemStack> onUseItem(Player player, Level level, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide || !(player instanceof ServerPlayer sp) || PlayerAccess.exempt(sp))
            return InteractionResultHolder.pass(stack);

        FoodProperties food = stack.get(DataComponents.FOOD);
        if (food == null || !player.canEat(food.canAlwaysEat()))
            return InteractionResultHolder.pass(stack);

        if (Canteen.isCanteenFood(stack)) return InteractionResultHolder.pass(stack);   // уже оплачено в столовой

        boolean isDeficit = stack.is(deficit.item());
        int cost = isDeficit ? deficit.price() : 1;
        Item talon = ModItems.TALON;

        RationState ration = null;
        Day today = Day.of(currentDay);
        if (isDeficit) {
            ration = SovietWorld.active().profile(sp.getUUID()).ration();
            if (ration.prepareDeficitPurchase(today) >= DEFICIT_LIMIT) {
                Chat.bar(sp, "Дефицит по талонам отпускают не больше " + DEFICIT_LIMIT
                    + " штук в одни руки. Приходите завтра.");
                return InteractionResultHolder.fail(stack);
            }
        }

        if (Wallet.count(sp, talon) < cost) {
            Chat.bar(sp, "Без талона не отпускаем! Нужно продовольственных талонов: " + cost
                + " (купить: присесть и кликнуть по жителю пустой рукой)");
            return InteractionResultHolder.fail(stack);
        }
        if (ration != null) ration.recordDeficitPurchase(today);   // лимит расходуется, только если талоны есть
        Wallet.take(sp, talon, cost);
        Chat.bar(sp, "Талон погашен. Осталось: " + Wallet.count(sp, talon));
        return InteractionResultHolder.pass(stack);
    }

    /** Промтоварные талоны: за план, стаж, рацпредложения. */
    public static void giveGoods(ServerPlayer p, int n) {
        if (n <= 0 || PlayerAccess.exempt(p)) return;
        Wallet.give(p, new ItemStack(ModItems.TALON_GOODS, n));
    }

    /** Промтоварный магазин: обменять промтоварные талоны на дефицитный товар (или уголь). */
    public static boolean buyGoodsItem(ServerPlayer p) {
        boolean foodDeficit = deficit.food();
        int price = foodDeficit ? 3 : deficit.price();
        if (Wallet.count(p, ModItems.TALON_GOODS) < price) {
            Chat.say(p, "Промтоварный магазин: нужно " + price + " промтоварных талонов. "
                + "Их дают за план, стаж и рацпредложения.", ChatFormatting.RED);
            return false;
        }
        Day today = Day.of(currentDay);
        RationState ration = SovietWorld.active().profile(p.getUUID()).ration();
        if (ration.prepareDeficitPurchase(today) >= DEFICIT_LIMIT) {
            Chat.say(p, "Больше " + DEFICIT_LIMIT + " дефицитных товаров в одни руки не отпускаем.", ChatFormatting.RED);
            return false;
        }
        if (!Wallet.take(p, ModItems.TALON_GOODS, price)) return false;
        ration.recordDeficitPurchase(today);
        if (foodDeficit) {
            Wallet.give(p, new ItemStack(Items.COAL, 4));
            Chat.say(p, "Промтоварный магазин: 4 угля за " + price + " промтоварных талонов.", ChatFormatting.GREEN);
        } else {
            Wallet.give(p, new ItemStack(deficit.item()));
            Chat.say(p, "Промтоварный магазин: дефицит «" + deficit.item().getDescription().getString()
                + "» за " + price + " промтоварных талонов.", ChatFormatting.GREEN);
        }
        Ledger.add(p, "Промтоварный магазин", Money.of(0));
        return true;
    }

    public static void save(WorldState d) {
        d.economy().currentDay(currentDay);
        d.economy().deficit(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(deficit.item()).toString());
        d.economy().issued().clear();
        d.economy().deficitBought().clear();
        for (PlayerProfile profile : SovietWorld.active().profiles()) {
            RationState state = profile.ration();
            if (state.hasIssuedRecord()) d.economy().issued().put(profile.id().toString(), state.issuedDay());
            int[] purchases = state.savedDeficitPurchases();
            if (purchases != null) d.economy().deficitBought().put(profile.id().toString(), purchases);
        }
    }

    public static void load(WorldState d) {
        for (PlayerProfile profile : SovietWorld.active().profiles()) profile.ration().reset();
        currentDay = d.economy().currentDay();
        deficit = DEFICIT_POOL.get(0);
        if (d.economy().deficit() != null) {
            net.minecraft.resources.ResourceLocation rl = net.minecraft.resources.ResourceLocation.tryParse(d.economy().deficit());
            if (rl != null) {
                Item it = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(rl);
                for (Deficit dd : DEFICIT_POOL) if (dd.item() == it) deficit = dd;
            }
        }
        d.economy().issued().forEach((id, day) -> SovietWorld.active().profile(UUID.fromString(id))
            .ration().restoreIssued(day));
        d.economy().deficitBought().forEach((id, record) ->
            SovietWorld.active().profile(UUID.fromString(id)).ration().restoreDeficitPurchases(record));
    }

}
