package ru.sovietcraft.ui;

import java.util.Objects;
import java.util.Optional;

/** Типизированная серверная команда, разобранная из неизменного сетевого контракта string + arg. */
public sealed interface Command permits Command.Simple, Command.Argument {
    /** Внутренний тип обработчика для известных команд панели и горячих клавиш. */
    enum Kind {
        JOURNAL("journal"), STUDY("study", true), STUDY_TEACHER("study_teacher", true),
        LESSON_NOTE("lesson_note", true), STUDY_BACK("study_back", true),
        LAB_SUBMIT("lab_submit", true), DIPLOMA_SUBMIT("diploma_submit", true),
        FACULTY("faculty", true), EXAM_START("exam_start", true), LESSON_START("lesson_start", true),
        CHEAT_BUY("cheat_buy"), CHEAT("cheat"), NEIGHBOR("neighbor"), ANSWER("answer", true),
        HR("hr"), JOB_APPLY("job_apply", true), JOB_QUIT("job_quit"), COURSES("courses"),
        POSTGRAD("postgrad", true), BRIGADE("brigade"), BRIGADE_CREATE("brigade_create"),
        BRIGADE_JOIN("brigade_join", true), BRIGADE_LEAVE("brigade_leave"),
        PROD_SUBMIT("prod_submit"), GOODS_BUY("goods_buy"), IDEA("idea", true),
        TRANSPORT("transport", true), CANTEEN_BUY("canteen_buy", true),
        MAIL_BOX("mail_box", true), MAIL_LIST("mail_list", true), MAIL_READ("mail_read", true),
        MAIL_BACK("mail_back"), DOMINO_PLACE("domino_place", true), DOMINO_DRAW("domino_draw"),
        DOMINO_PASS("domino_pass"), DOMINO_LOBBY_BOTS("domino_lobby_bots"),
        DOMINO_LOBBY_FRIENDS("domino_lobby_friends"), DOMINO_READY("domino_ready"),
        DOMINO_NEXT("domino_next"), DOMINO_AGAIN("domino_again"), DOMINO_LEAVE("domino_leave"),
        CLOSE("close");

        private final String wireName;
        private final boolean argumentRequired;

        Kind(String wireName) {
            this(wireName, false);
        }

        Kind(String wireName, boolean argumentRequired) {
            this.wireName = wireName;
            this.argumentRequired = argumentRequired;
        }

        /** Возвращает прежнее строковое имя действия из сетевого контракта. */
        public String wireName() {
            return wireName;
        }

        /** Требует ли команда аргумент из прежнего payload. */
        public boolean argumentRequired() {
            return argumentRequired;
        }
    }

    /** Создаёт команду без аргумента; для команд с аргументом это ошибка сборки панели. */
    public static Command of(Kind kind) {
        Objects.requireNonNull(kind);
        if (kind.argumentRequired()) {
            throw new IllegalArgumentException("команда " + kind.wireName() + " требует аргумент");
        }
        return new Simple(kind);
    }

    /** Создаёт команду с аргументом; у команд без аргумента значение отбрасывается, как и при разборе. */
    public static Command of(Kind kind, String argument) {
        Objects.requireNonNull(kind);
        if (!kind.argumentRequired()) return new Simple(kind);
        return new Argument(kind, argument == null ? "" : argument);
    }

    /** Возвращает команду, соответствующую известному wire name, либо пусто для неизвестной/некорректной. */
    public static Optional<Command> parse(String action, String arg) {
        if (action == null || action.length() > 32) return Optional.empty();
        String value = arg == null ? "" : arg;
        if (value.length() > 32) return Optional.empty();
        for (Kind kind : Kind.values()) {
            if (!kind.wireName.equals(action)) continue;
            return Optional.of(kind.argumentRequired ? new Argument(kind, value) : new Simple(kind));
        }
        return Optional.empty();
    }

    /** Типизированная команда без аргумента. */
    record Simple(Kind kind) implements Command { }

    /** Типизированная команда со строковым значением из прежнего сетевого payload. */
    record Argument(Kind kind, String argument) implements Command { }

    /** Возвращает тип команды. */
    Kind kind();

    /** Возвращает аргумент либо пустую строку для команды без аргумента. */
    default String argument() {
        return this instanceof Argument value ? value.argument() : "";
    }
}
