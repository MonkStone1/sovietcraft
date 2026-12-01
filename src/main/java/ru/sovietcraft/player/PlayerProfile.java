package ru.sovietcraft.player;

import java.util.Objects;
import java.util.UUID;

/** Корневой объект состояния одного игрока в мире SovietCraft. */
public final class PlayerProfile {
    private final UUID id;
    private Rating rating;
    private Career career;
    private final Ledger ledger = new Ledger();
    private final CurrencyState currency = new CurrencyState();
    private final RationState ration = new RationState();
    private final PlanState plan = new PlanState();
    private final ProductionState production = new ProductionState();
    private final HousingState housing = new HousingState();
    private final KgbState kgb = new KgbState();
    private final EducationState education = new EducationState();
    private final TransportState transport = new TransportState();

    /** Создаёт профиль для постоянного идентификатора игрока. */
    public PlayerProfile(UUID id) {
        this.id = Objects.requireNonNull(id);
    }

    /** Возвращает идентификатор владельца профиля. */
    public UUID id() {
        return id;
    }

    /** Возвращает текущий партийный рейтинг; у нового профиля он равен нулю. */
    public Rating rating() {
        return rating == null ? Rating.ZERO : rating;
    }

    /** Изменяет рейтинг и помечает значение для сохранения. */
    public void changeRating(int delta) {
        rating = rating().plus(delta);
    }

    /** Восстанавливает рейтинг из формата сохранения. */
    public void restoreRating(Rating value) {
        rating = Objects.requireNonNull(value);
    }

    /** Отмечает, был ли рейтинг когда-либо записан в прежнем хранилище. */
    public boolean hasStoredRating() {
        return rating != null;
    }

    /** Возвращает карьеру игрока, создавая пустое состояние при первом обращении. */
    public Career career() {
        if (career == null) career = new Career();
        return career;
    }

    /** Возвращает, было ли карьерное состояние создано или восстановлено. */
    public boolean hasCareer() {
        return career != null;
    }

    /** Восстанавливает карьеру из прежней схемы сохранения. */
    public void restoreCareer(Career value) {
        career = Objects.requireNonNull(value);
    }

    /** Возвращает принадлежащий профилю журнал движения рублей. */
    public Ledger ledger() {
        return ledger;
    }

    /** Возвращает лимиты покупок и сдачи, принадлежащие профилю игрока. */
    public CurrencyState currency() {
        return currency;
    }

    /** Есть ли сохраняемые данные валютных лимитов для этого профиля. */
    public boolean hasCurrencyState() {
        return currency.hasPurchaseRecord();
    }

    /** Возвращает профильные данные о пайке и дневном лимите дефицита. */
    public RationState ration() {
        return ration;
    }

    /** Возвращает личный прогресс игрока по пятилетнему плану. */
    public PlanState plan() {
        return plan;
    }

    /** Возвращает личную статистику цеха и рацпредложения. */
    public ProductionState production() {
        return production;
    }

    /** Возвращает личные данные регистрации и ордера на жильё. */
    public HousingState housing() {
        return housing;
    }

    /** Возвращает персональный счётчик нарушений при проверках КГБ. */
    public KgbState kgb() {
        return kgb;
    }

    /** Возвращает индивидуальную сессию учёбы, таймеры пересдач и посещаемость. */
    public EducationState education() {
        return education;
    }

    /** Возвращает индивидуальное время обратного рейса из посёлка. */
    public TransportState transport() {
        return transport;
    }
}
