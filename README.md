# 吃土銀行 ATM 提款模擬器

系統分析與設計期末專題（2026 第 XX 組）。本系統實作核心用例 UC-01 Withdraw Cash，
以 Java 21 + Spring Boot 撰寫，資料存放於本機 H2 資料庫，不需網路伺服器或另外安裝資料庫。

## 1. 環境需求

| 項目 | 需求 |
| --- | --- |
| 作業系統 | Windows 10/11、macOS 或 Linux |
| Java | JDK 21（必須是 21 以上） |
| 瀏覽器 | Chrome、Edge 或 Firefox 最新版 |
| 網路 | 第一次建置需連網下載套件；建置完成後可離線執行 |

不需要另外安裝 Maven，專案已附 Maven Wrapper（`mvnw`）。

## 2. 安裝 JDK 21

1. 下載並安裝 JDK 21（例如 Eclipse Temurin 21：https://adoptium.net/）。
   Windows 安裝時請勾選「Set JAVA_HOME」與「Add to PATH」。
2. 開啟新的命令提示字元或終端機，輸入：
   ```
   java -version
   ```
   看到 `version "21..."` 即代表安裝成功。

## 3. 啟動系統

1. 將 `2026期末專題第XX組.zip` 解壓縮。
2. 在解壓縮後的資料夾（有 `pom.xml` 的那層）開啟終端機。
   Windows：在資料夾網址列輸入 `powershell` 後按 Enter。
3. 執行下列指令（第一次約需 1～3 分鐘下載套件）：

| 平台 | 指令 |
| --- | --- |
| Windows PowerShell | `.\mvnw.cmd spring-boot:run` |
| macOS / Linux | `./mvnw spring-boot:run` |

4. 看到 `Started AtmPrototypeApplication` 字樣後，用瀏覽器開啟 http://127.0.0.1:18080/
5. 結束系統：在終端機按 `Ctrl + C`。

## 4. 測試資料

所有測試卡的 PIN 皆為 `1234`。

| 測試卡 | 身分 | 帳戶餘額 | 用途 |
| --- | --- | --- | --- |
| soil | 一般戶（本行） | 50,000 | 正常提款流程 |
| ridge | 學生戶（跨行） | 12,000 | 單筆上限 10,000、跨行手續費 |
| frozen | 凍結帳戶 | 30,000 | 帳戶異常，交易被拒 |

ATM 初始鈔票：1,000 元 × 50 張、100 元 × 50 張。單日提款上限 20,000 元。

## 5. 操作示範（對應 UC-01 Normal Flow）

1. 插入測試卡 `soil`，輸入 PIN `1234`（步驟 1～4）
2. 選擇「提款」，輸入金額，例如 2,000（步驟 5～8）
3. 選擇是否兌換百元鈔，並確認（步驟 9～10）
4. 系統扣款並建立交易紀錄後退卡，點「取卡」（步驟 11～12）
5. ATM 吐鈔，點「取鈔」（步驟 13～14）
6. 選擇是否列印收據，顯示交易完成（步驟 16～17）

例外情境：輸入錯誤 PIN、超過限額、餘額不足、使用 `frozen` 卡、不取卡等待逾時（系統會退回扣款）。

## 6. 查看資料庫（選用）

系統執行中開啟 http://127.0.0.1:18080/h2-console

- JDBC URL：`jdbc:h2:file:./data/atm-db`
- User Name：`sa`
- Password：（空白）

可查詢 `TRANSACTION_RECORDS` 等資料表，確認交易紀錄與帳務。

## 7. 常見問題

| 狀況 | 解決方式 |
| --- | --- |
| `java` 不是內部或外部命令 | JDK 未加入 PATH，重新安裝並勾選 Add to PATH，再開新的終端機 |
| `JAVA_HOME is not set` | 設定環境變數 JAVA_HOME 指向 JDK 21 安裝路徑 |
| Port 18080 已被占用 | 改用 `.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--server.port=18081"`，再開 http://127.0.0.1:18081/ |
| 想恢復初始資料 | 關閉系統，刪除專案中的 `data` 資料夾後重新啟動 |
| 執行測試 | `.\mvnw.cmd test`（macOS/Linux：`./mvnw test`） |
