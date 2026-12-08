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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

@Entity
@Table(name = "atm_cards")
public class AtmCard {
    @Id
    @Column(length = 32)
    private String cardNumber;      // 卡號 {PK}

    @Column(nullable = false, unique = true, length = 32)
    private String cardId;          // 對應前端卡片 ID，例如 "soil", "ridge", "frozen"

    @Column(nullable = false, length = 64)
    private String pinHash;         // SHA-256 雜湊後的 PIN

    @Column(nullable = false, length = 16)
    private String cardStatus;      // "ACTIVE", "LOCKED"

    private int failCount;          // 連續輸入錯誤次數 (BR-02)

    @Column(name = "account_number", nullable = false, unique = true, length = 32)
    private String accountNumber;   // 連結的帳戶號碼（對應類別圖 1 對 1 綁定）

    @JsonIgnore
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "account_number", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_atm_cards_account"))
    private Account account;  // 連結的帳戶號碼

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

    /** 變更密碼並重新計算雜湊值 */
    public void changePin(String newRawPin) {
        if (newRawPin == null || !newRawPin.matches("[0-9]{4,12}")) {
            throw new IllegalArgumentException("新密碼必須為 4 至 12 位數字。");
        }
        this.pinHash = hashPin(newRawPin);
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

    public void unlockCard() {
        this.cardStatus = "ACTIVE";
        this.failCount = 0;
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