# 吃土銀行機台與 Java 展示接點

瀏覽器獨立展示檔是 `atm-preview.html`。使用測試卡及 PIN `1234`，可拖到卡口，或用鍵盤聚焦卡口後按 Enter。PIN 只送給當前 adapter，請勿輸入真實金融資料。

Java 版由現有 Maven Wrapper 建置，執行 `java -jar target/atm-prototype-0.1.0.jar` 後開啟本機 18080。Java 版頁面只載入 `java-adapter.js`。離線版以 `node scripts/build-offline-preview.cjs 路徑` 將共用畫面與獨立測試 adapter 封裝成 HTML，Node 只用於打包與測試，不是 Java 系統的依賴。

## 修改的檔案

- `index.html`、`assets/machine.css`：銀行場景、固定機台、設備與品牌樣式
- `assets/atm.js`、`assets/machine.js`、`assets/java-adapter.js`：操作畫面、設備互動、按鍵和音效、Java 通訊
- `MockScreenController.java`、`MockScreenSession.java`：Java 展示事件、測試 PIN 與設備狀態
- `docs/MACHINE.md`：執行、測試及整合說明
- `scripts/offline-adapter.js`、`scripts/build-offline-preview.cjs`：獨立離線預覽
- `scripts/machine-smoke.cjs`、`scripts/browser-smoke.cjs`、`MockScreenSessionTest.java`：瀏覽器驗收與展示狀態測試

## 與 Java 的暫用整合介面

同一瀏覽器工作階段查詢 `GET /api/mock/screen`，以 `POST /api/mock/action` 送出事件。事件欄位由操作決定。

| 事件 | 附加資料 | 顯示用途 |
| --- | --- | --- |
| start | 無 | 顯示插卡提示 |
| insert | cardId | 確認虛構測試卡 |
| submitPin | pinInput | 由 Java 比對測試 PIN 並管理重試次數 |
| select | amount | 整數新土幣展示金額 |
| submit | 無 | 確認展示提款 |
| takeCash / takeCard / takeReceipt | 無 | 使用者領取對應硬體物件 |
| printReceipt / receipt / services | 無 | 明細處理方式 |

回應含 `screen`、`amount`、`balance`、`remainingSeconds`、`cardId`、`cashBundle[{denomination,count}]`、`transactionTime`、`quickAmounts`、`scenario`、`mock`。前端只依回應顯示。展示 adapter 對無百元整數面額的金額沒有配鈔資料，介面仍可用金額顯示；正式面額、驗證和配鈔結果待組員定義。卡片識別碼用於展示外觀與事件介面，目前兩張卡共用展示設定。

## 待組員確認

正式插退卡、吐領鈔、明細與其他服務順序，以及 PIN 政策、帳戶對應、面額、限額、跨行費用、庫存、扣款、沖正、交易明細資料與設備逾時後果。此階段沒有正式帳戶資料存取或帳務更新，紙本與硬體均為虛擬設備。聲音使用 Web Audio，中文提醒優先用系統臺灣華語語音，瀏覽器缺少適用語音時仍會顯示文字提示。驗收不依賴聲卡或實體 ATM。

## 驗收

Java 21 Maven 建置及 6 項 JUnit 通過。Java 服務與離線 HTML 均於 Chromium 以 1366×768、1440×900、1920×1080 操作：拖卡有效與無效落點、三種鍵盤輸入、手動領鈔／取卡／領明細、三種明細選項、靜音與機台位置均通過，沒有未處理的頁面錯誤。另驗證 Web Audio 開啟和 `zh-TW` 語音事件，包括輪詢防重複及靜音。實際音色、Windows 硬體、實體讀卡及印表設備尚未驗證。

可在 Java 服務啟動後，用 `ATM_BASE_URL` 指向服務埠，再執行 `node scripts/machine-smoke.cjs`。離線用 `ATM_PREVIEW` 指向 HTML。需安裝 Playwright，可用 `CHROMIUM_PATH` 指定 Chromium。
