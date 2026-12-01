package ru.sovietcraft;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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
    private static final Map<UUID, Long> ISSUED = new HashMap<>();
    private static final Map<UUID, int[]> DEFICIT_BOUGHT = new HashMap<>();   // {день, куплено}

    public static Item deficitItem() { return deficit.item(); }
    public static int deficitPrice() { return deficit.price(); }
    public static boolean deficitFood() { return deficit.food(); }
    public static int deficitBoughtToday(UUID id) {
        int[] rec = DEFICIT_BOUGHT.get(id);
        return (rec != null && rec[0] == currentDay) ? rec[1] : 0;
    }

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 20 != 0) return;
        ServerLevel ow = server.overworld();
        long day = ow.getDayTime() / 24000L;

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
            FivePlan.onNewDay(server, day);
            Subbotnik.onNewDay(server, day);
            Housing.onNewDay(server, day);
            Campaign.onNewDay(server, day);
        }

        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (Long.valueOf(day).equals(ISSUED.get(p.getUUID()))) continue;
            ISSUED.put(p.getUUID(), day);
            dailyRoutine(p, day);
        }
    }

    private static void dailyRoutine(ServerPlayer p, long day) {
        if (Party.exempt(p)) return;
        Housing.noteSeen(p, day);   // подъёмные новичку
        Housing.daily(p);           // зарплата, квартплата, соседи

        if (!Housing.canReceiveRation(p, day)) {
            Party.say(p, "Продовольственный паёк не выдан: вы не прописаны (присядьте и кликните по кровати пустой рукой).", ChatFormatting.RED);
            return;
        }
        if (Party.get(p.getUUID()) <= Party.STARVATION_THRESHOLD) {
            Party.say(p, "Продовольственный паёк не выдан: ваш партийный рейтинг слишком низок.", ChatFormatting.RED);
            return;
        }
        Party.give(p, new ItemStack(ModItems.TALON, DAILY_TALONS));
        Party.say(p, "Получен паёк: " + DAILY_TALONS + " продовольственных талонов. Дубликаты не выдаются.", ChatFormatting.YELLOW);
    }

    /** Еда только по талонам. Дефицитный продукт стоит дороже и не больше двух штук в руки. */
    public static InteractionResultHolder<ItemStack> onUseItem(Player player, Level level, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide || !(player instanceof ServerPlayer sp) || Party.exempt(sp))
            return InteractionResultHolder.pass(stack);

        FoodProperties food = stack.get(DataComponents.FOOD);
        if (food == null || !player.canEat(food.canAlwaysEat()))
            return InteractionResultHolder.pass(stack);

        if (Canteen.isCanteenFood(stack)) return InteractionResultHolder.pass(stack);   // уже оплачено в столовой

        boolean isDeficit = stack.is(deficit.item());
        int cost = isDeficit ? deficit.price() : 1;
        Item talon = ModItems.TALON;

        int[] rec = null;
        if (isDeficit) {
            rec = DEFICIT_BOUGHT.computeIfAbsent(sp.getUUID(), k -> new int[]{(int) currentDay, 0});
            if (rec[0] != currentDay) { rec[0] = (int) currentDay; rec[1] = 0; }
            if (rec[1] >= DEFICIT_LIMIT) {
                Party.bar(sp, "Дефицит по талонам отпускают не больше " + DEFICIT_LIMIT
                    + " штук в одни руки. Приходите завтра.");
                return InteractionResultHolder.fail(stack);
            }
        }

        if (Party.count(sp, talon) < cost) {
            Party.bar(sp, "Без талона не отпускаем! Нужно продовольственных талонов: " + cost
                + " (купить: присесть и кликнуть по жителю пустой рукой)");
            return InteractionResultHolder.fail(stack);
        }
        if (rec != null) rec[1]++;   // лимит расходуется, только если талоны есть
        Party.take(sp, talon, cost);
        Party.bar(sp, "Талон погашен. Осталось: " + Party.count(sp, talon));
        return InteractionResultHolder.pass(stack);
    }

    /** Промтоварные талоны: за план, стаж, рацпредложения. */
    public static void giveGoods(ServerPlayer p, int n) {
        if (n <= 0 || Party.exempt(p)) return;
        Party.give(p, new ItemStack(ModItems.TALON_GOODS, n));
    }

    /** Промтоварный магазин: обменять промтоварные талоны на дефицитный товар (или уголь). */
    public static boolean buyGoodsItem(ServerPlayer p) {
        boolean foodDeficit = deficit.food();
        int price = foodDeficit ? 3 : deficit.price();
        if (Party.count(p, ModItems.TALON_GOODS) < price) {
            Party.say(p, "Промтоварный магазин: нужно " + price + " промтоварных талонов. "
                + "Их дают за план, стаж и рацпредложения.", ChatFormatting.RED);
            return false;
        }
        int[] rec = DEFICIT_BOUGHT.computeIfAbsent(p.getUUID(), k -> new int[]{(int) currentDay, 0});
        if (rec[0] != currentDay) { rec[0] = (int) currentDay; rec[1] = 0; }
        if (rec[1] >= DEFICIT_LIMIT) {
            Party.say(p, "Больше " + DEFICIT_LIMIT + " дефицитных товаров в одни руки не отпускаем.", ChatFormatting.RED);
            return false;
        }
        if (!Party.take(p, ModItems.TALON_GOODS, price)) return false;
        rec[1]++;
        if (foodDeficit) {
            Party.give(p, new ItemStack(Items.COAL, 4));
            Party.say(p, "Промтоварный магазин: 4 угля за " + price + " промтоварных талонов.", ChatFormatting.GREEN);
        } else {
            Party.give(p, new ItemStack(deficit.item()));
            Party.say(p, "Промтоварный магазин: дефицит «" + deficit.item().getDescription().getString()
                + "» за " + price + " промтоварных талонов.", ChatFormatting.GREEN);
        }
        Ledger.add(p, "Промтоварный магазин", 0);
        return true;
    }

    static void save(Persistence.Data d) {
        d.currentDay = currentDay;
        d.deficit = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(deficit.item()).toString();
        ISSUED.forEach((k, v) -> d.issued.put(k.toString(), v));
        d.deficitBought.clear();
        DEFICIT_BOUGHT.forEach((k, v) -> d.deficitBought.put(k.toString(), v.clone()));
    }

    static void load(Persistence.Data d) {
        currentDay = d.currentDay;
        deficit = DEFICIT_POOL.get(0);
        if (d.deficit != null) {
            net.minecraft.resources.ResourceLocation rl = net.minecraft.resources.ResourceLocation.tryParse(d.deficit);
            if (rl != null) {
                Item it = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(rl);
                for (Deficit dd : DEFICIT_POOL) if (dd.item() == it) deficit = dd;
            }
        }
        ISSUED.clear();
        d.issued.forEach((k, v) -> ISSUED.put(UUID.fromString(k), v));
        DEFICIT_BOUGHT.clear();
        if (d.deficitBought != null) d.deficitBought.forEach((k, v) -> DEFICIT_BOUGHT.put(UUID.fromString(k), v));
    }

}
