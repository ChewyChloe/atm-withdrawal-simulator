package edu.atm.repository;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.PropertyAccessor;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import edu.atm.model.Account;
import edu.atm.model.AtmCard;
import edu.atm.model.CashDispenser;
import edu.atm.model.Customer;
import edu.atm.model.TransactionRecord;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * 統一資料存取入口：
 * 1. Spring Boot 啟動時透過 Spring Data JPA 讀寫本地 H2 SQL 資料庫 (data/atm-db.mv.db)
 * 2. 獨立單元測試時可透過 AtmDataStore(Path / null) 切換純記憶體或 JSON 檔案模式
 */
@Repository
public class AtmDataStore {
    public static final Path DEFAULT_STORAGE_PATH = Path.of("data", "atm-data.json");

    private final boolean jpaMode;
    private final CustomerRepository customerRepo;
    private final AccountRepository accountRepo;
    private final AtmCardRepository cardRepo;
    private final CashDispenserRepository dispenserRepo;
    private final TransactionRecordRepository transactionRepo;

    private final Path storagePath;
    private final ObjectMapper objectMapper;
    private AtmDataSnapshot data;

    /** Spring Boot 預設使用：連接 H2 關聯式資料庫 */
    @Autowired
    public AtmDataStore(
            CustomerRepository customerRepo,
            AccountRepository accountRepo,
            AtmCardRepository cardRepo,
            CashDispenserRepository dispenserRepo,
            TransactionRecordRepository transactionRepo) {
        this.jpaMode = true;
        this.customerRepo = customerRepo;
        this.accountRepo = accountRepo;
        this.cardRepo = cardRepo;
        this.dispenserRepo = dispenserRepo;
        this.transactionRepo = transactionRepo;
        this.storagePath = null;
        this.objectMapper = null;
        if (cardRepo.count() == 0) {
            resetToSeedData();
        }
    }

    /** 獨立測試用：傳入 null 使用純記憶體模式，傳入檔案路徑使用 JSON 檔模式 */
    public AtmDataStore(Path storagePath) {
        this.jpaMode = false;
        this.customerRepo = null;
        this.accountRepo = null;
        this.cardRepo = null;
        this.dispenserRepo = null;
        this.transactionRepo = null;
        this.storagePath = storagePath;
        this.objectMapper = createObjectMapper();
        loadOrInitializeFile();
    }

    private static ObjectMapper createObjectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mapper.enable(SerializationFeature.INDENT_OUTPUT);
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        mapper.setVisibility(PropertyAccessor.ALL, JsonAutoDetect.Visibility.NONE);
        mapper.setVisibility(PropertyAccessor.FIELD, JsonAutoDetect.Visibility.ANY);
        return mapper;
    }

    private synchronized void loadOrInitializeFile() {
        if (storagePath != null && Files.exists(storagePath)) {
            try {
                this.data = objectMapper.readValue(storagePath.toFile(), AtmDataSnapshot.class);
                return;
            } catch (IOException e) {
                throw new IllegalStateException("無法讀取 ATM 資料檔: " + storagePath, e);
            }
        }
        resetToSeedData();
    }

    /** 重置為預設種子資料（涵蓋不同使用者身份、單筆上限、帳戶狀態與初始鈔票庫存） */
    public synchronized void resetToSeedData() {
        // 顧客與對應資格（使用者身份）
        List<Customer> seedCustomers = List.of(
                new Customer(1L, "張宜靜（一般戶）", "A123456789", "STANDARD"),
                new Customer(2L, "王小明（學生戶）", "B234567890", "STUDENT"),
                new Customer(3L, "異常凍結測試戶", "C345678901", "RESTRICTED")
        );

        // 帳戶資料：單日上限統一 20,000 (BR-01)，依個人資格區分單筆上限（一般戶 20,000 / 學生戶 10,000）
        List<Account> seedAccounts = List.of(
                new Account("000012342026", 1L, "DEMO-01", "ACTIVE",
                        50_000L, Account.DEFAULT_DAILY_LIMIT, 20_000L, 0L, null, null),
                new Account("000056782027", 2L, "DEMO-02", "ACTIVE",
                        12_000L, Account.DEFAULT_DAILY_LIMIT, 10_000L, 0L, null, null),
                new Account("000099992027", 3L, "DEMO-01", "FROZEN",
                        30_000L, Account.DEFAULT_DAILY_LIMIT, 20_000L, 0L, null, null)
        );

        // 金融卡資料（預設 PIN 皆為 "1234"，以 SHA-256 雜湊儲存）
        List<AtmCard> seedCards = List.of(
                new AtmCard("soil", "4000-1111-2222-2026", "1234", "ACTIVE", "000012342026"),
                new AtmCard("ridge", "5000-3333-4444-2027", "1234", "ACTIVE", "000056782027"),
                new AtmCard("frozen", "4000-9999-8888-2027", "1234", "ACTIVE", "000099992027")
        );

        CashDispenser seedDispenser = new CashDispenser(CashDispenser.DEFAULT_ATM_ID, 50, 50, "ONLINE");

        if (jpaMode) {
            transactionRepo.deleteAll();
            cardRepo.deleteAll();
            accountRepo.deleteAll();
            customerRepo.deleteAll();
            dispenserRepo.deleteAll();

            customerRepo.saveAll(seedCustomers);
            accountRepo.saveAll(seedAccounts);
            cardRepo.saveAll(seedCards);
            dispenserRepo.save(seedDispenser);
            return;
        }

        AtmDataSnapshot seed = new AtmDataSnapshot();
        seedCustomers.forEach(c -> seed.getCustomers().put(c.getCustomerId(), c));
        seedAccounts.forEach(a -> seed.getAccounts().put(a.getAccountNumber(), a));
        seedCards.forEach(card -> seed.getCardsById().put(card.getCardId(), card));
        seed.setCashDispenser(seedDispenser);
        this.data = seed;
        save();
    }

    public synchronized void save() {
        if (jpaMode || storagePath == null) return;
        try {
            if (storagePath.getParent() != null) {
                Files.createDirectories(storagePath.getParent());
            }
            objectMapper.writeValue(storagePath.toFile(), data);
        } catch (IOException e) {
            throw new IllegalStateException("無法寫入 ATM 資料檔: " + storagePath, e);
        }
    }

    public synchronized Optional<AtmCard> findCardById(String cardId) {
        if (cardId == null) return Optional.empty();
        if (jpaMode) return cardRepo.findByCardId(cardId);
        return Optional.ofNullable(data.getCardsById().get(cardId));
    }

    public synchronized Optional<Account> findAccountByNumber(String accountNumber) {
        if (accountNumber == null) return Optional.empty();
        if (jpaMode) return accountRepo.findById(accountNumber);
        return Optional.ofNullable(data.getAccounts().get(accountNumber));
    }

    public synchronized Optional<Customer> findCustomerById(Long customerId) {
        if (customerId == null) return Optional.empty();
        if (jpaMode) return customerRepo.findById(customerId);
        return Optional.ofNullable(data.getCustomers().get(customerId));
    }

    public synchronized CashDispenser getCashDispenser() {
        if (jpaMode) {
            return dispenserRepo.findById(CashDispenser.DEFAULT_ATM_ID)
                    .orElseGet(() -> dispenserRepo.save(new CashDispenser(CashDispenser.DEFAULT_ATM_ID, 50, 50, "ONLINE")));
        }
        return data.getCashDispenser();
    }

    public synchronized AtmCard saveCard(AtmCard card) {
        if (jpaMode) return cardRepo.save(card);
        data.getCardsById().put(card.getCardId(), card);
        save();
        return card;
    }

    public synchronized Account saveAccount(Account account) {
        if (jpaMode) return accountRepo.save(account);
        data.getAccounts().put(account.getAccountNumber(), account);
        save();
        return account;
    }

    public synchronized CashDispenser saveDispenser(CashDispenser dispenser) {
        if (jpaMode) return dispenserRepo.save(dispenser);
        data.setCashDispenser(dispenser);
        save();
        return dispenser;
    }

    public synchronized TransactionRecord saveTransactionRecord(TransactionRecord record) {
        if (jpaMode) return transactionRepo.save(record);
        save();
        return record;
    }

    /** JPA 模式交由 H2 自動產生遞增主鍵 (回傳 null)；純記憶體模式自行遞增 */
    public synchronized Long nextTransactionId() {
        if (jpaMode) return null;
        long id = data.getNextTransactionId();
        data.setNextTransactionId(id + 1);
        return id;
    }

    public synchronized TransactionRecord addTransactionRecord(TransactionRecord record) {
        if (jpaMode) return transactionRepo.save(record);
        data.getTransactionRecords().add(record);
        save();
        return record;
    }

    public synchronized Optional<TransactionRecord> findTransactionById(Long id) {
        if (jpaMode) return transactionRepo.findById(id);
        return data.getTransactionRecords().stream().filter(record -> id.equals(record.getTransactionId())).findFirst();
    }

    public synchronized List<TransactionRecord> getTransactionRecords() {
        if (jpaMode) return transactionRepo.findAll();
        return List.copyOf(data.getTransactionRecords());
    }

    public synchronized List<TransactionRecord> findTransactionsByAccount(String accountNumber) {
        if (jpaMode) return transactionRepo.findByAccountNumberOrderByTransactionTimeDesc(accountNumber);
        return data.getTransactionRecords().stream()
                .filter(r -> accountNumber.equals(r.getAccountNumber()))
                .toList();
    }
}