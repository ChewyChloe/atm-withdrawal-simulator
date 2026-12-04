package edu.atm.service;

import edu.atm.model.Account;
import edu.atm.model.AtmCard;
import edu.atm.model.TransactionRecord;
import edu.atm.repository.AtmDataStore;
import org.springframework.stereotype.Service;

/**
 * 對應 CRC Card 5: AuthenticationService & REQ1 / BR-02 / UC-01 S-1
 */
@Service
public class AuthenticationService {
    public static final int MAX_FAIL_COUNT = 3; // BR-02 預設連續錯誤 3 次鎖卡
    public static final String ATM_ID = "ATM-DEMO-01";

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

    /** 驗證卡片與 PIN，並將錯誤次數與鎖卡狀態持久化至資料庫 */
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

        // PIN 錯誤：累計次數並寫回資料庫 (UC-01 4a1 / 4a2)
        card.incrementFailCount();
        int remaining = Math.max(0, MAX_FAIL_COUNT - card.getFailCount());

        if (card.getFailCount() >= MAX_FAIL_COUNT) {
            card.lockCard();
            card = dataStore.saveCard(card);
            TransactionRecord failRecord = TransactionRecord.createRecord(
                    dataStore.nextTransactionId(),
                    ATM_ID,
                    card.getCardNumber(),
                    card.getAccountNumber(),
                    0L,
                    0L,
                    "AUTH_FAILED",
                    false,
                    "CARD_LOCKED",
                    card.getFailCount()
            );
            dataStore.addTransactionRecord(failRecord);
            return new AuthResult(AuthStatus.CARD_LOCKED, card, null, 0, "密碼錯誤已達上限，卡片已鎖定並退卡。");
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