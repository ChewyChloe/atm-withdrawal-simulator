# ATM 提款系統 — Java 核心邏輯架構與 UML 對照說明

本文件說明 `atm-withdrawal-simulator` 後端 Java 核心邏輯的套件分層、資料持久化設計，以及各項程式模組與系統分析設計（SAD）UML 圖表、CRC 卡片、商業規則（BR-01～BR-05）的對應關係。

---

## 1. 專案目錄架構

```text
atm-withdrawal-simulator/
├── docs/
│   └── architecture.md                         # 本架構與 UML 對照說明文件
├── data/
│   └── atm-data.json                           # 本地 JSON 持久化資料檔（已加入 .gitignore，執行後自動產生）
├── src/main/java/edu/atm/
│   ├── prototype/                              # Spring Boot 啟動點與 HTTP API 接點
│   │   ├── AtmPrototypeApplication.java        # 啟動類別（設定 scanBasePackages = "edu.atm"）
│   │   ├── MockScreenController.java           # REST API 控制器（對接既有前端 /api/mock/* 與 /reset）
│   │   ├── MockScreenSession.java              # 前端 View / Banknote / ReceiptDetails DTO 定義
│   │   └── MockSettings.java                   # 展示環境常數
│   ├── model/                                  # 領域模型層（對應 Class Diagram）
│   │   ├── Customer.java                       # 顧客基本資料
│   │   ├── Account.java                        # 帳戶狀態、餘額、每日限額與扣款邏輯
│   │   ├── AtmCard.java                        # 金融卡、SHA-256 PIN 雜湊驗證、失敗次數與鎖卡狀態
│   │   ├── CashDispenser.java                  # 吐鈔機千鈔／百鈔庫存與配鈔演算法
│   │   └── TransactionRecord.java              # 交易紀錄與收據明細產生
│   ├── state/                                  # 狀態機層（對應 State-Chart Diagram）
│   │   └── AtmState.java                       # 系統操作狀態列舉（13 個生命週期狀態）
│   ├── repository/                             # 資料存取與持久化層
│   │   ├── AtmDataSnapshot.java                # JSON 序列化資料快照結構
│   │   └── AtmDataStore.java                   # 資料查詢、種子資料初始化與 JSON 自動讀寫
│   └── service/                                # 核心商業邏輯層（對應 Use Case / Activity / Sequence / CRC）
│       ├── AuthenticationService.java          # PIN 驗證、錯誤累計與達上限鎖卡 (BR-02)
│       ├── DailyLimitPolicy.java               # 跨日歸零與每日 20,000 限額檢核 (BR-01)
│       ├── BalanceService.java                 # 餘額查詢與餘額收據紀錄 (REQ2)
│       ├── WithdrawalService.java              # 提款前置檢核、百鈔降級處理、扣款與吐鈔 (UC-01)
│       └── AtmSessionManager.java              # 單次操作階段協調器，串接狀態機與各核心 Service
└── src/test/java/edu/atm/service/
    └── AtmCoreLogicTest.java                   # 核心商業規則與 JSON 持久化 JUnit 測試
```

---

## 2. UML 圖表與 Java 程式對照表

| UML 圖表 / 規格文件 | 對應 Java 套件 / 類別 | 實作重點 |
| :--- | :--- | :--- |
| **Use Case Diagram & UC-01** | `service/WithdrawalService.java`<br>`service/BalanceService.java`<br>`service/AuthenticationService.java` | 實作「提款（Withdraw Cash）」與「查詢餘額（Check Balance）」主流程、`<<include>>` 驗證 PIN，以及 `<<extend>>` 換百鈔與列印收據。 |
| **Class Diagram** | `model/*.java`<br>`service/AtmSessionManager.java` | 對應 `Customer`、`Account`、`AtmCard`、`CashDispenser`、`TransactionRecord` 與 `ATMUserInterface` 協調層；修正原圖方法拼字 `geductBalance` 為 `deductBalance`。 |
| **State-Chart Diagram** | `state/AtmState.java`<br>`service/AtmSessionManager.java` | 透過 `AtmState` Enum 嚴格控管畫面與狀態轉移，避免跳過驗證或重複觸發提款流程。 |
| **Activity Diagram** | `service/WithdrawalService.java` | 依序執行前置檢核：帳戶狀態 $\rightarrow$ 金額合法性（百元倍數） $\rightarrow$ 每日限額 $\rightarrow$ 帳戶餘額 $\rightarrow$ 機台現鈔庫存。 |
| **Sequence Diagram** | `service/AtmSessionManager.java` | 完整還原「提款」與「查詢餘額」兩張循序圖的物件呼叫鏈，並在確認取卡（`takeCard`）後才執行實際扣款與吐鈔。 |
| **CRC Cards (1～8)** | `model/*`、`service/*` | 將 `DailyLimitPolicy`、`AuthenticationService`、`CashDispenser` 等職責拆分至獨立類別，符合單一職責原則。 |

---

## 3. 核心商業規則（BR）與需求（REQ）落實

* **BR-01（每日提款限額）**：透過 `DailyLimitPolicy` 與 `Account.getEffectiveDailyWithdrawn(LocalDate)` 控管每日累計上限 `20,000` TWD，並於跨日後自動將今日已領金額歸零。
* **BR-02（密碼錯誤鎖卡）**：由 `AuthenticationService` 管理連續錯誤次數（`MAX_FAIL_COUNT = 3`），PIN 皆以 SHA-256 雜湊儲存與比對；達上限即鎖定卡片並退卡；依 BR-07 不建立交易紀錄。
* **BR-03（先退卡後吐鈔）**：檢核通過後，`WithdrawalService.prepareWithdrawal()` 先扣款並建立 `PENDING` 交易紀錄，`AtmSessionManager` 再轉入 `EJECTING_CARD` 退卡；確認取卡後才由 `dispensePrepared()` 吐鈔、扣除鈔票庫存並將同一筆紀錄標記為 `SUCCESS`。若取卡逾時或取卡後無法配鈔，則退回扣款並將紀錄標記為 `FAILED`。
* **BR-04（異常帳戶擋下）**：`Account.isStatusNormal()` 僅允許 `ACTIVE` 帳戶提款，凍結（`FROZEN`）或結清（`CLOSED`）帳戶於前置檢核即終止交易。
* **BR-05 & UC-01 S-2（機台現鈔與換百鈔）**：`CashDispenser` 追蹤千鈔與百鈔張數；若顧客選擇換百鈔但百鈔庫存不足，系統自動降級為一般配鈔並回傳提示訊息（`smallBillFallbackNotice = true`）。
* **REQ5（完整交易紀錄）**：依 BR-07，只有提款會產生 `TransactionRecord`（含 UUID、ATM ID、卡號、帳號、金額、時間、結果與失敗次數）並自動持久化。

---

## 4. 資料存放型態與持久化機制

本專案採「**本地 JSON 檔案持久化 ＋ 測試純記憶體雙模設計**」，直接透過 Spring Boot 內建 Jackson 讀寫，無需額外架設資料庫伺服器：

* **金額型態**：統一採用 `long`（新台幣整數元），避免浮點數精度誤差並直接對接前端 API。
* **正式執行模式**：`AtmDataStore()` 預設讀寫專案根目錄的 `data/atm-data.json`，伺服器重啟後帳戶餘額、今日累計額度、鎖卡狀態、鈔票庫存與交易紀錄皆會保留。
* **單元測試模式**：`new AtmDataStore(null)` 切換為純記憶體模式，確保各項 JUnit 測試彼此獨立且不汙染本地資料檔。

---

## 5. 本地測試帳號與常用指令

### 預設測試卡片（初始 PIN 皆為 `1234`）

| 卡片 ID | 說明 | 帳號（遮罩） | 初始餘額 | 每日限額 | 帳戶狀態 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `soil` | 吃土銀行（本行卡） | `0000****2026` | `50,000` | `20,000` | `ACTIVE` |
| `ridge` | 他行卡 | `0000****2027` | `12,000` | `20,000` | `ACTIVE` |
| `frozen` | 異常凍結測試卡 | `0000****2027` | `30,000` | `20,000` | `FROZEN` |

### 啟動與測試指令

```bash
# 執行核心邏輯單元測試（7 項規則與 JSON 持久化驗證）
./mvnw test -Dtest=AtmCoreLogicTest

# 啟動 Spring Boot 伺服器（開啟 http://localhost:18080）
./mvnw spring-boot:run

# 一鍵重置帳戶餘額、鎖卡狀態與鈔票庫存（免重啟伺服器）
curl -X POST http://localhost:18080/api/mock/reset
```