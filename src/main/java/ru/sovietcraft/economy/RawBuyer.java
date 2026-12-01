package ru.sovietcraft.economy;

import ru.sovietcraft.core.MoneyJournal;
import ru.sovietcraft.core.Chat;
import ru.sovietcraft.player.Money;

import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Map;

/** Принимает у игроков сырьё и изделия по установленным государственным ценам. */
public final class RawBuyer {
    private static final Map<Item, Integer> PRICES = Map.ofEntries(
        Map.entry(Items.COAL, 1), Map.entry(Items.IRON_INGOT, 3), Map.entry(Items.GOLD_INGOT, 8),
        Map.entry(Items.WHEAT, 1), Map.entry(Items.EMERALD, 4),
        Map.entry(Items.DIAMOND, 20), Map.entry(Items.REDSTONE, 2), Map.entry(Items.LAPIS_LAZULI, 2),
        Map.entry(Items.QUARTZ, 2), Map.entry(Items.BLAZE_ROD, 4), Map.entry(Items.COPPER_INGOT, 2));

    private RawBuyer() { }

    /** Выкупает предмет по базовой цене либо сообщает прежний отказ. */
    public static void sell(ServerPlayer player, ItemStack stack) {
        Integer price = PRICES.get(stack.getItem());
        if (price == null) {
            Chat.say(player, "Приёмный пункт это не берёт. Принимаем: уголь, железные слитки, золото, пшеницу, изумруды (валюта), "
                + "алмазы, редстоун, лазурит, кварц, стержень. Талон — у буфетчицы в столовой за " + Talons.TALON_PRICE + " р.", ChatFormatting.RED);
            return;
        }
        int count = stack.getCount();
        int total = price * count;
        stack.shrink(count);
        Currency.give(player, Money.of(total));
        MoneyJournal.add(player, "Сдача товара", Money.of(total));
        Chat.say(player, "Сдано государству. Получено " + total + " р. Спасибо за сознательность!", ChatFormatting.GREEN);
    }
}
