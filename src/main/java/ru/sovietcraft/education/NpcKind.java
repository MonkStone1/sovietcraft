package ru.sovietcraft.education;

/** Тип преподавателя реформы и его стабильный Minecraft entity tag. */
public enum NpcKind {
    SCH_101("sch101"),
    SCH_102("sch102"),
    SCH_103("sch103"),
    SCH_104("sch104"),
    SCH_201("sch201"),
    SCH_202("sch202"),
    SCH_203("sch203"),
    UNI_101("uni101"),
    UNI_102("uni102"),
    UNI_103("uni103"),
    UNI_104("uni104"),
    UNI_201("uni201"),
    UNI_202("uni202"),
    UNI_203("uni203"),
    UNI_204("uni204"),
    UNI_301("uni301"),
    UNI_302("uni302"),
    UNI_303("uni303"),
    UNI_304("uni304");

    private static final String TAG_PREFIX = "sovietcraft_edu_";
    private final String teacherId;

    NpcKind(String teacherId) {
        this.teacherId = teacherId;
    }

    /** Стабильный id, совпадающий с кодом кабинета и уроков. */
    public String teacherId() { return teacherId; }

    /** Тег сущности преподавателя, сохранённый в прежнем формате мира. */
    public String tag() { return TAG_PREFIX + teacherId; }
}
