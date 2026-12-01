package ru.sovietcraft.work;

import ru.sovietcraft.persistence.WorldState;

import ru.sovietcraft.ui.Command;
import ru.sovietcraft.ui.Command.Kind;
import ru.sovietcraft.ui.Panel;
import ru.sovietcraft.ui.PanelBuilder;


import ru.sovietcraft.core.MoneyJournal;
import ru.sovietcraft.Medals;
import ru.sovietcraft.ModItems;
import ru.sovietcraft.Npcs;
import ru.sovietcraft.economy.Currency;
import ru.sovietcraft.economy.Economy;
import ru.sovietcraft.economy.FiveYearPlan;
import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.GameClock;
import ru.sovietcraft.core.SovietWorld;
import ru.sovietcraft.player.Money;
import ru.sovietcraft.player.ProductionState;
import ru.sovietcraft.player.Wallet;

import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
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

    private Production() { }

    // ------------------------------------------------------------------ приёмка

    /** Сдать изделия в цехе. Возвращает false, если приёмка не состоялась. */
    public static boolean accept(ServerPlayer p, ItemStack stack) {
        if (FiveYearPlan.targetAmount() <= 0 || FiveYearPlan.targetGood() == null) {
            Chat.say(p, "Сегодня пятилетка не на изделия. Приёмка закрыта.", ChatFormatting.YELLOW);
            return false;
        }
        Good target = FiveYearPlan.targetGood();
        Good g = Good.of(stack.getItem());
        if (g == null || g != target) {
            Chat.say(p, "Цех принимает только " + target.genitive + " (план пятилетки).", ChatFormatting.RED);
            return false;
        }
        long day = new GameClock().day(p.getServer()).value();
        SovietWorld.active().profile(p.getUUID()).production().prepareDay(day);

        int count = stack.getCount();
        stack.setCount(0);
        acceptCount(p, target, count);
        return true;
    }

    /** Сдать все подходящие изделия из инвентаря в счёт пятилетки через окно цеха. */
    public static Panel submitPlanGoods(ServerPlayer p) {
        if (!Npcs.near(p, Npcs.SHOP)) {
            Chat.say(p, "Изделия принимают в цеху.", ChatFormatting.RED);
            return null;
        }
        Good target = FiveYearPlan.targetGood();
        if (FiveYearPlan.targetAmount() <= 0 || target == null) {
            Chat.say(p, "Сейчас пятилетка не на изделия.", ChatFormatting.YELLOW);
            return open(p);
        }
        int total = Wallet.count(p, target.item);
        if (total <= 0) {
            Chat.say(p, "У вас нет " + target.genitive + ".", ChatFormatting.RED);
            return open(p);
        }
        Wallet.take(p, target.item, total);
        acceptCount(p, target, total);
        return open(p);
    }

    private static void acceptCount(ServerPlayer p, Good target, int count) {
        long day = new GameClock().day(p.getServer()).value();
        ProductionState state = SovietWorld.active().profile(p.getUUID()).production();
        state.prepareDay(day);

        int chance = state.acceptedToday() >= GOST_NORM ? BRK_PERCENT * 2 : BRK_PERCENT;
        RandomSource rnd = p.getRandom();
        int accepted = 0, brak = 0;
        for (int i = 0; i < count; i++) {
            if (rnd.nextInt(100) < chance) brak++; else accepted++;
        }
        state.addAccepted(accepted);
        state.addDefects(brak);

        if (accepted > 0) {
            FiveYearPlan.addProgress(p, accepted * Jobs.multiplier(p, FiveYearPlan.Resource.GOODS));
        }
        Chat.say(p, "Приёмка: сдано " + accepted + " из " + count + " ед. " + target.genitive
            + (brak > 0 ? "; брак — " + brak + " шт." : "; брак не обнаружен"), brak > 0 ? ChatFormatting.YELLOW : ChatFormatting.GREEN);

        if (state.batchProgress() >= BATCH) {
            state.resetBatch();
            Currency.give(p, Money.of(BATCH_PAY));
            MoneyJournal.add(p, "Премия за партию", Money.of(BATCH_PAY));
            SovietWorld.active().profile(p.getUUID()).changeRating(3);
            Chat.say(p, "Партия без брака (" + BATCH + " ед.)! Премия " + BATCH_PAY + " р., рейтинг +3.",
                ChatFormatting.GOLD);
        }
        if (state.defects() >= BRK_LIMIT) {
            state.resetDefects();
            SovietWorld.active().profile(p.getUUID()).changeRating(-5);
            Jobs.addReprimand(p, "брак в цехе (" + BRK_LIMIT + " шт.)");
            Chat.say(p, "Брак в партии! Выговор, рейтинг −5. Соблюдайте ГОСТ.", ChatFormatting.RED);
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

    public static Panel open(ServerPlayer p) {
        PanelBuilder pan = PanelBuilder.of("Цех и промтоварный магазин");
        Good target = FiveYearPlan.targetGood();
        if (target == null) {
            pan.text("Приёмка изделий: сейчас план не на изделия (добыча руды/угля/пшеницы считается сразу).");
        } else {
            int done = FiveYearPlan.progressOf(p.getUUID());
            int have = Wallet.count(p, target.item);
            pan.text("Приёмка в пятилетку: " + done + " / " + FiveYearPlan.targetAmount() + " ед. " + target.genitive
                + " (брак " + BRK_PERCENT + " %, свыше " + GOST_NORM + " ед./сут. — вдвое больше).",
                "Партия без брака: " + BATCH + " ед. — премия " + BATCH_PAY + " р.");
            pan.button("Сдать в пятилетку: " + target.genitive + " (" + have + " шт.)", Command.of(Kind.PROD_SUBMIT), have > 0, have > 0 ? null : "Возьмите в инвентарь: " + target.genitive + ".");
        }

        boolean foodDef = Economy.deficitFood();
        String defName = Economy.deficitItem().getDescription().getString();
        int defPrice = foodDef ? 3 : Economy.deficitPrice();
        int defBought = Economy.deficitBoughtToday(p.getUUID());
        int goodsTalons = Wallet.count(p, ModItems.TALON_GOODS);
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
                           : "Купить дефицит: " + defName + " · " + defPrice + " промтал.", Command.of(Kind.GOODS_BUY), underLimit && hasTalons, defHint);

        pan.text("Сдача сырья за рубли: присесть + ПКМ по приёмщику с предметом в руке.",
            "Рацпредложения: сдайте материалы — получите премию и разряд.");
        for (Idea idea : IDEAS) {
            boolean done = proposed(p, idea.title());
            boolean has = Wallet.count(p, idea.cost()) >= idea.count();
            pan.button((done ? "Внедрено: " : "Предложить: ") + idea.title(), Command.of(Kind.IDEA, idea.title()), !done && has, done ? "Ваше рацпредложение уже внедрено."
                     : "Нужно: " + idea.count() + " × " + idea.cost().getDescription().getString()
                       + ". Награда: " + idea.pay() + " р., рейтинг +" + idea.rating() + ".");
        }
        pan.close();
        return pan.build();
    }

    private static boolean proposed(ServerPlayer p, String title) {
        return SovietWorld.active().profile(p.getUUID()).production().hasIdea(title);
    }

    public static Panel propose(ServerPlayer p, String arg) {
        if (!Npcs.near(p, Npcs.SHOP)) {
            Chat.say(p, "Рацпредложения принимает цех.", ChatFormatting.RED);
            return null;
        }
        Idea idea = null;
        for (Idea i : IDEAS) if (i.title().equals(arg)) idea = i;
        if (idea == null || proposed(p, idea.title())) return null;
        if (Wallet.count(p, idea.cost()) < idea.count()) {
            Chat.say(p, "Не хватает материалов: нужно " + idea.count() + " × "
                + idea.cost().getDescription().getString() + ".", ChatFormatting.RED);
            return open(p);
        }
        Wallet.take(p, idea.cost(), idea.count());
        SovietWorld.active().profile(p.getUUID()).production().addIdea(idea.title());
        Currency.give(p, Money.of(idea.pay()));
        MoneyJournal.add(p, "Рацпредложение", Money.of(idea.pay()));
        SovietWorld.active().profile(p.getUUID()).changeRating(idea.rating());
        Medals.inc(p, "inventions");
        int n = SovietWorld.active().profile(p.getUUID()).career().counter("inventions", 0);
        Chat.say(p, "Рацпредложение «" + idea.title() + "» принято: " + idea.pay() + " р., рейтинг +"
            + idea.rating() + ".", ChatFormatting.GREEN);
        if (n % 3 == 0) {
            Jobs.addRank(p, 1, "внедрение рацпредложений");
            SovietWorld.active().profile(p.getUUID()).changeRating(5);
            Chat.say(p, "Три рацпредложения внедрены в производство! Разряд повышен, рейтинг +5.",
                ChatFormatting.GOLD);
        }
        return open(p);
    }

    public static void reset() {
        for (var profile : SovietWorld.active().profiles()) profile.production().reset();
    }

    public static void save(WorldState d) {
        d.production().stats().clear();
        d.production().proposed().clear();
        for (var profile : SovietWorld.active().profiles()) {
            var state = profile.production();
            int[] stats = state.savedStats();
            if (stats != null) d.production().stats().put(profile.id().toString(), stats);
            if (state.hasProposedRecord())
                d.production().proposed().put(profile.id().toString(), new ArrayList<>(state.proposedIdeas()));
        }
    }

    public static void load(WorldState d) {
        reset();
        d.production().stats().forEach((id, saved) ->
            SovietWorld.active().profile(UUID.fromString(id)).production().restoreStats(saved));
        d.production().proposed().forEach((id, saved) ->
            SovietWorld.active().profile(UUID.fromString(id)).production().restoreIdeas(saved));
    }
}
