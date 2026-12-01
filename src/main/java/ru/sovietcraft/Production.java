package ru.sovietcraft;

import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Цех: приёмка изделий для плана, качество (брак), ГОСТ и рацпредложения.
 * Изделия засчитываются только при сдаче в цехе, поэтому цех — обязательная точка маршрута.
 */
public final class Production {
    /** Изделие, которое принимает цех. */
    public enum Good {
        IRON_PICKAXE("железных кирок", Items.IRON_PICKAXE),
        BREAD("буханок хлеба", Items.BREAD),
        GLASS("стёкол", Items.GLASS),
        TORCH("факелов", Items.TORCH);

        public final String genitive;
        public final Item item;
        Good(String g, Item i) { genitive = g; item = i; }

        public static Good of(Item it) {
            for (Good g : values()) if (g.item == it) return g;
            return null;
        }

        public static Good random(RandomSource r) { return values()[r.nextInt(values().length)]; }
    }

    /** 5 % брака; сверх нормы ГОСТ брак вдвое чаще. */
    public static final int BRK_PERCENT = 5;
    public static final int GOST_NORM = 10;      // изделий в сутки сверх нормы — брак
    public static final int BATCH = 10;          // партия без брака — премия
    public static final int BATCH_PAY = 5;
    public static final int BRK_LIMIT = 3;       // три брака — выговор

    /** {сутки, принято сегодня, партия, брак} */
    private static final Map<UUID, int[]> STATS = new HashMap<>();
    private static final Map<UUID, Set<String>> PROPOSED = new HashMap<>();

    private Production() { }

    // ------------------------------------------------------------------ приёмка

    /** Сдать изделия в цехе. Возвращает false, если приёмка не состоялась. */
    public static boolean accept(ServerPlayer p, ItemStack stack) {
        if (FivePlan.targetAmount() <= 0 || FivePlan.targetGood() == null) {
            Party.say(p, "Сегодня пятилетка не на изделия. Приёмка закрыта.", ChatFormatting.YELLOW);
            return false;
        }
        Good target = FivePlan.targetGood();
        Good g = Good.of(stack.getItem());
        if (g == null || g != target) {
            Party.say(p, "Цех принимает только " + target.genitive + " (план пятилетки).", ChatFormatting.RED);
            return false;
        }
        long day = p.getServer().overworld().getDayTime() / 24000L;
        int[] st = STATS.computeIfAbsent(p.getUUID(), k -> new int[]{(int) day, 0, 0, 0});
        if (st[0] != day) { st[0] = (int) day; st[1] = 0; st[2] = 0; }

        int count = stack.getCount();
        stack.setCount(0);
        acceptCount(p, target, count);
        return true;
    }

    /** Сдать все подходящие изделия из инвентаря в счёт пятилетки через окно цеха. */
    public static void submitPlanGoods(ServerPlayer p) {
        if (!Npcs.near(p, Npcs.SHOP)) {
            Party.say(p, "Изделия принимают в цеху.", ChatFormatting.RED);
            return;
        }
        Good target = FivePlan.targetGood();
        if (FivePlan.targetAmount() <= 0 || target == null) {
            Party.say(p, "Сейчас пятилетка не на изделия.", ChatFormatting.YELLOW);
            open(p);
            return;
        }
        int total = Party.count(p, target.item);
        if (total <= 0) {
            Party.say(p, "У вас нет " + target.genitive + ".", ChatFormatting.RED);
            open(p);
            return;
        }
        Party.take(p, target.item, total);
        acceptCount(p, target, total);
        open(p);
    }

    private static void acceptCount(ServerPlayer p, Good target, int count) {
        long day = p.getServer().overworld().getDayTime() / 24000L;
        int[] st = STATS.computeIfAbsent(p.getUUID(), k -> new int[]{(int) day, 0, 0, 0});
        if (st[0] != day) { st[0] = (int) day; st[1] = 0; st[2] = 0; }

        int chance = st[1] >= GOST_NORM ? BRK_PERCENT * 2 : BRK_PERCENT;
        RandomSource rnd = p.getRandom();
        int accepted = 0, brak = 0;
        for (int i = 0; i < count; i++) {
            if (rnd.nextInt(100) < chance) brak++; else accepted++;
        }
        st[1] += accepted;
        st[2] += accepted;
        st[3] += brak;

        if (accepted > 0) {
            FivePlan.addProgress(p, accepted * Jobs.multiplier(p, FivePlan.Resource.GOODS));
        }
        Party.say(p, "Приёмка: сдано " + accepted + " из " + count + " ед. " + target.genitive
            + (brak > 0 ? "; брак — " + brak + " шт." : "; брак не обнаружен"), brak > 0 ? ChatFormatting.YELLOW : ChatFormatting.GREEN);

        if (st[2] >= BATCH) {
            st[2] = 0;
            Currency.give(p, BATCH_PAY);
            Ledger.add(p, "Премия за партию", BATCH_PAY);
            Party.add(p, 3);
            Party.say(p, "Партия без брака (" + BATCH + " ед.)! Премия " + BATCH_PAY + " р., рейтинг +3.",
                ChatFormatting.GOLD);
        }
        if (st[3] >= BRK_LIMIT) {
            st[3] = 0;
            Party.add(p, -5);
            Jobs.addReprimand(p, "брак в цехе (" + BRK_LIMIT + " шт.)");
            Party.say(p, "Брак в партии! Выговор, рейтинг −5. Соблюдайте ГОСТ.", ChatFormatting.RED);
        }
    }

    // ----------------------------------------------------------- рацпредложения

    public record Idea(String title, String desc, Item cost, int count, int pay, int rating) { }

    private static final List<Idea> IDEAS = List.of(
        new Idea("Печь из восьми булыжников", "Тепло и плавка без лишних затрат.", Items.COBBLESTONE, 8, 15, 3),
        new Idea("Верстак из четырёх досок", "Сложные рецепты — прямо в цехе.", Items.OAK_PLANKS, 4, 10, 2),
        new Idea("Факел из угля и палки", "Освещение для смены под землёй.", Items.COAL, 4, 8, 2),
        new Idea("Стекло из песка", "Окна для нового цеха.", Items.SAND, 8, 12, 3),
        new Idea("Кирпич из глины", "Кирпичная кладка без импорта.", Items.CLAY_BALL, 6, 12, 3));

    public static void open(ServerPlayer p) {
        Panel pan = new Panel("Цех и промтоварный магазин");
        Good target = FivePlan.targetGood();
        if (target == null) {
            pan.text("Приёмка изделий: сейчас план не на изделия (добыча руды/угля/пшеницы считается сразу).");
        } else {
            int done = FivePlan.progressOf(p.getUUID());
            int have = Party.count(p, target.item);
            pan.text("Приёмка в пятилетку: " + done + " / " + FivePlan.targetAmount() + " ед. " + target.genitive
                + " (брак " + BRK_PERCENT + " %, свыше " + GOST_NORM + " ед./сут. — вдвое больше).",
                "Партия без брака: " + BATCH + " ед. — премия " + BATCH_PAY + " р.");
            pan.button("Сдать в пятилетку: " + target.genitive + " (" + have + " шт.)", "prod_submit", "",
                have > 0, have > 0 ? null : "Возьмите в инвентарь: " + target.genitive + ".");
        }

        boolean foodDef = Economy.deficitFood();
        String defName = Economy.deficitItem().getDescription().getString();
        int defPrice = foodDef ? 3 : Economy.deficitPrice();
        int defBought = Economy.deficitBoughtToday(p.getUUID());
        int goodsTalons = Party.count(p, ModItems.TALON_GOODS);
        boolean underLimit = defBought < Economy.DEFICIT_LIMIT;
        boolean hasTalons = goodsTalons >= defPrice;
        String defHint = !underLimit
            ? "Лимит на сегодня исчерпан (" + Economy.DEFICIT_LIMIT + " в руки)."
            : !hasTalons
            ? "Нужно " + defPrice + " промтоварных талонов (дают за план, стаж и рацпредложения)."
            : null;
        pan.text("Дефицит дня: " + defName + " (" + defBought + "/" + Economy.DEFICIT_LIMIT + " в руки)."
            + (foodDef ? " Прод. дефицит тратит " + Economy.deficitPrice() + " прод. тал. при еде; за промталоны — уголь." : ""));
        pan.button(foodDef ? "Промтоварный: 4 угля · " + defPrice + " промтал."
                           : "Купить дефицит: " + defName + " · " + defPrice + " промтал.",
            "goods_buy", "", underLimit && hasTalons, defHint);

        pan.text("Сдача сырья за рубли: присесть + ПКМ по приёмщику с предметом в руке.",
            "Рацпредложения: сдайте материалы — получите премию и разряд.");
        for (Idea idea : IDEAS) {
            boolean done = proposed(p, idea.title());
            boolean has = Party.count(p, idea.cost()) >= idea.count();
            pan.button((done ? "Внедрено: " : "Предложить: ") + idea.title(), "idea", idea.title(),
                !done && has,
                done ? "Ваше рацпредложение уже внедрено."
                     : "Нужно: " + idea.count() + " × " + idea.cost().getDescription().getString()
                       + ". Награда: " + idea.pay() + " р., рейтинг +" + idea.rating() + ".");
        }
        pan.close();
        Ui.send(p, pan);
    }

    private static boolean proposed(ServerPlayer p, String title) {
        Set<String> s = PROPOSED.get(p.getUUID());
        return s != null && s.contains(title);
    }

    public static void propose(ServerPlayer p, String arg) {
        if (!Npcs.near(p, Npcs.SHOP)) {
            Party.say(p, "Рацпредложения принимает цех.", ChatFormatting.RED);
            return;
        }
        Idea idea = null;
        for (Idea i : IDEAS) if (i.title().equals(arg)) idea = i;
        if (idea == null || proposed(p, idea.title())) return;
        if (Party.count(p, idea.cost()) < idea.count()) {
            Party.say(p, "Не хватает материалов: нужно " + idea.count() + " × "
                + idea.cost().getDescription().getString() + ".", ChatFormatting.RED);
            open(p);
            return;
        }
        Party.take(p, idea.cost(), idea.count());
        PROPOSED.computeIfAbsent(p.getUUID(), k -> new HashSet<>()).add(idea.title());
        Currency.give(p, idea.pay());
        Ledger.add(p, "Рацпредложение", idea.pay());
        Party.add(p, idea.rating());
        Medals.inc(p, "inventions");
        int n = Careers.get(p).counters.getOrDefault("inventions", 0);
        Party.say(p, "Рацпредложение «" + idea.title() + "» принято: " + idea.pay() + " р., рейтинг +"
            + idea.rating() + ".", ChatFormatting.GREEN);
        if (n % 3 == 0) {
            Jobs.addRank(p, 1, "внедрение рацпредложений");
            Party.add(p, 5);
            Party.say(p, "Три рацпредложения внедрены в производство! Разряд повышен, рейтинг +5.",
                ChatFormatting.GOLD);
        }
        open(p);
    }

    static void reset() { STATS.clear(); PROPOSED.clear(); }

    static void save(Persistence.Data d) {
        d.productionStats.clear();
        STATS.forEach((k, v) -> d.productionStats.put(k.toString(), v.clone()));
        d.proposed.clear();
        PROPOSED.forEach((k, v) -> d.proposed.put(k.toString(), new ArrayList<>(v)));
    }

    static void load(Persistence.Data d) {
        reset();
        if (d.productionStats != null) d.productionStats.forEach((k, v) -> STATS.put(UUID.fromString(k), v));
        if (d.proposed != null) d.proposed.forEach((k, v) -> PROPOSED.put(UUID.fromString(k), new HashSet<>(v)));
    }
}
