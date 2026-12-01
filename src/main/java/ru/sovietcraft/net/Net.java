package ru.sovietcraft.net;

import ru.sovietcraft.SovietCraft;

import ru.sovietcraft.ui.Panel;
import ru.sovietcraft.ui.Journal;

import ru.sovietcraft.ui.Actions;
import ru.sovietcraft.ui.Command;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Сетевой слой: сервер присылает «панели» и данные HUD, клиент присылает действия (нажатия кнопок). */
public final class Net {
    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(SovietCraft.MOD_ID, path);
    }

    /** S2C: открыть/обновить панель (JSON класса {@link Panel}). */
    public record PanelPayload(String json) implements CustomPacketPayload {
        public static final Type<PanelPayload> TYPE = new Type<>(id("panel"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PanelPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.STRING_UTF8, PanelPayload::json, PanelPayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** S2C: данные для HUD. */
    public record HudPayload(int rubles, int talons, int rating, String job) implements CustomPacketPayload {
        public static final Type<HudPayload> TYPE = new Type<>(id("hud"));
        public static final StreamCodec<RegistryFriendlyByteBuf, HudPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, HudPayload::rubles,
            ByteBufCodecs.VAR_INT, HudPayload::talons,
            ByteBufCodecs.VAR_INT, HudPayload::rating,
            ByteBufCodecs.STRING_UTF8, HudPayload::job,
            HudPayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** C2S: нажатие кнопки панели или горячей клавиши. */
    public record ActionPayload(String action, String arg) implements CustomPacketPayload {
        public static final Type<ActionPayload> TYPE = new Type<>(id("action"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ActionPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, ActionPayload::action,
            ByteBufCodecs.STRING_UTF8, ActionPayload::arg,
            ActionPayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** S2C: снимок «Личного дела» (JSON класса {@link Journal}). */
    public record JournalPayload(String json) implements CustomPacketPayload {
        public static final Type<JournalPayload> TYPE = new Type<>(id("journal"));
        public static final StreamCodec<RegistryFriendlyByteBuf, JournalPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.STRING_UTF8, JournalPayload::json, JournalPayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Собирает прежний сетевой payload из типизированной команды: строка + arg. */
    public static ActionPayload payload(Command command) {
        return new ActionPayload(command.kind().wireName(), command.argument());
    }

    public static void registerPayloads() {
        PayloadTypeRegistry.playS2C().register(PanelPayload.TYPE, PanelPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(HudPayload.TYPE, HudPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(JournalPayload.TYPE, JournalPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(ActionPayload.TYPE, ActionPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(ActionPayload.TYPE, (payload, context) ->
            context.server().execute(() -> Command.parse(payload.action(), payload.arg())
                .ifPresent(command -> Actions.handle(context.player(), command))));
    }
}
