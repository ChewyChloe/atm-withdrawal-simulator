package edu.atm.repository;

import edu.atm.model.Account;
import edu.atm.model.AtmCard;
import edu.atm.model.Customer;
import edu.atm.model.TransactionRecord;
import edu.atm.prototype.AtmPrototypeApplication;
import edu.atm.service.AuthenticationService;
import edu.atm.service.WithdrawalService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.TestPropertySource;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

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

    @BeforeEach
    void setUp() {
        dataStore.resetToSeedData();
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
    void studentTierShouldEnforcePerTransactionLimitAndRecordTimestampInH2() {
        var auth = authenticationService.verifyPassword("ridge", "1234");
        assertEquals(AuthenticationService.AuthStatus.SUCCESS, auth.status());

        Account studentAccount = auth.account();
        LocalDate today = LocalDate.of(2026, 12, 4);

        // 學生戶餘額 12,000、單日上限 20,000，但單筆上限 10,000 -> 提領 11,000 應被擋下
        var blocked = withdrawalService.validateWithdrawal(studentAccount, 11_000L, false, today);
        assertEquals(WithdrawalService.ValidationStatus.EXCEEDS_PER_TRANSACTION_LIMIT, blocked.status());

        // 改提領 8,000 -> 成功並寫回 H2 資料表（依 BR-06 不區分跨行）
        var outcome = withdrawalService.completeWithdrawal(auth.card(), studentAccount, 8_000L, false, true, today);
        assertTrue(outcome.success());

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
        assertEquals(0L, logs.get(0).getFee());
        assertEquals("WITHDRAWAL", logs.get(0).getTransactionType());
    }

    @Test
    void pinChangeAndSingleStrikeLockoutShouldPersistInH2() {
        AtmCard card = cardRepository.findByCardId("soil").orElseThrow();
        card.changePin("5678");
        dataStore.saveCard(card);

        // 新密碼通過並完成提款
        var auth = authenticationService.verifyPassword("soil", "5678");
        assertEquals(AuthenticationService.AuthStatus.SUCCESS, auth.status());

        var outcome = withdrawalService.completeWithdrawal(
                auth.card(), auth.account(), 15_000L, true, true, LocalDate.of(2026, 12, 4));
        assertTrue(outcome.success());

        Account persisted = accountRepository.findById("000012342026").orElseThrow();
        assertEquals(35_000L, persisted.getBalance());
        assertNotNull(persisted.getLastWithdrawalTime());
        assertEquals(36, dataStore.getCashDispenser().getThousandBillCount());
        assertEquals(40, dataStore.getCashDispenser().getHundredBillCount());

        // 依新版 BR-02，輸入一次舊密碼錯誤即立即鎖卡，且依 BR-07 不增加失敗紀錄
        var wrongAttempt = authenticationService.verifyPassword("soil", "1234");
        assertEquals(AuthenticationService.AuthStatus.CARD_LOCKED, wrongAttempt.status());
        assertTrue(cardRepository.findByCardId("soil").orElseThrow().isLocked());
        assertEquals(1, transactionRepository.count());
    }

    @Test
    void foreignKeyAndUniqueConstraintsShouldBeEnforcedByH2() {
        // 違反外鍵約束：customerId = 999L 不存在於 customers 表
        assertThrows(DataIntegrityViolationException.class, () ->
                accountRepository.saveAndFlush(new Account("999900000001", 999L, "DEMO-01",
                        "ACTIVE", 0L, 20_000L, 20_000L, 0L, null, null)));

        // 違反一對一唯一鍵約束：帳號 000012342026 已綁定 soil 卡，不可再綁定第二張卡
        assertThrows(DataIntegrityViolationException.class, () ->
                cardRepository.saveAndFlush(new AtmCard("dup", "4000-0000-0000-0001",
                        "1234", "ACTIVE", "000012342026")));
    }
}