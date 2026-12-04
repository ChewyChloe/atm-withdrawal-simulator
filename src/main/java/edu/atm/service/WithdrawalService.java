package edu.atm.service;

import edu.atm.model.Account;
import edu.atm.model.AtmCard;
import edu.atm.model.CashDispenser;
import edu.atm.model.TransactionRecord;
import edu.atm.repository.AtmDataStore;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;

/**
 * 對應 Use Case "Withdraw Cash" (UC-01) 與 Activity / Sequence Diagram 核心邏輯
 */
@Service
public class WithdrawalService {
    public static final String ATM_ID = "ATM-DEMO-01";
    public static final String OPERATOR_BANK_CODE = "DEMO-01";
    // 企劃書 1.1 將跨行手續費列為 Out of Scope，預設 0；若前端展示需跨行手續費可改為 5L
    public static final long INTERBANK_FEE = 0L;

    private final AtmDataStore dataStore;
    private final DailyLimitPolicy dailyLimitPolicy;

    public enum ValidationStatus {
        OK,
        ABNORMAL_ACCOUNT,      // BR-04 / UC-01 8a3
        INVALID_AMOUNT,        // 非正整數或非百元倍數
        EXCEEDS_DAILY_LIMIT,   // BR-01 / UC-01 8a2
        INSUFFICIENT_BALANCE,  // UC-01 8a1
        INSUFFICIENT_ATM_CASH, // BR-05 / UC-01 8a4
        CARD_NOT_TAKEN         // BR-03 / UC-01 11a1
    }

    public record ValidationResult(
            ValidationStatus status,
            boolean effectiveExchangeHundredBills,
            boolean smallBillFallbackNotice,
            long fee,
            List<CashDispenser.CashNote> plannedBundle,
            String message
    ) {
        public boolean isValid() {
            return status == ValidationStatus.OK;
        }
    }

    public record WithdrawalOutcome(
            boolean success,
            ValidationStatus status,
            List<CashDispenser.CashNote> dispensedNotes,
            TransactionRecord record,
            long remainingBalance,
            String message
    ) {}

    public WithdrawalService(AtmDataStore dataStore, DailyLimitPolicy dailyLimitPolicy) {
        this.dataStore = dataStore;
        this.dailyLimitPolicy = dailyLimitPolicy;
    }

    /** 計算手續費（本行 0 元，他行依 INTERBANK_FEE 設定） */
    public long calculateFee(Account account) {
        if (account == null || OPERATOR_BANK_CODE.equalsIgnoreCase(account.getBankCode())) {
            return 0L;
        }
        return INTERBANK_FEE;
    }

    public ValidationResult validateWithdrawal(Account account, long amount, boolean requestHundredBills) {
        return validateWithdrawal(account, amount, requestHundredBills, LocalDate.now());
    }

    /**
     * 第一段：提款前置檢核（對齊 Activity Diagram 順序，不改動帳務）
     */
    public ValidationResult validateWithdrawal(
            Account account, long amount, boolean requestHundredBills, LocalDate today) {

        // 1. 帳戶狀態檢查 (BR-04 / 8a3)
        if (account == null || !account.isStatusNormal()) {
            return new ValidationResult(ValidationStatus.ABNORMAL_ACCOUNT, false, false, 0L, List.of(),
                    "帳戶狀態異常（凍結或已結清），無法提款。");
        }

        // 2. 金額格式檢查（必須為正數且為 100 元倍數）
        if (amount <= 0 || amount % 100 != 0) {
            return new ValidationResult(ValidationStatus.INVALID_AMOUNT, false, false, 0L, List.of(),
                    "提款金額必須為大於 0 且為 100 的倍數。");
        }

        // 3. 每日限額檢查 (BR-01 / 8a2)
        if (!dailyLimitPolicy.checkLimit(account, amount, today)) {
            long remaining = dailyLimitPolicy.calculateRemaining(account, today);
            return new ValidationResult(ValidationStatus.EXCEEDS_DAILY_LIMIT, false, false, 0L, List.of(),
                    "超過每日提款限額，今日剩餘額度：" + remaining + " 元。");
        }

        // 4. 帳戶餘額檢查 (8a1)
        long fee = calculateFee(account);
        if (!account.checkBalance(amount + fee)) {
            return new ValidationResult(ValidationStatus.INSUFFICIENT_BALANCE, false, false, fee, List.of(),
                    "帳戶餘額不足。");
        }

        // 5. ATM 現鈔與百鈔兌換檢查 (BR-05 / 8a4 / S-2)
        CashDispenser dispenser = dataStore.getCashDispenser();
        if (requestHundredBills) {
            List<CashDispenser.CashNote> smallBillBundle = dispenser.planCashBundle(amount, true);
            if (!smallBillBundle.isEmpty()) {
                return new ValidationResult(ValidationStatus.OK, true, false, fee, smallBillBundle, "檢核通過（含換百鈔）。");
            }
            // UC-01 S-2：若百元鈔不足，檢查能否改以一般配鈔出鈔並提示顧客
            List<CashDispenser.CashNote> standardBundle = dispenser.planCashBundle(amount, false);
            if (!standardBundle.isEmpty()) {
                return new ValidationResult(ValidationStatus.OK, false, true, fee, standardBundle,
                        "目前機台百元鈔庫存不足，將改以一般鈔票組合出鈔。");
            }
        } else {
            List<CashDispenser.CashNote> standardBundle = dispenser.planCashBundle(amount, false);
            if (!standardBundle.isEmpty()) {
                return new ValidationResult(ValidationStatus.OK, false, false, fee, standardBundle, "檢核通過。");
            }
        }

        return new ValidationResult(ValidationStatus.INSUFFICIENT_ATM_CASH, false, false, fee, List.of(),
                "ATM 機台現鈔不足，請輸入較小金額或取消交易。");
    }

    public WithdrawalOutcome completeWithdrawal(
            AtmCard card, Account account, long amount, boolean requestHundredBills, boolean cardConfirmedTaken) {
        return completeWithdrawal(card, account, amount, requestHundredBills, cardConfirmedTaken, LocalDate.now());
    }

    /**
     * 第二段：實際扣款、吐鈔與記錄交易（對應 UC-01 S-3 & S-4，並強制檢查 BR-03 先取卡再吐鈔）
     */
    public synchronized WithdrawalOutcome completeWithdrawal(
            AtmCard card, Account account, long amount,
            boolean requestHundredBills, boolean cardConfirmedTaken, LocalDate today) {

        if (!cardConfirmedTaken) {
            return new WithdrawalOutcome(false, ValidationStatus.CARD_NOT_TAKEN, List.of(), null,
                    account != null ? account.getBalance() : 0L,
                    "依安全規範（BR-03），必須先退卡並確認取卡後才能吐鈔。");
        }

        ValidationResult validation = validateWithdrawal(account, amount, requestHundredBills, today);
        if (!validation.isValid()) {
            return new WithdrawalOutcome(false, validation.status(), List.of(), null,
                    account != null ? account.getBalance() : 0L, validation.message());
        }

        boolean deducted = account.deductBalance(amount, validation.fee(), today);
        if (!deducted) {
            return new WithdrawalOutcome(false, ValidationStatus.INSUFFICIENT_BALANCE, List.of(), null,
                    account.getBalance(), "扣款失敗，請重新確認帳戶狀態與餘額。");
        }

        List<CashDispenser.CashNote> dispensedNotes = dataStore.getCashDispenser()
                .dispenseCash(amount, validation.effectiveExchangeHundredBills());

        String txType = OPERATOR_BANK_CODE.equalsIgnoreCase(account.getBankCode()) ? "WITHDRAWAL" : "INTERBANK_WITHDRAWAL";
        TransactionRecord record = TransactionRecord.createRecord(
                dataStore.nextTransactionId(),
                ATM_ID,
                card.getCardNumber(),
                account.getAccountNumber(),
                amount,
                validation.fee(),
                txType,
                validation.effectiveExchangeHundredBills(),
                "SUCCESS",
                card.getFailCount()
        );

        // 寫入交易紀錄並將更新後的帳戶餘額、今日累計與吐鈔機庫存一併存檔到 atm-data.json
        dataStore.addTransactionRecord(record);

        return new WithdrawalOutcome(true, ValidationStatus.OK, dispensedNotes, record,
                account.getBalance(), "交易完成，請取走您的現金。");
    }

    /** 標記收據已列印並更新存檔 (REQ4) */
    public String printReceipt(TransactionRecord record, Account account) {
        if (record == null || account == null) {
            return "";
        }
        String receiptText = record.generateReceipt(account.getBalance());
        dataStore.save();
        return receiptText;
    }
}