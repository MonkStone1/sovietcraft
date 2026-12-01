package ru.sovietcraft;

import ru.sovietcraft.city.City;

import ru.sovietcraft.core.SovietWorld;

import ru.sovietcraft.core.PlayerAccess;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;

import java.util.List;

/**
 * «Доска почёта» и «Крокодил» на площади: лучший и худший по партийному рейтингу среди тех, кто в Союзе
 * не меньше суток. Чисто косметика — никаких бонусов и штрафов (иначе альты и гриф).
 */
public final class Board {
    public static final String TOP = "sovietcraft_board_top", TOP_HEAD = "sovietcraft_board_top_head";
    public static final String BOTTOM = "sovietcraft_board_bottom", BOTTOM_HEAD = "sovietcraft_board_bottom_head";
    private static final int PERIOD_TICKS = 20 * 60;

    private Board() { }

    /** Центры стендов в локальных координатах города. */
    private static final double TOP_X = -4.0, BOTTOM_X = 5.0, STAND_Z = 6.5;

    private static ArmorStand find(ServerLevel ow, String tag) {
        List<? extends ArmorStand> l = ow.getEntities(EntityType.ARMOR_STAND, a -> a.getTags().contains(tag));
        for (int i = 1; i < l.size(); i++) l.get(i).discard();   // дубликаты
        return l.isEmpty() ? null : l.get(0);
    }

    private static void ensure(ServerLevel ow, String tag, double lx, double ly, boolean head) {
        if (find(ow, tag) != null) return;
        ArmorStand st = EntityType.ARMOR_STAND.create(ow);
        if (st == null) return;
        net.minecraft.core.BlockPos o = City.local(0, 0, 0);
        st.moveTo(o.getX() + lx, o.getY() + ly, o.getZ() + STAND_Z, 0f, 0f);
        st.setInvisible(true);
        st.setNoGravity(true);
        st.setInvulnerable(true);
        st.addTag(tag);
        if (!head) st.setCustomNameVisible(true);
        ow.addFreshEntity(st);
    }

    /** Создать недостающие подставки (идемпотентно). */
    public static void init(ServerLevel ow) {
        if (!City.isDone()) return;
        ensure(ow, TOP, TOP_X, 3.0, false);
        ensure(ow, TOP_HEAD, TOP_X, 3.0, true);
        ensure(ow, BOTTOM, BOTTOM_X, 3.0, false);
        ensure(ow, BOTTOM_HEAD, BOTTOM_X, 3.0, true);
        update(ow.getServer());
    }

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % PERIOD_TICKS != 0 || !City.isDone()) return;
        ServerLevel ow = server.overworld();
        net.minecraft.core.BlockPos plaza = City.plazaSpawn();
        boolean near = false;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.level() == ow && p.distanceToSqr(plaza.getX(), plaza.getY(), plaza.getZ()) < 96 * 96) { near = true; break; }
        }
        if (!near) return;   // рядом никого — сущности могут быть не загружены
        init(ow);
    }

    private static void setHead(ArmorStand st, ServerPlayer p) {
        if (st == null) return;
        if (p == null) { st.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY); return; }
        ItemStack head = new ItemStack(Items.PLAYER_HEAD);
        head.set(DataComponents.PROFILE, new ResolvableProfile(p.getGameProfile()));
        st.setItemSlot(EquipmentSlot.HEAD, head);
    }

    static void update(MinecraftServer server) {
        ServerLevel ow = server.overworld();
        ServerPlayer top = null, bottom = null;
        int count = 0;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (PlayerAccess.exempt(p) || HousingDaily.daysInUnion(p) < 1) continue;   // новички и альты не считаются
            count++;
            int r = SovietWorld.active().profile(p.getUUID()).rating().value();
            if (top == null || r > SovietWorld.active().profile(top.getUUID()).rating().value()) top = p;
            if (bottom == null || r < SovietWorld.active().profile(bottom.getUUID()).rating().value()) bottom = p;
        }
        ArmorStand topName = find(ow, TOP), bottomName = find(ow, BOTTOM);
        if (count < 2) {
            if (topName != null) topName.setCustomName(Component.literal("Доска пуста. Трудитесь!").withStyle(ChatFormatting.GOLD));
            if (bottomName != null) bottomName.setCustomName(Component.literal("«Крокодил»: пока некого прорабатывать").withStyle(ChatFormatting.GRAY));
            setHead(find(ow, TOP_HEAD), null);
            setHead(find(ow, BOTTOM_HEAD), null);
            return;
        }
        if (topName != null) topName.setCustomName(Component.literal("Лучший ударник: " + top.getGameProfile().getName()
            + " — " + SovietWorld.active().profile(top.getUUID()).rating().value()).withStyle(ChatFormatting.GOLD));
        setHead(find(ow, TOP_HEAD), top);
        boolean shame = SovietWorld.active().profile(bottom.getUUID()).rating().value() < 0 && bottom != top;
        if (bottomName != null) {
            bottomName.setCustomName(shame
                ? Component.literal("Позор городка: " + bottom.getGameProfile().getName() + " — " + SovietWorld.active().profile(bottom.getUUID()).rating().value())
                    .withStyle(ChatFormatting.RED)
                : Component.literal("«Крокодил»: все молодцы, прорабатывать некого").withStyle(ChatFormatting.GRAY));
        }
        setHead(find(ow, BOTTOM_HEAD), shame ? bottom : null);
    }
}
