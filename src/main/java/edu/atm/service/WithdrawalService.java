package edu.atm.service;

import edu.atm.model.Account;
import edu.atm.model.AtmCard;
import edu.atm.model.CashDispenser;
import edu.atm.model.TransactionRecord;
import edu.atm.repository.AtmDataStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.List;

/**
 * 對應 Use Case "Withdraw Cash" (UC-01) 與 Activity / Sequence Diagram 核心邏輯
 */
@Service
public class WithdrawalService {
    public static final String ATM_ID = "ATM-DEMO-01";
    public static final String OPERATOR_BANK_CODE = "DEMO-01";
    public static final long INTERBANK_FEE = 0L;

    private final AtmDataStore dataStore;
    private final DailyLimitPolicy dailyLimitPolicy;
    private TransactionTemplate transactions;

    @Autowired
    void configureTransactions(PlatformTransactionManager manager) {
        transactions = new TransactionTemplate(manager);
    }

    private <T> T inTransaction(Supplier<T> operation) {
        return transactions == null ? operation.get() : transactions.execute(status -> operation.get());
    }

    record PreparedWithdrawal(ValidationResult validation, TransactionRecord record,
                              LocalDate debitDate, LocalDate previousDate, long previousDailyAmount,
                              LocalDateTime previousWithdrawalTime, LocalDateTime debitTime) {}


    public enum ValidationStatus {
        OK,
        ABNORMAL_ACCOUNT,             // BR-04 / UC-01 8a3
        INVALID_AMOUNT,               // 非正整數或非百元倍數
        EXCEEDS_PER_TRANSACTION_LIMIT,// 超過個人／身份單筆提款上限
        EXCEEDS_DAILY_LIMIT,          // BR-01 / UC-01 8a2
        INSUFFICIENT_BALANCE,         // UC-01 8a1
        INSUFFICIENT_ATM_CASH,        // BR-05 / UC-01 8a4
        CARD_NOT_TAKEN                // BR-03 / UC-01 11a1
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
     * 第一段：提款前置檢核（不改動資料庫）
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

        // 3. 個人單筆提款上限檢查（依使用者身份／卡片資格設定）
        if (!account.checkPerTransactionLimit(amount)) {
            return new ValidationResult(ValidationStatus.EXCEEDS_PER_TRANSACTION_LIMIT, false, false, 0L, List.of(),
                    "超過本帳戶單筆提款上限：" + account.getPerTransactionLimit() + " 元。");
        }

        // 4. 每日累計限額檢查 (BR-01 / 8a2)
        if (!dailyLimitPolicy.checkLimit(account, amount, today)) {
            long remaining = dailyLimitPolicy.calculateRemaining(account, today);
            return new ValidationResult(ValidationStatus.EXCEEDS_DAILY_LIMIT, false, false, 0L, List.of(),
                    "超過每日提款限額，今日剩餘額度：" + remaining + " 元。");
        }

        // 5. 帳戶餘額檢查 (8a1)
        long fee = calculateFee(account);
        if (!account.checkBalance(amount + fee)) {
            return new ValidationResult(ValidationStatus.INSUFFICIENT_BALANCE, false, false, fee, List.of(),
                    "帳戶餘額不足。");
        }

        // 6. ATM 現鈔與百鈔兌換檢查 (BR-05 / 8a4 / S-2)
        CashDispenser dispenser = dataStore.getCashDispenser();
        if (requestHundredBills) {
            List<CashDispenser.CashNote> smallBillBundle = dispenser.planCashBundle(amount, true);
            if (!smallBillBundle.isEmpty()) {
                return new ValidationResult(ValidationStatus.OK, true, false, fee, smallBillBundle, "檢核通過（含換百鈔）。");
            }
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

    /** Compatibility entry point for callers that already confirmed collection. */
    public synchronized WithdrawalOutcome completeWithdrawal(
            AtmCard card, Account account, long amount,
            boolean requestHundredBills, boolean cardConfirmedTaken, LocalDate today) {
        if (!cardConfirmedTaken) {
            return new WithdrawalOutcome(false, ValidationStatus.CARD_NOT_TAKEN, List.of(), null,
                    account != null ? account.getBalance() : 0L,
                    "必須先退卡並確認取卡後才能吐鈔。");
        }
        var prepared = prepareWithdrawal(card, account, amount, requestHundredBills, today);
        if (prepared.record() == null) {
            return new WithdrawalOutcome(false, prepared.validation().status(), List.of(), null,
                    account != null ? account.getBalance() : 0L, prepared.validation().message());
        }
        return dispensePrepared(prepared);
    }

    /** Debit and create a pending record before the session ejects the card. */
    synchronized PreparedWithdrawal prepareWithdrawal(AtmCard card, Account account, long amount,
                                                       boolean exchange, LocalDate today) {
        return inTransaction(() -> {
            Account stored = account == null ? null : dataStore.findAccountByNumber(account.getAccountNumber()).orElse(null);
            var check = validateWithdrawal(stored, amount, exchange, today);
            if (!check.isValid()) return new PreparedWithdrawal(check, null, today, null, 0, null, null);

            var previousDate = stored.getLastWithdrawalDate();
            var previousTime = stored.getLastWithdrawalTime();
            long previousDailyAmount = stored.getDailyWithdrawnAmount();
            if (!stored.deductBalance(amount, check.fee(), today)) {
                var rejected = new ValidationResult(ValidationStatus.INSUFFICIENT_BALANCE, false,
                        false, check.fee(), List.of(), "扣款失敗，請重新確認帳戶狀態與餘額。");
                return new PreparedWithdrawal(rejected, null, today, null, 0, null, null);
            }
            // Match H2 TIMESTAMP precision so the saved debit can be compared during reversal.
            var debitTime = stored.getLastWithdrawalTime().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
            stored.setLastWithdrawalTime(debitTime);
            var txType = OPERATOR_BANK_CODE.equalsIgnoreCase(stored.getBankCode()) ? "WITHDRAWAL" : "INTERBANK_WITHDRAWAL";
            var record = TransactionRecord.createRecord(dataStore.nextTransactionId(), ATM_ID, card.getCardNumber(),
                    stored.getAccountNumber(), amount, check.fee(), txType, check.effectiveExchangeHundredBills(),
                    "PENDING", card.getFailCount());
            dataStore.saveAccount(stored);
            record = dataStore.addTransactionRecord(record);
            return new PreparedWithdrawal(check, record, today, previousDate, previousDailyAmount, previousTime, debitTime);
        });
    }

    /** The session calls this only after it accepted takeCard. */
    synchronized WithdrawalOutcome dispensePrepared(PreparedWithdrawal prepared) {
        return inTransaction(() -> {
            var record = pendingRecord(prepared);
            if (record == null) {
                return new WithdrawalOutcome(false, ValidationStatus.CARD_NOT_TAKEN, List.of(), null, 0,
                        "本次提款已結束。");
            }
            var account = dataStore.findAccountByNumber(record.getAccountNumber()).orElseThrow();
            var dispenser = dataStore.getCashDispenser();
            var notes = dispenser.dispenseCash(record.getAmount(), prepared.validation().effectiveExchangeHundredBills());
            if (notes.isEmpty()) {
                reverseBeforeDispense(prepared, record, account);
                return new WithdrawalOutcome(false, ValidationStatus.INSUFFICIENT_ATM_CASH, List.of(), record,
                        account.getBalance(), "ATM 無法吐鈔，本次扣款已退回。");
            }
            dataStore.saveDispenser(dispenser);
            record.setResult("SUCCESS");
            dataStore.saveTransactionRecord(record);
            return new WithdrawalOutcome(true, ValidationStatus.OK, notes, record,
                    account.getBalance(), "交易完成，請取走您的現金。");
        });
    }

    synchronized void cancelBeforeDispense(PreparedWithdrawal prepared) {
        if (prepared == null) return;
        inTransaction(() -> {
            var record = pendingRecord(prepared);
            if (record != null) {
                var account = dataStore.findAccountByNumber(record.getAccountNumber()).orElseThrow();
                reverseBeforeDispense(prepared, record, account);
            }
            return null;
        });
    }

    private TransactionRecord pendingRecord(PreparedWithdrawal prepared) {
        var original = prepared.record();
        return dataStore.findTransactionById(original.getTransactionId())
                .filter(record -> original.getReference().equals(record.getReference()) && "PENDING".equals(record.getResult()))
                .orElse(null);
    }

    private void reverseBeforeDispense(PreparedWithdrawal prepared, TransactionRecord record, Account account) {
        account.setBalance(account.getBalance() + record.getAmount() + record.getFee());
        if (Objects.equals(account.getLastWithdrawalDate(), prepared.debitDate())) {
            // Restore the previous history only when no later withdrawal advanced it.
            if (Objects.equals(account.getLastWithdrawalTime(), prepared.debitTime())
                    && account.getDailyWithdrawnAmount() == record.getAmount()
                        + (Objects.equals(prepared.previousDate(), prepared.debitDate()) ? prepared.previousDailyAmount() : 0)) {
                account.setDailyWithdrawnAmount(prepared.previousDailyAmount());
                account.setLastWithdrawalDate(prepared.previousDate());
                account.setLastWithdrawalTime(prepared.previousWithdrawalTime());
            } else {
                account.setDailyWithdrawnAmount(account.getDailyWithdrawnAmount() - record.getAmount());
            }
        }
        dataStore.saveAccount(account);
        record.setResult("FAILED");
        dataStore.saveTransactionRecord(record);
    }

    /** 標記收據已列印並更新資料庫中的交易紀錄 (REQ4) */
    public String printReceipt(TransactionRecord record, Account account) {
        if (record == null || account == null) {
            return "";
        }
        String receiptText = record.generateReceipt(account.getBalance());
        dataStore.saveTransactionRecord(record);
        return receiptText;
    }
}