package ru.sovietcraft;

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

    private static final Map<UUID, Entry> MAP = new HashMap<>();

    public static InteractionResult onUseEntity(Player player, Level level, InteractionHand hand,
                                                Entity entity, @Nullable EntityHitResult hit) {
        if (level.isClientSide || !(entity instanceof Villager) || !(player instanceof ServerPlayer sp) || Party.exempt(sp))
            return InteractionResult.PASS;

        // присесть + клик: магазин / приёмный пункт (без очереди)
        if (sp.isShiftKeyDown()) {
            if (hand == InteractionHand.MAIN_HAND) {
                if (City.isLegacy() || Npcs.near(sp, Npcs.SHOP)) Currency.shopInteraction(sp);
                else Party.say(sp, "Приёмка сырья — в цеху (надпись «ЦЕХ» на площади), талоны — у буфетчицы в столовой.", ChatFormatting.YELLOW);
            }
            return InteractionResult.SUCCESS;
        }

        UUID id = sp.getUUID();
        Entry e = MAP.get(id);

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
            MAP.put(id, e);
            Party.say(sp, "Вы заняли очередь. Перед вами " + e.places + " чел. «Крайний кто?» Не отходите далеко!", ChatFormatting.YELLOW);
            return InteractionResult.FAIL;
        }
        if (e.ready) {
            MAP.remove(id);
            Party.bar(sp, "Ваша очередь! Только быстро, вас много, а я одна.");
            return InteractionResult.PASS; // открывается обычная торговля
        }
        Party.bar(sp, "Не толкайтесь, вы в очереди.");
        return InteractionResult.FAIL;
    }

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 20 != 0) return;
        long now = server.getTickCount();

        Iterator<Map.Entry<UUID, Entry>> it = MAP.entrySet().iterator();
        while (it.hasNext()) {
            var me = it.next();
            Entry e = me.getValue();
            ServerPlayer p = server.getPlayerList().getPlayer(me.getKey());
            if (p == null) { it.remove(); continue; }

            if (p.position().distanceTo(e.pos) > 12) {
                Party.say(p, "«Вы тут не стояли!» Ваше место в очереди потеряно.", ChatFormatting.RED);
                it.remove();
                continue;
            }

            if (e.ready) {
                if (now > e.end) {
                    Party.say(p, "Вы пропустили свою очередь — отошли на минуточку.", ChatFormatting.RED);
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
                    Party.say(p, "Технический перерыв на обед! Приходите через 30 секунд.", ChatFormatting.GOLD);
                } else {
                    e.ready = true;
                    e.end = now + 20L * 20;
                    Party.say(p, "Ваша очередь! Нажмите на продавца в течение 20 секунд.", ChatFormatting.GREEN);
                }
                continue;
            }
            int placesLeft = (int) Math.ceil(e.places * (double) left / e.total);
            Party.bar(p, "Очередь: впереди " + placesLeft + " чел., ждать ещё ~" + (left / 20) + " с");
        }
    }

    static void reset() { MAP.clear(); }

}
