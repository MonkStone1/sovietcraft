package ru.sovietcraft.player;

/** Профильные данные прописки и ордера на жильё. */
public final class HousingState {
    private Integer flatId;
    private long firstDay;
    private boolean hasFirstDay;
    private String name;
    private boolean orderAssigned;
    private long queueOrder = -1;
    private long leaveConfirmationUntil;
    private boolean hasLeaveConfirmation;

    /** Возвращает идентификатор квартиры либо null, если игрок не прописан. */
    public Integer flatId() {
        return flatId;
    }

    /** Привязывает игрока к квартире. */
    public void registerIn(int value) {
        flatId = value;
    }

    /** Снимает игрока с регистрации. */
    public void unregister() {
        flatId = null;
    }

    /** Записывает первый день в Союзе; true означает, что это первый вход. */
    public boolean recordFirstDay(long day) {
        if (hasFirstDay) return false;
        firstDay = day;
        hasFirstDay = true;
        return true;
    }

    /** Есть ли отметка первого дня в Союзе. */
    public boolean hasFirstDay() {
        return hasFirstDay;
    }

    /** Возвращает первый день в Союзе. */
    public long firstDay() {
        return firstDay;
    }

    /** Проверяет временную прописку в первый день. */
    public boolean isFirstDay(long day) {
        return hasFirstDay && firstDay == day;
    }

    /** Имя жителя для отображения списка соседей. */
    public String name() {
        return name;
    }

    /** Сохраняет отображаемое имя жителя. */
    public void setName(String value) {
        name = value;
    }

    /** Получал ли игрок ордер в текущем мире. */
    public boolean orderAssigned() {
        return orderAssigned;
    }

    /** Отмечает, что ордер уже выдавался или поставлен в очередь. */
    public void markOrderAssigned() {
        orderAssigned = true;
    }

    /** Проверяет, стоит ли игрок в очереди на жильё. */
    public boolean isQueuedForHousing() {
        return queueOrder >= 0;
    }

    /** Возвращает место заявки в мировой очереди. */
    public long queueOrder() {
        return queueOrder;
    }

    /** Добавляет игрока в очередь с сохранением глобального порядка подачи. */
    public void enqueueForHousing(long order) {
        queueOrder = Math.max(0, order);
    }

    /** Удаляет заявку игрока из очереди. */
    public void clearHousingQueue() {
        queueOrder = -1;
    }

    /** Проверяет подтверждение выписки в течение исходного тайм-аута. */
    public boolean leaveConfirmed(long tick) {
        return hasLeaveConfirmation && tick <= leaveConfirmationUntil;
    }

    /** Начинает окно подтверждения выписки. */
    public void requestLeaveConfirmation(long tick) {
        leaveConfirmationUntil = tick + 200;
        hasLeaveConfirmation = true;
    }

    /** Завершает или отменяет окно подтверждения выписки. */
    public void clearLeaveConfirmation() {
        hasLeaveConfirmation = false;
    }

    /** Восстанавливает первый день из прежнего плоского сохранения. */
    public void restoreFirstDay(long day) {
        firstDay = day;
        hasFirstDay = true;
    }

    /** Сбрасывает личное состояние перед загрузкой другого мира/снимка. */
    public void reset() {
        flatId = null;
        firstDay = 0;
        hasFirstDay = false;
        name = null;
        orderAssigned = false;
        queueOrder = -1;
        leaveConfirmationUntil = 0;
        hasLeaveConfirmation = false;
    }
}
