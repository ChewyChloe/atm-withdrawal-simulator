package edu.atm.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "cash_dispensers")
public class CashDispenser {
    public static final String DEFAULT_ATM_ID = "ATM-DEMO-01";

    @Id
    @Column(length = 32)
    private String atmId = DEFAULT_ATM_ID;

    private int thousandBillCount;
    private int hundredBillCount;

    @Column(nullable = false, length = 16)
    private String status; // "ONLINE", "OUT_OF_CASH", "MAINTENANCE"

    public record CashNote(int denomination, int count) {}

    public CashDispenser() {}

    public CashDispenser(int thousandBillCount, int hundredBillCount, String status) {
        this(DEFAULT_ATM_ID, thousandBillCount, hundredBillCount, status);
    }

    public CashDispenser(String atmId, int thousandBillCount, int hundredBillCount, String status) {
        this.atmId = atmId;
        this.thousandBillCount = thousandBillCount;
        this.hundredBillCount = hundredBillCount;
        this.status = status;
    }

    /** 機台目前總存鈔金額（對應 Class Diagram 的 cashReserved） */
    public long getCashReserved() {
        return thousandBillCount * 1000L + hundredBillCount * 100L;
    }

    /** 計算這次提款需要的鈔票組合；若庫存不足回傳空集合 */
    public List<CashNote> planCashBundle(long amount, boolean exchangeHundredBills) {
        if (!"ONLINE".equalsIgnoreCase(status) || amount <= 0 || amount % 100 != 0) {
            return List.of();
        }
        int neededThousands = (int) (amount / 1000L);
        int neededHundreds = (int) ((amount % 1000L) / 100L);

        // 換百鈔選項：將其中 1 張千元鈔換成 10 張百元鈔
        if (exchangeHundredBills && neededThousands > 0) {
            neededThousands -= 1;
            neededHundreds += 10;
        }

        if (neededThousands > thousandBillCount || neededHundreds > hundredBillCount) {
            return List.of();
        }

        List<CashNote> bundle = new ArrayList<>();
        if (neededThousands > 0) bundle.add(new CashNote(1000, neededThousands));
        if (neededHundreds > 0) bundle.add(new CashNote(100, neededHundreds));
        return List.copyOf(bundle);
    }

    /** 檢查目前庫存是否足以吐鈔 (BR-05) */
    public boolean canDispense(long amount, boolean exchangeHundredBills) {
        return !planCashBundle(amount, exchangeHundredBills).isEmpty();
    }

    /** 實際扣除機台鈔票庫存 */
    public List<CashNote> dispenseCash(long amount, boolean exchangeHundredBills) {
        List<CashNote> bundle = planCashBundle(amount, exchangeHundredBills);
        if (bundle.isEmpty()) {
            return List.of();
        }
        for (CashNote note : bundle) {
            if (note.denomination() == 1000) {
                this.thousandBillCount -= note.count();
            } else if (note.denomination() == 100) {
                this.hundredBillCount -= note.count();
            }
        }
        if (getCashReserved() == 0) {
            this.status = "OUT_OF_CASH";
        }
        return bundle;
    }

    public String getAtmId() { return atmId; }
    public void setAtmId(String atmId) { this.atmId = atmId; }

    public int getThousandBillCount() { return thousandBillCount; }
    public void setThousandBillCount(int thousandBillCount) { this.thousandBillCount = thousandBillCount; }

    public int getHundredBillCount() { return hundredBillCount; }
    public void setHundredBillCount(int hundredBillCount) { this.hundredBillCount = hundredBillCount; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}