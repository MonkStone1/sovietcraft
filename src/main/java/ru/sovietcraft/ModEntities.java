package ru.sovietcraft;

import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.level.Level;

/**
 * Регистрация служебных мобов мода. По решению проекта новые NPC — полноценные мобы, а не жители,
 * и по умолчанию они <b>статичны</b>: без ИИ, бессмертны, не пропадают, не толкаются.
 * Старый {@code Npcs} на жителях остаётся для школы, университета, отдела кадров, цеха и вокзала.
 */
public final class ModEntities {
    /** Инспектор (пограничник, ЖЭК и т. п.) — заготовка статичного моба. */
    public static final EntityType<SovietNpc> INSPECTOR = register("inspector");
    /** Буфетчица в столовой. */
    public static final EntityType<SovietNpc> CANTEEN_WORKER = register("canteen_worker");
    /** Вахтёр у входа в школу. */
    public static final EntityType<SovietNpc> WATCHMAN = register("watchman");
    /** Невидимая сидушка для лавочки. */
    public static final EntityType<Seat> SEAT = registerSeat();

    private ModEntities() { }

    private static EntityType<Seat> registerSeat() {
        EntityType<Seat> type = EntityType.Builder.<Seat>of(Seat::new, MobCategory.MISC)
            .sized(0.2f, 0.2f)
            .clientTrackingRange(10)
            .updateInterval(20)
            .build("seat");
        return Registry.register(BuiltInRegistries.ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath(SovietCraft.MOD_ID, "seat"), type);
    }

    private static EntityType<SovietNpc> register(String name) {
        EntityType<SovietNpc> type = EntityType.Builder.<SovietNpc>of(SovietNpc::new, MobCategory.MISC)
            .sized(0.6f, 1.95f)
            .clientTrackingRange(8)
            .build(name);
        return Registry.register(BuiltInRegistries.ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath(SovietCraft.MOD_ID, name), type);
    }

    /** Регистрация атрибутов (обязательна для Mob, иначе спавн упадёт). */
    public static void registerAttributes() {
        FabricDefaultAttributeRegistry.register(INSPECTOR, SovietNpc.createAttributes());
        FabricDefaultAttributeRegistry.register(CANTEEN_WORKER, SovietNpc.createAttributes());
        FabricDefaultAttributeRegistry.register(WATCHMAN, SovietNpc.createAttributes());
    }

    /** Служебный моб: бессмертный, без ИИ и гравитации, всегда «персистится». */
    public static final class SovietNpc extends Mob {
        public SovietNpc(EntityType<? extends Mob> type, Level level) {
            super(type, level);
            setNoAi(true);
            setInvulnerable(true);
            setPersistenceRequired();
            setNoGravity(true);
        }

        public static AttributeSupplier.Builder createAttributes() {
            return Mob.createMobAttributes();
        }

        @Override
        public boolean isPushable() { return false; }
    }
}
