package ru.sovietcraft;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;

/** Предметы мода: талоны, рубли, медаль, виза, джинсы, пропуск, еда, картина, шпаргалка. */
public final class ModItems {
    public static final Item TALON = register("talon", new Item(new Item.Properties().stacksTo(64)));
    /** Промтоварный талон: инструменты, уголь, дефицит в промтоварном магазине. */
    public static final Item TALON_GOODS = register("talon_goods", new Item(new Item.Properties().stacksTo(64)));
    /** Транспортный талон: проезд на поезде. */
    public static final Item TALON_TRANSPORT = register("talon_transport", new Item(new Item.Properties().stacksTo(64)));
    public static final Item MEDAL = register("labor_medal", new Item(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));
    public static final Item VISA  = register("exit_visa", new Item(new Item.Properties().stacksTo(16).rarity(Rarity.RARE)));
    public static final Item RUBLE = register("ruble", new Item(new Item.Properties().stacksTo(64)));
    public static final Item JEANS = register("jeans", new Item(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));
    public static final Item NETHER_PASS = register("nether_pass", new Item(new Item.Properties().stacksTo(16).rarity(Rarity.RARE)));

    // --- столовая (сытость / насыщение из таблицы: 6/0.6, 2/0.2, 4/0.4, 1/0.1; насыщение = еда × модификатор × 2)
    public static final Item CUTLET = register("cutlet", new Item(new Item.Properties().food(
        new FoodProperties.Builder().nutrition(6).saturationModifier(0.05f).build())));
    public static final Item COMPOTE = register("compote", new Item(new Item.Properties().food(
        new FoodProperties.Builder().nutrition(2).saturationModifier(0.05f).build())));
    public static final Item SANDWICH = register("sandwich", new Item(new Item.Properties().food(
        new FoodProperties.Builder().nutrition(4).saturationModifier(0.05f).build())));
    public static final Item SODA = register("soda", new Item(new Item.Properties().food(
        new FoodProperties.Builder().nutrition(1).saturationModifier(0.05f).alwaysEdible()
            .effect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 20 * 30, 0), 1.0f).build())));

    /** Советская картина: ПКМ по стене — повесить, присесть + ПКМ — выбрать следующую. */
    public static final Item PAINTING = register("soviet_painting", new Posters.PaintingItem(new Item.Properties().stacksTo(16)));
    /** Шпаргалка: один верный ответ на один вопрос. Продаёт вахтёр (5 р.), находка рискованная. */
    public static final Item CHEATSHEET = register("cheatsheet", new Item(new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON)));

    private static Item register(String name, Item item) {
        return Registry.register(BuiltInRegistries.ITEM,
            ResourceLocation.fromNamespaceAndPath(SovietCraft.MOD_ID, name), item);
    }

    public static void init() {
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.INGREDIENTS).register(e -> {
            e.accept(RUBLE); e.accept(TALON); e.accept(TALON_GOODS); e.accept(TALON_TRANSPORT);
            e.accept(MEDAL); e.accept(VISA); e.accept(CHEATSHEET);
            e.accept(JEANS); e.accept(NETHER_PASS);
        });
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.FOOD_AND_DRINKS).register(e -> {
            e.accept(CUTLET); e.accept(COMPOTE); e.accept(SANDWICH); e.accept(SODA);
        });
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(e -> {
            e.accept(PAINTING);
            for (net.minecraft.world.item.Item i : ModBlocks.ITEMS) e.accept(i);
        });
    }
}
