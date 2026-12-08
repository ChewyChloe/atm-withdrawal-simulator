package edu.atm.service;

import edu.atm.model.Account;
import edu.atm.model.AtmCard;
import edu.atm.repository.AtmDataStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class AtmCoreLogicTest {

    private AtmDataStore dataStore;
    private AuthenticationService authService;
    private DailyLimitPolicy dailyLimitPolicy;
    private BalanceService balanceService;
    private WithdrawalService withdrawalService;

    @BeforeEach
    void setUp() {
        dataStore = new AtmDataStore(null);
        dailyLimitPolicy = new DailyLimitPolicy();
        authService = new AuthenticationService(dataStore);
        balanceService = new BalanceService(dataStore, dailyLimitPolicy);
        withdrawalService = new WithdrawalService(dataStore, dailyLimitPolicy);
    }

    @Test
    void br02_br07_wrongPinOnceShouldLockCardImmediatelyWithoutTransactionRecord() {
        // 新版 BR-02：連續錯誤 1 次即鎖卡並退卡；新版 BR-07：非提款不產生 TransactionRecord
        var fail1 = authService.verifyPassword("soil", "0000");
        assertEquals(AuthenticationService.AuthStatus.CARD_LOCKED, fail1.status());
        assertEquals(0, fail1.remainingAttempts());
        assertTrue(dataStore.findCardById("soil").orElseThrow().isLocked());
        assertTrue(dataStore.getTransactionRecords().isEmpty());

        // 鎖卡後就算輸入正確 PIN 也不能登入
        var afterLock = authService.verifyPassword("soil", "1234");
        assertEquals(AuthenticationService.AuthStatus.CARD_LOCKED, afterLock.status());
    }

    @Test
    void br01_dailyLimit20000ShouldBlockAndResetNextDay() {
        var auth = authService.verifyPassword("soil", "1234");
        AtmCard card = auth.card();
        Account account = auth.account();
        LocalDate day1 = LocalDate.of(2026, 12, 4);
        LocalDate day2 = day1.plusDays(1);

        // 第一筆提領 15,000 成功
        var first = withdrawalService.completeWithdrawal(card, account, 15_000L, false, true, day1);
        assertTrue(first.success());
        assertEquals(35_000L, account.getBalance());
        assertEquals(5_000L, dailyLimitPolicy.calculateRemaining(account, day1));

        // 同日再領 6,000 -> 累計 21,000 超過每日 20,000 上限
        var blocked = withdrawalService.validateWithdrawal(account, 6_000L, false, day1);
        assertEquals(WithdrawalService.ValidationStatus.EXCEEDS_DAILY_LIMIT, blocked.status());

        // 隔日自動歸零，提領 6,000 成功
        var nextDay = withdrawalService.completeWithdrawal(card, account, 6_000L, false, true, day2);
        assertTrue(nextDay.success());
        assertEquals(29_000L, account.getBalance());
    }

    @Test
    void br03_cannotDispenseCashBeforeCardIsTaken() {
        var auth = authService.verifyPassword("soil", "1234");
        var outcome = withdrawalService.completeWithdrawal(auth.card(), auth.account(), 1_000L, false, false);
        assertFalse(outcome.success());
        assertEquals(WithdrawalService.ValidationStatus.CARD_NOT_TAKEN, outcome.status());
        assertEquals(50_000L, auth.account().getBalance());
    }

    @Test
    void br04_frozenAccountShouldBeRejected() {
        var auth = authService.verifyPassword("frozen", "1234");
        assertEquals(AuthenticationService.AuthStatus.SUCCESS, auth.status());

        var validation = withdrawalService.validateWithdrawal(auth.account(), 1_000L, false);
        assertEquals(WithdrawalService.ValidationStatus.ABNORMAL_ACCOUNT, validation.status());
    }

    @Test
    void uc01_s2_smallBillExchangeAndFallbackWhenHundredBillsRunOut() {
        var auth = authService.verifyPassword("soil", "1234");

        // 正常換百鈔：提領 2,000 -> 1 張千鈔 + 10 張百鈔
        var withSmall = withdrawalService.validateWithdrawal(auth.account(), 2_000L, true);
        assertTrue(withSmall.isValid());
        assertTrue(withSmall.effectiveExchangeHundredBills());
        assertEquals(2, withSmall.plannedBundle().size());

        // 模擬機台百元鈔只剩 2 張（不足以換 10 張百鈔），自動降級一般出鈔並提示
        dataStore.getCashDispenser().setHundredBillCount(2);
        var fallback = withdrawalService.validateWithdrawal(auth.account(), 2_000L, true);
        assertTrue(fallback.isValid());
        assertFalse(fallback.effectiveExchangeHundredBills());
        assertTrue(fallback.smallBillFallbackNotice());
    }

    @Test
    void req2_br07_balanceInquiryShouldGenerateReceiptWithoutTransactionRecord() {
        var auth = authService.verifyPassword("ridge", "1234");
        var balance = balanceService.checkBalance(auth.account());
        assertEquals(12_000L, balance.balance());

        String receiptText = balanceService.generateBalanceReceipt(auth.account());
        assertTrue(receiptText.contains("0000****2027"));
        assertTrue(receiptText.contains("12000"));
        // 依 BR-07 查詢餘額不產生任何交易紀錄
        assertTrue(dataStore.getTransactionRecords().isEmpty());
    }

    @Test
    void br06_interbankCardShouldNotBeDistinguishedFromOwnCard() {
        var auth = authService.verifyPassword("ridge", "1234");
        var outcome = withdrawalService.completeWithdrawal(auth.card(), auth.account(), 2_000L, false, true);
        assertTrue(outcome.success());
        assertEquals(0L, outcome.record().getFee());
        assertEquals("WITHDRAWAL", outcome.record().getTransactionType());
    }

    @Test
    void jsonPersistenceShouldRetainBalanceAndRecordsAfterReload(@TempDir Path tempDir) {
        Path jsonFile = tempDir.resolve("atm-data.json");

        AtmDataStore store1 = new AtmDataStore(jsonFile);
        WithdrawalService service1 = new WithdrawalService(store1, new DailyLimitPolicy());
        AtmCard card = store1.findCardById("soil").orElseThrow();
        Account account = store1.findAccountByNumber(card.getAccountNumber()).orElseThrow();

        var outcome = service1.completeWithdrawal(card, account, 3_000L, true, true);
        assertTrue(outcome.success());

        AtmDataStore store2 = new AtmDataStore(jsonFile);
        Account reloadedAccount = store2.findAccountByNumber("000012342026").orElseThrow();
        assertEquals(47_000L, reloadedAccount.getBalance());
        assertEquals(1, store2.getTransactionRecords().size());
        assertTrue(store2.getTransactionRecords().get(0).isExchangeHundredBills());
    }
}