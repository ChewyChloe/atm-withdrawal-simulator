/* UI test adapter. Excluded from the Java application's served assets. */
const executionMode = "離線 UI 測試模式";
let demo = {screen:"standby", amount:null, balance:null, cardId:null, quickAmounts:[1000,2000,3000,5000,10000,20000]};
let deadline = 0;
const failures = new Map();
let exchangeThousand = false;
let receiptCardId = null;
let reference = null;
let balanceInquiry = false;
let paperReady = false;
const canExchangeThousand = () => demo.amount >= 1000 && demo.amount % 100 === 0;
function demoOpen(screen) {
  demo.screen = screen;
  if (["standby","cancelled","timeout","cardTimeout","failure"].includes(screen) || (screen === "complete" && !paperReady)) {
    Object.assign(demo,{amount:null,transactionTime:null,withdrawalReady:false});
    balanceInquiry = false;
    paperReady = false;
    exchangeThousand = false;
    receiptCardId = null;
    reference = null;
  }
  demo.balance = null;
  deadline = Date.now() + ({processing:1200,card:36000}[screen] ?? 4500);
  if (screen === "standby") {
    demo.message = null;
    Object.assign(demo,{amount:null,cardId:null,transactionTime:null});
  }
}
function planCashBundle() {
  return demo.amount != null && demo.amount % 100 === 0
    ? [{denomination:1000,count:Math.floor(demo.amount/1000) - (exchangeThousand ? 1 : 0)},{denomination:100,count:demo.amount%1000/100 + (exchangeThousand ? 10 : 0)}].filter(note=>note.count)
    : [];
}
async function request(path, event) {
  if (path === "reset") {
    demo = {screen:"standby", amount:null, balance:null, cardId:null, quickAmounts:[1000,2000,3000,5000,10000,20000]};
    failures.clear();
    Object.assign(demo,{withdrawalReady:false,message:null,transactionTime:null});
    exchangeThousand = false; receiptCardId = null; reference = null; balanceInquiry = false; paperReady = false;
    deadline = 0;
    return {message:"ATM 測試資料已重置為初始狀態。"};
  }
  const allowed = {
    standby:{start:"insert"}, insert:{insert:"pin",cancel:"cancelled"},
    pin:{cancel:"cancelled"},
    menu:{withdraw:"quick",cancel:"cancelled"},
    quick:{custom:"amount",back:"menu",cancel:"cancelled"},
    amount:{back:"menu",cancel:"cancelled"},
    insufficient:{retryAmount:"amount",cancel:"cancelled"},
    confirm:{submit:"processing",submitSmallNotes:"processing",back:"menu",cancel:"cancelled"},
    cash:{takeCash:"receipt"},
    receipt:{skipPrint:balanceInquiry ? "card" : "complete",printReceipt:"printingReceipt"},
    printingReceipt:balanceInquiry ? {receiptDispensed:"card"} : {takeReceipt:"complete"},
    card:{takeCard:demo.withdrawalReady ? "cash" : "complete"},
  };
  if (Date.now() >= deadline) {
    const automatic = {processing:planCashBundle().length ? "card" : "failure",locked:"card",failure:"card",cancelled:demo.cardId ? "card" : "standby",
      card:"cardTimeout",complete:"standby",timeout:"standby",cardTimeout:"standby"};
    if (automatic[demo.screen]) {
      if (demo.screen === "processing" && automatic.processing === "card") {
        demo.withdrawalReady = true;
        receiptCardId = demo.cardId;
      }
      demoOpen(automatic[demo.screen]);
    }
  }
  if (event) {
    const {action, amount, cardId, pinInput} = event;
    if (demo.withdrawalReady && ["select","withdraw","custom"].includes(action)) {
      // 已準備的提款保留到領取完成，展示期間不疊加第二筆。
    } else if (action === "select" && ["menu","quick","amount"].includes(demo.screen) && demo.cardId === "frozen") {
      demo.message = "帳戶狀態異常（凍結或已結清），無法提款。";
      demoOpen("failure");
    } else if (action === "select" && ["menu","quick","amount"].includes(demo.screen)) {
      demo.amount = amount;
      demo.message = amount % 100 !== 0 ? "提款金額必須為大於 0 且為 100 的倍數。"
        : amount > 20000 ? "超過每日提款限額，今日剩餘額度：20000 元。" : amount > 15000 ? "帳戶餘額不足。" : null;
      demoOpen(demo.message ? "insufficient" : "confirm");
    } else if (action === "submitPin" && demo.screen === "pin") {
      if (pinInput === "1234") {
        failures.delete(demo.cardId);
        demo.message = null;
        demoOpen("menu");
      } else {
        const count = (failures.get(demo.cardId) ?? 0) + 1;
        failures.set(demo.cardId, count);
        demo.message = count >= 3 ? "密碼錯誤已達上限，卡片已鎖定並退卡。" : "PIN 碼錯誤";
        demoOpen(count >= 3 ? "locked" : "card");
      }
    } else if (action === "insert" && demo.screen === "insert" && failures.get(cardId) >= 3) {
      demo.cardId = cardId;
      demo.message = "卡片已鎖定，請洽發卡銀行。";
      demoOpen("locked");
    } else if (action === "balance" && demo.screen === "menu") {
      balanceInquiry = true;
      receiptCardId = demo.cardId;
      demo.transactionTime = new Date().toISOString();
      demoOpen("receipt");
    } else if (action === "takeReceipt" && paperReady) {
      paperReady = false;
      if (demo.screen === "complete") demoOpen("complete");
    } else if (allowed[demo.screen]?.[action]) {
      if (demo.screen === "confirm") exchangeThousand = action === "submitSmallNotes" && canExchangeThousand();
      if (action === "takeCash") {
        demo.transactionTime = new Date().toISOString();
        reference = "DEMO-" + [...crypto.getRandomValues(new Uint32Array(3))]
          .map(part=>part.toString(16).padStart(8,"0")).join("");
      }
      if (action === "insert") demo.cardId = cardId;
      if (action === "receiptDispensed") paperReady = true;
      if (action === "takeCard") demo.cardId = null;
      demoOpen(allowed[demo.screen][action]);
    }
  }
  const cashBundle = demo.screen === "cash" ? planCashBundle() : [];
  const hasReceipt = paperReady || ["receipt","printingReceipt"].includes(demo.screen);
  const fee = hasReceipt && !balanceInquiry ? 0 : null;
  const receiptDetails = hasReceipt ? {
    terminalId:"ATM-DEMO-01",location:"吃土銀行展示點",operatorBankCode:"DEMO-01",
    issuerBankCode:"DEMO-01", maskedAccount:"0000****2026",
    transactionType:balanceInquiry ? "餘額查詢" : "提款", reference, result:"交易成功（展示）", availableBalance:balanceInquiry ? 15000 : 15000 - demo.amount - fee
  } : null;
  return {...demo,balanceInquiry,paperReady,cashBundle,fee,receiptDetails,canExchangeThousand:demo.screen === "confirm" && canExchangeThousand(),remainingSeconds:demo.screen === "card" ? Math.ceil((deadline-Date.now())/1000) : 0};
}
