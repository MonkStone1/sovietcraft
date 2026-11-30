package ru.sovietcraft;

import net.fabricmc.fabric.api.datagen.v1.DataGeneratorEntrypoint;
import net.fabricmc.fabric.api.datagen.v1.FabricDataGenerator;

/**
 * Точка входа DataGen (gradle runDatagen).
 * Провайдеров данных у мода пока нет (модели предметов лежат вручную в resources),
 * поэтому генератор пустой — task создаётся и отрабатывает без ошибок.
 */
public final class DataGenerators implements DataGeneratorEntrypoint {
    @Override
    public void onInitializeDataGenerator(FabricDataGenerator generator) {
        // место для будущих провайдеров (рецепты, теги, лут и т.п.)
    }
}
