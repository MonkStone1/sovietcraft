package ru.sovietcraft.economy;

import ru.sovietcraft.Kgb;
import ru.sovietcraft.core.MoneyJournal;
import ru.sovietcraft.Medals;
import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.SovietWorld;
import ru.sovietcraft.player.CurrencyState;
import ru.sovietcraft.player.Money;
import ru.sovietcraft.player.PlayerProfile;

import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Отдельная стратегия приёмки дефицитного товара по спекулятивной цене и лимиту. */
public final class Speculation {
    public static final int DAILY_LIMIT = 4;

    private Speculation() { }

    /** Возвращает true, если предмет является дефицитом и взаимодействие обработано. */
    public static boolean trySell(ServerPlayer player, ItemStack stack) {
        if (!stack.is(Economy.deficitItem())) return false;

        PlayerProfile profile = SovietWorld.active().profile(player.getUUID());
        CurrencyState state = profile.currency();
        var day = SovietWorld.active().clock().day(player.getServer());
        int count = state.recordSpeculativeSale(day, stack.getCount(), DAILY_LIMIT);
        if (count <= 0) {
            Chat.say(player, "Скупщик: «На сегодня хватит. Столько дефицита сразу — это уже подозрительно.»", ChatFormatting.RED);
            return true;
        }

        int total = Economy.deficitPrice() * 2 * count;
        stack.shrink(count);
        Currency.give(player, Money.of(total));
        MoneyJournal.add(player, "Спекуляция", Money.of(total));
        Medals.inc(player, "spec");
        profile.changeRating(-2);
        Chat.say(player, "Дефицит сдан по спекулятивной цене: " + total + " р. Но об этом уже знают. Рейтинг −2.", ChatFormatting.GOLD);
        Kgb.tip(player.getServer(), player);
        return true;
    }
}
