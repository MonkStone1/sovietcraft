package ru.sovietcraft.education;

import ru.sovietcraft.ui.Command;
import ru.sovietcraft.ui.Command.Kind;
import ru.sovietcraft.ui.Panel;
import ru.sovietcraft.ui.PanelBuilder;

import ru.sovietcraft.city.City;
import ru.sovietcraft.world.NpcRegistry;

import ru.sovietcraft.economy.Currency;

import ru.sovietcraft.player.Career;

import ru.sovietcraft.core.SovietWorld;

import net.minecraft.server.level.ServerPlayer;

import java.util.*;

/** Окна образования: школа, университет, аспирантура и кнопки экзаменов. */
final class EducationPanels {
    private EducationPanels() { }

    static Panel open(ServerPlayer p, String institution) {
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        return institution.equals("school") ? openSchool(p, c) : openUniversity(p, c);
    }

    static boolean reformSchool(Career c) {
        return !City.isLegacy() || !c.lessonCount() == 0;
    }

    static Panel openSchool(ServerPlayer p, Career c) {
        return reformSchool(c) ? EducationRooms.openSchoolReform(p, c) : openSchoolLegacy(p, c);
    }

    static Panel openSchoolLegacy(ServerPlayer p, Career c) {
        PanelBuilder pan = PanelBuilder.of("Школа №1");
        if (c.stage() >= 3) {
            pan.text("Вы окончили школу: аттестат зрелости получен.",
                     "Следующая ступень — университет. Ищите профессора.");
            pan.close();
            return pan.build();
        }
        Stage st = Stage.values()[c.stage()];
        pan.text("Ваш этап: " + st.title + ". Прочитайте конспект (он останется в личном деле), затем сдавайте экзамен ("
                 + Education.QUESTIONS + " вопросов, нужно верных: " + Education.PASS_MARK + ").", "");
        for (String l : QuestionBank.lesson(st, null)) pan.text(l);
        examButton(pan, p, c, st, null, SessionKind.REGULAR);
        pan.close();
        return pan.build();
    }

    static Panel openUniversity(ServerPlayer p, Career c) {
        return reformSchool(c) ? EducationRooms.openUniversityReform(p, c) : openUniversityLegacy(p, c);
    }

    static Panel openUniversityLegacy(ServerPlayer p, Career c) {
        PanelBuilder pan = PanelBuilder.of("Университет");
        if (c.stage() < 3) {
            pan.text("Без аттестата зрелости вас не примут. Сначала закончите школу.");
            pan.close(); return pan.build();
        }
        if (c.hasDegrees()) {
            List<String> t = new ArrayList<>();
            for (String d : c.degrees()) t.add(EducationJournal.facultyTitle(d));
            pan.text("Ваши дипломы: " + String.join(", ", t) + ".", "");
        }
        if (c.postgradStudy() > 0) {
            Postgrad pg = Postgrad.ofLevel(c.postgradStudy());
            pan.text("Вы учитесь: " + pg.title + ". Экзамен: " + Education.QUESTIONS + " вопросов, нужно верных: "
                     + Education.PASS_MARK + ". Попытка стоит " + feeForPost(c) + " р.", "");
            for (String l : QuestionBank.lesson(pg)) pan.text(l);
            examButton(pan, p, c, null, pg, SessionKind.POSTGRAD);
            pan.close();
            return pan.build();
        }
        if (c.faculty() == null) {
            int rating = SovietWorld.active().profile(p.getUUID()).rating().value();
            if (rating < Education.REQUIRED_RATING) {
                pan.text("Для поступления нужна положительная характеристика: партийный рейтинг не ниже "
                         + Education.REQUIRED_RATING + ". Сейчас: " + rating + ".");
                pan.close(); return pan.build();
            }
            List<Faculty> avail = new ArrayList<>();
            for (Faculty f : Faculty.values()) if (!c.hasDegree(f.name())) avail.add(f);
            if (avail.isEmpty()) {
                pan.text("Вы получили дипломы всех факультетов. Осталась аспирантура.");
                postgradButtons(pan, p, c);
                pan.close(); return pan.build();
            }
            boolean extra = EducationLessons.extra(c);
            if (extra) {
                pan.text("Дополнительное образование платное: поступление — " + Education.ENROLL_FEE
                         + " р., каждая попытка дипломного экзамена — " + Education.EXAM_FEE + " р.",
                         "Общий курс повторять не нужно. Выбор факультета окончательный до диплома.");
            } else {
                pan.text("Выберите факультет. Первое высшее образование бесплатное.",
                         "Выбор окончательный до получения диплома.");
            }
            boolean canPay = !extra || Currency.balance(p) >= Education.ENROLL_FEE;
            for (Faculty f : avail) {
                pan.button(extra ? f.title + " · " + Education.ENROLL_FEE + " р." : f.title, Command.of(Kind.FACULTY, f.name()), canPay, canPay ? null : "Не хватает денег: поступление стоит " + Education.ENROLL_FEE + " р.");
            }
            postgradButtons(pan, p, c);
            pan.close();
            return pan.build();
        }
        Faculty f = Faculty.of(c.faculty());
        Stage st = EducationLessons.nextStage(c);
        pan.text("Факультет: " + EducationJournal.facultyTitle(c.faculty()) + ". Ваш этап: " + st.title + ". Экзамен: " + Education.QUESTIONS
                 + " вопросов, нужно верных: " + Education.PASS_MARK + "."
                 + (st == Stage.UNI_2 && EducationLessons.extra(c) ? " Попытка стоит " + Education.EXAM_FEE + " р." : ""), "");
        for (String l : QuestionBank.lesson(st, f)) pan.text(l);
        examButton(pan, p, c, st, null, SessionKind.REGULAR);
        pan.close();
        return pan.build();
    }

    static void postgradButtons(PanelBuilder pan, ServerPlayer p, Career c) {
        if (!c.hasDegrees()) return;
        Postgrad next = c.postgrad() < 3 ? Postgrad.ofLevel(c.postgrad() + 1) : null;
        if (next == null) {
            pan.text("Вы доктор наук. Выше — только должности и ордена.");
            return;
        }
        int fee = Education.POSTGRAD_FEE[c.postgrad()];
        int rating = SovietWorld.active().profile(p.getUUID()).rating().value();
        boolean ok = rating >= Education.REQUIRED_RATING && Currency.balance(p) >= fee;
        pan.button("Поступить: " + next.title + " · " + fee + " р.", Command.of(Kind.POSTGRAD, String.valueOf(next.level())), ok, rating < Education.REQUIRED_RATING ? "Нужен рейтинг не ниже " + Education.REQUIRED_RATING
                        : Currency.balance(p) < fee ? "Не хватает денег: " + fee + " р." : null);
    }

    static int feeForPost(Career c) {
        int idx = Math.min(Education.POSTGRAD_FEE.length - 1, Math.max(0, c.postgradStudy() - 1));
        return Education.POSTGRAD_FEE[idx];
    }

    static int feeFor(Career c, Stage st) {
        return (st == Stage.UNI_2 && EducationLessons.extra(c)) ? Education.EXAM_FEE : 0;
    }

    static void examButton(PanelBuilder pan, ServerPlayer p, Career c, Stage st, Postgrad pg, SessionKind kind) {
        int number = kind == SessionKind.POSTGRAD && pg != null ? pg.number() : st.number();
        long left = c.retryAt() - System.currentTimeMillis();
        ExamSession s = EducationSession.session(p.getUUID());
        boolean active = s != null && s.kind() == kind && s.expiresAt() >= System.currentTimeMillis()
                         && (kind != SessionKind.REGULAR || s.stage() == st) && (kind != SessionKind.POSTGRAD || s.postgrad() == pg);
        int fee = kind == SessionKind.POSTGRAD ? feeForPost(c) : kind == SessionKind.REGULAR ? feeFor(c, st) : 0;
        String label = active ? "Продолжить экзамен" : fee > 0 ? "Сдать экзамен · " + fee + " р." : "Сдать экзамен";
        if (left > 0 && !active) {
            pan.button(label, Command.of(Kind.EXAM_START, String.valueOf(number)), false, "Пересдача возможна через " + (left / 1000 + 1) + " с.");
        } else if (!active && fee > 0 && Currency.balance(p) < fee) {
            pan.button(label, Command.of(Kind.EXAM_START, String.valueOf(number)), false, "Не хватает денег: попытка стоит " + fee + " р.");
        } else {
            pan.button(label, Command.of(Kind.EXAM_START, String.valueOf(number)));
        }
    }

    static Panel openTeacher(ServerPlayer p, String teacherId) {
        Teacher t = NpcRegistry.teacher(teacherId);
        if (t == null) return null;
        if (teacherId.equals("sch203")) { return EducationDeans.openDirector(p); }
        if (teacherId.equals("uni104") || teacherId.equals("uni204") || teacherId.equals("uni304")) { return EducationDeans.openDean(p, t); }
        return EducationRooms.openCabinet(p, t);
    }

    static Panel studyBack(ServerPlayer p, String arg) {
        if (arg.startsWith("school:")) return EducationRooms.openSchoolFloor(p, arg.substring(7));
        if (arg.startsWith("uni:")) return EducationRooms.openUniversityFloor(p, arg.substring(4));
        if (arg.equals("school") || arg.equals("university")) return open(p, arg);
        return null;
    }
}
