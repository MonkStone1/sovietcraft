package ru.sovietcraft;

import ru.sovietcraft.net.Net;
import ru.sovietcraft.net.Hud;

import ru.sovietcraft.economy.FiveYearPlan;

import ru.sovietcraft.economy.Economy;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import ru.sovietcraft.core.SovietWorld;
import ru.sovietcraft.core.UssrCommand;

/** Точка входа мода: регистрация блоков, предметов, звуков и серверных событий. */
public class SovietCraft implements ModInitializer {
    public static final String MOD_ID = "sovietcraft";

    private SovietWorld world;

    @Override
    public void onInitialize() {
        world = new SovietWorld();
        SovietWorld.install(world);

        ModBlocks.init();
        ModBlockEntities.init();
        ModSounds.init();
        ModEntities.registerAttributes();
        ModItems.init();
        Net.registerPayloads();

        ServerLifecycleEvents.SERVER_STARTED.register(world::load);
        ServerLifecycleEvents.SERVER_STOPPING.register(world::onStopping);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            Hud.forget(handler.getPlayer().getUUID());
            world.ensureCase(handler.getPlayer());   // номер дела = порядок присоединения
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            if (handler.getPlayer() != null) Bench.disconnected(handler.getPlayer());
        });

        UseItemCallback.EVENT.register(Economy::onUseItem);            // талоны на еду
        UseBlockCallback.EVENT.register(Housing::onUseBlock);          // прописка: присесть + кровать
        UseBlockCallback.EVENT.register(Subbotnik::onUseBlock);        // посадка саженцев
        UseEntityCallback.EVENT.register(Farcovshik::onUseEntity);     // чёрный рынок (первым!)
        UseEntityCallback.EVENT.register(Kgb::onUseEntity);            // донос: присесть + бумага + сосед
        UseEntityCallback.EVENT.register(Canteen::onUseEntity);        // буфетчица (статичный моб)
        UseEntityCallback.EVENT.register(Npcs::onUseEntity);           // школа, университет, отдел кадров
        UseEntityCallback.EVENT.register(Watchman::onUseEntity);       // вахтёр у входа в школу
        AttackEntityCallback.EVENT.register(Posters::onAttack);        // срыв плаката «Болтун»
        UseEntityCallback.EVENT.register(Queue::onUseEntity);          // очередь, магазин, приёмный пункт
        PlayerBlockBreakEvents.AFTER.register(FiveYearPlan::onBreak);      // трудовые подвиги
        ServerMessageEvents.CHAT_MESSAGE.register(Informer::onChat);   // бдительные граждане

        ServerTickEvents.END_SERVER_TICK.register(world::tick);

        CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) -> UssrCommand.register(dispatcher));
    }
}
