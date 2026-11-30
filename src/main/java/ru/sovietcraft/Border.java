package ru.sovietcraft;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** «Железный занавес»: дальше радиуса от спавна — только с выездной визой. */
public final class Border {
    public static final double RADIUS = 3000;
    public static final double WARN_BAND = 150;
    public static final int PASS_TICKS = 20 * 60 * 20;   // виза на 20 минут — хватает, чтобы вернуться
    private static final int END_WARNING = 100;

    private static final Map<UUID, Long> PASS_UNTIL = new HashMap<>();
    private static final Map<UUID, Long> END_PENDING = new HashMap<>();

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 40 != 0) return;
        ServerLevel ow = server.overworld();
        BlockPos spawn = ow.getSharedSpawnPos();
        long now = server.getTickCount();

        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (Party.exempt(p)) continue;
            UUID id = p.getUUID();

            // Край = загранпоездка: отдельная виза + таможня (задержание без визы).
            if (p.level().dimension() == Level.END) {
                tickEnd(server, p, ow, spawn, now);
                continue;
            }
            END_PENDING.remove(id);
            if (p.level() != ow) continue;

            double dx = p.getX() - spawn.getX();
            double dz = p.getZ() - spawn.getZ();
            double d = Math.sqrt(dx * dx + dz * dz);

            if (d < RADIUS - WARN_BAND) continue;
            if (d < RADIUS) {
                Party.bar(p, "Госграница в " + (int) (RADIUS - d) + " блоках. Выезд — только по визе.");
                continue;
            }
            Long until = PASS_UNTIL.get(id);
            if (until != null && now < until) continue;

            if (Party.take(p, ModItems.VISA, 1)) {
                PASS_UNTIL.put(id, now + PASS_TICKS);
                Medals.inc(p, "crossings");
                Party.say(p, "Виза проверена. У вас 20 минут на загранпоездку. Не вздумайте остаться!", ChatFormatting.GREEN);
            } else {
                p.hurt(p.damageSources().generic(), 2.0f);
                Party.bar(p, "Стой, кто идёт! Пограничная зона. Вернитесь назад или предъявите визу.");
            }
        }
    }

    /** Край оформлен как загранпоездка: без действующей визы — задержание и депортация. */
    private static void tickEnd(MinecraftServer server, ServerPlayer p, ServerLevel ow, BlockPos spawn, long now) {
        UUID id = p.getUUID();
        Long until = PASS_UNTIL.get(id);
        if (until != null && now < until) { END_PENDING.remove(id); return; }

        Long due = END_PENDING.get(id);
        if (due == null) {
            if (Party.take(p, ModItems.VISA, 1)) {
                PASS_UNTIL.put(id, now + PASS_TICKS);
                Medals.inc(p, "crossings");
                Party.say(p, "Загранпоездка в Край: виза проверена, таможня пройдена. У вас 20 минут.", ChatFormatting.GREEN);
                return;
            }
            END_PENDING.put(id, now + END_WARNING);
            Party.say(p, "Пограничник: предъявите визу на загранпоездку в Край, иначе будете задержаны!", ChatFormatting.DARK_RED);
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, END_WARNING + 20, 3));
            return;
        }
        if (now >= due) {
            END_PENDING.remove(id);
            int paid = Math.min(20, Currency.balance(p));
            Party.take(p, ModItems.RUBLE, paid);
            if (paid > 0) Ledger.add(p, "Штраф таможни", -paid);
            Party.add(p, -10);
            p.teleportTo(ow, spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, 0f, 0f);
            Party.say(p, "ЗАДЕРЖАНИЕ на таможне! Депортация в Союз. Штраф " + paid + " р., рейтинг −10.", ChatFormatting.DARK_RED);
        }
    }

    static void reset() { PASS_UNTIL.clear(); END_PENDING.clear(); }

}
