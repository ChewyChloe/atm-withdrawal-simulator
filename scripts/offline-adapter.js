/* UI test adapter. Excluded from the Java application's served assets. */
const executionMode = "離線 UI 測試模式";
let demo = {screen:"standby", amount:null, balance:null, cardId:null, quickAmounts:[1000,2000,3000,5000,10000,20000]};
let deadline = 0;
let failures = 0;
let exchangeThousand = false;
let receiptChoice = "services";
let receiptCardId = null;
let reference = null;
const canExchangeThousand = () => demo.amount >= 1000 && demo.amount % 100 === 0;
function demoOpen(screen) {
  demo.screen = screen;
  if (["services","standby","complete","cancelled","timeout","failure"].includes(screen)) {
    Object.assign(demo,{amount:null,transactionTime:null,withdrawalReady:false});
    exchangeThousand = false;
    receiptChoice = "services";
    receiptCardId = null;
    reference = null;
  }
  demo.balance = null;
  deadline = Date.now() + ({processing:1200,card:36000}[screen] ?? 4500);
  if (screen === "standby") {
    failures = 0;
    Object.assign(demo,{amount:null,cardId:null,transactionTime:null});
  }
}
function planCashBundle() {
  return demo.amount != null && demo.amount % 100 === 0
    ? [{denomination:1000,count:Math.floor(demo.amount/1000) - (exchangeThousand ? 1 : 0)},{denomination:100,count:demo.amount%1000/100 + (exchangeThousand ? 10 : 0)}].filter(note=>note.count)
    : [];
}
async function request(path, event) {
  const allowed = {
    standby:{start:"insert"}, insert:{insert:"pin",cancel:"cancelled"},
    pin:{cancel:"cancelled"}, pinError:{retryPin:"pin",cancel:"cancelled"},
    menu:{withdraw:"quick",cancel:"cancelled"},
    quick:{custom:"amount",back:"menu",cancel:"cancelled"},
    amount:{back:"menu",cancel:"cancelled"},
    insufficient:{retryAmount:"amount",cancel:"cancelled"},
    confirm:{submit:"processing",submitSmallNotes:"processing",back:"menu",cancel:"cancelled"},
    cash:{takeCash:receiptChoice},
    receiptPrompt:{services:"cash",receipt:"cash",printReceipt:"cash"},
    receipt:{services:"services"}, printingReceipt:{takeReceipt:"services"},
    services:{more:"menu",done:"card"}, card:{takeCard:"complete"},
  };
  if (Date.now() >= deadline) {
    const automatic = {processing:planCashBundle().length ? "receiptPrompt" : "failure",locked:"card",failure:"card",cancelled:demo.cardId ? "card" : "standby",
      card:"timeout",complete:"standby",timeout:"standby"};
    if (automatic[demo.screen]) {
      if (automatic[demo.screen] === "receiptPrompt") {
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
    } else if (action === "select" && ["menu","quick","amount"].includes(demo.screen)) {
      demo.amount = amount;
      demoOpen(amount > 50000 ? "insufficient" : "confirm");
    } else if (action === "submitPin" && demo.screen === "pin") {
      if (pinInput === "1234") { failures = 0; demoOpen("menu"); }
      else demoOpen(++failures >= 3 ? "locked" : "pinError");
    } else if (action === "balance" && demo.screen === "menu") {
      demo.balance = demo.balance === null ? 50000 : null;
    } else if (allowed[demo.screen]?.[action]) {
      if (demo.screen === "confirm") exchangeThousand = action === "submitSmallNotes" && canExchangeThousand();
      if (demo.screen === "receiptPrompt") {
        receiptChoice = action === "receipt" ? "receipt" : action === "printReceipt" ? "printingReceipt" : "services";
      }
      if (action === "takeCash") {
        demo.transactionTime = new Date().toISOString();
        reference = "DEMO-" + [...crypto.getRandomValues(new Uint32Array(3))]
          .map(part=>part.toString(16).padStart(8,"0")).join("");
      }
      if (action === "insert") demo.cardId = cardId;
      if (action === "takeCard") demo.cardId = null;
      demoOpen(allowed[demo.screen][action]);
    }
  }
  const cashBundle = demo.screen === "cash" ? planCashBundle() : [];
  const hasReceipt = ["receipt","printingReceipt"].includes(demo.screen);
  const own = receiptCardId === "soil";
  const fee = hasReceipt ? ({soil:0,ridge:5}[receiptCardId] ?? null) : null;
  const receiptDetails = hasReceipt ? {
    terminalId:"ATM-DEMO-01",location:"吃土銀行展示點",operatorBankCode:"DEMO-01",
    issuerBankCode:own ? "DEMO-01" : "DEMO-02", maskedAccount:own ? "0000****2026" : "0000****2027",
    transactionType:own ? "提款" : "跨行提款", reference, result:"交易成功（展示）", availableBalance:null
  } : null;
  return {...demo,cashBundle,fee,receiptDetails,canExchangeThousand:demo.screen === "confirm" && canExchangeThousand(),remainingSeconds:demo.screen === "card" ? Math.ceil((deadline-Date.now())/1000) : 0};
}
