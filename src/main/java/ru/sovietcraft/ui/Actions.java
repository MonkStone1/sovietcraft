package ru.sovietcraft.ui;

import ru.sovietcraft.Bench;
import ru.sovietcraft.education.Teacher;
import ru.sovietcraft.work.Brigades;
import ru.sovietcraft.Canteen;
import ru.sovietcraft.city.City;
import ru.sovietcraft.education.Education;
import ru.sovietcraft.world.NpcRegistry;
import ru.sovietcraft.Mail;
import ru.sovietcraft.Npcs;
import ru.sovietcraft.work.Production;
import ru.sovietcraft.world.Transport;
import ru.sovietcraft.Watchman;
import ru.sovietcraft.economy.Economy;
import ru.sovietcraft.work.Jobs;
import ru.sovietcraft.core.Chat;

import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;

/** Диспетчер типизированных команд, пришедших от клиента. Каждое действие проверяется на сервере. */
public final class Actions {
    private Actions() { }

    /** Выполняет ранее разобранную команду панели или горячей клавиши. */
    public static void handle(ServerPlayer player, Command command) {
        if (command == null) return;
        String arg = command.argument();
        switch (command.kind()) {
            case JOURNAL -> Ui.journal(player);
            case STUDY -> {
                if (arg.equals("school") || arg.equals("university")) {
                    if (Npcs.nearInstitution(player, arg)) Ui.show(player, Education.open(player, arg));
                    else Chat.say(player, "Вы отошли от учебного заведения.", ChatFormatting.RED);
                    return;
                }
                Teacher teacher = NpcRegistry.teacher(arg);
                if (teacher == null) return;
                if (NpcRegistry.nearTeacher(player, arg)) Ui.show(player, Education.openTeacher(player, arg));
                else Chat.say(player, "Вы отошли от преподавателя.", ChatFormatting.RED);
            }
            case STUDY_TEACHER -> {
                if (NpcRegistry.teacher(arg) == null) return;
                Ui.show(player, Education.openTeacher(player, arg));
            }
            case LESSON_NOTE -> {
                if (NpcRegistry.teacher(arg) == null) return;
                if (NpcRegistry.nearTeacher(player, arg)) Ui.show(player, Education.openLessonNote(player, arg));
                else Chat.say(player, "Вы отошли от преподавателя.", ChatFormatting.RED);
            }
            case STUDY_BACK -> Ui.show(player, Education.studyBack(player, arg));
            case LAB_SUBMIT -> Education.submitLab(player, arg);
            case DIPLOMA_SUBMIT -> Education.submitDiploma(player, arg);
            case FACULTY -> {
                boolean near = NpcRegistry.nearAnyDean(player) || (City.isLegacy() && Npcs.near(player, Npcs.UNIVERSITY));
                if (near) Ui.show(player, Education.chooseFaculty(player, arg));
                else Chat.say(player, "Зачисление проводит декан в своём деканате (каб. x04).", ChatFormatting.RED);
            }
            case EXAM_START -> Ui.show(player, Education.startExam(player, arg));
            case LESSON_START -> Ui.show(player, Education.startLesson(player, arg));
            case CHEAT_BUY -> Ui.show(player, Watchman.buyCheatSheet(player));
            case CHEAT -> Education.cheat(player);
            case NEIGHBOR -> Education.neighborHint(player);
            case ANSWER -> Ui.show(player, Education.answer(player, arg));
            case HR -> {
                if (Npcs.near(player, Npcs.HR)) Ui.show(player, Jobs.openHr(player));
                else Chat.say(player, "Вы отошли от отдела кадров.", ChatFormatting.RED);
            }
            case JOB_APPLY -> Ui.show(player, Jobs.apply(player, arg));
            case JOB_QUIT -> Ui.show(player, Jobs.quit(player));
            case COURSES -> Ui.show(player, Education.startCourses(player));
            case POSTGRAD -> Ui.show(player, Education.enrollPostgrad(player, arg));
            case BRIGADE -> Ui.show(player, Brigades.open(player));
            case BRIGADE_CREATE -> Ui.show(player, Brigades.create(player, ""));
            case BRIGADE_JOIN -> Ui.show(player, Brigades.join(player, arg));
            case BRIGADE_LEAVE -> Ui.show(player, Brigades.leave(player));
            case PROD_SUBMIT -> Ui.show(player, Production.submitPlanGoods(player));
            case GOODS_BUY -> {
                if (Npcs.near(player, Npcs.SHOP)) {
                    Economy.buyGoodsItem(player);
                    Ui.show(player, Production.open(player));
                } else {
                    Chat.say(player, "Промтоварный магазин — в цеху.", ChatFormatting.RED);
                }
            }
            case IDEA -> Ui.show(player, Production.propose(player, arg));
            case TRANSPORT -> Ui.show(player, Transport.ride(player, arg));
            case CANTEEN_BUY -> Ui.show(player, Canteen.buy(player, arg));
            case MAIL_BOX -> Ui.show(player, Mail.box(player, arg));
            case MAIL_LIST -> Ui.show(player, Mail.list(player, arg));
            case MAIL_READ -> Ui.show(player, Mail.read(player, arg));
            case MAIL_BACK -> Ui.show(player, Mail.back(player));
            case DOMINO_PLACE -> Bench.place(player, arg);
            case DOMINO_DRAW -> Bench.draw(player);
            case DOMINO_PASS -> Bench.pass(player);
            case DOMINO_LOBBY_BOTS -> Bench.lobbyBots(player);
            case DOMINO_LOBBY_FRIENDS -> Bench.lobbyFriends(player);
            case DOMINO_READY -> Bench.ready(player);
            case DOMINO_NEXT -> Bench.nextRound(player);
            case DOMINO_AGAIN -> Bench.newDomino(player);
            case DOMINO_LEAVE -> Bench.leave(player);
            case CLOSE -> { }
        }
    }
}
