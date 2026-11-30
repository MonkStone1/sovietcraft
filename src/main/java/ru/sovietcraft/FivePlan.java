package ru.sovietcraft;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** «Пятилетка» = 5 игровых суток. Каждому — план, за невыполнение — тунеядство. */
public final class FivePlan {
    public enum Resource {
        COAL("угля", 40), IRON("железной руды", 24), GRAIN("спелой пшеницы", 64),
        DIAMOND("алмазов", 6), REDSTONE("редстоуна", 32), LAPIS("лазурита", 32),
        GOODS("изделий", 10);
        public final String genitive;
        public final int perPlayer;
        Resource(String g, int n) { genitive = g; perPlayer = n; }
    }

    public static final int PERIOD_DAYS = 5;
    private static Resource current = null;
    private static Production.Good targetGood = null;
    private static long startDay = -1;
    private static int planNo = 0;
    private static final Map<UUID, Integer> PROGRESS = new HashMap<>();

    public static void onNewDay(MinecraftServer server, long day) {
        if (startDay < 0) { startPlan(server, day); return; }
        if (day - startDay >= PERIOD_DAYS) {
            settle(server);
            startPlan(server, day);
        }
    }

    private static void startPlan(MinecraftServer server, long day) {
        Resource[] all = Resource.values();
        current = all[server.overworld().random.nextInt(all.length)];
        targetGood = current == Resource.GOODS
            ? Production.Good.random(server.overworld().random) : null;
        startDay = day;
        planNo++;
        PROGRESS.clear();
        server.getPlayerList().broadcastSystemMessage(Component.literal(
            "Новая пятилетка! Партия и правительство ставят задачу: сдать " + targetText()
            + " с каждого трудящегося за " + PERIOD_DAYS
            + " суток. Подробности: /ussr").withStyle(ChatFormatting.RED), false);
        Radio.say(server, "plan" + planNo, "Партия ставит задачу: сдать " + targetText() + " за " + PERIOD_DAYS + " суток.");
    }

    private static void settle(MinecraftServer server) {
        if (current == null) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (Party.exempt(p)) continue;
            int done = PROGRESS.getOrDefault(p.getUUID(), 0);
            int need = current.perPlayer;
            int pct = done * 100 / need;
            Mail.sendTo(p, "Планирование", "Сводка", "План пятилетки выполнен на " + pct + "%."
                + (done >= need ? " Вам положена премия." : " Премии нет."));

            if (done >= need * 2) {
                Party.say(p, "Стахановец! План выполнен на " + pct + "%. Награда: медаль, выездная виза, усиленный паёк и премия 50 р.", ChatFormatting.GREEN);
                Party.give(p, new ItemStack(ModItems.MEDAL));
                Party.give(p, new ItemStack(ModItems.VISA));
                Party.give(p, new ItemStack(ModItems.TALON, 12));
                Party.give(p, new ItemStack(ModItems.TALON_GOODS, 8));
                Currency.give(p, 50);
                Ledger.add(p, "Премия 200%", 50);
                Medals.inc(p, "plan200");
                Medals.inc(p, "plans");
                Party.add(p, 25);
            } else if (done >= need) {
                Party.say(p, "План выполнен (" + pct + "%). Вам вручены медаль, дополнительные талоны и премия 20 р.", ChatFormatting.GREEN);
                Party.give(p, new ItemStack(ModItems.MEDAL));
                Party.give(p, new ItemStack(ModItems.TALON, 8));
                Party.give(p, new ItemStack(ModItems.TALON_GOODS, 4));
                Currency.give(p, 20);
                Ledger.add(p, "Премия за план", 20);
                Medals.inc(p, "plans");
                Party.add(p, 15);
            } else if (done >= need / 2) {
                Party.say(p, "План недовыполнен (" + pct + "%). Объявлен выговор с занесением.", ChatFormatting.YELLOW);
                Party.add(p, -5);
            } else {
                Party.say(p, "Тунеядство! План выполнен на " + pct + "%. Общественное порицание и принудительные работы.", ChatFormatting.RED);
                p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 20 * 180, 0));
                p.addEffect(new MobEffectInstance(MobEffects.HUNGER, 20 * 60, 0));
                Party.add(p, -15);
            }
        }
        Brigade.settle(server, current.perPlayer);
    }

    public static void onBreak(Level level, Player player, BlockPos pos, BlockState state, BlockEntity be) {
        if (current == null || !(player instanceof ServerPlayer sp) || Party.exempt(sp)) return;

        boolean counts = switch (current) {
            case COAL -> state.is(Blocks.COAL_ORE) || state.is(Blocks.DEEPSLATE_COAL_ORE);
            case IRON -> state.is(Blocks.IRON_ORE) || state.is(Blocks.DEEPSLATE_IRON_ORE);
            case GRAIN -> state.is(Blocks.WHEAT) && state.getBlock() instanceof CropBlock c && c.isMaxAge(state);
            case DIAMOND -> state.is(Blocks.DIAMOND_ORE) || state.is(Blocks.DEEPSLATE_DIAMOND_ORE);
            case REDSTONE -> state.is(Blocks.REDSTONE_ORE) || state.is(Blocks.DEEPSLATE_REDSTONE_ORE);
            case LAPIS -> state.is(Blocks.LAPIS_ORE) || state.is(Blocks.DEEPSLATE_LAPIS_ORE);
            case GOODS -> false;   // изделия считает приёмка в цехе (Production)
        };
        if (!counts) return;

        int now = PROGRESS.merge(sp.getUUID(), Jobs.multiplier(sp, current), Integer::sum);
        Party.bar(sp, "Пятилетка: " + now + " / " + current.perPlayer + " ед. " + current.genitive);
    }

    /** Приёмка изделий в цехе и другие внешние начисления. */
    public static void addProgress(ServerPlayer sp, int n) {
        if (current == null || n <= 0 || Party.exempt(sp)) return;
        int now = PROGRESS.merge(sp.getUUID(), n, Integer::sum);
        Party.bar(sp, "Пятилетка: " + now + " / " + current.perPlayer + " ед. " + current.genitive);
    }

    public static String status(MinecraftServer server, ServerPlayer p) {
        long day = server.overworld().getDayTime() / 24000L;
        int rating = Party.get(p.getUUID());
        StringBuilder sb = new StringBuilder();
        if (current == null) {
            sb.append("Пятилетка ещё не объявлена.\n");
        } else {
            sb.append("Задача пятилетки: ").append(current.perPlayer).append(" ед. ").append(current.genitive)
              .append(current == Resource.GOODS && targetGood != null ? " (" + targetGood.genitive + ")" : "")
              .append(". Выполнено: ").append(PROGRESS.getOrDefault(p.getUUID(), 0))
              .append(". Суток до отчёта: ").append(Math.max(0, PERIOD_DAYS - (day - startDay))).append("\n");
        }
        sb.append("Партийный рейтинг: ").append(rating).append(" — ").append(Party.rank(rating)).append("\n");
        sb.append("Талонов на руках: ").append(Party.count(p, ModItems.TALON)).append("\n");
        sb.append("Рублей на руках: ").append(Party.count(p, ModItems.RUBLE)).append("\n");
        sb.append("Сегодняшний дефицит: ").append(Economy.deficitItem().getDescription().getString()).append("\n");
        sb.append(Housing.describe(p)).append("\n");
        sb.append(Subbotnik.status(p.getUUID(), day));
        return sb.toString();
    }

    static void save(Persistence.Data d) {
        d.planResource = current == null ? null : current.name();
        d.planGood = targetGood == null ? null : targetGood.name();
        d.planStart = startDay;
        d.planNo = planNo;
        PROGRESS.forEach((k, v) -> d.planProgress.put(k.toString(), v));
    }

    static void load(Persistence.Data d) {
        current = null;
        if (d.planResource != null) {
            try {
                current = Resource.valueOf(d.planResource);
            } catch (IllegalArgumentException ignored) { }
        }
        startDay = current == null ? -1 : d.planStart;
        targetGood = null;
        if (d.planGood != null) {
            try { targetGood = Production.Good.valueOf(d.planGood); } catch (IllegalArgumentException ignored) { }
        }
        if (current == Resource.GOODS && targetGood == null) targetGood = Production.Good.IRON_PICKAXE;
        planNo = d.planNo;
        PROGRESS.clear();
        d.planProgress.forEach((k, v) -> PROGRESS.put(UUID.fromString(k), v));
    }


    public static int planNumber() { return planNo; }
    public static int targetAmount() { return current == null ? 0 : current.perPlayer; }
    public static String targetText() {
        if (current == null) return null;
        if (current == Resource.GOODS && targetGood != null) return current.perPlayer + " ед. " + targetGood.genitive;
        return current.perPlayer + " ед. " + current.genitive;
    }
    public static Production.Good targetGood() { return targetGood; }
    public static int progressOf(UUID id) { return PROGRESS.getOrDefault(id, 0); }
    public static long daysLeft(MinecraftServer server) {
        if (current == null) return 0;
        long day = server.overworld().getDayTime() / 24000L;
        return Math.max(0, PERIOD_DAYS - (day - startDay));
    }
}
