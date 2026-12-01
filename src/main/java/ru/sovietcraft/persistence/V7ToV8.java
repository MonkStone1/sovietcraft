package ru.sovietcraft.persistence;

import ru.sovietcraft.education.Faculty;
import ru.sovietcraft.education.QuestionBank;
import ru.sovietcraft.player.Career;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Миграция v7 → v8: диплом перестал быть {@code stage = 5}, а пройденные этапы
 * и степени засчитываются как сданные уроки. Код перенесён из {@code Careers.load}
 * без изменения порядка проверок.
 */
public final class V7ToV8 implements Migration {
    /** Версия файла, которую переводит шаг. */
    @Override
    public int fromVersion() {
        return 7;
    }

    /** Переписывает карьеры в новом формате уроков. */
    @Override
    public void apply(WorldState state) {
        for (Map.Entry<String, Career> entry : state.careers().map().entrySet()) {
            Career c = entry.getValue() == null ? new Career() : entry.getValue();
            boolean freshLessons = c.lessonsMissing();
            c.normalizeAfterLoad();
            // миграция: раньше диплом хранился как stage = 5
            if (c.stage() >= 5) {
                c.setStage(4);
                if (c.faculty() != null && !c.hasDegree(c.faculty())) c.addDegree(c.faculty());
                c.setFaculty(null);
            }
            // миграция v7 → v8: старые этапы и дипломы засчитываем как пройденные уроки
            if (freshLessons) {
                List<String> migrated = new ArrayList<>();
                for (int stage = 1; stage <= Math.min(c.stage(), 3); stage++)
                    migrated.addAll(QuestionBank.idsOf(QuestionBank.schoolStageLessons(stage)));
                if (c.stage() >= 4) migrated.addAll(QuestionBank.idsOf(QuestionBank.coreLessons()));
                for (String degree : c.degrees()) {
                    Faculty faculty = Faculty.of(degree);
                    if (faculty != null) migrated.addAll(QuestionBank.idsOf(QuestionBank.facultyLessons(faculty)));
                }
                for (String id : migrated) c.completeLesson(id);
            }
            entry.setValue(c);
        }
    }
}
