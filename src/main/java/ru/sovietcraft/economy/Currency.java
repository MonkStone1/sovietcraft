package ru.sovietcraft.economy;

import ru.sovietcraft.ModItems;
import ru.sovietcraft.work.Production;
import ru.sovietcraft.core.Chat;
import ru.sovietcraft.player.Money;
import ru.sovietcraft.player.Wallet;

import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Денежные операции и маршрутизация взаимодействий с приёмкой. */
public final class Currency {
    private Currency() { }

    /** Выдаёт любую сумму рублей стопками, не меняя поведение инвентаря. */
    public static void give(ServerPlayer player, Money amount) {
        int remaining = amount.rubles();
        while (remaining > 0) {
            int count = Math.min(64, remaining);
            Wallet.give(player, new ItemStack(ModItems.RUBLE, count));
            remaining -= count;
        }
    }

    /** @deprecated Передавайте сумму в рублях как {@link Money}. */
    @Deprecated
    public static void give(ServerPlayer player, int amount) {
        give(player, Money.of(amount));
    }

    /** Возвращает баланс рублёвого кошелька в типизированном виде. */
    public static Money balanceMoney(ServerPlayer player) {
        return Money.of(Wallet.count(player, ModItems.RUBLE));
    }

    /** Возвращает баланс рублёвого кошелька как целое число рублей. */
    public static int balance(ServerPlayer player) {
        return balanceMoney(player).rubles();
    }

    /** Обрабатывает сдачу и продажу дефицита у приёмного пункта цеха. */
    public static void shopInteraction(ServerPlayer player) {
        ItemStack stack = player.getMainHandItem();
        if (stack.isEmpty()) {
            Chat.say(player, "Присесть + ПКМ с сырьём или изделием для плана — сдать. Обычный ПКМ — меню цеха и промтоварный магазин (дефицит). Талоны на еду — у буфетчицы в столовой.", ChatFormatting.YELLOW);
            return;
        }
        if (stack.is(ModItems.TALON_GOODS)) {
            Economy.buyGoodsItem(player);
            return;
        }
        if (stack.is(ModItems.TALON_TRANSPORT)) {
            Chat.say(player, "Транспортные талоны принимает касса вокзала у южной окраины.", ChatFormatting.YELLOW);
            return;
        }
        if (FiveYearPlan.targetGood() != null && Production.Good.of(stack.getItem()) == FiveYearPlan.targetGood()) {
            Production.accept(player, stack);
            return;
        }
        if (!Speculation.trySell(player, stack)) RawBuyer.sell(player, stack);
    }
}
