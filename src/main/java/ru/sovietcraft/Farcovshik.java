package ru.sovietcraft;

import ru.sovietcraft.core.MoneyJournal;
import ru.sovietcraft.city.City;

import ru.sovietcraft.economy.Currency;

import ru.sovietcraft.core.SovietWorld;

import ru.sovietcraft.player.Money;

import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.PlayerAccess;
import ru.sovietcraft.player.Wallet;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.EntityHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Фарцовщик (спец-житель): пропуск в Преисподнюю и джинсы за валюту. Плюс паспортный контроль на границе с Незером. */
public final class Farcovshik {
    public static final String TAG = "sovietcraft_farcovshik";
    public static final int PASS_COST = 8;
    public static final int JEANS_COST = 3;
    public static final int PASS_RUBLES = 60;     // то же за рубли (по грабительскому курсу)
    public static final int JEANS_RUBLES = 24;

    /** Состояние системы в этом мире: раньше жило в статической карте. */
    private static final class State {
        private final Set<UUID> netherOk = new HashSet<>();
    }

    private static State state() {
        return SovietWorld.active().registry(State.class, State::new);
    }
    private static boolean spawnChecked = false;

    public static InteractionResult onUseEntity(Player player, Level level, InteractionHand hand,
                                                Entity entity, @Nullable EntityHitResult hit) {
        if (!entity.getTags().contains(TAG)) return InteractionResult.PASS;
        if (level.isClientSide || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.FAIL;

        boolean jeans = sp.isShiftKeyDown();
        int cost = jeans ? JEANS_COST : PASS_COST;
        int rubles = jeans ? JEANS_RUBLES : PASS_RUBLES;
        if (Wallet.count(sp, Items.EMERALD) >= cost) {
            Wallet.take(sp, Items.EMERALD, cost);
        } else if (Currency.balance(sp) >= rubles) {
            Wallet.take(sp, ModItems.RUBLE, rubles);
            MoneyJournal.add(sp, "У фарцовщика", Money.of(-rubles));
        } else {
            Chat.say(sp, "«Тсс... Пропуск в Преисподнюю — " + PASS_COST + " зелёных или " + PASS_RUBLES
                + " р., джинсы (присядь и кликни) — " + JEANS_COST + " зелёных или " + JEANS_RUBLES + " р.»", ChatFormatting.GRAY);
            return InteractionResult.FAIL;
        }
        Wallet.give(sp, new ItemStack(jeans ? ModItems.JEANS : ModItems.NETHER_PASS));
        Medals.inc(sp, "deals");
        Chat.say(sp, jeans ? "«Фирма́, настоящие. Только никому.»" : "«Вот твой пропуск. Меня ты не видел.»", ChatFormatting.GRAY);
        if (!PlayerAccess.exempt(sp)) Kgb.tip(sp.getServer(), sp);
        return InteractionResult.SUCCESS;
    }

    public static void tick(MinecraftServer server) {
        ensureSpawned(server);
        if (server.getTickCount() % 10 != 0) return;
        ServerLevel ow = server.overworld();

        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (PlayerAccess.exempt(p)) continue;
            UUID id = p.getUUID();
            if (p.level().dimension() != Level.NETHER) { state().netherOk.remove(id); continue; }
            if (state().netherOk.contains(id)) continue;

            if (Wallet.take(p, ModItems.NETHER_PASS, 1)) {
                state().netherOk.add(id);
                Chat.say(p, "Пропуск предъявлен и погашен. Обратно — свободно.", ChatFormatting.YELLOW);
            } else {
                BlockPos sp = ow.getSharedSpawnPos();
                int y = ow.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, sp.getX(), sp.getZ());
                p.teleportTo(ow, sp.getX() + 0.5, y + 1, sp.getZ() + 0.5, p.getYRot(), p.getXRot());
                int fine = Math.min(10, Currency.balance(p));
                Wallet.take(p, ModItems.RUBLE, fine);
                if (fine > 0) MoneyJournal.add(p, "Штраф: граница", Money.of(-fine));
                SovietWorld.active().profile(p.getUUID()).changeRating(-10);
                Chat.say(p, "Незаконный переход границы! Задержаны и возвращены. Штраф " + fine + " р., рейтинг −10. Пропуск покупают у фарцовщика.", ChatFormatting.RED);
            }
        }
    }

    private static void ensureSpawned(MinecraftServer server) {
        if (spawnChecked || !City.isLegacy() || server.getTickCount() < 200) return;
        spawnChecked = true;
        ServerLevel ow = server.overworld();
        boolean exists = !ow.getEntities(EntityType.VILLAGER, v -> v.getTags().contains(TAG)).isEmpty();
        if (!exists) spawn(ow, ow.getSharedSpawnPos().offset(14, 0, 9));
    }

    public static Villager spawn(ServerLevel level, BlockPos near) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, near.getX(), near.getZ());
        return spawnAt(level, new BlockPos(near.getX(), y, near.getZ()));
    }

    /** Поставить фарцовщика точно в указанный блок. */
    public static Villager spawnAt(ServerLevel level, BlockPos pos) {
        Villager v = EntityType.VILLAGER.create(level);
        if (v == null) return null;
        v.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0f, 0f);
        v.addTag(TAG);
        v.setCustomName(Component.literal("Фарцовщик").withStyle(ChatFormatting.DARK_GRAY));
        v.setCustomNameVisible(true);
        v.setNoAi(true);
        v.setInvulnerable(true);
        v.setPersistenceRequired();
        level.addFreshEntity(v);
        return v;
    }

    public static void reset() {
        state().netherOk.clear();
        spawnChecked = false;
    }

}
