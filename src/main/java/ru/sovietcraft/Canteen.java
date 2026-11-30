package ru.sovietcraft;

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
            if (sp.getMainHandItem().isEmpty()) Currency.buyTalon(sp);
            else Party.say(sp, "Сырьё принимают на приёмке в цеху (надпись «ЦЕХ» на площади).", ChatFormatting.YELLOW);
            return InteractionResult.SUCCESS;
        }
        open(sp);
        return InteractionResult.SUCCESS;
    }

    public static void open(ServerPlayer p) {
        int talons = Party.count(p, ModItems.TALON), rub = Currency.balance(p);
        Panel pan = new Panel("Столовая");
        pan.text("Буфетчица: «Не задерживайте очередь, граждане!»",
            "Рублей: " + rub + " · продовольственных талонов: " + talons,
            "Талоны: присесть + клик с пустой рукой — " + Currency.TALON_PRICE
                + " р. за штуку (не больше " + Currency.TALON_DAILY_LIMIT + " в сутки).");
        pan.button("Котлета с пюре — " + CUTLET_RUB + " р. или " + CUTLET_TALONS + " тал.", "canteen_buy", "cutlet",
            rub >= CUTLET_RUB || talons >= CUTLET_TALONS, "Сытость 6");
        pan.button("Компот из сухофруктов — " + COMPOTE_TALONS + " тал.", "canteen_buy", "compote",
            talons >= COMPOTE_TALONS, "Сытость 2");
        pan.button("Бутерброд с докторской — " + SANDWICH_RUB + " р.", "canteen_buy", "sandwich",
            rub >= SANDWICH_RUB, "Сытость 4");
        pan.button("Газировка — " + SODA_RUB + " р.", "canteen_buy", "soda", rub >= SODA_RUB, "Сытость 1, скорость на 30 с");
        pan.close();
        Ui.send(p, pan);
    }

    public static void buy(ServerPlayer p, String arg) {
        if (!near(p)) {
            Party.say(p, "Вы отошли от буфета.", ChatFormatting.RED);
            return;
        }
        switch (arg) {
            case "cutlet" -> {
                if (Party.count(p, ModItems.TALON) >= CUTLET_TALONS) {
                    Party.take(p, ModItems.TALON, CUTLET_TALONS);
                    Party.give(p, new ItemStack(ModItems.CUTLET));
                } else if (Party.take(p, ModItems.RUBLE, CUTLET_RUB)) {
                    Ledger.add(p, "Столовая: котлета", -CUTLET_RUB);
                    Party.give(p, new ItemStack(ModItems.CUTLET));
                } else return;
            }
            case "compote" -> {
                if (!Party.take(p, ModItems.TALON, COMPOTE_TALONS)) return;
                Party.give(p, new ItemStack(ModItems.COMPOTE));
            }
            case "sandwich" -> {
                if (!Party.take(p, ModItems.RUBLE, SANDWICH_RUB)) return;
                Ledger.add(p, "Столовая: бутерброд", -SANDWICH_RUB);
                Party.give(p, new ItemStack(ModItems.SANDWICH));
            }
            case "soda" -> {
                if (!Party.take(p, ModItems.RUBLE, SODA_RUB)) return;
                Ledger.add(p, "Столовая: газировка", -SODA_RUB);
                Party.give(p, new ItemStack(ModItems.SODA));
            }
            default -> { return; }
        }
        Party.bar(p, "Получено. Приятного аппетита!");
        open(p);
    }

    /** Автомат газировки: 1 рубль — один стакан. */
    public static void soda(ServerPlayer p) {
        if (!Party.take(p, ModItems.RUBLE, SODA_RUB)) {
            Party.bar(p, "Автомат не принимает: нужно " + SODA_RUB + " р.");
            return;
        }
        Ledger.add(p, "Автомат газировки", -SODA_RUB);
        Party.give(p, new ItemStack(ModItems.SODA));
        p.level().playSound(null, p.blockPosition(), net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(),
            net.minecraft.sounds.SoundSource.BLOCKS, 0.6f, 1.0f);
        Party.bar(p, "Газировка без сиропа — за 1 рубль.");
    }
}
