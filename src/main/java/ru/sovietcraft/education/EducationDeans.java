package ru.sovietcraft.education;

import ru.sovietcraft.ui.Command;
import ru.sovietcraft.ui.Command.Kind;
import ru.sovietcraft.ui.Panel;
import ru.sovietcraft.ui.PanelBuilder;

import ru.sovietcraft.economy.Currency;

import ru.sovietcraft.player.Career;

import ru.sovietcraft.core.SovietWorld;

import net.minecraft.server.level.ServerPlayer;

import java.util.*;

/** Служебные окна: директор школы и декан факультета — приём и проверка сданного. */
final class EducationDeans {
    private EducationDeans() { }

    static Panel openDirector(ServerPlayer p) {
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        PanelBuilder pan = PanelBuilder.of("ШКОЛА №1 · КАБ. 203 · ДИРЕКТОР П. С. ГРОМОВ");
        if (c.stage() < 2) {
            pan.text("Старшая школа открывается после средней (каб. 103–104).");
        } else if (c.stage() == 2) {
            boolean ready = EducationLessons.schoolStagePassed(c, 3);
            pan.text(ready ? "Все 8 уроков старшей школы сданы."
                           : "Нужны все 8 уроков старшей школы: каб. 201–202.");
            EducationPanels.examButton(pan, p, c, Stage.SCHOOL_3, null, SessionKind.REGULAR);
        } else {
            pan.text("Школа окончена: аттестат зрелости у вас на руках.",
                     "Дорога в университет — деканаты на 1–3 этажах.");
        }
        pan.close();
        return pan.build();
    }

    static Panel openDean(ServerPlayer p, Teacher t) {
        Faculty f = switch (t.id()) {
            case "uni104" -> Faculty.MINING;
            case "uni204" -> Faculty.AGRO;
            case "uni304" -> Faculty.BUILD;
            default -> Faculty.BUILD;
        };
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        PanelBuilder pan = PanelBuilder.of("УНИВЕРСИТЕТ · КАБ. " + t.cabinet() + " · ДЕКАН " + t.shortName().toUpperCase(java.util.Locale.ROOT));
        if (c.stage() < 3) {
            pan.text("Без аттестата зрелости вас не примут. Сначала закончите школу.");
        } else if (c.postgradStudy() > 0) {
            Postgrad pg = Postgrad.ofLevel(c.postgradStudy());
            if (pg != null) {
                pan.text("Вы учитесь: " + pg.title + ". Экзамен у декана: " + Education.QUESTIONS + " вопросов, нужно верных: "
                         + Education.PASS_MARK + ". Попытка стоит " + EducationPanels.feeForPost(c) + " р.", "");
                EducationPanels.examButton(pan, p, c, null, pg, SessionKind.POSTGRAD);
            }
        } else if (c.hasDegree(f.name())) {
            pan.text("Вы окончили этот факультет: диплом уже стоит у вас дома на полке.",
                     "Два высших подряд — и тогда аспирантура (приём у любого декана).");
            if (c.faculty() == null) EducationPanels.postgradButtons(pan, p, c);
        } else if (c.faculty() == null) {
            int rating = SovietWorld.active().profile(p.getUUID()).rating().value();
            if (rating < Education.REQUIRED_RATING) {
                pan.text("Нужна положительная характеристика: рейтинг не ниже " + Education.REQUIRED_RATING + ". Сейчас: " + rating + ".");
            } else {
                boolean extra = EducationLessons.extra(c);
                if (extra) {
                    pan.text("Дополнительное образование платное: поступление — " + Education.ENROLL_FEE
                             + " р., попытка дипломного экзамена — " + Education.EXAM_FEE + " р.",
                             "Общий курс повторять не нужно: зачёт уже стоит на всех факультетах.");
                } else {
                    pan.text("Первое высшее образование бесплатное.",
                             "Выбор окончателен до получения диплома. Общий курс — один на все факультеты.");
                }
                boolean canPay = !extra || Currency.balance(p) >= Education.ENROLL_FEE;
                pan.button(extra ? "Поступить на «" + f.title + "» · " + Education.ENROLL_FEE + " р." : "Поступить на «" + f.title + "»", Command.of(Kind.FACULTY, f.name()), canPay, canPay ? null : "Не хватает денег: поступление — " + Education.ENROLL_FEE + " р.");
            }
            if (c.hasDegrees()) EducationPanels.postgradButtons(pan, p, c);
        } else if (c.faculty().equals(f.name())) {
            int done = EducationLessons.countPassed(c, QuestionBank.facultyLessons(f));
            boolean ready = EducationLessons.facultyPassed(c, f);
            boolean labDone = c.hasLab(f.name());
            boolean dipDone = c.hasDiplomaWork(f.name());
            pan.text("Вы учитесь на «" + EducationJournal.facultyTitle(c.faculty()) + "» · " + done + "/12 уроков.");
            if (ready && !labDone) {
                pan.text("Лабораторная работа (не в план, один раз):",
                         "«" + EducationLabs.labDescription(f) + "» — принесите декану.");
                pan.button("Сдать лабораторную · " + EducationLabs.labDescription(f), Command.of(Kind.LAB_SUBMIT, f.name()));
            } else if (ready && !dipDone) {
                pan.text("Лабораторная сдана. Дипломная работа:",
                         "«" + EducationLabs.diplomaDescription(f) + "» — не засчитывается в пятилетку.");
                pan.button("Сдать дипломную · " + EducationLabs.diplomaDescription(f), Command.of(Kind.DIPLOMA_SUBMIT, f.name()));
            } else if (ready) {
                pan.text("Лабораторная и дипломная сданы.",
                         "Защита дипломного экзамена (" + Education.QUESTIONS + " вопросов, нужно верных: " + Education.PASS_MARK + ").");
                EducationPanels.examButton(pan, p, c, Stage.UNI_2, null, SessionKind.REGULAR);
            } else {
                pan.text("Нужны все 12 уроков (4 общих + 8 профильных).");
            }
        } else {
            pan.text("Вы уже учитесь на «" + EducationJournal.facultyTitle(c.faculty()) + "».",
                     "Сначала получите диплом там — второе высшее открывается после выпуска.");
        }
        pan.close();
        return pan.build();
    }
}
