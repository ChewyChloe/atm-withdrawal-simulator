package edu.atm.service;

import edu.atm.model.Account;
import edu.atm.model.AtmCard;
import edu.atm.model.CashDispenser;
import edu.atm.repository.AtmDataStore;
import org.springframework.stereotype.Service;

/**
 * 對應 CRC Card 5: AuthenticationService & REQ1 / BR-02 / BR-07 / UC-01 S-1
 */
@Service
public class AuthenticationService {
    public static final int MAX_FAIL_COUNT = 1; // 新版 BR-02：連續錯誤 1 次即鎖卡並退卡
    public static final String ATM_ID = CashDispenser.DEFAULT_ATM_ID;

    private final AtmDataStore dataStore;

    public enum AuthStatus {
        SUCCESS,
        INVALID_PIN,
        CARD_LOCKED,
        CARD_NOT_FOUND
    }

    public record AuthResult(
            AuthStatus status,
            AtmCard card,
            Account account,
            int remainingAttempts,
            String message
    ) {}

    public AuthenticationService(AtmDataStore dataStore) {
        this.dataStore = dataStore;
    }

    /** 驗證卡片與 PIN，並將錯誤次數與鎖卡狀態持久化至資料庫（依 BR-07 不寫入 TransactionRecord） */
    public AuthResult verifyPassword(String cardId, String rawPin) {
        AtmCard card = dataStore.findCardById(cardId).orElse(null);
        if (card == null) {
            return new AuthResult(AuthStatus.CARD_NOT_FOUND, null, null, 0, "找不到對應的金融卡。");
        }

        if (card.isLocked()) {
            return new AuthResult(AuthStatus.CARD_LOCKED, card, null, 0, "卡片已鎖定，請洽發卡銀行。");
        }

        if (card.verifyPin(rawPin)) {
            card.resetFailCount();
            card = dataStore.saveCard(card);
            Account account = dataStore.findAccountByNumber(card.getAccountNumber()).orElse(null);
            return new AuthResult(AuthStatus.SUCCESS, card, account, MAX_FAIL_COUNT, "驗證成功。");
        }

        // PIN 錯誤：累計次數並寫回資料庫；達上限（1 次）立即鎖卡並退卡 (UC-01 4a1 / BR-02)
        card.incrementFailCount();
        int remaining = Math.max(0, MAX_FAIL_COUNT - card.getFailCount());

        if (card.getFailCount() >= MAX_FAIL_COUNT) {
            card.lockCard();
            card = dataStore.saveCard(card);
            return new AuthResult(
                    AuthStatus.CARD_LOCKED,
                    card,
                    null,
                    0,
                    "密碼錯誤，卡片已鎖定並退卡。"
            );
        }

        card = dataStore.saveCard(card);
        return new AuthResult(
                AuthStatus.INVALID_PIN,
                card,
                null,
                remaining,
                "密碼錯誤，剩餘嘗試次數：" + remaining + " 次。"
        );
    }
}