package ru.sovietcraft.player;

import ru.sovietcraft.core.Day;

/** Лимиты покупок и сдачи валютных товаров, принадлежащие профилю игрока. */
public final class CurrencyState {
    private long purchaseDay = -1;
    private int talonsBought;
    private boolean hasPurchaseRecord;
    private long speculationDay = -1;
    private int speculativeItemsSold;

    /** Возвращает число талонов, купленных в указанные сутки, обнуляя лимит при смене дня. */
    public int talonsBought(Day day) {
        preparePurchaseDay(day);
        return talonsBought;
    }

    /** Записывает успешную покупку одного талона. */
    public int recordTalonPurchase(Day day) {
        preparePurchaseDay(day);
        talonsBought++;
        return talonsBought;
    }

    /** Зачитывает сдачу дефицита и возвращает число принятых предметов. */
    public int recordSpeculativeSale(Day day, int requested, int dailyLimit) {
        if (speculationDay != day.value()) {
            speculationDay = day.value();
            speculativeItemsSold = 0;
        }
        int accepted = Math.max(0, Math.min(requested, dailyLimit - speculativeItemsSold));
        speculativeItemsSold += accepted;
        return accepted;
    }

    /** Есть ли сохранённая запись дневного лимита покупок. */
    public boolean hasPurchaseRecord() {
        return hasPurchaseRecord;
    }

    /** Возвращает совместимое с v8 сохранениями представление `{день, куплено}`. */
    public long[] savedPurchases() {
        return hasPurchaseRecord ? new long[]{purchaseDay, talonsBought} : null;
    }

    /** Восстанавливает совместимую запись лимита покупок из старого сохранения. */
    public void restorePurchases(long[] record) {
        if (record == null || record.length < 2) return;
        purchaseDay = record[0];
        talonsBought = (int) Math.max(0, Math.min(Integer.MAX_VALUE, record[1]));
        hasPurchaseRecord = true;
    }

    /** Сбрасывает сохраняемые покупки и временные лимиты перед загрузкой мира. */
    public void reset() {
        purchaseDay = -1;
        talonsBought = 0;
        hasPurchaseRecord = false;
        speculationDay = -1;
        speculativeItemsSold = 0;
    }

    private void preparePurchaseDay(Day day) {
        if (!hasPurchaseRecord || purchaseDay != day.value()) {
            purchaseDay = day.value();
            talonsBought = 0;
            hasPurchaseRecord = true;
        }
    }
}
