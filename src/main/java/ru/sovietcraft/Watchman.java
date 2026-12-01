package ru.sovietcraft;

import ru.sovietcraft.core.MoneyJournal;
import ru.sovietcraft.ui.Command;
import ru.sovietcraft.ui.Command.Kind;
import ru.sovietcraft.ui.Panel;
import ru.sovietcraft.ui.PanelBuilder;

import ru.sovietcraft.ui.Ui;

import ru.sovietcraft.economy.Currency;

import ru.sovietcraft.player.Money;

import ru.sovietcraft.core.Chat;
import ru.sovietcraft.player.Wallet;

import ru.sovietcraft.core.GameClock;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * Вахтёр у входа в школу: приветствует, сообщает, что «школа закрыта ночью»,
 * и продаёт шпаргалку (5 р., один верный ответ). Вход не блокирует — только текст.
 */
public final class Watchman {
    public static final String TAG = "sovietcraft_watchman";
    public static final double RANGE = 8.0;
    public static final int CHEATSHEET_PRICE = 5;

    private Watchman() { }

    public static boolean near(ServerPlayer p) {
        return !p.level().getEntitiesOfClass(ModEntities.SovietNpc.class, p.getBoundingBox().inflate(RANGE),
            e -> e.getTags().contains(TAG)).isEmpty();
    }

    /** Поставить вахтёра у входа (убрав прежних). */
    public static void spawnAt(ServerLevel level, BlockPos pos) {
        for (ModEntities.SovietNpc old : level.getEntities(ModEntities.WATCHMAN, e -> true)) old.discard();
        ModEntities.SovietNpc npc = ModEntities.WATCHMAN.create(level);
        if (npc == null) return;
        // лицом к проходу (красной дорожке и двери), а не к стене
        npc.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 270f, 0f);
        npc.addTag(TAG);
        npc.setCustomName(Component.literal("Вахтёр").withStyle(ChatFormatting.GOLD));
        npc.setCustomNameVisible(true);
        level.addFreshEntity(npc);
    }

    public static InteractionResult onUseEntity(Player player, Level level, InteractionHand hand,
                                                Entity entity, @Nullable EntityHitResult hit) {
        if (!entity.getTags().contains(TAG)) return InteractionResult.PASS;
        if (level.isClientSide || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.SUCCESS;
        Ui.show(sp, open(sp));
        return InteractionResult.SUCCESS;
    }

    public static Panel open(ServerPlayer p) {
        long time = new GameClock().timeOfDay(p.getServer());
        boolean night = time >= 13000 && time < 23000;
        int rub = Currency.balance(p);
        PanelBuilder pan = PanelBuilder.of("Вахтёр");
        pan.text(night
                ? "Вахтёр: «Школа закрыта ночью. Куда прёшь?.. Ладно, только тихо, чтобы я тебя не видел.»"
                : "Вахтёр: «Проходите. Не опаздывайте — у нас тут всё по звонку.»",
            "Вестибюль: кабинеты 101–104 (1 этаж), 201–204 (2 этаж).",
            "Шпаргалка — " + CHEATSHEET_PRICE + " р.: один верный ответ. Только осторожно: кто увидит — тому КГБ.");
        pan.button("Купить шпаргалку — " + CHEATSHEET_PRICE + " р.", Command.of(Kind.CHEAT_BUY), rub >= CHEATSHEET_PRICE, "Один верный ответ на один вопрос");
        pan.close();
        return pan.build();
    }

    public static Panel buyCheatSheet(ServerPlayer p) {
        if (!near(p)) {
            Chat.say(p, "Вы отошли от входа в школу.", ChatFormatting.RED);
            return null;
        }
        if (!Wallet.take(p, ModItems.RUBLE, CHEATSHEET_PRICE)) {
            Chat.say(p, "Не хватает денег: шпаргалка стоит " + CHEATSHEET_PRICE + " р.", ChatFormatting.RED);
            return null;
        }
        MoneyJournal.add(p, "Вахтёр: шпаргалка", Money.of(-CHEATSHEET_PRICE));
        Wallet.give(p, new ItemStack(ModItems.CHEATSHEET));
        Chat.bar(p, "Шпаргалка. Осторожнее на занятиях.");
        return open(p);
    }
}
