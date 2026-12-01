package ru.sovietcraft;

import ru.sovietcraft.core.MoneyJournal;
import ru.sovietcraft.persistence.WorldState;

import ru.sovietcraft.economy.Currency;

import ru.sovietcraft.core.SovietWorld;

import ru.sovietcraft.player.Money;

import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.PlayerAccess;
import ru.sovietcraft.player.Wallet;

import ru.sovietcraft.core.GameClock;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import org.jetbrains.annotations.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.core.BlockPos;

import java.util.*;

/** Обыски КГБ: валюта, заграничные вещи, штрафы, падение рейтинга и ссылка. Эндер-сундук тоже обыскивается. */
public final class Kgb {
    public static final int EMERALD_TOLERANCE = 3;   // «для личных нужд»
    public static final int WARNING_TICKS = 100;

    /** Состояние системы в этом мире: раньше жило в статических картах. */
    private static final class State {
        private final Map<UUID, Long> pending = new HashMap<>();
        private final Set<UUID> announced = new HashSet<>();
        private final Set<UUID> radioWarned = new HashSet<>();
        private final Map<UUID, UUID> denouncer = new HashMap<>();
        private final Map<UUID, Long> donosCooldown = new HashMap<>();
    }

    private static State state() {
        return SovietWorld.active().registry(State.class, State::new);
    }

    public static boolean isForeignItem(ItemStack s) {
        return s.is(Items.EMERALD_BLOCK) || s.is(Items.ENCHANTED_GOLDEN_APPLE)
            || s.is(ModItems.JEANS) || s.is(ItemTags.CREEPER_DROP_MUSIC_DISCS);
    }

    public static void schedule(MinecraftServer server, ServerPlayer p, int delay) {
        state().pending.putIfAbsent(p.getUUID(), server.getTickCount() + (long) delay);
    }

    /** Кто-то видел сделку с фарцовщиком. */
    public static void tip(MinecraftServer server, ServerPlayer p) {
        if (p.getRandom().nextFloat() < 0.4f) schedule(server, p, 600 + p.getRandom().nextInt(600));
    }

    public static void tick(MinecraftServer server) {
        if (!new GameClock().every(server, 20)) return;
        long now = server.getTickCount();
        ServerLevel ow = server.overworld();

        for (ServerPlayer p : new ArrayList<>(server.getPlayerList().getPlayers())) {
            UUID id = p.getUUID();
            if (PlayerAccess.exempt(p) || p.level().dimension() != Level.OVERWORLD) {
                state().pending.remove(id); state().announced.remove(id);
                state().denouncer.remove(id); state().radioWarned.remove(id);
                continue;
            }
            Long due = state().pending.get(id);
            if (due == null) {
                int odds = Housing.isCommunal(p) ? 1500 : 3000; // в коммуналке стучат чаще
                if (ow.random.nextInt(odds) == 0) schedule(server, p, WARNING_TICKS);
                continue;
            }
            if (due - now <= 600 && due - now > WARNING_TICKS && state().radioWarned.add(id)) {
                Radio.sayTo(p, "kgb-" + now, "В районе замечен наряд. Соблюдайте спокойствие.");   // только у включённого радио
            }
            if (due - now <= WARNING_TICKS && state().announced.add(id)) {
                Chat.say(p, "Откройте, КГБ! Всем оставаться на местах. Проверка документов и вещей.", ChatFormatting.DARK_RED);
                p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, WARNING_TICKS + 20, 4));
            }
            if (now >= due) {
                state().pending.remove(id);
                state().announced.remove(id);
                state().radioWarned.remove(id);
                search(server, p);
            }
        }
    }

    private static void search(MinecraftServer server, ServerPlayer p) {
        UUID id = p.getUUID();
        UUID snitchId = state().denouncer.remove(id);
        ServerPlayer snitch = snitchId == null ? null : server.getPlayerList().getPlayer(snitchId);

        Inventory inv = p.getInventory();
        int emeralds = Wallet.count(p, Items.EMERALD);
        boolean illegalCurrency = emeralds > EMERALD_TOLERANCE;
        int seized = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.isEmpty()) continue;
            if ((illegalCurrency && s.is(Items.EMERALD)) || isForeignItem(s)) {
                seized += s.getCount();
                inv.setItem(i, ItemStack.EMPTY);
            }
        }

        // Эндер-сундук больше не «чистая» лазейка: тоже подлежит досмотру.
        net.minecraft.world.Container ender = p.getEnderChestInventory();
        int enderEmeralds = 0;
        for (int i = 0; i < ender.getContainerSize(); i++) {
            ItemStack s = ender.getItem(i);
            if (s.is(Items.EMERALD)) enderEmeralds += s.getCount();
        }
        boolean enderIllegal = emeralds + enderEmeralds > EMERALD_TOLERANCE;
        for (int i = 0; i < ender.getContainerSize(); i++) {
            ItemStack s = ender.getItem(i);
            if (s.isEmpty()) continue;
            if ((enderIllegal && s.is(Items.EMERALD)) || isForeignItem(s)) {
                seized += s.getCount();
                ender.setItem(i, ItemStack.EMPTY);
            }
        }

        if (seized == 0) {
            Chat.say(p, "Проверка завершена. Нарушений не выявлено. Спасибо за сознательность!", ChatFormatting.GREEN);
            Medals.inc(p, "clean");
            SovietWorld.active().profile(p.getUUID()).changeRating(3);
            if (snitch != null) {
                Mail.sendTo(snitch, "КГБ", "Предупреждение", "Вы привлечены за клевету. Рейтинг −10.");
                SovietWorld.active().profile(snitch.getUUID()).changeRating(-10);
                Chat.say(snitch, "Ваш донос не подтвердился. Привлечены за клевету: рейтинг −10.", ChatFormatting.RED);
            }
            return;
        }

        int fine = Math.min(200, 20 + 2 * seized);
        int paid = Math.min(fine, Currency.balance(p));
        Wallet.take(p, ModItems.RUBLE, paid);
        if (paid > 0) MoneyJournal.add(p, "Штраф КГБ", Money.of(-paid));
        int unpaid = fine - paid;
        int drop = Math.min(40, 15 + seized) + unpaid / 5;
        SovietWorld.active().profile(p.getUUID()).changeRating(-drop);
        int offenses = SovietWorld.active().profile(id).kgb().recordOffense();

        Chat.say(p, "Обнаружены валюта и заграничные вещи (" + seized + " шт.). Всё изъято. Штраф "
            + fine + " р. (внесено " + paid + "). Рейтинг −" + drop + ".", ChatFormatting.DARK_RED);

        Mail.sendTo(p, "КГБ", "Уведомление", "Штраф " + fine + " р. Рейтинг −" + drop + ".");
        if (snitch != null) {
            Mail.sendTo(snitch, "КГБ", "Благодарность", "Ваш сигнал подтвердился. Рейтинг +10.");
            SovietWorld.active().profile(snitch.getUUID()).changeRating(10);
            Chat.say(snitch, "Ваш сигнал подтвердился. Объявлена благодарность. Рейтинг +10.", ChatFormatting.GREEN);
            Medals.inc(snitch, "snitch");
        }

        if (offenses >= 2 || SovietWorld.active().profile(id).rating().value() <= -40 || seized >= 16) exile(server, p);
    }

    private static void exile(MinecraftServer server, ServerPlayer p) {
        ServerLevel ow = server.overworld();
        BlockPos spawn = ow.getSharedSpawnPos();
        double angle = ow.random.nextDouble() * Math.PI * 2;
        double dist = 2400 + ow.random.nextInt(300);
        int x = spawn.getX() + (int) (Math.cos(angle) * dist);
        int z = spawn.getZ() + (int) (Math.sin(angle) * dist);
        int y = ow.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);

        Housing.unregister(p);
        Medals.inc(p, "exiles");
        SovietWorld.active().profile(p.getUUID()).kgb().resetOffenses();
        p.teleportTo(ow, x + 0.5, y + 1, z + 0.5, p.getYRot(), p.getXRot());
        p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 20 * 180, 0));
        p.addEffect(new MobEffectInstance(MobEffects.HUNGER, 20 * 60, 0));
        Chat.say(p, "ССЫЛКА! Вас выслали в отдалённый район (" + x + ", " + z + "). Прописка аннулирована. Добирайтесь сами.", ChatFormatting.DARK_RED);
    }

    public static void save(WorldState d) {
        d.kgb().offenses().clear();
        for (var profile : SovietWorld.active().profiles()) {
            var state = profile.kgb();
            if (state.hasOffenseRecord()) d.kgb().offenses().put(profile.id().toString(), state.offenses());
        }
    }

    public static void load(WorldState d) {
        state().pending.clear();
        state().announced.clear();
        state().denouncer.clear();
        state().donosCooldown.clear();
        state().radioWarned.clear();
        for (var profile : SovietWorld.active().profiles()) profile.kgb().reset();
        d.kgb().offenses().forEach((id, count) ->
            SovietWorld.active().profile(UUID.fromString(id)).kgb().restoreOffenses(count));
    }


    /** Присесть + ПКМ по соседу с листом бумаги в руке — донос. Бумага расходуется. */
    public static InteractionResult onUseEntity(Player player, Level level, InteractionHand hand,
                                                Entity entity, @Nullable EntityHitResult hit) {
        if (level.isClientSide || !(entity instanceof ServerPlayer target) || !(player instanceof ServerPlayer me))
            return InteractionResult.PASS;
        ItemStack paper = me.getItemInHand(hand);
        if (!me.isShiftKeyDown() || !paper.is(Items.PAPER) || PlayerAccess.exempt(me)) return InteractionResult.PASS;

        MinecraftServer server = me.getServer();
        long now = server.getTickCount();

        if (target == me) { Chat.say(me, "На себя доносить не принято.", ChatFormatting.RED); return InteractionResult.SUCCESS; }
        if (!Housing.sameFlat(me, target)) {
            Chat.say(me, "Доносить можно только на соседей по квартире.", ChatFormatting.RED);
            return InteractionResult.SUCCESS;
        }
        if (PlayerAccess.exempt(target)) { Chat.say(me, "Этот гражданин вне подозрений.", ChatFormatting.RED); return InteractionResult.SUCCESS; }
        Long cd = state().donosCooldown.get(me.getUUID());
        if (cd != null && now < cd) {
            Chat.say(me, "Вы недавно уже писали. Не будьте столь навязчивы.", ChatFormatting.RED);
            return InteractionResult.SUCCESS;
        }

        paper.shrink(1);
        state().donosCooldown.put(me.getUUID(), now + 6000);
        state().denouncer.put(target.getUUID(), me.getUUID());
        schedule(server, target, 200);
        Chat.say(me, "Донос написан и отправлен. Подтвердится — поощрим. Не подтвердится — ответите за клевету.", ChatFormatting.YELLOW);
        return InteractionResult.SUCCESS;
    }

}
