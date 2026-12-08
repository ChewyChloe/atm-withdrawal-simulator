package edu.atm.repository;

import edu.atm.model.Account;
import edu.atm.model.AtmCard;
import edu.atm.model.Customer;
import edu.atm.model.TransactionRecord;
import edu.atm.prototype.AtmPrototypeApplication;
import edu.atm.service.AuthenticationService;
import edu.atm.service.AtmSessionManager;
import edu.atm.service.BalanceService;
import edu.atm.service.WithdrawalService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.TestPropertySource;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SpringBootTest(classes = AtmPrototypeApplication.class)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:atm-integration-test;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class AtmDatabaseIntegrationTest {

    @Autowired private AtmDataStore dataStore;
    @Autowired private CustomerRepository customerRepository;
    @Autowired private AccountRepository accountRepository;
    @Autowired private AtmCardRepository cardRepository;
    @Autowired private TransactionRecordRepository transactionRepository;
    @Autowired private AuthenticationService authenticationService;
    @Autowired private WithdrawalService withdrawalService;
    @Autowired private BalanceService balanceService;

    @BeforeEach
    void setUp() {
        dataStore.resetToSeedData();
    }

    private AtmSessionManager startWithdrawal(Clock clock) {
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        when(clock.instant()).thenReturn(Instant.parse("2026-12-08T00:00:00Z"));
        var atm = new AtmSessionManager(clock, dataStore, authenticationService, balanceService, withdrawalService);
        atm.action("start", null, null, null);
        atm.action("insert", null, "soil", null);
        atm.action("submitPin", null, null, "1234");
        atm.action("select", 1000L, null, null);
        atm.action("submit", null, null, null);
        when(clock.millis()).thenReturn(1200L);
        var card = atm.view();
        assertEquals("card", card.screen());
        assertTrue(card.cashBundle().isEmpty());
        assertEquals(49_000L, accountRepository.findById("000012342026").orElseThrow().getBalance());
        assertEquals("PENDING", transactionRepository.findAll().getFirst().getResult());
        assertEquals(50, dataStore.getCashDispenser().getThousandBillCount());
        return atm;
    }

    @Test
    void debitAndRecordPrecedeEjectionButStockWaitsForCollection() {
        var atm = startWithdrawal(mock(Clock.class));
        assertEquals("card", atm.action("takeCash", null, null, null).screen());
        var cash = atm.action("takeCard", null, null, null);
        assertEquals("cash", cash.screen());
        assertEquals(1, cash.cashBundle().getFirst().count());
        assertEquals(49, dataStore.getCashDispenser().getThousandBillCount());
        assertEquals("SUCCESS", transactionRepository.findAll().getFirst().getResult());
        atm.action("takeCard", null, null, null);
        assertEquals(1, transactionRepository.count());
        assertEquals(49, dataStore.getCashDispenser().getThousandBillCount());
    }

    @Test
    void uncollectedCardReversesOnlyThePendingDebit() {
        var clock = mock(Clock.class);
        var atm = startWithdrawal(clock);
        when(clock.millis()).thenReturn(37_200L);
        assertEquals("cardTimeout", atm.view().screen());
        assertEquals("cardTimeout", atm.action("takeCard", null, null, null).screen());
        var restored = accountRepository.findById("000012342026").orElseThrow();
        assertEquals(50_000L, restored.getBalance());
        assertEquals(0, restored.getDailyWithdrawnAmount());
        assertNull(restored.getLastWithdrawalTime());
        assertEquals("FAILED", transactionRepository.findAll().getFirst().getResult());
        assertEquals(50, dataStore.getCashDispenser().getThousandBillCount());
    }

    @Test
    void seedDataShouldBePersistedInH2Tables() {
        assertEquals(3, customerRepository.count());
        assertEquals(3, accountRepository.count());
        assertEquals(3, cardRepository.count());

        Customer standardUser = customerRepository.findById(1L).orElseThrow();
        Customer studentUser = customerRepository.findById(2L).orElseThrow();
        assertEquals("STANDARD", standardUser.getIdentityType());
        assertEquals("STUDENT", studentUser.getIdentityType());
    }

    @Test
    void h2RejectsSecondAccountForSameCustomer() {
        var secondAccount = new Account("000088881234", 1L, "DEMO-01", "ACTIVE",
                1_000L, 20_000L, 0L, null);
        assertThrows(DataIntegrityViolationException.class,
                () -> accountRepository.saveAndFlush(secondAccount));
        assertEquals(3, accountRepository.count());
    }

    @Test
    void studentTierShouldEnforcePerTransactionLimitAndRecordTimestampInH2() {
        var auth = authenticationService.verifyPassword("ridge", "1234");
        assertEquals(AuthenticationService.AuthStatus.SUCCESS, auth.status());

        Account studentAccount = auth.account();
        LocalDate today = LocalDate.of(2026, 12, 4);

        // 學生戶餘額 12,000、單日上限 20,000，但單筆上限 10,000 -> 提領 11,000 應被擋下
        var blocked = withdrawalService.validateWithdrawal(studentAccount, 11_000L, false, today);
        assertEquals(WithdrawalService.ValidationStatus.EXCEEDS_PER_TRANSACTION_LIMIT, blocked.status());

        // 改提領 8,000 -> 成功並寫回 H2 資料表
        var outcome = withdrawalService.completeWithdrawal(auth.card(), studentAccount, 8_000L, false, true, today);
        assertTrue(outcome.success());

        // 直接從 H2 Repository 重新查詢驗證持久化結果
        Account persisted = accountRepository.findById("000056782027").orElseThrow();
        assertEquals(4_000L, persisted.getBalance());
        assertEquals(8_000L, persisted.getDailyWithdrawnAmount());
        assertEquals(today, persisted.getLastWithdrawalDate());
        assertNotNull(persisted.getLastWithdrawalTime());

        List<TransactionRecord> logs = transactionRepository
                .findByAccountNumberOrderByTransactionTimeDesc("000056782027");
        assertEquals(1, logs.size());
        assertNotNull(logs.get(0).getTransactionId());
        assertEquals(8_000L, logs.get(0).getAmount());
    }

    @Test
    void pinChangeAndStandardWithdrawalShouldPersistInH2() {
        AtmCard card = cardRepository.findByCardId("soil").orElseThrow();
        card.changePin("5678");
        dataStore.saveCard(card);

        // 舊密碼失效、新密碼通過
        assertEquals(AuthenticationService.AuthStatus.INVALID_PIN,
                authenticationService.verifyPassword("soil", "1234").status());
        var auth = authenticationService.verifyPassword("soil", "5678");
        assertEquals(AuthenticationService.AuthStatus.SUCCESS, auth.status());

        // 一般戶單筆上限 20,000 -> 提領 15,000 成功
        var outcome = withdrawalService.completeWithdrawal(
                auth.card(), auth.account(), 15_000L, true, true, LocalDate.of(2026, 12, 4));
        assertTrue(outcome.success());

        Account persisted = accountRepository.findById("000012342026").orElseThrow();
        assertEquals(35_000L, persisted.getBalance());
        assertNotNull(persisted.getLastWithdrawalTime());
        assertEquals(36, dataStore.getCashDispenser().getThousandBillCount()); // 50 - 14
        assertEquals(40, dataStore.getCashDispenser().getHundredBillCount());  // 50 - 10
    }
}