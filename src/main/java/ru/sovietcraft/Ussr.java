package ru.sovietcraft;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/** Единственная команда мода: /ussr — сводка и справка. Админские: save, npc <dealer|school|university|hr|shop|station|canteen>, city build|upgrade. */
public final class Ussr {
    private static final String HELP =
        "Как жить в Союзе:\n"
        + "• Вы живёте в хрущёвке: адрес квартиры — в личном деле, над подъездами есть надписи.\n"
        + "• Клавиша J — «Личное дело» (окно), панель с рублями и рейтингом всегда на экране.\n"
        + "• Школа → университет: клик по учителю/профессору у спавна, конспект и экзамены. Без образования на должность не возьмут.\n"
        + "• Работа: клик по начальнику отдела кадров (нужна прописка и образование).\n"
        + "• Присесть + клик по кровати пустой рукой — прописка (повторно в течение 10 с — выписка).\n"
        + "• Клик по жителю — очередь и торговля; присесть + клик пустой рукой — купить талон, с предметом — сдать государству.\n"
        + "• Присесть + клик по соседу листом бумаги — донос.\n"
        + "• Клик по фарцовщику — пропуск в Преисподнюю (с приседанием — джинсы).\n"
        + "• Цех на площади: приёмка изделий по плану, брак и рацпредложения.\n"
        + "• Вокзал — у южной окраины города, дорога от площади; поезд раз в 2 суток.\n"
        + "• Бригада: отдел кадров → «Бригада» (3–5 человек, общий план).\n"
        + "• Курсы и аспирантура: +разряд и учёная степень, доступ к министерским должностям.";

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("ussr").executes(ctx -> {
            ServerPlayer p = ctx.getSource().getPlayerOrException();
            String text = FivePlan.status(ctx.getSource().getServer(), p) + "\n\n" + HELP;
            ctx.getSource().sendSuccess(() -> Component.literal(text), false);
            return 1;
        });

        root.then(Commands.literal("save").requires(s -> s.hasPermission(2)).executes(ctx -> {
            Persistence.save(ctx.getSource().getServer());
            ctx.getSource().sendSuccess(() -> Component.literal("Состояние СССР сохранено в архив."), true);
            return 1;
        }));

        LiteralArgumentBuilder<CommandSourceStack> npc = Commands.literal("npc").requires(s -> s.hasPermission(2));
        for (String kind : List.of("dealer", "school", "university", "hr", "shop", "station", "canteen")) {
            npc.then(Commands.literal(kind).executes(ctx -> {
                ServerPlayer p = ctx.getSource().getPlayerOrException();
                if (kind.equals("dealer")) Farcovshik.spawn(p.serverLevel(), p.blockPosition().offset(2, 0, 0));
                else if (kind.equals("canteen")) Canteen.spawnAt(p.serverLevel(), p.blockPosition().offset(2, 0, 0));
                else Npcs.spawnHere(p, kind);
                ctx.getSource().sendSuccess(() -> Component.literal("Персонаж появился рядом: " + kind), true);
                return 1;
            }));
        }
        root.then(npc);

        // /ussr brigade <название> — создать бригаду с названием (в отделе кадров)
        root.then(Commands.literal("brigade")
            .then(Commands.argument("name", StringArgumentType.word()).executes(ctx -> {
                ServerPlayer p = ctx.getSource().getPlayerOrException();
                Brigade.create(p, StringArgumentType.getString(ctx, "name"));
                return 1;
            })));

        LiteralArgumentBuilder<CommandSourceStack> city = Commands.literal("city").requires(s -> s.hasPermission(2));
        city.then(Commands.literal("build")
            .executes(ctx -> {
                ctx.getSource().sendSuccess(() -> Component.literal(
                    "Будет выровнена территория 121×93 блока вокруг вас (старые постройки пропадут). "
                    + "Подтвердите: /ussr city build confirm"), false);
                return 1;
            })
            .then(Commands.literal("confirm").executes(ctx -> {
                ServerPlayer p = ctx.getSource().getPlayerOrException();
                boolean ok = City.startAt(ctx.getSource().getServer(), p.blockPosition());
                ctx.getSource().sendSuccess(() -> Component.literal(ok
                    ? "Строительство города начато."
                    : "Город уже построен или строится."), true);
                return ok ? 1 : 0;
            })));
        city.then(Commands.literal("upgrade").executes(ctx -> {
            boolean ok = City.requestUpgrade();
            ctx.getSource().sendSuccess(() -> Component.literal(ok
                ? "Достройка начнётся автоматически: столовая, радио, ящики, картины, лавочки."
                : "Достройка возможна только в готовом городе и не во время другой достройки."), true);
            return ok ? 1 : 0;
        }));
        root.then(city);
        d.register(root);
    }
}
