package ru.sovietcraft.economy;

import ru.sovietcraft.Ledger;
import ru.sovietcraft.ModItems;
import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.SovietWorld;
import ru.sovietcraft.player.CurrencyState;
import ru.sovietcraft.player.Money;
import ru.sovietcraft.player.PlayerProfile;
import ru.sovietcraft.player.Wallet;

import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.UUID;

/** Покупка продовольственных талонов и профильный суточный лимит. */
public final class Talons {
    public static final int TALON_PRICE = 2;
    public static final int TALON_DAILY_LIMIT = 4;

    private Talons() { }

    /** Покупает один талон, соблюдая цену и дневной лимит прежней кассы. */
    public static void buy(ServerPlayer player) {
        var world = SovietWorld.active();
        var day = world.clock().day(player.getServer());
        PlayerProfile profile = world.profile(player.getUUID());
        CurrencyState state = profile.currency();
        int bought = state.talonsBought(day);
        if (bought >= TALON_DAILY_LIMIT) {
            Chat.say(player, "Больше четырёх в одни руки не отпускаем. Приходите завтра.", ChatFormatting.RED);
            return;
        }
        if (!Wallet.take(player, ModItems.RUBLE, TALON_PRICE)) {
            Chat.say(player, "Не хватает денег: талон стоит " + TALON_PRICE + " р.", ChatFormatting.RED);
            return;
        }
        bought = state.recordTalonPurchase(day);
        Ledger.add(player, "Покупка талона", Money.of(-TALON_PRICE));
        Wallet.give(player, new ItemStack(ModItems.TALON));
        Chat.say(player, "Талон куплен (" + bought + "/" + TALON_DAILY_LIMIT + " за сутки).", ChatFormatting.GREEN);
    }

    /** Writes legacy purchase-limit records while keeping the profile as the owner. */
    public static void saveBought(Map<String, long[]> saved) {
        for (PlayerProfile profile : SovietWorld.active().profiles()) {
            long[] record = profile.currency().savedPurchases();
            if (record != null) saved.put(profile.id().toString(), record);
        }
    }

    /** Restores v8 purchase-limit records into their owning player profiles. */
    public static void loadBought(Map<String, long[]> saved) {
        for (PlayerProfile profile : SovietWorld.active().profiles()) profile.currency().reset();
        saved.forEach((id, record) -> SovietWorld.active().profile(UUID.fromString(id))
            .currency().restorePurchases(record));
    }
}
