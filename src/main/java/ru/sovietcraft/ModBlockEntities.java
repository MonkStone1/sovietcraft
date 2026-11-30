package ru.sovietcraft;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import ru.sovietcraft.blocks.RadioBlockEntity;

/** BlockEntity радиоточки: {@link ru.sovietcraft.Radio} помнит поставленные приёмники без сканирования мира. */
public final class ModBlockEntities {
    public static final BlockEntityType<RadioBlockEntity> RADIO = Registry.register(
        BuiltInRegistries.BLOCK_ENTITY_TYPE,
        ResourceLocation.fromNamespaceAndPath(SovietCraft.MOD_ID, "radio"),
        BlockEntityType.Builder.of(RadioBlockEntity::new, ModBlocks.RADIO).build(null));

    private ModBlockEntities() { }

    public static void init() { }
}
