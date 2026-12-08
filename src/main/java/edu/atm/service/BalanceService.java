package edu.atm.service;

import edu.atm.model.Account;
import edu.atm.model.CashDispenser;
import edu.atm.repository.AtmDataStore;
import org.springframework.stereotype.Service;

import java.time.LocalDate;

/**
 * 對應 Use Case "Check Balance" & REQ2 / BR-07（唯讀操作，不產生 TransactionRecord）
 */
@Service
public class BalanceService {
    public static final String ATM_ID = CashDispenser.DEFAULT_ATM_ID;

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

    /** 對應 Sequence Diagram (Check Balance) 的 generateBalanceReceipt()（依 BR-07 不寫入交易紀錄） */
    public String generateBalanceReceipt(Account account) {
        if (account == null) {
            throw new IllegalArgumentException("帳戶資料不存在。");
        }
        return account.generateBalanceReceipt();
    }
}