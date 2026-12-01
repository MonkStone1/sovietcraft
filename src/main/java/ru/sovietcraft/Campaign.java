package ru.sovietcraft;

import ru.sovietcraft.core.MoneyJournal;
import ru.sovietcraft.persistence.WorldState;

import ru.sovietcraft.work.Jobs;

import ru.sovietcraft.economy.FiveYearPlan;

import ru.sovietcraft.economy.Economy;

import ru.sovietcraft.economy.Currency;

import ru.sovietcraft.core.SovietWorld;

import ru.sovietcraft.player.Money;

import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.PlayerAccess;
import ru.sovietcraft.player.Wallet;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Кампании и события «конца игры»: съезд партии раз в 10 пятилеток и реформы раз в 30 суток.
 * Дают долгосрочную цель после того, как медали и должности пройдены.
 */
public final class Campaign {
    public static final int CONGRESS_PLANS = 10;
    public static final int REFORM_DAYS = 30;
    public static final int CONGRESS_PAY = 100;
    public static final int REFORM_PAY = 20;

    private static int lastCongress;
    private static int lastReform;

    private Campaign() { }

    public static void onNewDay(MinecraftServer server, long day) {
        int plan = FiveYearPlan.planNumber();
        if (plan > 0 && plan % CONGRESS_PLANS == 0 && plan != lastCongress) {
            lastCongress = plan;
            congress(server, plan);
        }
        if (day > 0 && day % REFORM_DAYS == 0 && day != lastReform) {
            lastReform = (int) day;
            reforms(server, day);
        }
    }

    private static void congress(MinecraftServer server, int plan) {
        server.getPlayerList().broadcastSystemMessage(Component.literal(
            "СЪЕЗД ПАРТИИ! Подведены итоги " + plan + " пятилеток. Делегатам — премия "
            + CONGRESS_PAY + " р., талоны и благодарность.").withStyle(ChatFormatting.GOLD), false);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (PlayerAccess.exempt(p)) continue;
            Currency.give(p, Money.of(CONGRESS_PAY));
            MoneyJournal.add(p, "Премия съезда", Money.of(CONGRESS_PAY));
            SovietWorld.active().profile(p.getUUID()).changeRating(10);
            Economy.giveGoods(p, 5);
            Wallet.give(p, new net.minecraft.world.item.ItemStack(ModItems.TALON_TRANSPORT, 2));
            Medals.inc(p, "congress");
            Chat.say(p, "Вы делегат съезда: премия " + CONGRESS_PAY + " р., 5 промтоварных и 2 транспортных талона, рейтинг +10.",
                ChatFormatting.GOLD);
        }
    }

    private static void reforms(MinecraftServer server, long day) {
        server.getPlayerList().broadcastSystemMessage(Component.literal(
            "Реформы! Пересмотрены цены и оклады. Работающим — надбавка " + REFORM_PAY
            + " р. и промтоварный талон.").withStyle(ChatFormatting.YELLOW), false);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (PlayerAccess.exempt(p)) continue;
            if (Jobs.current(p) == null) continue;
            Currency.give(p, Money.of(REFORM_PAY));
            MoneyJournal.add(p, "Надбавка реформы", Money.of(REFORM_PAY));
            Economy.giveGoods(p, 1);
            SovietWorld.active().profile(p.getUUID()).changeRating(2);
            Chat.say(p, "Реформы: надбавка " + REFORM_PAY + " р., промтоварный талон, рейтинг +2.",
                ChatFormatting.YELLOW);
        }
    }

    public static String status() {
        return "Съезд партии: каждые " + CONGRESS_PLANS + " пятилеток. Реформы: каждые " + REFORM_DAYS + " сут.";
    }

    public static void save(WorldState d) {
        d.campaign().lastCongress(lastCongress);
        d.campaign().lastReform(lastReform);
    }

    public static void load(WorldState d) {
        lastCongress = d.campaign().lastCongress();
        lastReform = d.campaign().lastReform();
    }
}
