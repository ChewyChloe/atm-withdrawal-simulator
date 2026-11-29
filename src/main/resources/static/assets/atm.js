"use strict";
// 此檔案只呈現 Java 提供的 Mock 畫面，不決定驗證、帳務或交易結果。
const stage = document.querySelector("#stage"),
  dock = document.querySelector("#dock"),
  notice = document.querySelector("#notice");
let current,
  busy = false,
  polling = false;
const formatTransactionDate = value =>
  value ? new Intl.DateTimeFormat("zh-TW", {timeZone:"Asia/Taipei"}).format(new Date(value)) : "—";
const currency = "新土幣";
const money = (n) => Number(n).toLocaleString("zh-TW") + " " + currency;
const buttonEnglish = new Map([
  ["開始使用", "Start"],
  ["取消 / 退卡", "Cancel / Eject card"],
  ["返回", "Back"],
  ["繼續", "Continue"],
  ["確認金額", "Confirm amount"],
  ["確認提款", "Confirm withdrawal"],
  ["清除", "Clear"],
  ["退格", "Backspace"],
  ["顯示餘額", "Show balance"],
  ["隱藏餘額", "Hide balance"],
  ["其他金額", "Other amount"],
  ["重新輸入", "Try again"],
  ["重新輸入金額", "Enter another amount"],
  ["繼續服務", "More services"],
  ["結束交易", "End transaction"],
  ["不列印也不顯示", "Skip receipt"],
  ["不列印，顯示於螢幕", "Display on screen"],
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
  b.onclick = action;
  return b;
}
let actionVersion = 0;
async function act(action, amount, details = {}) {
  if (busy) return;
  busy = true;
  actionVersion++;
  notice.textContent = "";
  try {
    const view = await request("action", {
      action, ...details,
      ...(amount === undefined ? {} : { amount }),
    });
    render(view);
  } catch (e) {
    notice.textContent = e.message;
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
  stage.innerHTML = `<div class="split"><section><h1>${pin ? "請輸入 PIN 碼" : "請輸入提款金額"}</h1><p class="caption">${pin ? "請勿輸入真實金融卡密碼" : "金額單位：${currency}"}</p><input class="entry" aria-label="${pin ? "PIN 碼" : "提款金額"}" type="${pin ? "password" : "text"}" inputmode="numeric" autocomplete="off" maxlength="${pin ? 12 : 9}"></section><div class="keypad" aria-label="數字鍵盤"></div></div>`;
  const input = stage.querySelector("input"),
    keys = stage.querySelector(".keypad");
  input.oninput = () => {
    input.value = input.value.replace(/\D/g, "").slice(0, pin ? 12 : 9);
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
        },
        k.length > 1 ? "utility" : "",
      ),
    );
  const submit = () => {
    if (!input.value || (!pin && Number(input.value) <= 0)) {
      notice.textContent = "請先輸入數字";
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
      keyFeedback(key.dataset.key);
      input.focus({preventScroll: true});
    });
  });
  input.onkeydown = (e) => {
    if (e.key === "Enter") { e.preventDefault(); keyFeedback("確認"); submit(); }
    else if (/^[0-9]$/.test(e.key)) keyFeedback(e.key);
  };
  nav(!pin, pin ? "繼續" : "確認金額", submit);
  dock.lastElementChild.dataset.key = "確認";
  input.focus({preventScroll: true});
}
function render(v) {
  const same = current && current.screen === v.screen;
  current = v;
  updateHardware(v);
  if (same && ["processing", "card"].includes(v.screen)) {
    const timer = stage.querySelector("#timer");
    if (timer) timer.textContent = v.remainingSeconds;
    return;
  }
  stage.innerHTML = "";
  dock.innerHTML = "";
  dock.classList.remove("receipt-options");
  switch (v.screen) {
    case "standby":
      shell(
        "歡迎使用吃土銀行 ATM",
        "請按「開始使用」",
        '<img class="card-icon" src="/assets/brand/eat-soil-bank-logo.svg" alt="模擬金融卡">',
      );
      dock.append(button("開始使用", () => act("start")));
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
      quick(stage.querySelector(".quick-column"), v.quickAmounts);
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
        button(v.balance === null ? "顯示餘額" : "隱藏餘額", () =>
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
      let exchange;
      if (v.canExchangeThousand) {
        const option = document.createElement("label");
        option.className = "exchange-option";
        exchange = document.createElement("input");
        exchange.type = "checkbox";
        option.append(exchange, "將 1,000 新土幣換成 10 張百元鈔");
        c.append(option);
      }
      nav(true, "確認提款", () => act(exchange?.checked ? "submitSmallNotes" : "submit"));
      break;
    }
    case "processing":
      shell(
        "交易處理中",
        "",
        '<div class="spinner" role="img" aria-label="處理中"></div>',
      );
      dock.textContent = "請稍候，避免重複操作";
      break;
    case "cash":
      shell(
        "請領取現金",
        "",
        `<strong class="withdrawal-amount">${money(v.amount)}</strong>`,
      );

      break;
    case "card": {
      const c = shell(
        "請取回卡片",
        "",
        '<img class="card-icon" src="/assets/brand/eat-soil-bank-logo.svg" alt="退出的金融卡">',
      );
      const pill = document.createElement("div");
      pill.className = "pill";
      pill.innerHTML = `請在 <strong id="timer">${v.remainingSeconds}</strong> 秒內取卡`;
      c.append(pill);

      break;
    }
    case "complete":
      shell("操作已結束", "謝謝您的使用");

      break;
    case "failure":
      shell(
        "交易失敗",
        "無法提領現金",
      );

      break;
    case "cancelled":
      shell("交易已取消", "");

      break;
    case "timeout":
      shell("操作逾時", "");
      break;
    case "pinError":
      shell("PIN 碼錯誤", "請重新輸入");
      nav(false, "重新輸入", () => act("retryPin"));
      break;
    case "locked":
      shell("PIN 碼錯誤達三次", "已停止交易");
      break;
    case "insufficient":
      shell("餘額不足", "請重新輸入提款金額");
      nav(false, "重新輸入金額", () => act("retryAmount"));
      break;
    case "receiptPrompt":
      shell("交易成功", "請選擇明細表處理方式");
      dock.classList.add("receipt-options");
      dock.append(
        button("不列印也不顯示", () => act("services"), "back"),
        button("不列印，顯示於螢幕", () => act("receipt")),
        button("列印明細表", () => act("printReceipt")),
      );
      break;
    case "printingReceipt":
      shell("請取走明細表", "");
      break;
    case "services":
      shell("是否需要其他服務", "");
      dock.append(
        button("繼續服務", () => act("more")),
        button("結束交易", () => act("done")));
      break;
    case "receipt": {
      stage.innerHTML = `<article class="receipt-panel">
        <header class="receipt-head"><div class="screen-brand"><img src="/assets/brand/eat-soil-bank-logo.svg" alt="">吃土銀行 · EAT SOIL BANK</div><h1>交易明細</h1><p>交易成功</p></header>
        <dl class="receipt-summary">
          <div><dt>交易類別</dt><dd>提款</dd></div>
          <div><dt>交易金額</dt><dd class="receipt-amount">${money(v.amount)}</dd></div>
          <div><dt>交易日期</dt><dd>${formatTransactionDate(v.transactionTime)}</dd></div>
        </dl>
        <dl class="receipt-private">
          <div><dt>交易帳號</dt><dd aria-label="帳號已隱藏">•••• ••••</dd></div>
          <div><dt>可用餘額</dt><dd aria-label="餘額已隱藏">•••• ••••</dd></div>
        </dl>
      </article>`;
      dock.append(button("繼續", () => act("services")));
      break;
    }
  }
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
      v.balance !== current.balance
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
