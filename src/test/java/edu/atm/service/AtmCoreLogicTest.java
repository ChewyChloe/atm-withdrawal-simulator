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
        // 傳入 null 使用純記憶體模式，確保每個測試獨立不互擾
        dataStore = new AtmDataStore(null);
        dailyLimitPolicy = new DailyLimitPolicy();
        authService = new AuthenticationService(dataStore);
        balanceService = new BalanceService(dailyLimitPolicy);
        withdrawalService = new WithdrawalService(dataStore, dailyLimitPolicy);
    }

    @Test
    void eachIncorrectPinEndsTheSessionAndThirdAttemptLocksTheCard() {
        for (int attempt = 1; attempt <= 3; attempt++) {
            var atm = new AtmSessionManager(java.time.Clock.systemUTC(), dataStore, authService,
                    balanceService, withdrawalService);
            atm.action("start", null, null, null);
            atm.action("insert", null, "soil", null);
            var response = atm.action("submitPin", null, null, "9999");
            assertEquals(attempt < 3 ? "card" : "locked", response.screen());
            assertTrue(response.cashBundle().isEmpty());
            assertEquals(response.screen(), atm.action("submitPin", null, null, "1234").screen());
            if (attempt < 3) {
                assertEquals("complete", atm.action("takeCard", null, null, null).screen());
            }
            assertEquals(attempt, dataStore.findCardById("soil").orElseThrow().getFailCount());
        }
        assertTrue(dataStore.findCardById("soil").orElseThrow().isLocked());
    }

    @Test
    void electronicReceiptDoesNotMarkPaperPrinted() {
        var clock = org.mockito.Mockito.mock(java.time.Clock.class);
        org.mockito.Mockito.when(clock.getZone()).thenReturn(java.time.ZoneOffset.UTC);
        org.mockito.Mockito.when(clock.instant()).thenReturn(java.time.Instant.parse("2026-12-08T00:00:00Z"));
        var atm = new AtmSessionManager(clock, dataStore, authService, balanceService, withdrawalService);

        atm.action("start", null, null, null);
        atm.action("insert", null, "soil", null);
        atm.action("submitPin", null, null, "1234");
        var invalid = atm.action("select", 105L, null, null);
        assertEquals("insufficient", invalid.screen());
        assertTrue(invalid.message().contains("100 的倍數"));
        atm.action("retryAmount", null, null, null);
        atm.action("select", 1000L, null, null);
        atm.action("submit", null, null, null);
        org.mockito.Mockito.when(clock.millis()).thenReturn(1200L);
        assertEquals("card", atm.view().screen());
        assertEquals("cash", atm.action("takeCard", null, null, null).screen());
        assertEquals("receipt", atm.action("takeCash", null, null, null).screen());
        assertFalse(dataStore.getTransactionRecords().getFirst().isReceiptPrinted());
        assertEquals("complete", atm.action("skipPrint", null, null, null).screen());
        assertFalse(dataStore.getTransactionRecords().getFirst().isReceiptPrinted());
    }

    @Test
    void br02_wrongPinThreeTimesShouldLockCardWithoutTransactionRecord() {
        var fail1 = authService.verifyPassword("soil", "0000");
        assertEquals(AuthenticationService.AuthStatus.INVALID_PIN, fail1.status());
        assertEquals(2, fail1.remainingAttempts());

        var fail2 = authService.verifyPassword("soil", "1111");
        assertEquals(AuthenticationService.AuthStatus.INVALID_PIN, fail2.status());
        assertEquals(1, fail2.remainingAttempts());

        var fail3 = authService.verifyPassword("soil", "9999");
        assertEquals(AuthenticationService.AuthStatus.CARD_LOCKED, fail3.status());
        assertTrue(dataStore.findCardById("soil").orElseThrow().isLocked());
        // BR-07：鎖卡沒有帳務變動，不建立 TransactionRecord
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
        account.setBalance(50_000L); // 只測單日上限，先給足夠餘額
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
    void uc01_8a1_8a2_seedAccountShowsBothInsufficientBalanceAndDailyLimit() {
        var account = authService.verifyPassword("soil", "1234").account();
        LocalDate today = LocalDate.of(2026, 12, 4);
        // 初始餘額 15,000：16,000 在單日上限內但餘額不足
        assertEquals(WithdrawalService.ValidationStatus.INSUFFICIENT_BALANCE,
                withdrawalService.validateWithdrawal(account, 16_000L, false, today).status());
        // 25,000 先被單日上限擋下（循序圖：checkDailyLimit 在 checkBalance 之前）
        assertEquals(WithdrawalService.ValidationStatus.EXCEEDS_DAILY_LIMIT,
                withdrawalService.validateWithdrawal(account, 25_000L, false, today).status());
    }

    @Test
    void br03_cannotDispenseCashBeforeCardIsTaken() {
        var auth = authService.verifyPassword("soil", "1234");
        var outcome = withdrawalService.completeWithdrawal(auth.card(), auth.account(), 1_000L, false, false);
        assertFalse(outcome.success());
        assertEquals(WithdrawalService.ValidationStatus.CARD_NOT_TAKEN, outcome.status());
        assertEquals(15_000L, auth.account().getBalance()); // 餘額未被扣除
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
    void req2_balanceInquiryAndReceiptGeneration() {
        var auth = authService.verifyPassword("soil", "1234");
        var balance = balanceService.checkBalance(auth.account());
        assertEquals(15_000L, balance.balance());

        assertNotNull(balance.receiptText());
        assertTrue(dataStore.getTransactionRecords().isEmpty());
    }

    @Test
    void balanceInquiryPrintAndSkipBothAllowCardCollectionWithoutChangingAccounting() {
        for (boolean print : new boolean[]{true, false}) {
            var atm = new AtmSessionManager(java.time.Clock.systemUTC(), dataStore, authService,
                    balanceService, withdrawalService);
            atm.action("start", null, null, null);
            atm.action("insert", null, "soil", null);
            atm.action("submitPin", null, null, "1234");
            var details = atm.action("balance", null, null, null);
            assertEquals("receipt", details.screen());
            assertTrue(details.balanceInquiry());
            assertEquals(15_000L, details.receiptDetails().availableBalance());
            assertNull(details.receiptDetails().reference());
            if (print) {
                assertEquals("printingReceipt", atm.action("printReceipt", null, null, null).screen());
                assertEquals("printingReceipt", atm.action("takeCard", null, null, null).screen());
                var card = atm.action("receiptDispensed", null, null, null);
                assertEquals("card", card.screen());
                assertTrue(card.paperReady());
            } else {
                assertEquals("card", atm.action("skipPrint", null, null, null).screen());
            }
            var complete = atm.action("takeCard", null, null, null);
            assertEquals("complete", complete.screen());
            assertEquals(print, complete.paperReady());
            assertTrue(complete.cashBundle().isEmpty());
            assertFalse(atm.action("takeReceipt", null, null, null).paperReady());
            assertEquals(15_000L, dataStore.findAccountByNumber("000012342026").orElseThrow().getBalance());
            assertTrue(dataStore.getTransactionRecords().isEmpty());
        }
    }

    @Test
    void jsonPersistenceShouldRetainBalanceAndRecordsAfterReload(@TempDir Path tempDir) {
        Path jsonFile = tempDir.resolve("atm-data.json");

        // 第一次啟動並提款 3,000 元
        AtmDataStore store1 = new AtmDataStore(jsonFile);
        WithdrawalService service1 = new WithdrawalService(store1, new DailyLimitPolicy());
        AtmCard card = store1.findCardById("soil").orElseThrow();
        Account account = store1.findAccountByNumber(card.getAccountNumber()).orElseThrow();

        var outcome = service1.completeWithdrawal(card, account, 3_000L, true, true);
        assertTrue(outcome.success());

        // 模擬伺服器重啟，重新從同一個 JSON 檔讀取
        AtmDataStore store2 = new AtmDataStore(jsonFile);
        Account reloadedAccount = store2.findAccountByNumber("000012342026").orElseThrow();
        assertEquals(12_000L, reloadedAccount.getBalance());
        assertEquals(1, store2.getTransactionRecords().size());
        assertTrue(store2.getTransactionRecords().get(0).isExchangeHundredBills());
    }
}