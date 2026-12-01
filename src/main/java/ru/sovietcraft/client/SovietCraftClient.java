package ru.sovietcraft.client;

import ru.sovietcraft.ui.Panel;
import ru.sovietcraft.ui.Command;
import ru.sovietcraft.ui.Journal;
import ru.sovietcraft.net.Net;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;
import ru.sovietcraft.ModEntities;

/** Клиентская точка входа: клавиша «Личного дела», экраны панелей, HUD и рендер NPC. */
public class SovietCraftClient implements ClientModInitializer {
    static KeyMapping journalKey;

    @Override
    public void onInitializeClient() {
        journalKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
            "key.sovietcraft.journal", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, "key.categories.sovietcraft"));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (journalKey.consumeClick()) {
                if (client.player != null && client.screen == null) {
                    ClientPlayNetworking.send(Net.payload(Command.of(Command.Kind.JOURNAL)));
                }
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(Net.PanelPayload.TYPE, (payload, context) ->
            context.client().execute(() -> openPanel(context.client(), payload.json())));
        ClientPlayNetworking.registerGlobalReceiver(Net.HudPayload.TYPE, (payload, context) ->
            context.client().execute(() -> ClientState.set(payload)));

        ClientPlayNetworking.registerGlobalReceiver(Net.JournalPayload.TYPE, (payload, context) ->
            context.client().execute(() -> openJournal(context.client(), payload.json())));

        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(ModEntities.INSPECTOR, NpcRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(ModEntities.CANTEEN_WORKER, NpcRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(ModEntities.WATCHMAN, NpcRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(ModEntities.SEAT, SeatRenderer::new);

        HudRenderCallback.EVENT.register((graphics, tickCounter) -> HudOverlay.render(graphics));
    }

    private static void openJournal(Minecraft mc, String json) {
        Journal j = Journal.fromJson(json);
        if (j == null) return;
        if (mc.screen instanceof JournalScreen js) js.update(j);
        else mc.setScreen(new JournalScreen(j));
    }

    private static void openPanel(Minecraft mc, String json) {
        Panel p = Panel.fromJson(json);
        if (p == null) return;
        if (p.domino != null) {
            // партия в домино — отдельный экран со своим drag-and-drop
            if (mc.screen instanceof DominoScreen ds) ds.update(p);
            else mc.setScreen(new DominoScreen(p));
        } else {
            if (mc.screen instanceof PanelScreen ps) ps.update(p);
            else mc.setScreen(new PanelScreen(p));
        }
    }
}
