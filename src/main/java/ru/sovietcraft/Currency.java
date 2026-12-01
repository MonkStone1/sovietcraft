package ru.sovietcraft;

import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Единая валюта — рубль. Талоны покупают у буфетчицы, сырьё принимают на приёмке в цеху. */
public final class Currency {
    public static final int TALON_PRICE = 2;
    public static final int TALON_DAILY_LIMIT = 4;

    /** Закупочные цены государства. Изумруд — «валюта», сдать по официальному курсу можно. */
    private static final Map<Item, Integer> BUY_PRICES = Map.ofEntries(
        Map.entry(Items.COAL, 1), Map.entry(Items.IRON_INGOT, 3), Map.entry(Items.GOLD_INGOT, 8),
        Map.entry(Items.WHEAT, 1), Map.entry(Items.EMERALD, 4),
        Map.entry(Items.DIAMOND, 20), Map.entry(Items.REDSTONE, 2), Map.entry(Items.LAPIS_LAZULI, 2),
        Map.entry(Items.QUARTZ, 2), Map.entry(Items.BLAZE_ROD, 4), Map.entry(Items.COPPER_INGOT, 2));

    public static final int SPEC_DAILY_LIMIT = 4;    // спекуляция: единиц дефицита в сутки
    private static final Map<UUID, long[]> SPEC_SOLD = new HashMap<>();   // {день, продано}
    private static final Map<UUID, long[]> BOUGHT = new HashMap<>(); // {день, куплено}

    public static void give(ServerPlayer p, int n) {
        while (n > 0) {
            int c = Math.min(64, n);
            Party.give(p, new ItemStack(ModItems.RUBLE, c));
            n -= c;
        }
    }

    public static int balance(ServerPlayer p) { return Party.count(p, ModItems.RUBLE); }

    static void save(Persistence.Data d) {
        BOUGHT.forEach((k, v) -> d.bought.put(k.toString(), v.clone()));
    }

    static void load(Persistence.Data d) {
        SPEC_SOLD.clear();
        BOUGHT.clear();
        d.bought.forEach((k, v) -> BOUGHT.put(UUID.fromString(k), v));
    }


    /** Присесть + ПКМ на приёмке в цеху: сдать предмет государству (талоны — у буфетчицы в столовой). */
    public static void shopInteraction(ServerPlayer p) {
        ItemStack s = p.getMainHandItem();
        if (s.isEmpty()) {
            Party.say(p, "Присесть + ПКМ с сырьём или изделием для плана — сдать. Обычный ПКМ — меню цеха и промтоварный магазин (дефицит). Талоны на еду — у буфетчицы в столовой.", ChatFormatting.YELLOW);
            return;
        }
        if (s.is(ModItems.TALON_GOODS)) { Economy.buyGoodsItem(p); return; }
        if (s.is(ModItems.TALON_TRANSPORT)) {
            Party.say(p, "Транспортные талоны принимает касса вокзала у южной окраины.", ChatFormatting.YELLOW);
            return;
        }
        if (FivePlan.targetGood() != null && Production.Good.of(s.getItem()) == FivePlan.targetGood()) {
            Production.accept(p, s);
            return;
        }

        boolean speculation = s.is(Economy.deficitItem());
        Integer base = BUY_PRICES.get(s.getItem());
        int price = speculation ? Economy.deficitPrice() * 2 : base == null ? -1 : base;
        if (price < 0) {
            Party.say(p, "Приёмный пункт это не берёт. Принимаем: уголь, железные слитки, золото, пшеницу, изумруды (валюта), "
                + "алмазы, редстоун, лазурит, кварц, стержень. Талон — у буфетчицы в столовой за " + TALON_PRICE + " р.", ChatFormatting.RED);
            return;
        }
        int count = s.getCount();
        if (speculation) {
            // спекуляция ограничена: не больше SPEC_DAILY_LIMIT единиц в сутки на человека
            long day = p.getServer().overworld().getDayTime() / 24000L;
            long[] rec = SPEC_SOLD.computeIfAbsent(p.getUUID(), k -> new long[]{day, 0});
            if (rec[0] != day) { rec[0] = day; rec[1] = 0; }
            int room = (int) (SPEC_DAILY_LIMIT - rec[1]);
            if (room <= 0) {
                Party.say(p, "Скупщик: «На сегодня хватит. Столько дефицита сразу — это уже подозрительно.»", ChatFormatting.RED);
                return;
            }
            count = Math.min(count, room);
            rec[1] += count;
        }
        int total = price * count;
        s.shrink(count);
        give(p, total);
        Ledger.add(p, speculation ? "Спекуляция" : "Сдача товара", total);
        if (speculation) {
            Medals.inc(p, "spec");
            Party.add(p, -2);
            Party.say(p, "Дефицит сдан по спекулятивной цене: " + total + " р. Но об этом уже знают. Рейтинг −2.", ChatFormatting.GOLD);
            Kgb.tip(p.getServer(), p);
        } else {
            Party.say(p, "Сдано государству. Получено " + total + " р. Спасибо за сознательность!", ChatFormatting.GREEN);
        }
    }

    /** Купить талон (присесть + ПКМ с пустой рукой по буфетчице; не больше TALON_DAILY_LIMIT в сутки). */
    public static void buyTalon(ServerPlayer p) {
        long day = p.getServer().overworld().getDayTime() / 24000L;
        long[] rec = BOUGHT.computeIfAbsent(p.getUUID(), k -> new long[]{day, 0});
        if (rec[0] != day) { rec[0] = day; rec[1] = 0; }
        if (rec[1] >= TALON_DAILY_LIMIT) {
            Party.say(p, "Больше четырёх в одни руки не отпускаем. Приходите завтра.", ChatFormatting.RED);
            return;
        }
        if (!Party.take(p, ModItems.RUBLE, TALON_PRICE)) {
            Party.say(p, "Не хватает денег: талон стоит " + TALON_PRICE + " р.", ChatFormatting.RED);
            return;
        }
        rec[1]++;
        Ledger.add(p, "Покупка талона", -TALON_PRICE);
        Party.give(p, new ItemStack(ModItems.TALON));
        Party.say(p, "Талон куплен (" + rec[1] + "/" + TALON_DAILY_LIMIT + " за сутки).", ChatFormatting.GREEN);
    }

}
