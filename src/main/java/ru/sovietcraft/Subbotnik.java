package ru.sovietcraft;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;

import java.util.*;

/** Раз в 7 суток — «добровольно-принудительный» субботник: озеленение территории. Оплата не предусмотрена. */
public final class Subbotnik {
    public static final int PERIOD = 7;
    public static final int NEED = 5;
    public static final int NO_SHOW_FINE = 5;

    private static boolean active = false;
    private static final Map<UUID, Set<Long>> PLANTED = new HashMap<>();

    public static boolean isSubbotnikDay(long day) { return day % PERIOD == PERIOD - 1; }

    public static void onNewDay(MinecraftServer server, long day) {
        if (active) {
            settle(server);
            active = false;
            PLANTED.clear();
        }
        if (isSubbotnikDay(day)) {
            active = true;
            server.getPlayerList().broadcastSystemMessage(net.minecraft.network.chat.Component.literal(
                "Сегодня Всесоюзный субботник! Каждый обязан посадить " + NEED
                + " саженцев на земле/траве (разные места). Явка добровольная, неявка — штраф. Оплата не предусмотрена."
            ).withStyle(ChatFormatting.RED), false);
            Radio.say(server, "subbotnik" + day, "Сегодня Всесоюзный субботник. Явка добровольная. Неявка — штраф "
                + NO_SHOW_FINE + " р.");
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (Party.exempt(p)) continue;
                Mail.sendTo(p, "Культпросвет", "Повестка", "Явитесь на субботник, посадите " + NEED + " саженцев. Неявка — штраф "
                    + NO_SHOW_FINE + " р.");
                Party.give(p, new ItemStack(Items.OAK_SAPLING, NEED));
                Party.say(p, "Выдан инвентарь: " + NEED + " саженцев. Вернуть не забудьте (шутка).", ChatFormatting.YELLOW);
            }
        }
    }

    private static void settle(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (Party.exempt(p)) continue;
            int n = PLANTED.getOrDefault(p.getUUID(), Collections.<Long>emptySet()).size();
            if (n >= NEED) {
                Party.add(p, 10);
                Medals.inc(p, "subbotniks");
                Party.say(p, "Субботник отработан. Объявлена благодарность и вручена почётная грамота (оплаты нет, зато почёт). Рейтинг +10.", ChatFormatting.GREEN);
            } else {
                int fine = Math.min(NO_SHOW_FINE, Currency.balance(p));
                Party.take(p, ModItems.RUBLE, fine);
                if (fine > 0) Ledger.add(p, "Штраф: субботник", -fine);
                Party.add(p, -10);
                Party.say(p, "Неявка на субботник (" + n + "/" + NEED + ")! Штраф " + fine + " р., рейтинг −10.", ChatFormatting.RED);
            }
        }
    }

    public static InteractionResult onUseBlock(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
        if (!active || level.isClientSide || !(player instanceof ServerPlayer sp) || Party.exempt(sp))
            return InteractionResult.PASS;
        ItemStack stack = player.getItemInHand(hand);
        if (!stack.is(ItemTags.SAPLINGS) || hit.getDirection() != Direction.UP) return InteractionResult.PASS;

        BlockPos pos = hit.getBlockPos();
        if (!level.getBlockState(pos).is(BlockTags.DIRT) || !level.getBlockState(pos.above()).isAir())
            return InteractionResult.PASS;

        Set<Long> set = PLANTED.computeIfAbsent(sp.getUUID(), k -> new HashSet<>());
        if (set.add(pos.asLong())) {
            Party.bar(sp, "Субботник: посажено " + set.size() + " / " + NEED);
        }
        return InteractionResult.PASS;
    }

    public static String status(UUID id, long day) {
        if (active) {
            int n = PLANTED.getOrDefault(id, Collections.<Long>emptySet()).size();
            return "СЕГОДНЯ субботник: посажено " + n + " / " + NEED;
        }
        long left = ((PERIOD - 1 - day % PERIOD) + PERIOD) % PERIOD;
        return "Ближайший субботник через " + left + " сут.";
    }

    static void save(Persistence.Data d) {
        d.subbotnikActive = active;
        PLANTED.forEach((k, v) -> d.planted.put(k.toString(), new ArrayList<>(v)));
    }

    static void load(Persistence.Data d) {
        active = d.subbotnikActive;
        PLANTED.clear();
        d.planted.forEach((k, v) -> PLANTED.put(UUID.fromString(k), new HashSet<>(v)));
    }

}
