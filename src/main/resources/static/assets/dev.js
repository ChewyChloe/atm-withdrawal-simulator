"use strict";
const screens = {
  standby: "待機",
  insert: "模擬插卡",
  pin: "PIN 輸入",
  pinError: "PIN 碼錯誤",
  locked: "PIN 碼錯誤達三次",
  insufficient: "餘額不足",
  services: "是否需要其他服務",
  receiptPrompt: "交易成功與明細選擇",
  printingReceipt: "請取走明細表",
  receipt: "交易明細",
  menu: "主服務選單",
  quick: "快速提款",
  amount: "自訂金額",
  confirm: "資訊確認",
  processing: "處理中",
  cash: "領取現金",
  card: "取回金融卡",
  complete: "完成",
  failure: "失敗",
  cancelled: "取消",
  timeout: "逾時",
};
const select = document.querySelector("#screen");
Object.entries(screens).forEach(([value, label]) => {
  const o = document.createElement("option");
  o.value = value;
  o.textContent = label;
  select.append(o);
});
async function preview(screen, scenario) {
  try {
    const r = await fetch("/api/mock/preview", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ screen, scenario }),
    });
    if (!r.ok) throw new Error("無法套用展示畫面");
    document.querySelector("#result").textContent = JSON.stringify(
      await r.json(),
      null,
      2,
    );
    document.querySelector("#status").textContent =
      "已套用，ATM 分頁將同步顯示。";
  } catch (e) {
    document.querySelector("#status").textContent = e.message;
  }
}
document.querySelector("#preview").onclick = () =>
  preview(select.value, document.querySelector("#scenario").value);
document.querySelector("#reset").onclick = () => preview("standby", "normal");
