const reader = document.querySelector("#reader");
const bankCard = document.querySelector("#bank-card");
const wallet = document.querySelector("#wallet");
const testCards = [...wallet.querySelectorAll(".test-card")];
let selectedCard = "soil";
const notes = document.querySelector("#banknotes");
const slip = document.querySelector("#printed-slip");
const physicalKeys = document.querySelector("#physical-keys");
let hardwareView;
let hardwarePending = false;
let drag;
let reminder;
const cardImages = {
  soil: "/assets/cards/eat-soil-bank.webp",
  ridge: "/assets/cards/tahang-bank.webp",
};
const receiptLogo = "/assets/brand/eat-soil-bank-logo.svg";

const audio = {
  context: null,
  muted: false,
  volume: .5,
  unlock() {
    try {
      this.context ??= new AudioContext();
      this.context.resume().catch(() => {});
    } catch { /* 音訊不可用時保留畫面提示 */ }
  },
  tone(kind) {
    if (this.muted || !this.context || this.context.state !== "running") return;
    const osc = this.context.createOscillator();
    const gain = this.context.createGain();
    const now = this.context.currentTime;
    const profiles = {
      key: [.055,740,680,"sine"],
      reader: [.22,240,86,"triangle"],
      eject: [.20,100,210,"triangle"],
      cash: [.34,126,71,"sawtooth"],
      print: [.38,205,155,"triangle"],
      reminder: [.13,530,450,"sine"],
    };
    const [duration,start,end,type] = profiles[kind];
    osc.type = type;
    osc.frequency.setValueAtTime(start, now);
    osc.frequency.exponentialRampToValueAtTime(end, now + duration);
    gain.gain.setValueAtTime(.13 * this.volume, now);
    gain.gain.linearRampToValueAtTime(0, now + duration);
    osc.connect(gain).connect(this.context.destination);
    osc.start(now);
    osc.stop(now + duration);
  },
  stopSpeech() { window.speechSynthesis?.cancel(); },
  say(text) {
    if (this.muted || !this.context || !window.speechSynthesis) return;
    const speech = new SpeechSynthesisUtterance(text);
    speech.lang = "zh-TW";
    speech.voice = speechSynthesis.getVoices().find(item => item.lang === "zh-TW") ?? null;
    speech.volume = this.volume;
    speech.rate = .9;
    speechSynthesis.speak(speech);
  },
};
document.addEventListener("pointerdown", () => audio.unlock(), {once:true});
document.addEventListener("keydown", () => audio.unlock(), {once:true});
const mute = document.querySelector("#mute");
mute.onclick = () => {
  audio.muted = !audio.muted;
  mute.textContent = audio.muted ? "開啟聲音" : "靜音";
  mute.setAttribute("aria-pressed", audio.muted);
  if (audio.muted) audio.stopSpeech();
};
document.querySelector("#volume").oninput = event => {
  audio.volume = Number(event.target.value);
  if (!audio.volume) audio.stopSpeech();
};
document.querySelector("#execution-mode").textContent = executionMode;

function isNearReader(x, y) {
  const box = reader.getBoundingClientRect();
  return x >= box.left - 12 && x <= box.right + 12 && y >= box.top - 15 && y <= box.bottom + 15;
}
function clearDrag() {
  if (drag) drag.card.style.transform = "";
  drag = null;
  reader.classList.remove("near");
}
for (const card of testCards) {
  card.onpointerdown = event => {
    if (hardwareView?.screen !== "insert" || hardwarePending || !event.isPrimary) return;
    selectedCard = card.dataset.card;
    drag = {card, x:event.clientX, y:event.clientY};
    card.setPointerCapture(event.pointerId);
  };
  card.onpointermove = event => {
    if (drag?.card !== card) return;
    card.style.transform = `translate(${event.clientX - drag.x}px,${event.clientY - drag.y}px)`;
    reader.classList.toggle("near", isNearReader(event.clientX, event.clientY));
  };
  card.onpointerup = event => {
    if (drag?.card !== card) return;
    const accepted = isNearReader(event.clientX, event.clientY);
    clearDrag();
    if (accepted) insertCard(card.dataset.card);
  };
  card.onpointercancel = clearDrag;
  card.onkeydown = event => {
    if (event.key !== "Enter" && event.key !== " ") return;
    event.preventDefault();
    selectedCard = card.dataset.card;
    insertCard(selectedCard);
  };
}
async function insertCard(id) {
  if (hardwareView?.screen !== "insert" || hardwarePending) return;
  selectedCard = id;
  hardwarePending = true;
  const source = testCards.find(card => card.dataset.card === id);
  audio.tone("reader");
  source.classList.add("feeding");
  bankCard.querySelector("img").src = cardImages[id];
  bankCard.hidden = false;
  bankCard.classList.add("feeding");
  try {
    await new Promise(resolve => setTimeout(resolve, 320));
    await act("insert", undefined, {cardId:id});
  } finally {
    bankCard.classList.remove("feeding");
    bankCard.hidden = hardwareView?.screen !== "card";
    source.classList.remove("feeding");
    hardwarePending = false;
  }
}
reader.onclick = () => insertCard(selectedCard);
bankCard.onclick = () => {
  if (hardwareView?.screen === "card") takeItem("takeCard", bankCard);
};
async function takeItem(action, item) {
  if (hardwarePending) return;
  hardwarePending = true;
  audio.stopSpeech();
  try {
    if (!matchMedia("(prefers-reduced-motion: reduce)").matches) {
      await item.animate([{opacity:1},{opacity:.25,transform:"translateY(12px)"}], {duration:180}).finished;
    }
    await act(action);
  } finally {
    hardwarePending = false;
  }
}
notes.onclick = () => takeItem("takeCash", notes);
slip.onclick = () => takeItem("takeReceipt", slip);

function keyFeedback(label) {
  const physical = [...physicalKeys.children].find(key => key.dataset.key === label);
  if (physical) {
    physical.classList.add("pressed");
    setTimeout(() => physical.classList.remove("pressed"), 90);
  }
  audio.tone("key");
}
for (const key of ["1","2","3","取消","4","5","6","清除","7","8","9","確認","0"]) {
  const control = document.createElement("button");
  control.textContent = key;
  control.dataset.key = key;
  control.onclick = () => {
    if (key === "取消") { keyFeedback(key); act("cancel"); return; }
    const target = [...document.querySelectorAll(".terminal [data-key]")].find(item => item.dataset.key === key);
    if (target) {
      if (key === "確認") keyFeedback(key);
      target.click();
    }
  };
  physicalKeys.append(control);
}

function updateHardware(view) {
  const previous = hardwareView?.screen;
  hardwareView = view;
  const {screen} = view;
  reader.disabled = screen !== "insert";
  reader.classList.toggle("returning", screen === "card");
  wallet.hidden = !["standby","insert"].includes(screen);
  bankCard.hidden = screen !== "card";
  if (screen === "card" && previous !== screen) bankCard.querySelector("img").src = cardImages[view.cardId] ?? cardImages[selectedCard];
  notes.hidden = screen !== "cash";
  slip.hidden = screen !== "printingReceipt";
  if (!notes.hidden && (previous !== screen || notes.dataset.amount !== String(view.amount))) {
    notes.dataset.amount = view.amount;
    const images = (view.cashBundle ?? []).flatMap(note => {
      if (![100,1000].includes(note.denomination)) return [];
      return Array.from({length:Math.min(note.count,3)}, () => {
        const image = document.createElement("img");
        image.src = note.denomination === 100 ? "/assets/currency/new-soil-100.webp" : "/assets/currency/new-soil-1000.webp";
        image.alt = "";
        return image;
      });
    });
    const total = document.createElement("small");
    total.textContent = money(view.amount);
    notes.replaceChildren(...images.slice(0,4), total);
  }
  if (!slip.hidden && previous !== screen) {
    const logo = document.createElement("img");
    logo.src = receiptLogo;
    logo.alt = "";
    const fields = ["吃土銀行", "EAT SOIL BANK", "交易明細", "────────────", "交易類別：提款", money(view.amount)];
    if (view.balance != null) fields.push("餘額：" + money(view.balance));
    if (view.transactionTime) fields.push(formatTransactionDate(view.transactionTime));
    if (view.atmId) fields.push("機號：" + view.atmId);
    fields.push("────────────", "謝謝您的使用");
    slip.replaceChildren(logo, ...fields.map(field => {
      const row = document.createElement("span");
      row.textContent = field;
      return row;
    }));
  }
  for (const key of physicalKeys.querySelectorAll("button")) {
    key.disabled = key.dataset.key === "取消"
      ? !["insert","pin","pinError","insufficient","menu","quick","amount","confirm"].includes(screen)
      : !["pin","amount"].includes(screen);
  }
  if (previous === screen) return;
  clearInterval(reminder);
  audio.stopSpeech();
  const motor = {card:"eject", cash:"cash", printingReceipt:"print"}[screen];
  if (motor) audio.tone(motor);
  const prompt = screen === "card" ? "請取回您的金融卡" : screen === "cash" ? "請領取您的現金" : "";
  if (prompt) {
    audio.say(prompt);
    reminder = setInterval(() => audio.tone("reminder"), 8000);
  }
}
