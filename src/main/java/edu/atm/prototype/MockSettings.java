package edu.atm.prototype;

/** 僅供畫面原型展示，不代表銀行規則。 */
public final class MockSettings {
    private MockSettings() {}
    public static final int DEVICE_MILLIS = 4500;
    public static final int PIN_ATTEMPTS = 3;
    public static final int CARD_SECONDS = 36;
    public static final int PROCESS_MILLIS = 1200;
    public static final long OWN_CARD_FEE = 0;
    public static final long OTHER_CARD_FEE = 0; // BR-06：不區分跨行與本行
    public static final long BALANCE = 50000;
    public static final long[] QUICK_AMOUNTS = {1000, 2000, 3000, 5000, 10000, 20000};
}
