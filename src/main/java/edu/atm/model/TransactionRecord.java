package edu.atm.model;

import java.time.LocalDateTime;
import java.util.UUID;

public class TransactionRecord {
    private Long transactionId;
    private String reference;              // UUID，對齊前端收據編號
    private String atmId;
    private String cardNumber;
    private String accountNumber;
    private LocalDateTime transactionTime;
    private long amount;
    private long fee;
    private String transactionType;        // "WITHDRAWAL", "BALANCE_INQUIRY", "AUTH_FAILED"
    private boolean exchangeHundredBills;
    private boolean receiptPrinted;
    private String result;                 // "SUCCESS", "FAILED"
    private int failedAttemptCount;

    public TransactionRecord() {}

    public static TransactionRecord createRecord(
            Long transactionId, String atmId, String cardNumber, String accountNumber,
            long amount, long fee, String transactionType,
            boolean exchangeHundredBills, String result, int failedAttemptCount) {
        TransactionRecord record = new TransactionRecord();
        record.transactionId = transactionId;
        record.reference = UUID.randomUUID().toString();
        record.atmId = atmId;
        record.cardNumber = cardNumber;
        record.accountNumber = accountNumber;
        record.transactionTime = LocalDateTime.now();
        record.amount = amount;
        record.fee = fee;
        record.transactionType = transactionType;
        record.exchangeHundredBills = exchangeHundredBills;
        record.receiptPrinted = false;
        record.result = result;
        record.failedAttemptCount = failedAttemptCount;
        return record;
    }

    public String generateReceipt(long availableBalance) {
        this.receiptPrinted = true;
        return String.format(
                "ATM: %s | 交易序號: %s | 類型: %s | 金額: %d | 手續費: %d | 餘額: %d | 結果: %s",
                atmId, reference, transactionType, amount, fee, availableBalance, result
        );
    }

    public Long getTransactionId() { return transactionId; }
    public void setTransactionId(Long transactionId) { this.transactionId = transactionId; }

    public String getReference() { return reference; }
    public void setReference(String reference) { this.reference = reference; }

    public String getAtmId() { return atmId; }
    public void setAtmId(String atmId) { this.atmId = atmId; }

    public String getCardNumber() { return cardNumber; }
    public void setCardNumber(String cardNumber) { this.cardNumber = cardNumber; }

    public String getAccountNumber() { return accountNumber; }
    public void setAccountNumber(String accountNumber) { this.accountNumber = accountNumber; }

    public LocalDateTime getTransactionTime() { return transactionTime; }
    public void setTransactionTime(LocalDateTime transactionTime) { this.transactionTime = transactionTime; }

    public long getAmount() { return amount; }
    public void setAmount(long amount) { this.amount = amount; }

    public long getFee() { return fee; }
    public void setFee(long fee) { this.fee = fee; }

    public String getTransactionType() { return transactionType; }
    public void setTransactionType(String transactionType) { this.transactionType = transactionType; }

    public boolean isExchangeHundredBills() { return exchangeHundredBills; }
    public void setExchangeHundredBills(boolean exchangeHundredBills) { this.exchangeHundredBills = exchangeHundredBills; }

    public boolean isReceiptPrinted() { return receiptPrinted; }
    public void setReceiptPrinted(boolean receiptPrinted) { this.receiptPrinted = receiptPrinted; }

    public String getResult() { return result; }
    public void setResult(String result) { this.result = result; }

    public int getFailedAttemptCount() { return failedAttemptCount; }
    public void setFailedAttemptCount(int failedAttemptCount) { this.failedAttemptCount = failedAttemptCount; }
}