package edu.atm.service;

import edu.atm.model.Account;
import edu.atm.model.AtmCard;
import edu.atm.model.TransactionRecord;
import edu.atm.repository.AtmDataStore;
import org.springframework.stereotype.Service;

import java.time.LocalDate;

/**
 * 對應 Use Case "Check Balance" & REQ2
 */
@Service
public class BalanceService {
    public static final String ATM_ID = "ATM-DEMO-01";

    private final AtmDataStore dataStore;
    private final DailyLimitPolicy dailyLimitPolicy;

    public record BalanceResult(
            long balance,
            long dailyLimit,
            long dailyRemaining,
            String maskedAccount,
            String receiptText
    ) {}

    public BalanceService(AtmDataStore dataStore, DailyLimitPolicy dailyLimitPolicy) {
        this.dataStore = dataStore;
        this.dailyLimitPolicy = dailyLimitPolicy;
    }

    public BalanceResult checkBalance(Account account) {
        return checkBalance(account, LocalDate.now());
    }

    public BalanceResult checkBalance(Account account, LocalDate today) {
        if (account == null) {
            throw new IllegalArgumentException("帳戶資料不存在。");
        }
        long remaining = dailyLimitPolicy.calculateRemaining(account, today);
        return new BalanceResult(
                account.getBalance(),
                account.getDailyLimit(),
                remaining,
                account.getMaskedAccountNumber(),
                account.generateBalanceReceipt()
        );
    }

    /** 對應 Sequence Diagram (Check Balance) 的 opt [Print Receipt] */
    public TransactionRecord createBalanceInquiryReceipt(AtmCard card, Account account) {
        TransactionRecord record = TransactionRecord.createRecord(
                dataStore.nextTransactionId(),
                ATM_ID,
                card.getCardNumber(),
                account.getAccountNumber(),
                0L,
                0L,
                "BALANCE_INQUIRY",
                false,
                "SUCCESS",
                card.getFailCount()
        );
        record.generateReceipt(account.getBalance());
        dataStore.addTransactionRecord(record);
        return record;
    }
}