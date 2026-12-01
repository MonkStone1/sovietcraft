package ru.sovietcraft.client;

/** Координаты модулей и палитра «Личного дела»: по этим числам рисуют экран и его модули. */
final class JournalLayout {
    static final int CW = 456, CH = 258;
    static final int MEDALS_PER_PAGE = 16;

    static final int INK = 0xFF2B2118, RED_INK = 0xFF8C1C13, GREEN_INK = 0xFF2E6B2E,
        GRAY_INK = 0xFF7A6E5A, BLUE_INK = 0xFF1F3A68;
    static final int SKIN_TONE = 0xFFB88A66;

    // раскладка модулей (координаты холста)
    static final int LX = 6, LY = 6, LW = 88, LH = 238;                  // ведомость
    static final int BX = 100, BY = 6, BW = 108, BH = 34;                // баланс
    static final int RX = 212, RY = 6, RW = 92, RH = 34;                 // репутация
    static final int NX = 308, NY = 6, NW = 74, NH = 114;                // конспекты
    static final int PX = 100, PY = 44, PW = 108, PH = 76;               // пятилетка
    static final int EX = 212, EY = 44, EW = 92, EH = 76;                // образование/работа
    static final int MX = 100, MY = 124, MW = 282, MH = 88;              // награды
    static final int KX = 100, KY = 216, KW = 150, KH = 28;              // купоны
    static final int HX = 254, HY = 216, HW = 128, HH = 28;              // прописка
    static final int PRX = 388, PRY = 12, PRW = 62, PRH = 78;            // портрет
    static final int NNX = 388, NNY = 94, NNW = 62, NNH = 16;            // ник
    static final int BTX = 388, BTY = 114, BTW = 62, BTH = 18;           // кнопка «скрыть»
    static final int CBX = 388, CBY = 136, CBW = 62, CBH = 18;           // кнопка «Закрыть»

    // вкладки «Досье»/«Почёт» на верхней кромке папки
    static final int TAB_X = CW - 104, TAB_Y = 1, TAB_W = 48, TAB_H = 10;

    private JournalLayout() { }

    /** Попал ли курсор (в координатах холста) в прямоугольник. */
    static boolean in(int cx, int cy, int x, int y, int w, int h) {
        return cx >= x && cx < x + w && cy >= y && cy < y + h;
    }
}
