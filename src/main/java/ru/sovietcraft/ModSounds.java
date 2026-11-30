package ru.sovietcraft;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

/**
 * Звуки мода. На этапе P0 — заглушка: регистрируются заготовки, чтобы к ним можно было
 * обращаться по {@link SoundEvent} из кода и ресурсов; реальные звуки добавляются позже.
 */
public final class ModSounds {
    public static final SoundEvent STAMP = register("stamp");
    public static final SoundEvent QUEUE_CALL = register("queue_call");
    public static final SoundEvent PAPER_RUSTLE = register("paper_rustle");
    public static final SoundEvent STAMP_HIT = register("stamp_hit");

    private ModSounds() { }

    private static SoundEvent register(String name) {
        return Registry.register(BuiltInRegistries.SOUND_EVENT,
            ResourceLocation.fromNamespaceAndPath(SovietCraft.MOD_ID, name),
            SoundEvent.createVariableRangeEvent(
                ResourceLocation.fromNamespaceAndPath(SovietCraft.MOD_ID, name)));
    }

    public static void init() { }
}