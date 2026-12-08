package edu.atm.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Entity
@Table(name = "accounts", uniqueConstraints =
        @UniqueConstraint(name = "uk_accounts_customer_id", columnNames = "customer_id"))
public class Account {
    public static final long DEFAULT_DAILY_LIMIT = 20_000L; // BR-01 預設每日上限

    @Id
    @Column(length = 32)
    private String accountNumber;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @JsonIgnore
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_accounts_customer"))
    private Customer customer;

    @Column(nullable = false, length = 16)
    private String bankCode;        // 例如 "DEMO-01"(本行) 或 "DEMO-02"(他行)

    @Column(nullable = false, length = 16)
    private String accountStatus;   // "ACTIVE", "FROZEN", "CLOSED"

    private long balance;
    private long dailyLimit;          // 每日累計提款上限
    private long perTransactionLimit; // 每人／各身份的單筆提款上限
    private long dailyWithdrawnAmount;
    private LocalDate lastWithdrawalDate;
    private LocalDateTime lastWithdrawalTime; // 精確提款時間（對應 CRC Card 2）

    public Account() {}

    /** 保留相容建構子：單筆上限預設等同單日上限 */
    public Account(String accountNumber, Long customerId, String bankCode,
                   String accountStatus, long balance, long dailyLimit,
                   long dailyWithdrawnAmount, LocalDate lastWithdrawalDate) {
        this(accountNumber, customerId, bankCode, accountStatus, balance,
                dailyLimit, dailyLimit, dailyWithdrawnAmount, lastWithdrawalDate, null);
    }

    public Account(String accountNumber, Long customerId, String bankCode,
                   String accountStatus, long balance, long dailyLimit,
                   long perTransactionLimit, long dailyWithdrawnAmount,
                   LocalDate lastWithdrawalDate, LocalDateTime lastWithdrawalTime) {
        this.accountNumber = accountNumber;
        this.customerId = customerId;
        this.bankCode = bankCode;
        this.accountStatus = accountStatus;
        this.balance = balance;
        this.dailyLimit = dailyLimit;
        this.perTransactionLimit = perTransactionLimit;
        this.dailyWithdrawnAmount = dailyWithdrawnAmount;
        this.lastWithdrawalDate = lastWithdrawalDate;
        this.lastWithdrawalTime = lastWithdrawalTime;
    }

    /** 檢查帳戶狀態是否正常 (BR-04) */
    public boolean isStatusNormal() {
        return "ACTIVE".equalsIgnoreCase(accountStatus);
    }

    /** 檢查是否符合該帳戶的單筆提款上限 */
    public boolean checkPerTransactionLimit(long amount) {
        return amount > 0 && amount <= perTransactionLimit;
    }

    /** 取得「今日」已提領金額（跨日自動視為 0） */
    public long getEffectiveDailyWithdrawn(LocalDate today) {
        if (lastWithdrawalDate == null || !lastWithdrawalDate.equals(today)) {
            return 0L;
        }
        return dailyWithdrawnAmount;
    }

    /** 檢查是否未超過每日提款限額 (BR-01) */
    public boolean checkDailyLimit(long amount, LocalDate today) {
        if (amount <= 0) return false;
        return getEffectiveDailyWithdrawn(today) + amount <= dailyLimit;
    }

    /** 檢查餘額是否足夠（含手續費） */
    public boolean checkBalance(long totalAmount) {
        return totalAmount > 0 && balance >= totalAmount;
    }

    /** 扣款並更新今日累計提領金額與精確提款時間 */
    public boolean deductBalance(long withdrawAmount, long fee, LocalDate today) {
        long totalDebit = withdrawAmount + fee;
        if (!isStatusNormal()
                || !checkPerTransactionLimit(withdrawAmount)
                || !checkDailyLimit(withdrawAmount, today)
                || !checkBalance(totalDebit)) {
            return false;
        }
        long effectiveToday = getEffectiveDailyWithdrawn(today);
        this.balance -= totalDebit;
        this.dailyWithdrawnAmount = effectiveToday + withdrawAmount;
        this.lastWithdrawalDate = today;
        this.lastWithdrawalTime = LocalDateTime.of(today, LocalTime.now());
        return true;
    }

    /** 產生遮罩帳號供收據顯示（如 0000****2026） */
    public String getMaskedAccountNumber() {
        if (accountNumber == null || accountNumber.length() < 8) return accountNumber;
        return accountNumber.substring(0, 4) + "****" + accountNumber.substring(accountNumber.length() - 4);
    }

    /** 對應 Sequence Diagram (Check Balance) 的 generateBalanceReceipt() */
    public String generateBalanceReceipt() {
        return String.format("帳號: %s | 可用餘額: %d TWD | 單筆上限: %d TWD | 今日剩餘額度: %d TWD",
                getMaskedAccountNumber(), balance, perTransactionLimit,
                Math.max(0L, dailyLimit - getEffectiveDailyWithdrawn(LocalDate.now())));
    }

    public String getAccountNumber() { return accountNumber; }
    public void setAccountNumber(String accountNumber) { this.accountNumber = accountNumber; }

    public Long getCustomerId() { return customerId; }
    public void setCustomerId(Long customerId) { this.customerId = customerId; }

    public String getBankCode() { return bankCode; }
    public void setBankCode(String bankCode) { this.bankCode = bankCode; }

    public String getAccountStatus() { return accountStatus; }
    public void setAccountStatus(String accountStatus) { this.accountStatus = accountStatus; }

    public long getBalance() { return balance; }
    public void setBalance(long balance) { this.balance = balance; }

    public long getDailyLimit() { return dailyLimit; }
    public void setDailyLimit(long dailyLimit) { this.dailyLimit = dailyLimit; }

    public long getPerTransactionLimit() { return perTransactionLimit; }
    public void setPerTransactionLimit(long perTransactionLimit) { this.perTransactionLimit = perTransactionLimit; }

    public long getDailyWithdrawnAmount() { return dailyWithdrawnAmount; }
    public void setDailyWithdrawnAmount(long dailyWithdrawnAmount) { this.dailyWithdrawnAmount = dailyWithdrawnAmount; }

    public LocalDate getLastWithdrawalDate() { return lastWithdrawalDate; }
    public void setLastWithdrawalDate(LocalDate lastWithdrawalDate) { this.lastWithdrawalDate = lastWithdrawalDate; }

    public LocalDateTime getLastWithdrawalTime() { return lastWithdrawalTime; }
    public void setLastWithdrawalTime(LocalDateTime lastWithdrawalTime) { this.lastWithdrawalTime = lastWithdrawalTime; }
}