package ru.sovietcraft;

import ru.sovietcraft.city.CityFlats;
import ru.sovietcraft.core.MoneyJournal;
import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.SovietWorld;
import ru.sovietcraft.player.Money;
import ru.sovietcraft.player.PlayerProfile;
import ru.sovietcraft.player.Wallet;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Очередь на жилплощадь: постановка, порядок подачи и выдача освободившихся квартир. */
public final class HousingQueue {
    private HousingQueue() { }

    static void enqueue(ServerPlayer p) {
        UUID id = p.getUUID();
        if (Housing.state(id).isQueuedForHousing()) {
            Chat.say(p, "Вы уже стоите в очереди на квартиру (место " + queuePosition(id) + ").", ChatFormatting.YELLOW);
            return;
        }
        if (Housing.registered(p)) return;
        Housing.state(id).enqueueForHousing(nextQueueOrder());
        Housing.state(id).markOrderAssigned();   // чтобы assignIfNeeded не дёргал очередь каждый тик
        Chat.say(p, "Свободного жилья нет. Вы поставлены на очередь на квартиру (место "
            + queuePosition(id) + "). Ордер придёт, как только освободится жилплощадь.", ChatFormatting.YELLOW);
    }
    static long nextQueueOrder() {
        long next = 0;
        for (var profile : SovietWorld.active().profiles()) {
            var housing = profile.housing();
            if (housing.isQueuedForHousing()) next = Math.max(next, housing.queueOrder() + 1);
        }
        return next;
    }
    static List<UUID> queuedIds() {
        List<PlayerProfile> queued = new ArrayList<>();
        for (var profile : SovietWorld.active().profiles())
            if (profile.housing().isQueuedForHousing()) queued.add(profile);
        queued.sort(java.util.Comparator.comparingLong(profile -> profile.housing().queueOrder()));
        List<UUID> ids = new ArrayList<>(queued.size());
        for (var profile : queued) ids.add(profile.id());
        return ids;
    }
    static int queuePosition(UUID id) {
        if (!Housing.state(id).isQueuedForHousing()) return -1;
        int position = 1;
        for (UUID queued : queuedIds()) {
            if (queued.equals(id)) return position;
            position++;
        }
        return -1;
    }
    public static void onNewDay(MinecraftServer server, long day) {
        List<UUID> queue = queuedIds();
        if (queue.isEmpty()) return;
        for (UUID id : queue) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null) continue;   // офлайн — ждёт
            if (Housing.registered(p)) { Housing.state(id).clearHousingQueue(); continue; }

            CityFlats.Apartment best = null;
            for (CityFlats.Apartment a : SovietWorld.active().cityFlats().apartments()) {
                Housing.Flat f = Housing.registry().flat(Housing.APT_ID_BASE + a.index());
                int n = f == null ? 0 : f.size();
                if (n == 0) { best = a; break; }
                if (best == null && n < a.capacity()) best = a;
            }
            if (best == null) break;   // жилья всё ещё нет — ждём следующего дня
            if (!registerApartment(p, best, true)) continue;
            Housing.state(id).clearHousingQueue();
            Housing.state(id).markOrderAssigned();
            Medals.inc(p, "queue");
            Mail.sendTo(p, "ЖЭК", "Ордер", "Подошла очередь. Квартира: " + best.label() + ".");
            Radio.sayTo(p, "queue-" + id + "-" + day, "Подошла ваша очередь на жилплощадь.");
            ServerLevel ow = server.overworld();
            BlockPos s = best.spawn();
            p.teleportTo(ow, s.getX() + 0.5, s.getY(), s.getZ() + 0.5, 0f, 0f);
            Chat.say(p, "Подошла ваша очередь! Выдан ордер: " + best.label() + ". Добро пожаловать домой.", ChatFormatting.GOLD);
        }
    }
    static boolean registerApartment(ServerPlayer p, CityFlats.Apartment apt, boolean free) {
        int fid = Housing.APT_ID_BASE + apt.index();
        Housing.Flat f = Housing.registry().flat(fid);
        if (f != null && f.size() >= f.capacity) {
            Chat.say(p, "Жилплощадь исчерпана: в этой квартире уже " + f.capacity + " жильца.", ChatFormatting.RED);
            return false;
        }
        if (!free && !Wallet.take(p, ModItems.RUBLE, Housing.REG_FEE)) {
            Chat.say(p, "Госпошлина за прописку: " + Housing.REG_FEE + " р.", ChatFormatting.RED);
            return false;
        }
        if (!free) MoneyJournal.add(p, "Прописка", Money.of(-Housing.REG_FEE));
        boolean joined = f != null && !f.isEmpty();
        if (f == null) {
            f = new Housing.Flat(fid, apt.bed(), apt.capacity(), apt.label());
            Housing.registry().put(f);
        }
        f.join(p.getUUID());
        Housing.state(p.getUUID()).registerIn(fid);
        Housing.state(p.getUUID()).clearHousingQueue();
        Housing.state(p.getUUID()).setName(p.getGameProfile().getName());
        BlockPos s = apt.spawn();
        p.setRespawnPosition(Level.OVERWORLD, s, 0f, true, false);

        if (joined) {
            Chat.say(p, "Вы прописаны в коммуналке: " + apt.label() + " (жильцов: " + f.size()
                + "). Квартплата " + Housing.RENT_COMMUNAL + " р., но соседи следят друг за другом. "
                + "Донос на соседа: присесть и кликнуть по нему листом бумаги.", ChatFormatting.GREEN);
        } else if (!free) {
            Chat.say(p, "Вы прописаны: " + apt.label() + ". Квартплата " + Housing.RENT_SOLO + " р./сутки.", ChatFormatting.GREEN);
        }
        return true;
    }
}
