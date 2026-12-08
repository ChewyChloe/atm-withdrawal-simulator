const reader = document.querySelector("#reader");
const bankCard = document.querySelector("#bank-card");
const wallet = document.querySelector("#wallet");
const testCards = [...wallet.querySelectorAll(".test-card")];
let selectedCard = "soil";
const notes = document.querySelector("#banknotes");
const slip = document.querySelector("#printed-slip");
const paperOutlet = document.querySelector(".paper-outlet");
const paperCenter = document.querySelector(".paper-center");
const physicalKeys = document.querySelector("#physical-keys");
let hardwareView;
let hardwarePending = false;
let drag;
let reminder;
const cardImages = {
  soil: "/assets/cards/eat-soil-bank.webp",
  ridge: "/assets/cards/tahang-bank.webp",
  frozen: "/assets/cards/frozen-card.webp",
};
const receiptLogo = "/assets/brand/eat-soil-bank-logo.svg";

const audio = {
  context: null,
  volume: .5,
  unlock() {
    try {
      this.context ??= new AudioContext();
      this.context.resume().catch(() => {});
    } catch { /* 音訊不可用時保留畫面提示 */ }
  },
  tone(kind) {
    if (!this.context || this.context.state !== "running") return;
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
    if (!this.context || !window.speechSynthesis) return;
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
function isNearReader(x, y) {
  const box = reader.getBoundingClientRect();
  const marginX = box.width * .09;
  const marginY = box.height * .35;
  return x >= box.left - marginX && x <= box.right + marginX
    && y >= box.top - marginY && y <= box.bottom + marginY;
}
function clearDrag() {
  if (drag) drag.card.style.transform = "";
  drag = null;
  reader.classList.remove("near");
}
for (const card of testCards) {
  card.onpointerdown = event => {
    if (card.disabled || hardwareView?.screen !== "insert" || hardwarePending || !event.isPrimary) return;
    selectedCard = card.dataset.card;
    const box = card.getBoundingClientRect();
    drag = {card, start:cameraPoint(event.clientX,event.clientY), origin:cameraPoint(box.left,box.top), width:cameraPoint(box.right,box.top).x - cameraPoint(box.left,box.top).x};
    card.setPointerCapture(event.pointerId);
  };
  card.onpointermove = event => {
    if (drag?.card !== card) return;
    const point = cameraPoint(event.clientX, event.clientY);
    const near = isNearReader(event.clientX, event.clientY);
    reader.classList.toggle("near", near);
    if (near) {
      const mask = bankCard.parentElement.getBoundingClientRect();
      const lip = cameraPoint(mask.left,mask.top);
      const right = cameraPoint(mask.right,mask.top);
      const scale = (right.x - lip.x) / drag.width;
      card.style.transform = `translate(${lip.x - drag.origin.x}px,${lip.y - drag.origin.y}px) scale(${scale})`;
    } else {
      card.style.transform = `translate(${point.x - drag.start.x}px,${point.y - drag.start.y}px)`;
    }
  };
  card.onpointerup = event => {
    if (drag?.card !== card) return;
    const accepted = isNearReader(event.clientX, event.clientY);
    clearDrag();
    if (accepted) insertCard(card.dataset.card);
  };
  card.onpointercancel = clearDrag;
  card.onkeydown = event => {
    if (card.disabled || (event.key !== "Enter" && event.key !== " ")) return;
    event.preventDefault();
    selectedCard = card.dataset.card;
    insertCard(selectedCard);
  };
}
async function insertCard(id) {
  const source = testCards.find(card => card.dataset.card === id);
  if (!source || source.disabled || hardwareView?.screen !== "insert" || hardwarePending) return;
  selectedCard = id;
  hardwarePending = true;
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
slip.onclick = () => {
  if (slip.hidden || slip.disabled || hardwarePending) return;
  if (slip.parentElement === paperOutlet) {
    paperCenter.append(slip);
    paperOutlet.hidden = true;
    paperCenter.hidden = false;
    slip.setAttribute("aria-label", "收起明細表");
    slip.focus({preventScroll:true});
  } else {
    takeItem("takeReceipt", slip);
  }
};

function keyFeedback(label) {
  const physical = [...physicalKeys.children].find(key => key.dataset.key === label);
  if (physical) {
    physical.classList.add("pressed");
    setTimeout(() => physical.classList.remove("pressed"), 90);
  }
}
function physicalKeyTarget(key) {
  if (stage.querySelector(".exchange-dialog")) return null;
  return [...document.querySelectorAll(".terminal button[data-key]")]
    .find(button => button.dataset.key === key && !button.disabled);
}
function updatePhysicalKeys() {
  for (const control of physicalKeys.querySelectorAll("button")) {
    const key = control.dataset.key;
    control.disabled = !(physicalKeyTarget(key) || (key === "取消" && hardwareView?.screen === "insert"));
  }
}
for (const key of ["1","2","3","取消","4","5","6","清除","7","8","9","確認","0"]) {
  const control = document.createElement("button");
  control.textContent = key;
  control.dataset.key = key;
  control.disabled = true;
  control.onclick = () => {
    if (busy) return;
    const target = physicalKeyTarget(key);
    if (target) {
      keyFeedback(key);
      if (key === "確認" || key === "取消") audio.tone("key");
      target.click();
    } else if (key === "取消" && hardwareView?.screen === "insert") {
      keyFeedback(key);
      audio.tone("key");
      act("cancel");
    }
  };
  physicalKeys.append(control);
}

function updateHardware(view) {
  const previous = hardwareView?.screen;
  const hadPaper = !slip.hidden;
  hardwareView = view;
  updateCamera(view.screen);
  const {screen} = view;
  reader.disabled = screen !== "insert";
  reader.classList.toggle("returning", screen === "card");
  wallet.hidden = !["standby","insert"].includes(screen);
  bankCard.hidden = screen !== "card";
  if (screen === "card" && previous !== screen) bankCard.querySelector("img").src = cardImages[view.cardId] ?? cardImages[selectedCard];
  notes.hidden = screen !== "cash";
  slip.hidden = screen !== "printingReceipt" && !view.paperReady;
  slip.disabled = view.balanceInquiry && !view.paperReady;
  if (slip.hidden || !hadPaper) {
    paperCenter.hidden = true;
    paperOutlet.append(slip);
    paperOutlet.hidden = slip.hidden;
    slip.setAttribute("aria-label", "查看明細表");
  }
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
    const stack = document.createElement("span");
    stack.className = "cash-stack";
    for (const [index,image] of images.slice(0,4).entries()) {
      image.style.setProperty("--note-layer", index);
      stack.append(image);
    }
    notes.replaceChildren(stack);
  }
  if (!slip.hidden && !hadPaper) {
    const logo = document.createElement("img");
    logo.src = receiptLogo;
    logo.alt = "";
    const brand = document.createElement("span");
    brand.className = "slip-brand";
    brand.textContent = "吃土銀行";
    const title = document.createElement("strong");
    title.textContent = view.balanceInquiry ? "餘額查詢明細" : "提款明細";
    slip.replaceChildren(logo,brand,title,createReceiptFields(view));
    if (view.balanceInquiry && !view.paperReady) {
      Promise.all(slip.getAnimations().map(animation => animation.finished)).then(() => {
        if (hardwareView?.screen === "printingReceipt") act("receiptDispensed");
      }).catch(() => {});
    }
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
