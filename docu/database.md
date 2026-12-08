# ATM 提款系統 — 資料庫設計與資料處理邏輯說明

本文件說明 `atm-withdrawal-simulator` 的關聯式資料庫選型、資料表結構（Schema）、核心資料處理邏輯，以及本機檢視與重置資料的方式。

---

## 1. 資料庫選型與存放方式

| 項目 | 規格與說明 |
| :--- | :--- |
| **資料庫引擎** | **H2 Embedded SQL Database**（嵌入式關聯式資料庫） |
| **ORM / 存取框架** | **Spring Data JPA** + **Hibernate** |
| **正式執行存放位置** | 本地實體檔案 `./data/atm-db.mv.db`（已加入 `.gitignore`，避免各開發者本機測試資料互相衝突） |
| **資料庫連線字串** | `jdbc:h2:file:./data/atm-db;AUTO_SERVER=TRUE`（支援程式執行期間透過 H2 Console 同步連線查詢） |
| **資料表自動建立** | `spring.jpa.hibernate.ddl-auto=update`，啟動時依 `@Entity` 自動建立或更新 5 張資料表 |
| **測試隔離機制** | `AtmDatabaseIntegrationTest` 採用 H2 純記憶體庫（`jdbc:h2:mem:...`）；`AtmCoreLogicTest` 採用 `AtmDataStore(null)` 純記憶體模式，皆不汙染本地正式資料檔 |

### 選用 H2 + Spring Data JPA 的原因
* **零外部環境安裝成本**：專案內建依賴，組員 Clone 專案後執行 `./mvnw spring-boot:run` 即可自動建表並初始化測試資料，無須額外安裝 MySQL 或 PostgreSQL。
* **完整關聯式資料表與持久化**：所有餘額變動、鎖卡紀錄、鈔票庫存與交易流水帳皆寫入 SQL 資料表，重啟伺服器後資料完整保留。
* **易於擴充與展示**：日後若需遷移至 PostgreSQL / MySQL，僅需調整 `pom.xml` 驅動與 `application.properties` 連線設定，核心業務與 Repository 程式碼幾乎不需更動；展示時可直接開啟內建 `/h2-console` 執行 SQL 查驗。

---

## 2. 資料表結構（Schema）與關聯設計

系統共建立 5 張資料表，對應 UML Class Diagram 與 CRC Cards 的核心領域模型：

### 2.1 `customers`（顧客與使用資格表）
| 欄位名稱 | 型態 | 鍵值 / 約束 | 說明 |
| :--- | :--- | :--- | :--- |
| `customer_id` | `BIGINT` | `PK` | 顧客編號 |
| `customer_name` | `VARCHAR(64)` | `NOT NULL` | 顧客姓名 |
| `id_number` | `VARCHAR(32)` | `NOT NULL`, `UNIQUE` | 身分證字號 |
| `identity_type` | `VARCHAR(32)` | `NOT NULL` | 使用者身份／對應資格：`STANDARD`（一般戶）、`STUDENT`（學生戶）、`VIP`（貴賓戶）、`RESTRICTED`（受限戶） |

### 2.2 `accounts`（帳戶、餘額與提款限額表）
| 欄位名稱 | 型態 | 鍵值 / 約束 | 說明 |
| :--- | :--- | :--- | :--- |
| `account_number` | `VARCHAR(32)` | `PK` | 銀行帳號 |
| `customer_id` | `BIGINT` | `NOT NULL`, `UNIQUE`, `FK -> customers.customer_id` | 所屬顧客編號，每位顧客最多一個帳戶 |
| `bank_code` | `VARCHAR(16)` | `NOT NULL` | 發卡行代碼（`DEMO-01` 本行、`DEMO-02` 他行） |
| `account_status` | `VARCHAR(16)` | `NOT NULL` | 帳戶狀態：`ACTIVE`（正常）、`FROZEN`（凍結）、`CLOSED`（結清） |
| `balance` | `BIGINT` | `NOT NULL` | 可用餘額（新台幣整數元） |
| `daily_limit` | `BIGINT` | `NOT NULL` | 單日累計提款上限（依 BR-01 預設 `20,000`） |
| `per_transaction_limit` | `BIGINT` | `NOT NULL` | 每人／各身份的單筆提款上限（如一般戶 `20,000`、學生戶 `10,000`） |
| `daily_withdrawn_amount` | `BIGINT` | `NOT NULL` | 最後提款當日累計已提領金額 |
| `last_withdrawal_date` | `DATE` | `NULLABLE` | 最後提款日期（供跨日歸零判斷） |
| `last_withdrawal_time` | `TIMESTAMP` | `NULLABLE` | 精確最後提款時間（時分秒） |

### 2.3 `atm_cards`（金融卡與密碼驗證表）
| 欄位名稱 | 型態 | 鍵值 / 約束 | 說明 |
| :--- | :--- | :--- | :--- |
| `card_number` | `VARCHAR(32)` | `PK` | 金融卡號 |
| `card_id` | `VARCHAR(32)` | `NOT NULL`, `UNIQUE` | 系統／前端卡片識別碼（`soil`、`ridge`、`frozen`） |
| `pin_hash` | `VARCHAR(64)` | `NOT NULL` | PIN 密碼之 SHA-256 雜湊值（不明碼儲存） |
| `card_status` | `VARCHAR(16)` | `NOT NULL` | 卡片狀態：`ACTIVE`（正常）、`LOCKED`（鎖定） |
| `fail_count` | `INT` | `NOT NULL` | 連續密碼輸入錯誤次數 |
| `account_number` | `VARCHAR(32)` | `FK -> accounts.account_number` | 綁定之帳戶號碼 |

### 2.4 `cash_dispensers`（ATM 機台鈔票庫存表）
| 欄位名稱 | 型態 | 鍵值 / 約束 | 說明 |
| :--- | :--- | :--- | :--- |
| `atm_id` | `VARCHAR(32)` | `PK` | ATM 機台編號（預設 `ATM-DEMO-01`） |
| `thousand_bill_count` | `INT` | `NOT NULL` | 千元鈔剩餘張數 |
| `hundred_bill_count` | `INT` | `NOT NULL` | 百元鈔剩餘張數 |
| `status` | `VARCHAR(16)` | `NOT NULL` | 機台狀態：`ONLINE`、`OUT_OF_CASH`、`MAINTENANCE` |

### 2.5 `transaction_records`（交易與稽核紀錄表）
| 欄位名稱 | 型態 | 鍵值 / 約束 | 說明 |
| :--- | :--- | :--- | :--- |
| `transaction_id` | `BIGINT` | `PK`, `AUTO_INCREMENT` | 交易流水號（H2 自動遞增） |
| `reference` | `VARCHAR(64)` | `NOT NULL`, `UNIQUE` | UUID 交易序號（顯示於收據） |
| `atm_id` | `VARCHAR(32)` | `NOT NULL` | 交易發生機台編號 |
| `card_number` | `VARCHAR(32)` | `NOT NULL` | 交易使用卡號 |
| `account_number` | `VARCHAR(32)` | `NOT NULL` | 交易關聯帳號 |
| `transaction_time` | `TIMESTAMP` | `NOT NULL` | 交易建立時間 |
| `amount` | `BIGINT` | `NOT NULL` | 交易金額 |
| `fee` | `BIGINT` | `NOT NULL` | 手續費 |
| `transaction_type` | `VARCHAR(32)` | `NOT NULL` | `WITHDRAWAL`、`INTERBANK_WITHDRAWAL`、`BALANCE_INQUIRY`、`AUTH_FAILED` |
| `exchange_hundred_bills` | `BOOLEAN` | `NOT NULL` | 是否執行換百鈔 |
| `receipt_printed` | `BOOLEAN` | `NOT NULL` | 是否列印收據 |
| `result` | `VARCHAR(32)` | `NOT NULL` | `SUCCESS`、`CARD_LOCKED`、`FAILED` |
| `failed_attempt_count` | `INT` | `NOT NULL` | 該筆事件發生時之密碼錯誤次數 |

---

## 3. 核心資料處理邏輯

1. **密碼保護與錯誤鎖卡（`AuthenticationService` + `AtmCard`）**
   * 卡片建立或呼叫 `changePin()` 時，PIN 一律經 SHA-256 轉為 64 字元十六進位雜湊值寫入 `atm_cards.pin_hash`。
   * 每次驗證錯誤即累加 `fail_count` 並立即呼叫 `saveCard()` 持久化；連續錯誤達 3 次自動將 `card_status` 更新為 `LOCKED`，並於 `transaction_records` 新增一筆 `AUTH_FAILED / CARD_LOCKED` 紀錄。驗證成功則將 `fail_count` 歸零並存檔。
2. **使用者資格、個人單筆上限與單日 20,000 限額（`Account` + `DailyLimitPolicy` + `WithdrawalService`）**
   * 提款前置檢核依固定順序執行：**帳戶狀態（僅 `ACTIVE` 可領） $\rightarrow$ 金額為正整數且 100 倍數 $\rightarrow$ 個人單筆上限（`per_transaction_limit`） $\rightarrow$ 單日累計上限（`daily_limit`，預設 20,000） $\rightarrow$ 帳戶餘額 $\rightarrow$ ATM 機台鈔票庫存與百鈔降級判斷**。
   * 跨日判斷由 `getEffectiveDailyWithdrawn(LocalDate today)` 處理：若 `last_withdrawal_date` 為空或不等於今日，當日已提領金額自動視為 `0`。
3. **先取卡再扣款與資料同步持久化（`AtmSessionManager` + `WithdrawalService`）**
   * 檢核通過後先進入退卡階段，待確認取卡（`cardConfirmedTaken == true`）才執行扣款與吐鈔；若取卡逾時則完全不改動資料庫。
   * 交易成立後，同步寫回 `accounts`（更新 `balance`、`daily_withdrawn_amount`、`last_withdrawal_date`、`last_withdrawal_time`）、`cash_dispensers`（扣除對應千鈔與百鈔張數）並於 `transaction_records` 寫入交易紀錄；顧客選擇列印收據時再更新該筆紀錄之 `receipt_printed = true`。

---

## 4. 預設種子資料對照表（初始密碼皆為 `1234`）

程式首次啟動且資料表為空時，由 `AtmDataStore.resetToSeedData()` 自動寫入：

| 卡片 ID | 顧客姓名 | 使用者資格 | 帳號 | 帳戶狀態 | 初始餘額 | 單筆上限 | 單日上限 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `soil` | 張宜靜（一般戶） | `STANDARD` | `000012342026` | `ACTIVE` | `50,000` | `20,000` | `20,000` |
| `ridge` | 王小明（學生戶） | `STUDENT` | `000056782027` | `ACTIVE` | `12,000` | `10,000` | `20,000` |
| `frozen` | 異常凍結測試戶 | `RESTRICTED` | `000099992028` | `FROZEN` | `30,000` | `20,000` | `20,000` |

* **ATM 機台初始庫存**：`ATM-DEMO-01`，千元鈔 `50` 張 ＋ 百元鈔 `50` 張（共 `55,000` 元）。

---

## 5. 本機檢視資料庫與測試指令

### 啟動與測試
```bash
# 執行核心邏輯與 H2 資料庫整合測試
./mvnw test -Dtest="AtmCoreLogicTest,AtmDatabaseIntegrationTest"

# 啟動 Spring Boot 伺服器
./mvnw spring-boot:run

# 一鍵重置所有資料表回初始種子資料（含解鎖卡片與恢復餘額／鈔票庫存）
curl -X POST http://localhost:18080/api/mock/reset
```

### 透過瀏覽器 H2 Console 查詢資料表
1. 啟動伺服器後，瀏覽器開啟 `http://localhost:18080/h2-console`。
2. 連線參數：
   * **JDBC URL**：`jdbc:h2:file:./data/atm-db;AUTO_SERVER=TRUE`
   * **User Name**：`sa`
   * **Password**：*(留空)*
3. 連線後即可直接查詢 `CUSTOMERS`、`ACCOUNTS`、`ATM_CARDS`、`CASH_DISPENSERS`、`TRANSACTION_RECORDS` 五張資料表。