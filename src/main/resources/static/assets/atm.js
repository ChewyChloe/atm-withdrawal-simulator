"use strict";
// 此檔案只呈現 Java 提供的 Mock 畫面，不決定驗證、帳務或交易結果。
const stage = document.querySelector("#stage"),
  dock = document.querySelector("#dock"),
  notice = document.querySelector("#notice");
const startOverlay = document.querySelector("#start-overlay");
const startNotice = document.querySelector("#start-notice");
let current,
  busy = false,
  polling = false;
const formatTransactionDate = value =>
  value ? new Intl.DateTimeFormat("zh-TW", {dateStyle:"short",timeStyle:"medium",hourCycle:"h23",timeZone:"Asia/Taipei"}).format(new Date(value)) : "—";
const currency = "新土幣";
const money = (n) => Number(n).toLocaleString("zh-TW") + " " + currency;
const receiptFee = value => value == null ? "—" : money(value);
function createReceiptFields(view, forScreen = false) {
  const data = view.receiptDetails ?? {};
  const detail = document.createElement("dl");
  detail.className = "receipt-fields";
  const fields = [
    ["交易金額", view.amount == null ? null : money(view.amount)],
    ["手續費", receiptFee(view.fee)],
    ["交易類別", data.transactionType],
    ["交易結果", data.result],
    ["機台代號", data.terminalId],
    ["設置地點", data.location],
    ["提款機銀行代號", data.operatorBankCode],
    ["發卡銀行代號", data.issuerBankCode],
    ["帳號", data.maskedAccount],
    ["帳戶餘額", data.availableBalance == null ? "未提供" : money(data.availableBalance)],
    ["交易時間", formatTransactionDate(view.transactionTime)],
    ["交易序號", data.reference],
  ].filter(([label]) => !view.balanceInquiry || !["交易金額", "手續費", "交易序號"].includes(label));
  for (const [label,value] of fields) {
    const row = document.createElement("div");
    if (forScreen && label === "交易結果") row.className = "receipt-result";
    if (forScreen && label === "交易金額") row.className = "receipt-total";
    if (forScreen && label === "交易序號") row.classList.add("receipt-reference");
    const labelElement = document.createElement("dt");
    labelElement.textContent = label;
    const valueElement = document.createElement("dd");
    valueElement.textContent = value ?? "—";
    if (forScreen && label === "交易金額" && view.amount != null) {
      const number = document.createElement("span");
      number.textContent = Number(view.amount).toLocaleString("zh-TW");
      const unit = document.createElement("small");
      unit.textContent = " " + currency;
      valueElement.replaceChildren(number, unit);
    }
    if (forScreen && label === "帳戶餘額" && data.availableBalance != null) {
      const amount = document.createElement("span");
      amount.textContent = "********";
      const toggle = button("顯示帳戶餘額", () => {
        const show = toggle.getAttribute("aria-pressed") === "false";
        amount.textContent = show ? value : "********";
        toggle.setAttribute("aria-pressed", String(show));
        toggle.classList.toggle("is-visible", show);
      }, "balance-eye");
      toggle.setAttribute("aria-label", "顯示帳戶餘額");
      toggle.setAttribute("aria-pressed", "false");
      toggle.innerHTML = '<svg aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M2 12s3.5-6 10-6 10 6 10 6-3.5 6-10 6S2 12 2 12Z"/><circle cx="12" cy="12" r="2.5"/><path class="eye-slash" d="M4 4l16 16"/></svg>';
      valueElement.classList.add("receipt-balance");
      valueElement.replaceChildren(amount, toggle);
    }
    row.append(labelElement,valueElement);
    detail.append(row);
  }
  if (forScreen) {
    const total = detail.querySelector(".receipt-total");
    if (total) detail.prepend(total);
    detail.prepend(detail.querySelector(".receipt-result"));
  }
  return detail;
}
const buttonEnglish = new Map([
  ["開始使用", "Start"],
  ["取消 / 退卡", "Cancel / Eject card"],
  ["返回", "Back"],
  ["繼續", "Continue"],
  ["確認金額", "Confirm amount"],
  ["確認提款", "Confirm withdrawal"],
  ["清除", "Clear"],
  ["退格", "Backspace"],
  ["查詢餘額", "Check balance"],
  ["其他金額", "Other amount"],
  ["重新輸入", "Try again"],
  ["重新輸入金額", "Enter another amount"],
  ["再次服務", "More services"],
  ["結束交易", "End transaction"],
  ["要換百元鈔", "Use 100 notes"],
  ["不用換鈔", "Keep denominations"],
  ["不列印明細表", "No receipt"],
  ["列印明細表", "Print receipt"],
  ["提款", "Withdrawal"],
  ["存款", "Deposit"],
  ["轉帳", "Transfer"],
  ["繳費/繳稅", "Bills and taxes"],
  ["信用卡服務", "Credit card services"],
  ["其他服務", "Other services"],
  ["愛心捐款", "Donations"],
]);
function appendButtonEnglish(button, label) {
  const english = buttonEnglish.get(label);
  if (!english) return;
  const subtitle = document.createElement("small");
  subtitle.className = "button-en";
  subtitle.lang = "en";
  subtitle.textContent = english;
  button.append(subtitle);
}
function button(label, action, css = "") {
  const b = document.createElement("button");
  b.textContent = label;
  appendButtonEnglish(b, label);
  b.className = css;
  if (label === "取消 / 退卡") b.dataset.key = "取消";
  if (label === "確認提款") b.dataset.key = "確認";
  b.onclick = action;
  return b;
}
document.querySelector("#start-actions").append(button("開始使用", () => act("start")));
// 展示用：一鍵恢復帳戶餘額、鎖卡狀態、交易紀錄與鈔票庫存
document.querySelector("#reset-data").onclick = async () => {
  if (busy || !confirm("確定要重置測試資料嗎？\n帳戶餘額、鎖卡狀態、交易紀錄與鈔票庫存都會恢復為初始值，進行中的操作會結束。")) return;
  busy = true;
  actionVersion++;
  notice.textContent = "";
  try {
    await request("reset", {});
    render(await request("screen"));
    startNotice.textContent = "測試資料已重置。";
  } catch (e) {
    notice.textContent = "無法重置測試資料，請稍後再試";
  } finally {
    busy = false;
  }
};
let actionVersion = 0;
async function act(action, amount, details = {}) {
  if (busy) return;
  busy = true;
  actionVersion++;
  notice.textContent = "";
  startNotice.textContent = "";
  try {
    const view = await request("action", {
      action, ...details,
      ...(amount === undefined ? {} : { amount }),
    });
    render(view);
  } catch (e) {
    if (action === "start") startNotice.textContent = e.message;
    else notice.textContent = e.message;
    if (current) render(current);
  } finally {
    busy = false;
  }
}
function shell(title, subtitle, icon = "") {
  stage.innerHTML = `<div class="center">${icon}<h1>${title}</h1><p class="caption">${subtitle}</p></div>`;
  return stage.firstElementChild;
}
function nav(back, nextLabel, next) {
  dock.append(button("取消 / 退卡", () => act("cancel"), "cancel"));
  if (back) dock.append(button("返回", () => act("back"), "back"));
  const spacer = document.createElement("div");
  spacer.className = "spacer";
  dock.append(spacer);
  if (nextLabel) dock.append(button(nextLabel, next));
}
function quick(container, amounts) {
  for (const n of amounts)
    container.append(button(money(n), () => act("select", n)));
}
function entry(pin) {
  stage.innerHTML = `<div class="split"><section><h1>${pin ? "請輸入 PIN 碼" : "請輸入提款金額"}</h1><p class="caption">${pin ? "請勿輸入真實金融卡密碼" : `金額單位：${currency}`}</p><input class="entry" aria-label="${pin ? "PIN 碼" : "提款金額"}" type="${pin ? "password" : "text"}" inputmode="numeric" autocomplete="off" maxlength="${pin ? 12 : 9}" aria-describedby="entry-notice"><p id="entry-notice" role="alert"></p></section><div class="keypad" aria-label="數字鍵盤"></div></div>`;
  const input = stage.querySelector("input"),
    keys = stage.querySelector(".keypad");
  const entryNotice = stage.querySelector("#entry-notice");
  const isValidEntry = () => input.value !== "" && (pin || Number(input.value) > 0);
  function clearEntryNotice() {
    if (isValidEntry()) {
      entryNotice.textContent = "";
      input.removeAttribute("aria-invalid");
    }
  }
  input.oninput = () => {
    input.value = input.value.replace(/\D/g, "").slice(0, pin ? 12 : 9);
    clearEntryNotice();
  };
  for (const k of [
    "1",
    "2",
    "3",
    "4",
    "5",
    "6",
    "7",
    "8",
    "9",
    "清除",
    "0",
    "退格",
  ])
    keys.append(
      button(
        k,
        () => {
          input.value =
            k === "清除"
              ? ""
              : k === "退格"
                ? input.value.slice(0, -1)
                : (input.value + k).slice(0, pin ? 12 : 9);
          clearEntryNotice();
        },
        k.length > 1 ? "utility" : "",
      ),
    );
  const submit = () => {
    if (!isValidEntry()) {
      entryNotice.textContent = "請先輸入數字";
      input.setAttribute("aria-invalid", "true");
      return;
    }
    const pinInput = pin ? input.value : undefined;
    const n = Number(input.value);
    input.value = "";
    pin ? act("submitPin", undefined, {pinInput}) : act("select", n);
  };
  keys.querySelectorAll("button").forEach((key, index) => {
    key.dataset.key = ["1","2","3","4","5","6","7","8","9","清除","0","退格"][index];
    key.addEventListener("click", () => {
      audio.tone("key");
      input.focus({preventScroll: true});
    });
  });
  input.onkeydown = (e) => {
    if (e.key === "Enter") { e.preventDefault(); audio.tone("key"); submit(); }
    else if (/^[0-9]$/.test(e.key)) audio.tone("key");
  };
  nav(!pin, pin ? "繼續" : "確認金額", submit);
  dock.lastElementChild.dataset.key = "確認";
  input.focus({preventScroll: true});
}
function render(v) {
  const same = current && current.screen === v.screen;
  current = v;
  updateHardware(v);
  startOverlay.hidden = v.screen !== "standby";
  if (same && ["processing", "card"].includes(v.screen)) {
    const timer = stage.querySelector("#timer");
    if (timer) timer.textContent = v.remainingSeconds;
    return;
  }
  stage.innerHTML = "";
  dock.innerHTML = "";
  stage.closest(".terminal").classList.toggle("terminal-receipt", v.screen === "receipt");
  switch (v.screen) {
    case "standby":
      shell(
        "歡迎使用吃土銀行 ATM",
        "",
        '<img class="card-icon" src="/assets/brand/eat-soil-bank-logo.svg" alt="模擬金融卡">',
      );
      break;
    case "insert":
      shell(
        "請插入金融卡",
        "請將金融卡拖曳至插卡口",
      );

      break;
    case "pin":
      entry(true);
      break;
    case "menu": {
      stage.innerHTML =
        '<div class="menu"><section class="quick-column" data-purpose="quick-withdraw-column"><h2>快速提款</h2></section><section class="services" data-purpose="services-matrix"><h1>選擇服務</h1><div class="service-grid"></div></section></div>';
      const presets = stage.querySelector(".quick-column");
      quick(presets, v.quickAmounts);
      const grid = stage.querySelector(".service-grid");
      [
        "提款",
        "存款",
        "轉帳",
        "繳費/繳稅",
        "信用卡服務",
        "其他服務",
        "愛心捐款",
      ].forEach((label, i) => {
        const b = button("", () => act("withdraw"));
        b.innerHTML = `<span class="number">${i + 1}</span><span>${label}</span><small>${i ? "未開放" : "選擇提款金額"}</small>`;
        appendButtonEnglish(b, label);
        b.disabled = i > 0;
        grid.append(b);
      });
      const balance = document.createElement("div");
      balance.className = "balance";
      const value = v.balance === null ? "********" : money(v.balance);
      balance.innerHTML = `<div>帳戶餘額<strong>${value}</strong></div><div>可用餘額<strong>${value}</strong></div>`;
      dock.append(balance);
      const spacer = document.createElement("div");
      spacer.className = "spacer";
      dock.append(
        spacer,
        button("查詢餘額", () =>
          act("balance"),
        ),
        button("取消 / 退卡", () => act("cancel"), "cancel"),
      );
      break;
    }
    case "quick":
      stage.innerHTML =
        `<h1>請選擇提款金額</h1><p class="caption">金額單位：${currency}</p><div class="amounts"></div>`;
      quick(stage.querySelector(".amounts"), v.quickAmounts);
      nav(true, "其他金額", () => act("custom"));
      break;
    case "amount":
      entry(false);
      break;
    case "confirm": {
      const c = shell("請確認提款資訊", "請核對下列金額");
      const r = document.createElement("div");
      r.className = "receipt";
      r.innerHTML = `<span>提款金額</span><strong>${money(v.amount)}</strong>`;
      c.append(r);
      let useSmallNotes = false;
      nav(true, "確認提款", () => {
        if (!stage.querySelector(".exchange-dialog")) act(useSmallNotes ? "submitSmallNotes" : "submit");
      });
      if (v.canExchangeThousand) {
        const dialog = document.createElement("section");
        dialog.className = "exchange-dialog";
        dialog.setAttribute("role", "dialog");
        dialog.setAttribute("aria-labelledby", "exchange-title");
        const panel = document.createElement("div");
        panel.className = "exchange-panel";
        panel.innerHTML = '<h2 id="exchange-title">是否將 1,000 新土幣<br>換成 10 張百元鈔？</h2>';
        const choices = document.createElement("div");
        choices.className = "exchange-actions";
        function choose(exchange) {
          useSmallNotes = exchange;
          dialog.remove();
          updatePhysicalKeys();
          const summary = document.createElement("p");
          summary.textContent = exchange ? "將 1,000 新土幣換成 10 張百元鈔" : "維持原配鈔";
          c.append(summary);
          dock.querySelector('[data-key="確認"]').focus({preventScroll:true});
        }
        choices.append(
          button("不用換鈔", () => choose(false), "back"),
          button("要換百元鈔", () => choose(true))
        );
        panel.append(choices);
        dialog.append(panel);
        stage.append(dialog);
        choices.firstElementChild.focus({preventScroll:true});
      }
      break;
    }
    case "processing":
      shell(
        "交易處理中",
        "請稍候",
        '<div class="spinner" role="img" aria-label="處理中"></div>',
      );
      break;
    case "cash":
      shell(
        "請領取您的現金",
        "",
        `<strong class="withdrawal-amount">${money(v.amount)}</strong>`,
      );

      break;
    case "card": {
      const c = shell(
        "請取回您的金融卡",
        "",
        '<img class="card-icon" src="/assets/brand/eat-soil-bank-logo.svg" alt="退出的金融卡">',
      );
      const pill = document.createElement("div");
      pill.className = "pill";
      pill.innerHTML = `請在 <strong id="timer">${v.remainingSeconds}</strong> 秒內取卡`;
      if (v.message) c.querySelector(".caption").textContent = v.message;
      c.append(pill);

      break;
    }
    case "complete": {
      shell("操作已結束", "謝謝您的使用");
      const more = button("再次服務", null);
      more.disabled = true;
      dock.append(more);
      break;
    }
    case "failure":
      shell("交易失敗", "").querySelector(".caption").textContent = v.message || "無法提領現金";
      break;
    case "cancelled":
      shell("交易已取消", "");

      break;
    case "cardTimeout":
      shell("逾時未取回卡片", "");
      break;
    case "timeout":
      shell("操作逾時", "");
      break;
    case "locked":
      shell("卡片已鎖定", "").querySelector(".caption").textContent = v.message || "已停止交易";
      break;
    case "insufficient":
      shell("無法提款", "").querySelector(".caption").textContent = v.message || "請重新輸入提款金額";
      nav(false, "重新輸入金額", () => act("retryAmount"));
      break;
    case "printingReceipt":
      shell("請取走明細表", "點選出單口的明細表即可查看");
      break;
    case "receipt": {
      stage.innerHTML = `<article class="receipt-panel">
        <header class="receipt-brand"><img src="/assets/brand/eat-soil-bank-logo.svg" alt="">吃土銀行</header>
        <h1 class="receipt-title">交易明細</h1>
      </article>`;
      stage.querySelector(".receipt-title").textContent = v.balanceInquiry ? "餘額查詢明細" : "交易明細";
      stage.querySelector(".receipt-panel").append(createReceiptFields(v, true));
      dock.append(
        button("列印明細表", () => act("printReceipt")),
        button("不列印明細表", () => act("skipPrint"), "back"),
      );
      break;
    }
  }
  updatePhysicalKeys();
}
async function poll() {
  if (busy || polling) return;
  polling = true;
  const version = actionVersion;
  try {
    const v = await request("screen");
    if (busy || version !== actionVersion) return;
    if (
      !current ||
      v.screen !== current.screen ||
      ["processing", "card"].includes(v.screen) ||
      v.balance !== current.balance ||
      v.paperReady !== current.paperReady
    )
      render(v);
  } catch (e) {
    notice.textContent = "暫時無法連線，請稍後再試";
  } finally {
    polling = false;
  }
}
poll();
setInterval(poll, 400);
window.addEventListener("pagehide", () => {
  const input = stage.querySelector("input");
  if (input) input.value = "";
});
