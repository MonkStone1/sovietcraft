package ru.sovietcraft;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import ru.sovietcraft.blocks.BenchBlock;
import ru.sovietcraft.blocks.DominoTableBlock;
import ru.sovietcraft.blocks.MailboxBlock;
import ru.sovietcraft.blocks.RadioBlock;
import ru.sovietcraft.blocks.SodaBlock;

import java.util.ArrayList;
import java.util.List;

/** Блоки городской жизни: радиоточка, почтовые ящики, лавочка, доминошный стол, автомат газировки. */
public final class ModBlocks {
    /** Предметы-блоки (для творческой вкладки). */
    public static final List<Item> ITEMS = new ArrayList<>();

    public static final Block RADIO = block("radio", new RadioBlock(props(SoundType.WOOD, 1.0f).noOcclusion()));
    public static final Block MAILBOX = block("mailbox", new MailboxBlock(props(SoundType.METAL, 2.0f).noOcclusion()));
    public static final Block BENCH = block("bench", new BenchBlock(props(SoundType.WOOD, 1.0f).noOcclusion()));
    public static final Block DOMINO_TABLE = block("domino_table", new DominoTableBlock(props(SoundType.WOOD, 1.0f).noOcclusion()));
    public static final Block SODA_MACHINE = block("soda_machine", new SodaBlock(props(SoundType.METAL, 2.0f).noOcclusion()));

    private ModBlocks() { }

    private static BlockBehaviour.Properties props(SoundType sound, float strength) {
        return BlockBehaviour.Properties.of().strength(strength).sound(sound);
    }

    private static Block block(String name, Block block) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(SovietCraft.MOD_ID, name);
        Registry.register(BuiltInRegistries.BLOCK, id, block);
        ITEMS.add(Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block, new Item.Properties())));
        return block;
    }

    public static void init() { }
}
