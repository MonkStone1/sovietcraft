package ru.sovietcraft;

import ru.sovietcraft.persistence.WorldState;

import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.PlayerAccess;
import ru.sovietcraft.core.SovietWorld;
import ru.sovietcraft.player.Rating;
import ru.sovietcraft.player.Wallet;

import java.util.UUID;

/**
 * Переходный фасад старого API рейтинга, инвентаря и сообщений.
 * @deprecated Используйте {@link Rating}, {@link Wallet}, {@link Chat} и {@link PlayerAccess}.
 */
@Deprecated
public final class Party {
    public static final int STARVATION_THRESHOLD = Rating.STARVATION_THRESHOLD;
    /** Партбилет: номенклатурные должности требуют членства в партии. */
    public static final int CARD_RATING = Rating.CARD_RATING;

    public static int get(UUID id) { return SovietWorld.active().profile(id).rating().value(); }
    public static void add(ServerPlayer p, int delta) {
        SovietWorld.active().profile(p.getUUID()).changeRating(delta);
    }

    public static String rank(int r) { return Rating.rank(r); }

    /** @deprecated Используйте {@link PlayerAccess#exempt(ServerPlayer)}. */
    @Deprecated
    public static boolean exempt(ServerPlayer p) { return PlayerAccess.exempt(p); }

    /** @deprecated Используйте {@link Chat#say(ServerPlayer, String, ChatFormatting)}. */
    @Deprecated
    public static void say(ServerPlayer p, String text, ChatFormatting color) { Chat.say(p, text, color); }

    /** @deprecated Используйте {@link Chat#bar(ServerPlayer, String)}. */
    @Deprecated
    public static void bar(ServerPlayer p, String text) { Chat.bar(p, text); }

    /** @deprecated Используйте {@link Wallet#give(ServerPlayer, ItemStack)}. */
    @Deprecated
    public static void give(ServerPlayer p, ItemStack stack) { Wallet.give(p, stack); }

    /** @deprecated Используйте {@link Wallet#count(ServerPlayer, Item)}. */
    @Deprecated
    public static int count(ServerPlayer p, Item item) { return Wallet.count(p, item); }

    /** @deprecated Используйте {@link Wallet#take(ServerPlayer, Item, int)}. */
    @Deprecated
    public static boolean take(ServerPlayer p, Item item, int n) { return Wallet.take(p, item, n); }

    public static void save(WorldState d) {
        for (var profile : SovietWorld.active().profiles()) {
            if (profile.hasStoredRating()) d.ratings().map().put(profile.id().toString(), profile.rating().value());
        }
    }

    public static void load(WorldState d) {
        d.ratings().map().forEach((k, v) -> SovietWorld.active().profile(UUID.fromString(k)).restoreRating(new Rating(v)));
    }

}
