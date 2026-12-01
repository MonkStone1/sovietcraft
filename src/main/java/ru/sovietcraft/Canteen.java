package ru.sovietcraft;

import ru.sovietcraft.core.MoneyJournal;
import ru.sovietcraft.ui.Command;
import ru.sovietcraft.ui.Command.Kind;
import ru.sovietcraft.ui.Panel;
import ru.sovietcraft.ui.PanelBuilder;

import ru.sovietcraft.ui.Ui;

import ru.sovietcraft.economy.Currency;
import ru.sovietcraft.economy.Talons;

import ru.sovietcraft.player.Money;

import ru.sovietcraft.core.Chat;
import ru.sovietcraft.player.Wallet;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import org.jetbrains.annotations.Nullable;

/** Столовая: буфетчица (статичный моб), меню, автомат газировки. */
public final class Canteen {
    public static final String TAG = "sovietcraft_canteen";
    public static final double RANGE = 8.0;

    public static final int CUTLET_RUB = 3, CUTLET_TALONS = 2, COMPOTE_TALONS = 1, SANDWICH_RUB = 2, SODA_RUB = 1;

    private Canteen() { }

    public static boolean isCanteenFood(ItemStack s) {
        Item i = s.getItem();
        return i == ModItems.CUTLET || i == ModItems.COMPOTE || i == ModItems.SANDWICH || i == ModItems.SODA;
    }

    public static boolean near(ServerPlayer p) {
        return !p.level().getEntitiesOfClass(ModEntities.SovietNpc.class, p.getBoundingBox().inflate(RANGE),
            e -> e.getTags().contains(TAG)).isEmpty();
    }

    /** Поставить буфетчицу точно в блок (убрав прежних). */
    public static void spawnAt(ServerLevel level, BlockPos pos) {
        for (ModEntities.SovietNpc old : level.getEntities(ModEntities.CANTEEN_WORKER, e -> true)) old.discard();
        ModEntities.SovietNpc npc = ModEntities.CANTEEN_WORKER.create(level);
        if (npc == null) return;
        npc.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0f, 0f);
        npc.addTag(TAG);
        npc.setCustomName(Component.literal("Буфетчица").withStyle(ChatFormatting.GOLD));
        npc.setCustomNameVisible(true);
        level.addFreshEntity(npc);
    }

    public static InteractionResult onUseEntity(Player player, Level level, InteractionHand hand,
                                                Entity entity, @Nullable EntityHitResult hit) {
        if (!entity.getTags().contains(TAG)) return InteractionResult.PASS;
        if (level.isClientSide || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.SUCCESS;
        // присесть + клик: пустая рука — купить талон; предмет — сырьё принимают в цеху
        if (sp.isShiftKeyDown()) {
            if (sp.getMainHandItem().isEmpty()) Talons.buy(sp);
            else Chat.say(sp, "Сырьё принимают на приёмке в цеху (надпись «ЦЕХ» на площади).", ChatFormatting.YELLOW);
            return InteractionResult.SUCCESS;
        }
        Ui.show(sp, open(sp));
        return InteractionResult.SUCCESS;
    }

    public static Panel open(ServerPlayer p) {
        int talons = Wallet.count(p, ModItems.TALON), rub = Currency.balance(p);
        PanelBuilder pan = PanelBuilder.of("Столовая");
        pan.text("Буфетчица: «Не задерживайте очередь, граждане!»",
            "Рублей: " + rub + " · продовольственных талонов: " + talons,
            "Талоны: присесть + клик с пустой рукой — " + Talons.TALON_PRICE
                + " р. за штуку (не больше " + Talons.TALON_DAILY_LIMIT + " в сутки).");
        pan.button("Котлета с пюре — " + CUTLET_RUB + " р. или " + CUTLET_TALONS + " тал.", Command.of(Kind.CANTEEN_BUY, Dish.CUTLET.wire), rub >= CUTLET_RUB || talons >= CUTLET_TALONS, "Сытость 6");
        pan.button("Компот из сухофруктов — " + COMPOTE_TALONS + " тал.", Command.of(Kind.CANTEEN_BUY, Dish.COMPOTE.wire), talons >= COMPOTE_TALONS, "Сытость 2");
        pan.button("Бутерброд с докторской — " + SANDWICH_RUB + " р.", Command.of(Kind.CANTEEN_BUY, Dish.SANDWICH.wire), rub >= SANDWICH_RUB, "Сытость 4");
        pan.button("Газировка — " + SODA_RUB + " р.", Command.of(Kind.CANTEEN_BUY, Dish.SODA.wire), rub >= SODA_RUB, "Сытость 1, скорость на 30 с");
        pan.close();
        return pan.build();
    }

    /** Что можно взять в буфете. Строка wire — только для кнопки меню, разбор идёт по перечислению. */
    enum Dish {
        CUTLET("cutlet"), COMPOTE("compote"), SANDWICH("sandwich"), SODA("soda");

        final String wire;

        Dish(String wire) { this.wire = wire; }

        /** Разбор полезной нагрузки кнопки; неизвестная — null, а не «случайное блюдо». */
        static Dish of(String wire) {
            for (Dish dish : values()) if (dish.wire.equals(wire)) return dish;
            return null;
        }
    }

    public static Panel buy(ServerPlayer p, String wire) {
        Dish dish = Dish.of(wire);
        if (dish == null) return null;
        if (!near(p)) {
            Chat.say(p, "Вы отошли от буфета.", ChatFormatting.RED);
            return null;
        }
        switch (dish) {
            case CUTLET -> {
                if (Wallet.count(p, ModItems.TALON) >= CUTLET_TALONS) {
                    Wallet.take(p, ModItems.TALON, CUTLET_TALONS);
                    Wallet.give(p, new ItemStack(ModItems.CUTLET));
                } else if (Wallet.take(p, ModItems.RUBLE, CUTLET_RUB)) {
                    MoneyJournal.add(p, "Столовая: котлета", Money.of(-CUTLET_RUB));
                    Wallet.give(p, new ItemStack(ModItems.CUTLET));
                } else return null;
            }
            case COMPOTE -> {
                if (!Wallet.take(p, ModItems.TALON, COMPOTE_TALONS)) return null;
                Wallet.give(p, new ItemStack(ModItems.COMPOTE));
            }
            case SANDWICH -> {
                if (!Wallet.take(p, ModItems.RUBLE, SANDWICH_RUB)) return null;
                MoneyJournal.add(p, "Столовая: бутерброд", Money.of(-SANDWICH_RUB));
                Wallet.give(p, new ItemStack(ModItems.SANDWICH));
            }
            case SODA -> {
                if (!Wallet.take(p, ModItems.RUBLE, SODA_RUB)) return null;
                MoneyJournal.add(p, "Столовая: газировка", Money.of(-SODA_RUB));
                Wallet.give(p, new ItemStack(ModItems.SODA));
            }
            default -> { return null; }
        }
        Chat.bar(p, "Получено. Приятного аппетита!");
        return open(p);
    }

    /** Автомат газировки: 1 рубль — один стакан. */
    public static void soda(ServerPlayer p) {
        if (!Wallet.take(p, ModItems.RUBLE, SODA_RUB)) {
            Chat.bar(p, "Автомат не принимает: нужно " + SODA_RUB + " р.");
            return;
        }
        MoneyJournal.add(p, "Автомат газировки", Money.of(-SODA_RUB));
        Wallet.give(p, new ItemStack(ModItems.SODA));
        p.level().playSound(null, p.blockPosition(), net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(),
            net.minecraft.sounds.SoundSource.BLOCKS, 0.6f, 1.0f);
        Chat.bar(p, "Газировка без сиропа — за 1 рубль.");
    }
}
