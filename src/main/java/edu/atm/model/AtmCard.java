package edu.atm.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

public class AtmCard {
    private String cardId;          // 對應前端卡片 ID，例如 "soil", "ridge"
    private String cardNumber;      // 卡號 {PK}
    private String pinHash;         // SHA-256 雜湊後的 PIN
    private String cardStatus;      // "ACTIVE", "LOCKED"
    private int failCount;          // 連續輸入錯誤次數 (BR-02)
    private String accountNumber;   // 連結的帳戶號碼

    public AtmCard() {}

    public AtmCard(String cardId, String cardNumber, String rawPin, String cardStatus, String accountNumber) {
        this.cardId = cardId;
        this.cardNumber = cardNumber;
        this.pinHash = hashPin(rawPin);
        this.cardStatus = cardStatus;
        this.failCount = 0;
        this.accountNumber = accountNumber;
    }

    /** 使用 Java 內建 SHA-256 產生 PIN 雜湊值 */
    public static String hashPin(String rawPin) {
        if (rawPin == null) return "";
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] encoded = digest.digest(rawPin.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(encoded);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 演算法不可用", e);
        }
    }

    public boolean isLocked() {
        return "LOCKED".equalsIgnoreCase(cardStatus);
    }

    /** 驗證 PIN 碼是否相符 */
    public boolean verifyPin(String rawPin) {
        if (isLocked() || rawPin == null) return false;
        return this.pinHash != null && this.pinHash.equals(hashPin(rawPin));
    }

    public void incrementFailCount() {
        this.failCount++;
    }

    public void resetFailCount() {
        this.failCount = 0;
    }

    public void lockCard() {
        this.cardStatus = "LOCKED";
    }

    public boolean ejectCard() {
        return true;
    }

    public String getCardId() { return cardId; }
    public void setCardId(String cardId) { this.cardId = cardId; }

    public String getCardNumber() { return cardNumber; }
    public void setCardNumber(String cardNumber) { this.cardNumber = cardNumber; }

    public String getPinHash() { return pinHash; }
    public void setPinHash(String pinHash) { this.pinHash = pinHash; }

    public String getCardStatus() { return cardStatus; }
    public void setCardStatus(String cardStatus) { this.cardStatus = cardStatus; }

    public int getFailCount() { return failCount; }
    public void setFailCount(int failCount) { this.failCount = failCount; }

    public String getAccountNumber() { return accountNumber; }
    public void setAccountNumber(String accountNumber) { this.accountNumber = accountNumber; }
}