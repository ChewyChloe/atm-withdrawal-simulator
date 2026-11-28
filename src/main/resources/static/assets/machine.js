const reader = document.querySelector("#reader");
const bankCard = document.querySelector("#bank-card");
const cardSelect = document.querySelector("#card-select");
const notes = document.querySelector("#banknotes");
const slip = document.querySelector("#printed-slip");
const physicalKeys = document.querySelector("#physical-keys");
let hardwareView;
let hardwarePending = false;
let drag;
let reminder;
const fixtures = {
  soil: ["吃土銀行", "•••• 2108"],
  ridge: ["青嶺銀行", "•••• 3902"],
};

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

function showCard(id) {
  const [name, number] = fixtures[id] ?? fixtures.soil;
  document.querySelector("#card-bank").textContent = name;
  document.querySelector("#card-number").textContent = number;
  bankCard.classList.toggle("ridge", id === "ridge");
}
cardSelect.onchange = () => showCard(cardSelect.value);
showCard(cardSelect.value);

function isNearReader(x, y) {
  const box = reader.getBoundingClientRect();
  return x >= box.left - 20 && x <= box.right + 20 && y >= box.top - 24 && y <= box.bottom + 24;
}
function clearDrag() {
  drag = null;
  reader.classList.remove("near");
  bankCard.style.transform = "";
}
bankCard.onpointerdown = event => {
  if (hardwareView?.screen !== "insert" || hardwarePending || !event.isPrimary) return;
  drag = {x:event.clientX, y:event.clientY};
  bankCard.setPointerCapture(event.pointerId);
};
bankCard.onpointermove = event => {
  if (!drag) return;
  bankCard.style.transform = `translate(${event.clientX - drag.x}px,${event.clientY - drag.y}px)`;
  reader.classList.toggle("near", isNearReader(event.clientX, event.clientY));
};
bankCard.onpointerup = event => {
  if (!drag) return;
  const accepted = isNearReader(event.clientX, event.clientY);
  clearDrag();
  if (accepted) insertCard();
};
bankCard.onpointercancel = clearDrag;

async function insertCard() {
  if (hardwareView?.screen !== "insert" || hardwarePending) return;
  hardwarePending = true;
  audio.tone("reader");
  bankCard.classList.add("feeding");
  try {
    await new Promise(resolve => setTimeout(resolve, 320));
    await act("insert", undefined, {cardId:cardSelect.value});
  } finally {
    bankCard.classList.remove("feeding");
    hardwarePending = false;
  }
}
reader.onclick = insertCard;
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
for (const key of ["1","2","3","取消","4","5","6","清除","7","8","9","確認","","0","",""]) {
  if (!key) { physicalKeys.append(document.createElement("span")); continue; }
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
  cardSelect.disabled = !["standby","insert"].includes(screen);
  bankCard.hidden = !["standby","insert","card"].includes(screen);
  if (screen === "card") showCard(view.cardId ?? cardSelect.value);
  else if (!cardSelect.disabled) showCard(cardSelect.value);
  bankCard.classList.toggle("ejected", screen === "card");
  notes.hidden = screen !== "cash";
  slip.hidden = screen !== "printingReceipt";
  if (!notes.hidden && (previous !== screen || notes.dataset.amount !== String(view.amount))) {
    notes.dataset.amount = view.amount;
    const bundle = view.cashBundle ?? [];
    notes.classList.toggle("pink", bundle.length > 0 && bundle.every(note => note.denomination === 100));
    const brand = document.createElement("span");
    brand.className = "note-brand";
    brand.textContent = fixtures.soil[0];
    notes.replaceChildren(brand);
    if (!bundle.length) notes.append(money(view.amount));
    for (const note of bundle) {
      const line = document.createElement("span");
      line.className = note.denomination === 100 ? "note-line pink" : "note-line";
      line.textContent = `${money(note.denomination)} × ${note.count}`;
      notes.append(line);
    }
  }
  if (!slip.hidden) slip.textContent = `吃土銀行\n提款明細\n${money(view.amount)}`;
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
