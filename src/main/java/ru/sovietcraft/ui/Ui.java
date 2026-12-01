package ru.sovietcraft.ui;


import ru.sovietcraft.net.Net;

import ru.sovietcraft.core.Chat;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;

/** Отправка серверных панелей и «Личного дела» на клиент (или подсказка, если клиента нет). */
public final class Ui {
    /** Отправляет панель, собранную через {@link PanelBuilder}. */
    public static void send(ServerPlayer p, PanelBuilder builder) {
        send(p, builder.build());
    }

    /**
     * Показывает панель, если служба её вернула: {@code null} — молча ничего не делать.
     * Единственный способ оболочки отправить окно, собранное доменной службой.
     */
    public static void show(ServerPlayer p, Panel panel) {
        if (panel != null) send(p, panel);
    }

    public static void send(ServerPlayer p, Panel panel) {
        if (ServerPlayNetworking.canSend(p, Net.PanelPayload.TYPE)) {
            ServerPlayNetworking.send(p, new Net.PanelPayload(panel.toJson()));
        } else {
            Chat.say(p, "Для окон нужна клиентская часть мода SovietCraft (установите мод и на клиент).", ChatFormatting.RED);
        }
    }

    /** Открывает «Личное дело» — отдельное окно в виде папки с бумагами. */
    public static void journal(ServerPlayer p) {
        if (!ServerPlayNetworking.canSend(p, Net.JournalPayload.TYPE)) {
            Chat.say(p, "Для «Личного дела» нужна клиентская часть мода SovietCraft.", ChatFormatting.RED);
            return;
        }
        ServerPlayNetworking.send(p, new Net.JournalPayload(JournalBuilder.build(p).toJson()));
    }
}
