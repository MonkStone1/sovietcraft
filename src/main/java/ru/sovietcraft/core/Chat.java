package ru.sovietcraft.core;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** Единая точка отправки системных сообщений игроку. */
public final class Chat {
    private Chat() { }

    /** Отправляет сообщение в чат с заданным цветом. */
    public static void say(ServerPlayer player, String text, ChatFormatting color) {
        player.sendSystemMessage(Component.literal(text).withStyle(color));
    }

    /** Показывает сообщение над панелью быстрого доступа. */
    public static void bar(ServerPlayer player, String text) {
        player.displayClientMessage(Component.literal(text), true);
    }
}
