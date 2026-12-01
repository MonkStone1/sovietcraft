package ru.sovietcraft.education;

import ru.sovietcraft.player.PersonalSession;

import java.util.ArrayList;
import java.util.List;

/** Состояние одного экзамена, урока или курса, прикреплённое к профилю игрока. */
public final class ExamSession implements PersonalSession {
    private final Stage stage;
    private final Postgrad postgrad;
    private final SessionKind kind;
    private final String institution;
    private final String lessonId;
    private long expiresAt;
    private final List<String> questions = new ArrayList<>();
    private final List<List<String>> options = new ArrayList<>();
    private final List<Integer> correctOptions = new ArrayList<>();
    private int index;
    private int correctAnswers;

    /** Создаёт сессию с фиксированным сроком окончания и принадлежностью. */
    public ExamSession(Stage stage, Postgrad postgrad, SessionKind kind, String institution,
                       String lessonId, long expiresAt) {
        this.stage = stage;
        this.postgrad = postgrad;
        this.kind = kind;
        this.institution = institution;
        this.lessonId = lessonId;
        this.expiresAt = expiresAt;
    }

    /** Этап итогового экзамена; у курса, урока и аспирантуры может отсутствовать. */
    public Stage stage() { return stage; }

    /** Степень для сессии аспирантуры. */
    public Postgrad postgrad() { return postgrad; }

    /** Вид текущей сессии. */
    public SessionKind kind() { return kind; }

    /** Идентификатор учреждения, в котором продолжается сессия. */
    public String institution() { return institution; }

    /** Идентификатор урока, если это урок. */
    public String lessonId() { return lessonId; }

    /** Момент окончания сессии в миллисекундах Unix. */
    public long expiresAt() { return expiresAt; }

    /** Текущий индекс вопроса с нуля. */
    public int index() { return index; }

    /** Количество правильных ответов, данных к текущему вопросу. */
    public int correctAnswers() { return correctAnswers; }

    /** Количество вопросов в сессии. */
    public int questionCount() { return questions.size(); }

    /** Текст текущего вопроса. */
    public String currentQuestion() { return questions.get(index); }

    /** Варианты текущего вопроса в исходном порядке. */
    public List<String> currentOptions() { return options.get(index); }

    /** Индекс правильного варианта текущего вопроса. */
    public int currentCorrectOption() { return correctOptions.get(index); }

    /** Текст правильного варианта текущего вопроса. */
    public String currentCorrectAnswer() {
        return currentOptions().get(currentCorrectOption());
    }

    /** Проверяет срок действия с тем же строгим сравнением, что и прежний фасад. */
    public boolean isExpired(long now) { return now > expiresAt; }

    /** Заголовок панели для данного типа сессии. */
    public String title() {
        if (kind == SessionKind.POSTGRAD && postgrad != null) return postgrad.title;
        if (kind == SessionKind.COURSE) return "Курсы повышения квалификации";
        if (kind == SessionKind.LESSON && lessonId != null) {
            Lesson lesson = QuestionBank.lessonById(lessonId);
            return lesson == null ? "Урок" : "Урок: " + lesson.title();
        }
        return stage == null ? "Экзамен" : stage.title;
    }

    /** Заменяет срок окончания для повторно использованной сессии курса. */
    void setExpiresAt(long value) { expiresAt = value; }

    /** Удаляет выбранный набор вопросов перед заполнением сессии курса. */
    void clearQuestions() {
        questions.clear();
        options.clear();
        correctOptions.clear();
        index = 0;
        correctAnswers = 0;
    }

    /** Добавляет вопрос и его перемешанные варианты. */
    void addQuestion(String text, List<String> answers, int correctOption) {
        questions.add(text);
        options.add(List.copyOf(answers));
        correctOptions.add(correctOption);
    }

    /** Записывает выбранный вариант, увеличивает счётчик и возвращает true, если вопросы остались. */
    boolean answer(int choice) {
        if (choice < 0 || choice >= currentOptions().size()) return index < questions.size();
        if (choice == currentCorrectOption()) correctAnswers++;
        index++;
        return index < questions.size();
    }
}
