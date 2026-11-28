# ATM Withdrawal 畫面原型（第一階段）

Java 21、Spring Boot 3.5.8、Maven 3.9.11。僅限本機教學展示，不連接銀行。
此為程式執行備註，不是正式課程安裝文件或系統分析。

## Windows 本機

安裝 JDK 21，確認 `java -version` 顯示 21，`JAVA_HOME` 指向 JDK。
在解壓後專案根目錄開啟 PowerShell：

```powershell
.\mvnw.cmd clean verify
.\mvnw.cmd spring-boot:run
```

瀏覽器輸入 `http://127.0.0.1:18080/`；獨立畫面測試頁為同主機的 `/dev.html`。
Ctrl+C 停止程式。若連線失敗，檢查 Java 視窗的錯誤及 18080 是否被占用。
可用 `java -jar target/atm-prototype-0.1.0.jar --server.port=18081` 改用其他埠。

首次 Wrapper／Maven 建置需要網路下載套件。已建置的 JAR 啟動與所有操作畫面不需網路：

```powershell
java -jar target/atm-prototype-0.1.0.jar
```

Linux/macOS 使用 `./mvnw clean verify` 及 `./mvnw spring-boot:run`。
本次實測為 Linux JDK 21；Windows 指令與腳本已提供，但未在 Windows 執行。

## 第一階段的界線

所有畫面持續標示 Mock。PIN 不送到後端、不驗證、不儲存；請勿輸入真實資料。
餘額為固定 NT$50,000 展示資料，預設遮蔽。任何展示都不會扣款。
沒有正式帳戶、交易、鈔箱、沖正或稽核紀錄，也沒有 H2；避免在 UML 未確認前建立資料模型。
候選順序只用於操作畫面測試，並非正式 Use Case。獨立測試頁可直接預覽所有畫面。

Java `MockScreenSession` 是暫用展示狀態容器，`MockScreenController` 是暫用 API 接點，
兩者都不主張為正式 UML 類別。第二階段應依組員文件替換。
`MockSettings` 集中展示餘額、快速金額、36 秒倒數及 1.2 秒處理時間；均非銀行規範。
工作階段資料只在記憶體，重啟即清除，閒置五分鐘由伺服器清除。
PIN 只存在目前輸入欄；切換畫面即移除。一般頁沒有開發工具連結。

`dev.html` 只選擇畫面及 Mock 正常／吐鈔失敗／通訊逾時提示；與 ATM 分頁共用瀏覽器 session。
帳戶切換、調整餘額／鈔箱、扣款／沖正紀錄與完整重置工具留待第二階段。
目前 API 限 loopback，勿以此未設管理權限的原型公開部署。

## 程式位置

- `design/original/`：完整原始附件，保留 HTML、截圖及 DESIGN.md 作比對，非執行資源。
- `src/main/resources/static/`：沿用 Stitch 版型的 ATM 與獨立測試頁。
- `src/main/java/edu/atm/prototype/`：Java 啟動程式及暫用展示 adapter。
- `src/test/java/edu/atm/prototype/`：Mock 狀態與 HTTP 整合測試，非正式業務情境測試。
- `docs/DEVELOPMENT.md`：變更、AI 程式協助紀錄及待確認項目。

前端只呼叫 `/api/mock/screen`、`/api/mock/action`、`/api/mock/preview`。
金額使用 Java `long` 整數新臺幣；前端不存帳戶、不計算交易結果。
處理結果及倒數期限由 Java 計時，重新載入網頁不重啟倒數。

## 雲端沙箱備註

雲端的 Maven 快取使用 `/workspace/.m2/repository`，代理設定在 checkout 外的
`/workspace/maven-settings.xml`。環境有 `HTTPS_PROXY` 時，Maven 需依平台代理設定；
勿關閉 TLS／憑證驗證。Windows 一般網路不需要此雲端設定檔。

選用的 Chromium 畫面測試指令與實測限制請見 [驗證紀錄](docs/VALIDATION.md)。

新版吃土銀行機台的操作、離線預覽打包方式、Java 事件介面及待確認事項見 [機台開發紀錄](docs/MACHINE.md)。新版使用新土幣，測試 PIN 為 `1234`。
