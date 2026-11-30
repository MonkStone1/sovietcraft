package ru.sovietcraft;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;

/** Отправка серверных панелей и «Личного дела» на клиент (или подсказка, если клиента нет). */
public final class Ui {
    public static void send(ServerPlayer p, Panel panel) {
        if (ServerPlayNetworking.canSend(p, Net.PanelPayload.TYPE)) {
            ServerPlayNetworking.send(p, new Net.PanelPayload(panel.toJson()));
        } else {
            Party.say(p, "Для окон нужна клиентская часть мода SovietCraft (установите мод и на клиент).", ChatFormatting.RED);
        }
    }

    /** Открывает «Личное дело» — отдельное окно в виде папки с бумагами. */
    public static void journal(ServerPlayer p) {
        if (!ServerPlayNetworking.canSend(p, Net.JournalPayload.TYPE)) {
            Party.say(p, "Для «Личного дела» нужна клиентская часть мода SovietCraft.", ChatFormatting.RED);
            return;
        }
        ServerPlayNetworking.send(p, new Net.JournalPayload(JournalBuilder.build(p).toJson()));
    }
}
