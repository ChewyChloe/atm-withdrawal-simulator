# 吃土銀行 ATM Simulator

使用 Java 21 與 Spring Boot 的教學用 ATM 提款模擬器。以測試金融卡體驗插卡、PIN 輸入、提款、換百元鈔、領鈔、明細和退卡。請使用測試 PIN `1234`，避免輸入真實金融資料。

## 本機執行

安裝 JDK 21，確認 `java -version` 顯示 21。在專案根目錄執行：

| 平台 | 建置與測試 | 啟動 |
| --- | --- | --- |
| Windows PowerShell | `.\mvnw.cmd clean verify` | `.\mvnw.cmd spring-boot:run` |
| Linux / macOS | `./mvnw clean verify` | `./mvnw spring-boot:run` |

保持程式執行，開啟 <http://127.0.0.1:18080/>。若已建置，可直接執行 `java -jar target/atm-prototype-0.1.0.jar`。首次建置需連線下載套件，建置完成後可離線執行 JAR。

如需單檔畫面預覽，可用 Node.js 執行 `node scripts/build-offline-preview.cjs atm-preview.html`，再以瀏覽器開啟產出的 HTML。此預覽使用獨立展示資料，重新整理會回到待機。

Java 版的 PIN、配鈔與交易展示狀態均由後端處理。正式帳務、扣款和沖正仍待課程規格確認。
