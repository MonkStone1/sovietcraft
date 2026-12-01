package ru.sovietcraft;

import ru.sovietcraft.core.SovietWorld;

import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.PlayerAccess;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Бдительные соседи: «лишние» разговоры в чате не остаются незамеченными. */
public final class Informer {
    // Базовые термины мода («дефицит», «очередь») убраны: за них нельзя наказывать.
    private static final List<String> WORDS = List.of(
        "капитал", "америк", "доллар", "рынок", "частный бизнес", "сша", "валют", "джинс", "фарцов");
    private static final long COOLDOWN_MS = 60_000;
    /** Состояние системы в этом мире: раньше жило в статической карте. */
    private static final class State {
        private final Map<UUID, Long> last = new HashMap<>();
    }

    private static State state() {
        return SovietWorld.active().registry(State.class, State::new);
    }

    public static void onChat(PlayerChatMessage message, ServerPlayer sender, ChatType.Bound params) {
        if (PlayerAccess.exempt(sender)) return;
        String text = message.signedContent().toLowerCase(Locale.ROOT);

        for (String w : WORDS) {
            if (!text.contains(w)) continue;
            long now = System.currentTimeMillis();
            Long last = state().last.get(sender.getUUID());
            if (last != null && now - last < COOLDOWN_MS) return;
            state().last.put(sender.getUUID(), now);

            Chat.say(sender, "Бдительный сосед сообщил, куда следует, о ваших «неправильных» разговорах. Идёт профилактическая беседа.", ChatFormatting.DARK_RED);
            sender.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 20 * 120, 1));
            sender.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20 * 120, 0));
            SovietWorld.active().profile(sender.getUUID()).changeRating(-20);
            return;
        }
    }
}
