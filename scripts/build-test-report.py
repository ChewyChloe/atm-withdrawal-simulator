"""Build the offline HTML/CSV from assertions and unmodified browser evidence."""
import csv
import hashlib
import html
import json
import re
import sys
from collections import Counter, defaultdict
from datetime import datetime
from pathlib import Path
from zoneinfo import ZoneInfo

root = Path(sys.argv[1]).resolve()
result_paths = sorted(root.glob("*/*/*/results.json"))
runs = []
for result_path in result_paths:
    runs.extend(json.loads(result_path.read_text()))
rows = defaultdict(list)
for row in runs:
    rows[row["id"]].append(row)

normal = """待機場景|開始使用|鏡頭推進|選擇本行卡|拖卡|吸卡與讀卡|PIN 畫面|觸控鍵盤|實體數字鍵|電腦鍵盤|清除退格與確認|正確 PIN|主選單|顯示餘額|隱藏餘額|快速提款|預設金額|自訂金額|提款確認頁|返回修改|確認提款|處理中|吐鈔動畫|等待領鈔|實際領鈔|明細選擇|略過明細|顯示於螢幕|螢幕明細核對|選擇列印|紙張推出|領取紙張|繼續服務|回到主選單|結束交易|退卡動畫|等待取卡|實際取卡|操作結束|鏡頭拉遠|恢復待機|選擇他行卡|他行完整交易""".split("|")
exceptions = """未選卡|錯誤拖曳位置|卡片回位|插卡前輸入|空白 PIN|PIN 錯誤|PIN 重試|PIN 上限|PIN 時取消|空白金額|零元|不合法金額|不支援面額|餘額不足|提款限額|ATM 現金不足|確認前取消|操作逾時|交易失敗|吐鈔失敗|現金未領|領鈔逾時|金融卡未取|取卡逾時|紙本未領|紙本逾時|重複確認|快速操作|交易中重新整理|Java 連線中斷|Java 恢復|取消後重啟""".split("|")
sounds = """按鍵聲|吸卡聲|退卡聲|吐鈔聲|列印聲|取卡提醒|領鈔提醒|取卡語音事件|領鈔語音事件|靜音|音量|輪詢不重播|領鈔後停止提醒|取卡後停止提醒|實際可聽音質""".split("|")
catalog = {}
for prefix, group, labels in [("F","正常操作",normal),("E","例外及邊界",exceptions),("A","音效與語音",sounds)]:
    catalog.update({f"{prefix}{i:02}":(group,name) for i,name in enumerate(labels,1)})
catalog.update({
    "D01":("配鈔","單份千元換百元"),
    "D02":("配鈔","低於千元不顯示換鈔"),
    "J01":("Java 回歸","Java 建置、測試與 JAR"),
    "S01":("正式規格","正式帳務、扣款與沖正"),
    "S02":("正式規格","交易紀錄、跨行費率及卡片回收規則"),
})
unavailable = {
    "E15":("PENDING SPECIFICATION","提款限額尚無正式規格，餘額檢查不能代替限額。"),
    "E16":("NOT IMPLEMENTED","沒有 ATM 現金庫存模型或前台注入入口。現有配鈔只算展示面額。"),
    "E18":("NOT IMPLEMENTED","一般操作中沒有交易閒置倒數。E24 另測目前的取卡倒數。"),
    "E19":("BLOCKED","模擬失敗由開發工具選取展示狀態，正常提款路徑無可觸發入口。依要求未強制切換。"),
    "E20":("BLOCKED","模擬吐鈔失敗僅能由開發工具切換，沒有可由正常使用者操作觸發的設備故障。"),
    "E22":("PENDING SPECIFICATION","未設定領鈔逾時或現金回收規則。E21 單獨測試等待。"),
    "E26":("PENDING SPECIFICATION","未設定紙本領取逾時和後續處理。E25 單獨測試等待。"),
    "A10":("NOT IMPLEMENTED","按上一版需求移除客戶介面上的靜音。"),
    "A11":("NOT IMPLEMENTED","按上一版需求移除音量控制。"),
    "A15":("BLOCKED","Chromium 的 WebAudio 與 speechSynthesis 呼叫已紀錄。沒有實體聲卡或可驗證的臺灣華語播放，錄影無音軌。"),
    "S01":("PENDING SPECIFICATION","測試 Java 展示狀態與配鈔，沒有正式帳務交易可驗證。"),
    "S02":("PENDING SPECIFICATION","尚無組員確認的資料持久化、跨行費率和卡片回收規則。"),
}
severity = {"PASS":0,"NOT IMPLEMENTED":1,"PENDING SPECIFICATION":2,"BLOCKED":3,"FAIL":4}
log = (root/"logs/maven.log").read_text()
successful_runs = re.findall(r"Tests run: ([1-9]\d*), Failures: 0, Errors: 0, Skipped: 0", log)
passed_java = "BUILD SUCCESS" in log and bool(successful_runs)
rows["J01"].append({"id":"J01","mode":"java","status":"PASS" if passed_java else "FAIL","operation":"Maven verify、執行交付 JAR 並跑實際 UI","expected":"所有既有測試成功且 JAR 可啟動","actual":f"{successful_runs[-1]} 項 JUnit 成功，JAR 透過 Java 21 啟動並提供瀏覽器測試" if passed_java else "請參考 Maven 日誌","image":None})
for key,(category,name) in catalog.items():
    seen={r.get("mode") for r in rows[key]}
    expected_modes={"java"} if key in {"E30","E31","J01"} else {"java","offline"}
    if key in unavailable and not seen:
        state,reason=unavailable[key]
        rows[key].append(dict(id=key,mode="—",status=state,operation="檢查目前入口與程式支援",expected=name,actual=reason))
    elif key not in unavailable:
        for mode in expected_modes-seen:
            rows[key].append(dict(id=key,mode=mode,status="BLOCKED",operation=name,expected="執行對應流程",actual="上游步驟未完成，沒有此項獨立驗證紀錄。"))
for key in rows.keys()-catalog.keys():
    catalog[key]=("測試執行","端對端中斷／頁面錯誤")
counts=Counter(max((r["status"] for r in group),key=severity.__getitem__) for group in rows.values())
detail=Counter(r["status"] for group in rows.values() for r in group)
def sanitize(value):
    return re.sub(r"\x1b\[[0-9;]*m","",str(value or ""))
def h(value):
    return html.escape(sanitize(value),quote=True)
def version():
    jar=root/"atm-tested.jar"
    return hashlib.sha256(jar.read_bytes()).hexdigest()
with (root/"test-results.csv").open("w",encoding="utf-8-sig",newline="") as f:
    fields="id category name mode viewport suite status operation expected actual image".split()
    w=csv.DictWriter(f,fieldnames=fields,extrasaction="ignore")
    w.writeheader()
    for key in sorted(rows):
        for row in rows[key]:
            w.writerow({**row,"category":catalog[key][0],"name":catalog[key][1],"viewport":f"{row['width']}×{row['height']}" if "width" in row else "", "actual":sanitize(row["actual"])})
sections=[]
for key in sorted(rows):
    category,name=catalog[key]
    result=max((r["status"] for r in rows[key]),key=severity.__getitem__)
    sections.append(f'<article data-category="{h(category)}" data-result="{h(result)}"><details><summary><b>{h(key)} {h(name)}</b> <span class="badge">{h(result)}</span></summary>')
    for r in rows[key]:
        scope=f"{r.get('mode','')} {r.get('width','')}×{r.get('height','')} {r.get('suite','')}" if "width" in r else r.get("mode","")
        image = h(r.get("image"))
        directory=f"{r['mode']}/{r['width']}x{r['height']}/{r['suite']}" if "width" in r else None
        events=f' <a href="{h(directory)}/events.json">操作及音訊日誌</a>' if directory else ""
        sections.append(f'<section><h3>{h(scope)} · {h(r["status"])}</h3><p><b>操作／重現</b> {h(r["operation"])}</p><p><b>預期</b> {h(r["expected"])}</p><pre>{h(r["actual"])}</pre>{events}')
        if image:
            sections.append(f'<p><a class="photo" href="{image}"><img loading="lazy" src="{image}" alt="{h(key)} 實際瀏覽器截圖"></a></p>')
        sections.append("</section>")
    sections.append("</details></article>")
category_summary=[]
for category in sorted({item[0] for item in catalog.values()}):
    ids=[i for i,v in catalog.items() if v[0]==category]
    states=[max((r["status"] for r in rows[i]),key=severity.__getitem__) for i in ids]
    pass_count=states.count("PASS"); fail_count=states.count("FAIL")
    executed=pass_count+fail_count
    rate=f"{pass_count/executed:.1%}" if executed else "—"
    category_summary.append(f"<tr><td>{h(category)}</td><td>{len(ids)}</td><td>{pass_count}</td><td>{fail_count}</td><td>{rate}</td></tr>")
gallery=[]
for file in sorted(root.glob("*/*/*/animation-*.png")):
    name=h(file.relative_to(root))
    gallery.append(f'<a class="photo" href="{name}"><img loading="lazy" src="{name}" alt="{name}"><small>{name}</small></a>')
css="""body{margin:0 auto;padding:24px;max-width:1080px;background:#f5f0e8;color:#49382c;font:16px/1.55 system-ui,sans-serif}h1,h2{line-height:1.2}header,article,section.report{background:#fff;padding:16px;margin:12px 0;border:1px solid #d9c9b8;border-radius:8px}nav select{margin:0 12px 8px 0;font:inherit}summary{cursor:pointer}.badge{background:#ece0d3;border-radius:4px;padding:2px 6px;margin-left:8px}article section{border-top:1px solid #e4dbce;margin-top:12px}pre{white-space:pre-wrap;overflow-wrap:anywhere;background:#f6f4ef;padding:9px}img{width:min(100%,640px);height:auto;display:block}small{overflow-wrap:anywhere}dialog{border:0;max-width:94vw}dialog img{width:auto;max-width:90vw;max-height:83vh}dialog button{margin:8px}table{border-collapse:collapse}td,th{padding:6px 14px;border:1px solid #d9c9b8}code{overflow-wrap:anywhere}.gallery{display:grid;grid-template-columns:repeat(auto-fit,minmax(210px,1fr));gap:12px}.gallery a{color:inherit}"""
options="".join(f'<option>{h(name)}</option>' for name in sorted({v[0] for v in catalog.values()}))
statuses="".join(f"<option>{key}</option>" for key in severity)
stats=" · ".join(f"{key} {counts[key]}" for key in severity)
run_stats=" · ".join(f"{key} {detail[key]}" for key in severity)
time=datetime.now(ZoneInfo("Asia/Taipei")).strftime("%Y-%m-%d %H:%M UTC+8")
chromium=(root/"logs/chromium-version.txt").read_text().strip()
report=f"""<!doctype html><html lang="zh-Hant"><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><title>吃土銀行 ATM 驗收報告</title><style>{css}</style>
<header><h1>吃土銀行 ATM 驗收報告</h1><p>{h(time)} · Linux x86_64 · Java 21.0.13 · Chromium {h(chromium)} · Playwright</p><p>測試本次工作區中的最新換鈔版。JAR SHA-256 <code>{version()}</code></p>
<p><b>以測試項目計 {len(rows)} 項</b> · {stats}</p><p>以裝置、分支及環境的執行紀錄計 {sum(detail.values())} 筆 · {run_stats}</p>
<p>同一項目若有一條路徑失敗，摘要列 FAIL。表格的通過率為 PASS ÷（PASS + FAIL），不把未實作、待規格或受阻項目列入已執行。</p>
<p><a href="test-results.csv">CSV</a> · <a href="logs/maven.log">Maven／JUnit 日誌</a> · <a href="logs/java.log">Java 執行日誌</a> · <a href="animations/java-1366-main.mp4">實際操作錄影（無音軌）</a></p>
<p>截圖連結使用相對路徑。請完整解壓測試證據 ZIP，再開啟本檔。</p></header>
<section class="report"><h2>各類覆蓋及通過率</h2><table><thead><tr><th>類別</th><th>總項目</th><th>PASS</th><th>FAIL</th><th>已執行通過率</th></tr></thead><tbody>{''.join(category_summary)}</tbody></table></section>
<section class="report"><h2>問題與重測紀錄</h2><ul>
<li>E13：原版輸入 105 元會進入待領鈔，但無配鈔。修正限於避免空配鈔進入領鈔狀態，正式面額規則待組員確認。測試結果依本次執行紀錄。</li>
<li>E29：Java 工作階段應能在重新整理後繼續。離線版重新整理會回待機，是離線測試工具的限制，暫不列為正式 Java 版缺陷。</li>
<li>初次測試的 F06 等待 320ms 吸卡畫面時超時；F14/F15 在非同步回傳前檢查餘額；1920×1080 離線版 F22 的第二次取樣已跨入吐鈔。已保留早期結果與截圖，已改用瀏覽器動畫事件、即時設備狀態及回傳後的 UI 判定重跑。這些是測試同步修正，未藉此更改 ATM 功能。</li>
<li>音訊日誌記錄 WebAudio 啟動、語音呼叫與停止。測試 Chromium 語音清單為空，無法驗證實際播放音質。</li>
<li>三尺寸目視及邊界檢查涵蓋待機、PIN、主選單、確認、出鈔、明細和取卡。中英文按鍵仍可讀，部分服務名自然換行。</li>
<li>除 E30 刻意阻斷期間外，監視的動作 HTTP 請求均成功。Java 日誌未見未處理例外，瀏覽器無未處理的 JavaScript 錯誤。</li>
<li>使用者正常操作的驗收未以開發面板注入交易狀態。連線中斷只在瀏覽器阻斷到 Java 的 API，後端仍保持執行。</li>
</ul></section>
<nav aria-label="篩選"><label>類別 <select id="category"><option value="">全部</option>{options}</select></label><label>結果 <select id="result"><option value="">全部</option>{statuses}</select></label></nav>
{''.join(sections)}
<section class="report"><details><summary><b>動畫原始 PNG 序列</b>（點擊放大）</summary><div class="gallery">{''.join(gallery)}</div></details></section>
<dialog id="preview"><form method="dialog"><button>關閉</button></form><img alt="放大截圖"></dialog>
<script>
const category=document.querySelector('#category'),result=document.querySelector('#result'),dialog=document.querySelector('#preview');
function filter(){{for(const el of document.querySelectorAll('article'))el.hidden=Boolean((category.value&&el.dataset.category!==category.value)||(result.value&&el.dataset.result!==result.value));}}
category.onchange=result.onchange=filter;
for(const link of document.querySelectorAll('a.photo'))link.onclick=e=>{{e.preventDefault();dialog.querySelector('img').src=link.href;dialog.showModal();}};
</script></html>"""
(root/"test-report.html").write_text(report)
print("Cases",len(rows),dict(counts),"records",dict(detail))
