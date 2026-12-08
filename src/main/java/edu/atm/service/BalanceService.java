package edu.atm.service;

import edu.atm.model.Account;
import org.springframework.stereotype.Service;

import java.time.LocalDate;

/**
 * 對應 Use Case "Check Balance" & REQ2
 */
@Service
public class BalanceService {
    private final DailyLimitPolicy dailyLimitPolicy;

    public record BalanceResult(
            long balance,
            long dailyLimit,
            long dailyRemaining,
            String maskedAccount,
            String receiptText
    ) {}

    public BalanceService(DailyLimitPolicy dailyLimitPolicy) {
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
}
