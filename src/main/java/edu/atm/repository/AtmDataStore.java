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
import org.springframework.stereotype.Repository;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * 資料存取層（支援自動讀寫 data/atm-data.json，測試時傳入 null 則改跑純記憶體模式）
 */
@Repository
public class AtmDataStore {
    public static final Path DEFAULT_STORAGE_PATH = Path.of("data", "atm-data.json");

    private final Path storagePath;
    private final ObjectMapper objectMapper;
    private AtmDataSnapshot data;

    /** Spring Boot 預設啟動用：資料會持久化在專案根目錄的 data/atm-data.json */
    public AtmDataStore() {
        this(DEFAULT_STORAGE_PATH);
    }

    /** 單元測試用：傳入 null 即可使用純記憶體模式，不會產生實體檔案 */
    public AtmDataStore(Path storagePath) {
        this.storagePath = storagePath;
        this.objectMapper = createObjectMapper();
        loadOrInitialize();
    }

    private static ObjectMapper createObjectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mapper.enable(SerializationFeature.INDENT_OUTPUT);
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        // 只讀寫類別欄位，不將 isLocked() / getCashReserved() 等計算方法誤存為 JSON 欄位
        mapper.setVisibility(PropertyAccessor.ALL, JsonAutoDetect.Visibility.NONE);
        mapper.setVisibility(PropertyAccessor.FIELD, JsonAutoDetect.Visibility.ANY);
        return mapper;
    }

    private synchronized void loadOrInitialize() {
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

    /** 重置為預設測試資料並存檔 */
    public synchronized void resetToSeedData() {
        AtmDataSnapshot seed = new AtmDataSnapshot();

        // 顧客資料
        seed.getCustomers().put(1L, new Customer(1L, "張宜靜（本行測試戶）", "A123456789"));
        seed.getCustomers().put(2L, new Customer(2L, "王小明（他行測試戶）", "B234567890"));
        seed.getCustomers().put(3L, new Customer(3L, "異常凍結測試戶", "C345678901"));

        // 帳戶資料（對應前端帳號尾碼 2026 / 2027，以及 BR-01 每日限額 20,000）
        seed.getAccounts().put("000012342026", new Account(
                "000012342026", 1L, "DEMO-01", "ACTIVE", 50_000L, Account.DEFAULT_DAILY_LIMIT, 0L, null));
        seed.getAccounts().put("000056782027", new Account(
                "000056782027", 2L, "DEMO-02", "ACTIVE", 12_000L, Account.DEFAULT_DAILY_LIMIT, 0L, null));
        seed.getAccounts().put("000099992028", new Account(
                "000099992028", 3L, "DEMO-01", "FROZEN", 30_000L, Account.DEFAULT_DAILY_LIMIT, 0L, null));

        // 金融卡資料（對應前端的 "soil" 與 "ridge"，預設 PIN 為 "1234"，已雜湊儲存）
        seed.getCardsById().put("soil", new AtmCard(
                "soil", "4000-1111-2222-2026", "1234", "ACTIVE", "000012342026"));
        seed.getCardsById().put("ridge", new AtmCard(
                "ridge", "5000-3333-4444-2027", "1234", "ACTIVE", "000056782027"));
        seed.getCardsById().put("frozen", new AtmCard(
                "frozen", "4000-9999-8888-2028", "1234", "ACTIVE", "000099992028"));

        // ATM 吐鈔機初始鈔票庫存：50 張千鈔 + 50 張百鈔 = 55,000 元
        seed.setCashDispenser(new CashDispenser(50, 50, "ONLINE"));

        this.data = seed;
        save();
    }

    /** 將目前記憶體中的所有狀態寫回 JSON 檔 */
    public synchronized void save() {
        if (storagePath == null) return;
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
        return Optional.ofNullable(data.getCardsById().get(cardId));
    }

    public synchronized Optional<Account> findAccountByNumber(String accountNumber) {
        if (accountNumber == null) return Optional.empty();
        return Optional.ofNullable(data.getAccounts().get(accountNumber));
    }

    public synchronized Optional<Customer> findCustomerById(Long customerId) {
        if (customerId == null) return Optional.empty();
        return Optional.ofNullable(data.getCustomers().get(customerId));
    }

    public synchronized CashDispenser getCashDispenser() {
        return data.getCashDispenser();
    }

    public synchronized long nextTransactionId() {
        long id = data.getNextTransactionId();
        data.setNextTransactionId(id + 1);
        return id;
    }

    public synchronized void addTransactionRecord(TransactionRecord record) {
        data.getTransactionRecords().add(record);
        save();
    }

    public synchronized List<TransactionRecord> getTransactionRecords() {
        return List.copyOf(data.getTransactionRecords());
    }
}