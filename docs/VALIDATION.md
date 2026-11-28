# 第一階段程式驗證結果

驗證日期：2026-11-28。主機：Linux x86_64，OpenJDK **JDK** 21.0.13，Maven 3.9.11，Spring Boot 3.5.8。
雲端原先只有 JRE；以 Debian 官方套件補齊同版 JDK，並比對官方套件索引 SHA-256。
Maven 透過平台 HTTP CONNECT 代理存取 HTTPS 套件來源，TLS 驗證保持啟用。
Wrapper 發行檔比對官方 SHA-512，並將 SHA-256 固定於 wrapper properties。

## 已執行

- Maven `clean verify` 與可重複執行的 `bash scripts/cloud-build.sh`：成功。
- JUnit 5：6 項測試執行，6 通過，0 失敗、0 錯誤、0 跳過。
- Mock 單元測試：倒數初值、期限、重複／並行送出不重啟展示、取消清除、獨立 session、無效輸入、錯誤情境、餘額不變。
- HTTP 整合測試：靜態頁、no-store、餘額遮蔽、取卡倒數，以及拒絕含 PIN 的 action payload。
- 實際啟動可執行 JAR，HTTP `/` 及 `/api/mock/screen` 可用；重啟後重新驗證。
- Chromium／Playwright 操作：待機、插卡、PIN 畫面、主選單、自訂金額、確認、處理、領現金、取卡、完成。
- 退卡畫面重新整理後，剩餘秒數繼續降低而非回到 36。
- 14 個候選畫面 × 4 個 viewport：1024×720、1280×800、768×600、390×844。
- 無水平溢出；操作按鈕最小 60px（正式樣式至少 64px），沒有超出螢幕左右邊界。
- 1024×720 主服務選單完整符合視窗高度。窄螢幕可向下捲動，不以 overflow-hidden 裁切。
- 吐鈔失敗、通訊逾時及獨立開發頁預覽：通過。
- 攔截所有外部網路請求後，操作仍通過；外部請求 0，JavaScript pageerror 0。
- 已目視比對主選單、退卡、自訂金額截圖。14 張測試截圖保存在 artifacts/screenshots（忽略的產物）。

## 重跑

Java：Windows `./mvnw.cmd verify`（PowerShell 建議 `.\mvnw.cmd verify`），Linux `./mvnw verify`。
雲端：`bash scripts/cloud-build.sh`。

選用瀏覽器檢查需要 Node.js 與 Playwright；不是啟動 ATM 的必要工具：

```sh
npm install --no-save --package-lock=false playwright
npx playwright install chromium
node scripts/browser-smoke.cjs
```

先啟動 JAR；預設測試主機為 127.0.0.1:18080。本次雲端使用現有 `/usr/bin/chromium`：

```sh
NODE_PATH=/workspace/browser-tests/node_modules CHROMIUM_PATH=/usr/bin/chromium node scripts/browser-smoke.cjs
```

## 尚未驗證／尚未實作

未在 Windows 實際執行安裝；提供的 PowerShell 指令仍需組員本機確認。
沒有執行正式 UCD 情境，因尚未收到正式文件。
測試不證明真實 PIN 驗證、帳務扣款、現金存量、吐鈔、沖正、銀行通訊或交易持久化有效。
以上功能在第一階段刻意不實作，並非以 Mock 通過代替正式交易驗證。
雲端設定草稿已儲存安裝與啟動指引；尚未由使用者發佈或於新任務驗證還原。
