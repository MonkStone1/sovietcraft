package ru.sovietcraft;

import ru.sovietcraft.city.City;

import ru.sovietcraft.economy.Currency;

import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.PlayerAccess;

import ru.sovietcraft.core.GameClock;
import ru.sovietcraft.core.SovietWorld;

import net.minecraft.ChatFormatting;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** Очередь к жителю-«продавцу»: постой, подожди, возможен обеденный перерыв. */
public final class Queue {
    private static final class Entry {
        long end;           // тик окончания ожидания (или дедлайн, если ready)
        long total;
        int places;
        Vec3 pos;
        boolean ready;
        boolean lunchUsed;
    }

    /** Состояние системы в этом мире: раньше жило в статических картах. */
    private static final class State {
        private final Map<UUID, Entry> map = new HashMap<>();
    }

    private static State state() {
        return SovietWorld.active().registry(State.class, State::new);
    }

    public static InteractionResult onUseEntity(Player player, Level level, InteractionHand hand,
                                                Entity entity, @Nullable EntityHitResult hit) {
        if (level.isClientSide || !(entity instanceof Villager) || !(player instanceof ServerPlayer sp) || PlayerAccess.exempt(sp))
            return InteractionResult.PASS;

        // присесть + клик: магазин / приёмный пункт (без очереди)
        if (sp.isShiftKeyDown()) {
            if (hand == InteractionHand.MAIN_HAND) {
                if (City.isLegacy() || Npcs.near(sp, Npcs.SHOP)) Currency.shopInteraction(sp);
                else Chat.say(sp, "Приёмка сырья — в цеху (надпись «ЦЕХ» на площади), талоны — у буфетчицы в столовой.", ChatFormatting.YELLOW);
            }
            return InteractionResult.SUCCESS;
        }

        UUID id = sp.getUUID();
        Entry e = state().map.get(id);

        // вторая рука при уже идущей очереди — тихо отменяем
        if (hand != InteractionHand.MAIN_HAND) return e != null ? InteractionResult.FAIL : InteractionResult.PASS;

        MinecraftServer server = sp.getServer();
        if (e == null) {
            var rnd = level.random;
            e = new Entry();
            e.total = 20L * (15 + rnd.nextInt(30));
            e.end = server.getTickCount() + e.total;
            e.places = 2 + rnd.nextInt(9);
            e.pos = entity.position();
            state().map.put(id, e);
            Chat.say(sp, "Вы заняли очередь. Перед вами " + e.places + " чел. «Крайний кто?» Не отходите далеко!", ChatFormatting.YELLOW);
            return InteractionResult.FAIL;
        }
        if (e.ready) {
            state().map.remove(id);
            Chat.bar(sp, "Ваша очередь! Только быстро, вас много, а я одна.");
            return InteractionResult.PASS; // открывается обычная торговля
        }
        Chat.bar(sp, "Не толкайтесь, вы в очереди.");
        return InteractionResult.FAIL;
    }

    public static void tick(MinecraftServer server) {
        if (!new GameClock().every(server, 20)) return;
        long now = server.getTickCount();

        Iterator<Map.Entry<UUID, Entry>> it = state().map.entrySet().iterator();
        while (it.hasNext()) {
            var me = it.next();
            Entry e = me.getValue();
            ServerPlayer p = server.getPlayerList().getPlayer(me.getKey());
            if (p == null) { it.remove(); continue; }

            if (p.position().distanceTo(e.pos) > 12) {
                Chat.say(p, "«Вы тут не стояли!» Ваше место в очереди потеряно.", ChatFormatting.RED);
                it.remove();
                continue;
            }

            if (e.ready) {
                if (now > e.end) {
                    Chat.say(p, "Вы пропустили свою очередь — отошли на минуточку.", ChatFormatting.RED);
                    it.remove();
                }
                continue;
            }

            long left = e.end - now;
            if (left <= 0) {
                if (!e.lunchUsed && p.level().random.nextFloat() < 0.3f) {
                    e.lunchUsed = true;
                    e.total = 20L * 30;
                    e.end = now + e.total;
                    e.places = Math.max(1, e.places / 2);
                    Chat.say(p, "Технический перерыв на обед! Приходите через 30 секунд.", ChatFormatting.GOLD);
                } else {
                    e.ready = true;
                    e.end = now + 20L * 20;
                    Chat.say(p, "Ваша очередь! Нажмите на продавца в течение 20 секунд.", ChatFormatting.GREEN);
                }
                continue;
            }
            int placesLeft = (int) Math.ceil(e.places * (double) left / e.total);
            Chat.bar(p, "Очередь: впереди " + placesLeft + " чел., ждать ещё ~" + (left / 20) + " с");
        }
    }

    public static void reset() { state().map.clear(); }

}
