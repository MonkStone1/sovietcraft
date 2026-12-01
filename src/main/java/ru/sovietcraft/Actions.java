package ru.sovietcraft;

import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;

/** Все действия, которые клиент может запросить у сервера. Каждое проверяется на сервере. */
public final class Actions {
    public static void handle(ServerPlayer p, String action, String arg) {
        if (action == null || action.length() > 32) return;
        if (arg == null) arg = "";
        if (arg.length() > 32) return;

        switch (action) {
            case "journal" -> Ui.journal(p);
            case "study" -> {
                if (arg.equals("school") || arg.equals("university")) {
                    if (Npcs.nearInstitution(p, arg)) Education.open(p, arg);
                    else Party.say(p, "Вы отошли от учебного заведения.", ChatFormatting.RED);
                    return;
                }
                Npcs.Teacher t = Npcs.teacher(arg);
                if (t == null) return;
                if (Npcs.nearTeacher(p, arg)) Education.openTeacher(p, arg);
                else Party.say(p, "Вы отошли от преподавателя.", ChatFormatting.RED);
            }
            case "study_teacher" -> {
                Npcs.Teacher t = Npcs.teacher(arg);
                if (t == null) return;
                Education.openTeacher(p, arg);
            }
            case "lesson_note" -> {
                Npcs.Teacher t = Npcs.teacher(arg);
                if (t == null) return;
                if (Npcs.nearTeacher(p, arg)) Education.openLessonNote(p, arg);
                else Party.say(p, "Вы отошли от преподавателя.", ChatFormatting.RED);
            }
            case "study_back" -> Education.studyBack(p, arg);
            case "lab_submit" -> Education.submitLab(p, arg);
            case "diploma_submit" -> Education.submitDiploma(p, arg);
            case "faculty" -> {
                boolean near = Npcs.nearAnyDean(p) || (City.isLegacy() && Npcs.near(p, Npcs.UNIVERSITY));
                if (near) Education.chooseFaculty(p, arg);
                else Party.say(p, "Зачисление проводит декан в своём деканате (каб. x04).", ChatFormatting.RED);
            }
            case "exam_start" -> Education.startExam(p, arg);
            case "lesson_start" -> Education.startLesson(p, arg);
            case "cheat_buy" -> Watchman.buyCheatSheet(p);
            case "cheat" -> Education.cheat(p);
            case "neighbor" -> Education.neighborHint(p);
            case "answer" -> Education.answer(p, arg);
            case "hr" -> {
                if (Npcs.near(p, Npcs.HR)) Jobs.openHr(p);
                else Party.say(p, "Вы отошли от отдела кадров.", ChatFormatting.RED);
            }
            case "job_apply" -> Jobs.apply(p, arg);
            case "job_quit" -> Jobs.quit(p);
            case "courses" -> Education.startCourses(p);
            case "postgrad" -> Education.enrollPostgrad(p, arg);
            case "brigade" -> Brigade.open(p);
            case "brigade_create" -> Brigade.create(p, "");
            case "brigade_join" -> Brigade.join(p, arg);
            case "brigade_leave" -> Brigade.leave(p);
            case "prod_submit" -> Production.submitPlanGoods(p);
            case "goods_buy" -> {
                if (Npcs.near(p, Npcs.SHOP)) { Economy.buyGoodsItem(p); Production.open(p); }
                else Party.say(p, "Промтоварный магазин — в цеху.", ChatFormatting.RED);
            }
            case "idea" -> Production.propose(p, arg);
            case "transport" -> Transport.ride(p, arg);
            case "canteen_buy" -> Canteen.buy(p, arg);
            case "mail_box" -> Mail.box(p, arg);
            case "mail_list" -> Mail.list(p, arg);
            case "mail_read" -> Mail.read(p, arg);
            case "mail_back" -> Mail.back(p);
            case "domino_place" -> Bench.place(p, arg);
            case "domino_draw" -> Bench.draw(p);
            case "domino_pass" -> Bench.pass(p);
            case "domino_lobby_bots" -> Bench.lobbyBots(p);
            case "domino_lobby_friends" -> Bench.lobbyFriends(p);
            case "domino_ready" -> Bench.ready(p);
            case "domino_next" -> Bench.nextRound(p);
            case "domino_again" -> Bench.newDomino(p);
            case "domino_leave" -> Bench.leave(p);
            default -> { }
        }
    }
}
