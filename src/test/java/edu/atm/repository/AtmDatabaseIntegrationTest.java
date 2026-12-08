package edu.atm.repository;

import edu.atm.model.Account;
import edu.atm.model.AtmCard;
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
        assertEquals(2, customerRepository.count());
        assertEquals(2, accountRepository.count());
        assertEquals(2, cardRepository.count());

        assertEquals("ACTIVE", accountRepository.findById("000012342026").orElseThrow().getAccountStatus());
        assertEquals("FROZEN", accountRepository.findById("000099992027").orElseThrow().getAccountStatus());
        assertEquals("000099992027", cardRepository.findByCardId("frozen").orElseThrow().getAccountNumber());
    }

    @Test
    void h2RejectsSecondAccountForSameCustomer() {
        var secondAccount = new Account("000088881234", 1L, "DEMO-01", "ACTIVE",
                1_000L, 20_000L, 0L, null);
        assertThrows(DataIntegrityViolationException.class,
                () -> accountRepository.saveAndFlush(secondAccount));
        assertEquals(2, accountRepository.count());
    }

    @Test
    void withdrawalShouldRecordTimestampAndLogInH2() {
        var auth = authenticationService.verifyPassword("soil", "1234");
        assertEquals(AuthenticationService.AuthStatus.SUCCESS, auth.status());
        LocalDate today = LocalDate.of(2026, 12, 4);

        var outcome = withdrawalService.completeWithdrawal(auth.card(), auth.account(), 8_000L, false, true, today);
        assertTrue(outcome.success());

        // 直接從 H2 Repository 重新查詢驗證持久化結果
        Account persisted = accountRepository.findById("000012342026").orElseThrow();
        assertEquals(42_000L, persisted.getBalance());
        assertEquals(8_000L, persisted.getDailyWithdrawnAmount());
        assertEquals(today, persisted.getLastWithdrawalDate());
        assertNotNull(persisted.getLastWithdrawalTime());

        List<TransactionRecord> logs = transactionRepository
                .findByAccountNumberOrderByTransactionTimeDesc("000012342026");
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

        // 單日上限 20,000 內 -> 提領 15,000 成功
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