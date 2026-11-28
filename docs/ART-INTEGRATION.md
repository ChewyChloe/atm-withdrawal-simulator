# 正式素材整合

素材來源為 GitHub 原始 `art/`，本次基準提交為 `e58b03f`。原檔與 V2 ZIP 保留原樣。執行用素材放在 `src/main/resources/static/assets/`，PNG 僅做裁切、遮罩與 WebP 壓縮，Logo SVG 逐位元複製。

| 原始素材 | 開發版本／用途 |
| --- | --- |
| B61B6D8C | environment/bank-interior.webp，銀行背景 |
| A71C5A4A | machine/atm-body.webp，正視圖與原機台硬體 |
| eat-soil-bank-logo-v2.svg | brand/eat-soil-bank-logo.svg，牆面、機台、螢幕與單據 |
| D9588F29 | cards/eat-soil-bank.webp，末四碼 2026 |
| 6D93D7EB | cards/tahang-bank.webp，末四碼 2027 |
| AB975468 / 1BCEF9DB | currency/new-soil-1000.webp / new-soil-100.webp |
| 22F2B916 | 紙本排版參考，金額與日期皆不取自圖片 |
| A0E94567、E5E33C70 | 硬體／設計參考，未用設計總覽當背景 |
| eat-soil-bank-hardware-v2.zip | 以 positions.json 比對正視圖，保留基圖已對準的硬體 |

本行卡原檔仍可見波紋，未找到另一張符合文字描述的 2026 卡圖。預覽使用目前 GitHub 上的原圖。跨行卡與兩種鈔票均使用指定面額及圖樣的原始素材。

## 圖層定位

機台基圖 1024×1536。開發圖裁切原圖 (102,30) 到 (914,1218)，得到 812×1188，外圍棋盤格以透明遮罩移除。原素材中的金融卡與鈔票有 Alpha，按有效 Alpha 範圍裁去外部留白。所有定位皆以裁切後的機台寬高為基準，CSS 隨同機身等比例縮放。以下為左、上、寬、高，單位百分比。

| 圖層 | 座標 |
| --- | --- |
| 觸控螢幕 | 14.9, 31.4, 50.6, 33.15 |
| 插卡感應區 | 74.1, 54, 17.2, 10.5 |
| 退卡遮罩 | 74.6, 55.1, 15.5, 12 |
| 鍵盤 | 30.65, 69.6, 34.9, 7.9 |
| 吐鈔遮罩 | 31, 89.7, 43, 10.1 |
| 出單遮罩 | 74.5, 33.4, 16.3, 14.8 |

紙本以 HTML 動態排版。金額及時間來自既有 Java 回傳，缺少餘額或機號時省略該欄。收據、吐鈔與取卡事件沿用原 API。正式配鈔、費率、額度及各設備正式逾時行為仍以組員規格為準。Java 原始碼、API 與 Java 測試未改動。

## 變更檔案

- `src/main/resources/static/index.html`、`assets/machine.css`：場景、座標定位、螢幕版面及硬體遮罩
- `assets/machine.js`、`assets/atm.js`：雙卡拖曳、硬體圖層、動態收據及畫面呈現
- `assets/{environment,machine,brand,cards,currency}/`：分類後的開發素材
- `scripts/build-offline-preview.cjs`：新版單檔素材內嵌
- `scripts/machine-smoke.cjs`、`scripts/browser-smoke.cjs`：改版後的瀏覽器驗收

## 驗收結果

Java 21 Maven 建置成功，既有 6 項 JUnit 通過。Chromium 在 1366×768、1440×900、1920×1080 驗證機台不位移、頁面無捲軸、主選單及 PIN／金額輸入不必捲動、有效及無效拖卡、三種鍵盤輸入、手動領鈔／取卡／取明細、三種明細選項、倒數與例外畫面。瀏覽器無未處理錯誤，也無外部網路請求。靜音開關已實測，實體音訊輸出和裝置上的語音音色未驗證。
