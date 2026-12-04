package edu.atm.service;

import edu.atm.model.Account;
import org.springframework.stereotype.Service;

import java.time.LocalDate;

/**
 * 對應 CRC Card 7: DailyLimitPolicy & BR-01 (每日提款限額 20,000)
 */
@Service
public class DailyLimitPolicy {

    public long getFixedDailyLimit() {
        return Account.DEFAULT_DAILY_LIMIT;
    }

    /** 檢查本次提款是否仍在今日累計限額內 */
    public boolean checkLimit(Account account, long amount, LocalDate today) {
        if (account == null || amount <= 0) {
            return false;
        }
        return account.checkDailyLimit(amount, today);
    }

    /** 計算今日剩餘可提領額度 */
    public long calculateRemaining(Account account, LocalDate today) {
        if (account == null) {
            return 0L;
        }
        long usedToday = account.getEffectiveDailyWithdrawn(today);
        return Math.max(0L, account.getDailyLimit() - usedToday);
    }
}