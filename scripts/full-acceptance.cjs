const {chromium}=require("playwright");
const fs=require("node:fs");
const path=require("node:path");
const assert=require("node:assert/strict");
const root=process.env.ATM_EVIDENCE;
const base=process.env.ATM_BASE_URL||"http://127.0.0.1:18100";

function audioProbe() {
  window.audioEvidence=[];
  window.animationEvidence=[];
  window.cameraSamples=[];
  document.addEventListener("transitionrun",event=>{
    if(!event.target.matches(".camera-world") || event.propertyName!=="transform")return;
    const element=event.target;
    function sample() {
      cameraSamples.push(new DOMMatrix(getComputedStyle(element).transform).a);
      if(element.getAnimations().length)requestAnimationFrame(sample);
    }
    requestAnimationFrame(sample);
  });
  document.addEventListener("animationstart",event=>animationEvidence.push({id:event.target.id,name:event.animationName,time:performance.now()}));
  const frequencies=new WeakMap();
  const setValue=AudioParam.prototype.setValueAtTime;
  AudioParam.prototype.setValueAtTime=function(value,...args){frequencies.set(this,value);return setValue.call(this,value,...args);};
  const log=(kind,data)=>audioEvidence.push({time:performance.now(),kind,data});
  const start=OscillatorNode.prototype.start;
  OscillatorNode.prototype.start=function(...args){log("oscillator",{type:this.type,frequency:frequencies.get(this.frequency)});return start.apply(this,args);};
  if(window.speechSynthesis) {
    const speak=speechSynthesis.speak.bind(speechSynthesis);
    const cancel=speechSynthesis.cancel.bind(speechSynthesis);
    speechSynthesis.speak=u=>{log("utterance",{text:u.text,lang:u.lang,voice:u.voice?.name});return speak(u);};
    speechSynthesis.cancel=()=>{log("speech-cancel");return cancel();};
  }
}

async function run(browser, mode, width, height, suite, workflow) {
  const offline=mode==="offline";
  const context=await browser.newContext({viewport:{width,height},offline});
  const page=await context.newPage();
  page.setDefaultTimeout(9000);
  const dir=path.join(root,mode,`${width}x${height}`,suite);
  fs.mkdirSync(dir,{recursive:true});
  const rows=[], network=[], errors=[], audioRuns=[];
  let pending="";
  page.on("pageerror",e=>errors.push(e.message));
  page.on("console",m=>{if(m.type()==="error") network.push({console:m.text()});});
  page.on("requestfailed",r=>network.push({url:r.url(),failure:r.failure()}));
  page.on("response",async r=>{
    if(!r.url().endsWith("/api/mock/action"))return;
    const payload=r.request().postDataJSON();
    if(payload?.pinInput)payload.pinInput="[redacted test PIN]";
    try {network.push({action:payload,status:r.status(),view:await r.json()});}
    catch {network.push({action:payload,status:r.status()});}
  });
  async function shot(name){
    const file=path.join(dir,name+".png");
    await page.screenshot({path:file,timeout:9000});
    return path.relative(root,file);
  }
  async function step(id, operation, expected, fn) {
    pending=id;
    try {
      const eventStart=await page.evaluate(()=>window.audioEvidence?.length||0);
      const actual=await fn();
      const audio=await page.evaluate(start=>(window.audioEvidence||[]).slice(start),eventStart);
      rows.push({id,status:"PASS",operation,expected,actual:actual||"操作後的斷言通過",audio,image:await shot(id)});
    } catch(e) {
      rows.push({id,status:"FAIL",operation,expected,actual:e.message,image:await shot(id+"-failure").catch(()=>null)});
      throw e;
    }
  }
  const button=name=>page.getByRole("button",{name,exact:typeof name==="string"});
  const click=name=>button(name).click();
  const heading=name=>page.getByRole("heading",{name,exact:true}).waitFor();
  const input=name=>page.getByLabel(name,{exact:true});
  const keys=page.locator("#physical-keys");
  const key=name=>keys.getByRole("button",{name,exact:true});
  const stable=()=>page.waitForFunction(()=>!document.querySelector(".camera-world").getAnimations().length);
  const scale=()=>page.locator(".camera-world").evaluate(el=>new DOMMatrix(getComputedStyle(el).transform).a);
  async function view(){
    if(offline) return null;
    const response=await context.request.get(base+"/api/mock/screen");
    assert.equal(response.status(),200);
    return response.json();
  }
  async function drag(cardId, valid=true, capture=false) {
    const card=page.locator(`.test-card[data-card="${cardId}"]`);
    const from=await card.boundingBox();
    const to=await page.locator("#reader").boundingBox();
    const x=valid?to.x+to.width/2:30, y=valid?to.y+to.height/2:35;
    await page.mouse.move(from.x+from.width/2,from.y+from.height/2);
    await page.mouse.down();
    await page.mouse.move(x,y,{steps:12});
    const moved=await card.boundingBox();
    if(valid) {
      const lip=await page.locator(".return-mask").boundingBox();
      assert(await page.locator("#reader.near").count());
      assert(Math.abs(moved.x-lip.x)<1 && Math.abs(moved.y-lip.y)<1 && Math.abs(moved.width-lip.width)<1);
    } else {
      assert(Math.abs(moved.x+moved.width/2-x)<2 && Math.abs(moved.y+moved.height/2-y)<2);
    }
    if(capture)await shot("animation-drag-mid");
    await page.mouse.up();
    if(valid&&capture)await shot("animation-insert-early");
    return card;
  }
  async function open(){
    if(offline){
      await page.addInitScript(audioProbe);
      await context.route("http://offline.atm.test/",route=>route.fulfill({
        contentType:"text/html; charset=utf-8",body:fs.readFileSync(path.join(root,"atm-preview.html")),
      }));
      await page.goto("http://offline.atm.test/",{waitUntil:"domcontentloaded"});
    }else{
      await page.addInitScript(audioProbe);
      await page.goto(base,{waitUntil:"domcontentloaded"});
    }
    await heading("歡迎使用吃土銀行 ATM");
    await page.evaluate(()=>Promise.all([...document.images].map(i=>i.decode().catch(()=>{}))));
  }
  async function begin(card="soil"){
    await click("開始使用 Start");await heading("請插入金融卡");await stable();
    await drag(card);await heading("請輸入 PIN 碼");
  }
  async function pin(value="1234") {await input("PIN 碼").fill(value);await click("繼續 Continue");}
  async function custom(){await click(/提款.*Withdrawal/);await click("其他金額 Other amount");}
  async function choose(amount){await input("提款金額").fill(String(amount));await click("確認金額 Confirm amount");}
  async function cancel(){await key("取消").click();await heading("交易已取消");}
  async function takeCard(){await heading("請取回卡片");await page.locator("#bank-card").click();await heading("操作已結束");}
  async function idle(){await heading("歡迎使用吃土銀行 ATM");await stable();}
  const animation = async (selector,label) => {
    const device=page.locator(selector);
    await device.waitFor();
    await shot(`animation-${label}-start`);
    const id=await device.getAttribute("id");
    await page.waitForFunction(id=>window.animationEvidence.some(e=>e.id===id),id);
    await page.waitForTimeout(110);
    await shot(`animation-${label}-mid`);
    await device.evaluate(el=>Promise.all(el.getAnimations().map(a=>a.finished)));
    await shot(`animation-${label}-end`);
  };
  try {
    await open();
    await workflow({page,step,shot,click,heading,input,key,stable,scale,drag,begin,pin,custom,choose,cancel,takeCard,idle,view,animation,offline,context});
  } catch(e) {
    if(rows.at(-1)?.status!=="FAIL"){
      rows.push({id:"RUN",status:"FAIL",operation:suite,expected:"完成整條路徑",actual:e.message,image:await shot("RUN-failure").catch(()=>null)});
    }
  } finally {
    audioRuns.push(...await page.evaluate(()=>window.audioEvidence||[]).catch(()=>[]));
    fs.writeFileSync(path.join(dir,"events.json"),JSON.stringify({pending,network,errors,audio:audioRuns, animations:await page.evaluate(()=>window.animationEvidence||[]).catch(()=>[]), voices:await page.evaluate(()=>speechSynthesis.getVoices().map(v=>({lang:v.lang,name:v.name}))).catch(()=>[])},null,2));
    if(errors.length)rows.push({id:"JS",status:"FAIL",operation:"檢查頁面錯誤",expected:"沒有未處理的 JavaScript 錯誤",actual:errors.join("\n")});
    fs.writeFileSync(path.join(dir,"results.json"),JSON.stringify(rows.map(row=>({...row,mode,width,height,suite})),null,2));
    await context.close();
  }
}

const s=(t,id,op,expected,fn)=>t.step(id,op,expected,fn);
async function transaction(t, width) {
  const {page,click,heading,input,key,stable,scale,drag,shot,view,animation}=t;
  const alternate=width===1440;
  const card=alternate?"ridge":"soil";
  let near, selectedAmount, processingVerified;
  const physical=()=>page.locator(".machine").boundingBox();
  await s(t,"F01","開啟入口","待機、無頁面捲軸、Logo 等比",async()=>{
    assert.equal(await scale(),1);
    assert(await page.evaluate(()=>document.documentElement.scrollHeight<=innerHeight&&document.documentElement.scrollWidth<=innerWidth));
    const logo=await page.locator(".bank-sign img").boundingBox();assert(Math.abs(logo.width-logo.height)<1);
  });
  await s(t,"F02","點擊開始使用","出現插卡提示",async()=>{await click("開始使用 Start");await heading("請插入金融卡");});
  await s(t,"F03","觀察鏡頭推進","經過中間比例且所有硬體留在視窗內",async()=>{
    await page.waitForFunction(()=>new DOMMatrix(getComputedStyle(document.querySelector(".camera-world")).transform).a>1.01);
    await page.waitForFunction(()=>cameraSamples.some(a=>a>1.01&&a<1.35));
    await shot("animation-push-mid");await stable();near=await physical();
    assert(await scale()>1.35);
    for(const selector of [".bezel","#reader","#wallet","#physical-keys",".cash-mask",".return-mask"]){
      const b=await page.locator(selector).boundingBox();assert(b&&b.x>=0&&b.y>=0&&b.x+b.width<=width&&b.y+b.height<=page.viewportSize().height,selector);
    }
    const ratio=near.width/near.height;assert(Math.abs(ratio-812/1188)<.002);
    return "鏡頭比例 "+(await scale()).toFixed(3)+"，操作區與硬體保持在畫面內";
  });
  await s(t,alternate?"F42":"F04","辨識並選擇"+(alternate?"他行卡":"本行卡"),"正式卡面可見且可拖曳",async()=>{
    await page.locator(`.test-card[data-card="${card}"]`).hover();
    assert(await page.locator(`.test-card[data-card="${card}"] img`).evaluate(i=>i.complete&&i.naturalWidth>0));
  });
  await s(t,"F05","拖卡至亮起的卡槽","卡片先跟隨游標，接近有效落點時吸附至插卡口",()=>drag(card,true,true).then(()=>undefined));
  await s(t,"F06","放開卡片，觀察吸卡","讀卡圖層播放吸入動畫後隱藏",async()=>{
    await page.waitForFunction(()=>window.animationEvidence.some(e=>e.id==="bank-card"&&e.name==="feed"));
    await heading("請輸入 PIN 碼");await page.locator("#bank-card").waitFor({state:"hidden"});
  });
  await s(t,"F07","查看 PIN 畫面","密碼欄為遮蔽輸入",async()=>assert.equal(await input("PIN 碼").getAttribute("type"),"password"));
  await s(t,"F08","點觸控鍵盤 1","輸入欄同步",async()=>{await page.locator(".keypad").getByRole("button",{name:"1",exact:true}).click();assert.equal(await input("PIN 碼").inputValue(),"1");});
  await s(t,"F09","按實體 0 至 9","十顆鍵逐一更新共用輸入欄",async()=>{
    for(const digit of "0123456789"){await key(digit).click();}
    assert.equal(await input("PIN 碼").inputValue(),"10123456789");
  });
  await s(t,"F10","用電腦鍵盤輸入 2","同一欄位收到按鍵",async()=>{await page.keyboard.press("2");assert.equal((await input("PIN 碼").inputValue()).slice(-1),"2");});
  await s(t,"F11","按實體清除、輸入 12345、按觸控退格","清除有效，退格後為展示 PIN",async()=>{
    await key("清除").click();assert.equal(await input("PIN 碼").inputValue(),"");
    await input("PIN 碼").fill("12345");await click(/退格.*Backspace/);assert.equal(await input("PIN 碼").inputValue(),"1234");
  });
  await s(t,"F12","按實體確認鍵","測試 PIN 通過",async()=>{await key("確認").click();await heading("選擇服務");});
  await s(t,"F13","檢查主選單","服務及快速提款可見，構圖未切換",async()=>{
    assert.deepEqual(await physical(),near);assert.equal(await page.getByRole("button",{name:/未開放/}).count(),6);
    assert(await page.locator("#stage").evaluate(el=>el.scrollHeight<=el.clientHeight+1));
  });
  await s(t,"F14","點顯示餘額","顯示 50,000 新土幣",async()=>{await click(/顯示餘額/);await page.getByRole("button",{name:/隱藏餘額/}).waitFor();assert.match(await page.locator(".balance").innerText(),/50,000/);});
  await s(t,"F15","點隱藏餘額","餘額重新遮蔽",async()=>{await click(/隱藏餘額/);await page.getByRole("button",{name:/顯示餘額/}).waitFor();assert.match(await page.locator(".balance").innerText(),/\*{4}/);});
  await s(t,"F16","選擇提款","進入快速提款金額畫面",async()=>{await click(/提款.*Withdrawal/);await heading("請選擇提款金額");});
  await s(t,"F17","選擇 1,000 預設金額","確認畫面顯示 1,000",async()=>{await click("1,000 新土幣");await heading("請確認提款資訊");assert.match(await page.locator(".receipt").innerText(),/1,000/);});
  await s(t,"F20","按返回並重新選提款","返回選單，可重新選金額",async()=>{await click("返回 Back");await heading("選擇服務");});
  await s(t,"F18","選其他金額並用鍵盤填寫","可輸入自訂金額",async()=>{await t.custom();selectedAmount=width===1366?2000:width===1440?100:3000;await input("提款金額").fill(String(selectedAmount));assert.equal(await input("提款金額").inputValue(),String(selectedAmount));});
  await s(t,"F19","確認金額","確認頁顯示所輸入的金額",async()=>{await click("確認金額 Confirm amount");await heading("請確認提款資訊");assert.match(await page.locator(".receipt").innerText(),new RegExp(selectedAmount.toLocaleString("en-US")));});
  await s(t,"F21","快速重複點擊確認提款","只進入一次處理",async()=>{
    const b=page.getByRole("button",{name:"確認提款 Confirm withdrawal",exact:true});const box=await b.boundingBox();
    await page.mouse.dblclick(box.x+box.width/2,box.y+box.height/2);
    if(width!==1440) await click(width===1366 ? "要換百元鈔 Use 100 notes" : "不用換鈔 Keep denominations");
    await heading("交易處理中");
    processingVerified=await page.locator("#banknotes").isHidden();
  });
  await s(t,"F22","檢查處理中的瞬時設備狀態","處理畫面不露出已可領取的現金",async()=>{
    assert(processingVerified);
    return "已在 F21 確認處理中畫面時同步檢查現金為隱藏，隨後才進入吐鈔";
  });
  await heading("是否需要明細");
  if(width===1366)await s(t,"D01","確認對話框選擇換百元鈔","後續以一份百元鈔配鈔",async()=>assert(await page.locator("#banknotes").isHidden()));
  else if(width===1440)await s(t,"D02","確認低於 1,000 元的提款","直接進入明細選擇",async()=>assert.equal(await page.getByRole("dialog",{name:/是否將 1,000/}).count(),0));
  await s(t,"F26","檢查明細處理選項","三個雙語選項可操作",async()=>assert.equal(await page.locator(".receipt-choices button").count(),3));
  if(width===1366)await s(t,"F30","選列印明細表","記住選擇並等候領鈔，紙本尚未出現",async()=>{await click("列印明細表 Print receipt");await heading("請領取現金");assert(await page.locator("#printed-slip").isHidden());});
  else if(width===1440)await s(t,"F28","選顯示於螢幕","記住選擇，先領取現金",async()=>{await click("不列印，顯示於螢幕 Display on screen");await heading("請領取現金");});
  else await s(t,"F27","選不列印也不顯示","直接進入領鈔",async()=>{await click("不列印也不顯示 Skip receipt");await heading("請領取現金");});
  await heading("請領取現金");
  await s(t,"F23","等待吐鈔","現金出口動畫運行並完成",()=>animation("#banknotes","cash"));
  await s(t,"F24","等待而不點現金 2 秒","現金不會自行領取",async()=>{
    await page.waitForTimeout(2000);await heading("請領取現金");
    const data=await view();
    if(data){
      const bundle=width===1366?[{denomination:1000,count:1},{denomination:100,count:10}]:width===1440?[{denomination:100,count:1}]:[{denomination:1000,count:3}];
      assert.deepEqual(data.cashBundle,bundle);
      return "Java 配鈔 "+JSON.stringify(bundle);
    }
    const imgs=await page.locator("#banknotes img").evaluateAll(items=>items.map(i=>i.src));
    assert.equal(imgs.length,width===1366?4:width===1440?1:3);
    if(width===1366)assert.equal(new Set(imgs).size,2);
  });
  await s(t,"F25","點擊已推出的現金","完成領鈔，依先前選擇進入明細或其他服務",async()=>{
    await page.locator("#banknotes").click();await heading(width===1366 ? "請取走明細表" : width===1440 ? "交易明細" : "是否需要其他服務");
  });
  if(width===1366){
    await s(t,"F31","觀察出單口的紙本","紙本留在出單口等候點選",async()=>{await page.waitForTimeout(2000);assert.match(await page.locator("#printed-slip").innerText(),/2,000/);});
    await s(t,"F32","點擊紙本明細","明細置中，收起後進入其他服務",async()=>{await click("查看明細表");await click("收起明細表");await heading("是否需要其他服務");});
  } else if(width===1440){
    await s(t,"F29","對照明細與 Java 回應","金額與時間相符，使用遮罩帳號",async()=>{
      const detail=page.locator(".receipt-fields");
      assert.match(await detail.innerText(),/100 新土幣/);
      assert.match(await detail.innerText(),/0000\*{4}2027/);
      const data=await view();
      if(data){const date=new Intl.DateTimeFormat("zh-TW",{timeZone:"Asia/Taipei"}).format(new Date(data.transactionTime));assert((await detail.innerText()).includes(date));}
    });
    await click("繼續 Continue");
  }
  await heading("是否需要其他服務");
  if(width===1920){
    await s(t,"F33","選繼續服務","鏡頭保持操作視角",async()=>{await click("繼續服務 More services");await heading("選擇服務");assert.deepEqual(await physical(),near);});
    await s(t,"F34","確認回到選單","可再次提款",async()=>{assert(await page.getByRole("button",{name:/提款.*Withdrawal/}).isEnabled());});
    await click("取消 / 退卡 Cancel / Eject card");
  } else {
    await s(t,"F35","選結束交易","出現取卡提示",async()=>{await click("結束交易 End transaction");await heading("請取回卡片");});
  }
  await s(t,"F36","觀察退卡","卡片由卡槽推出且圖層可見",()=>animation("#bank-card","eject"));
  await s(t,"F37","等待兩秒","沒有提前退回待機",async()=>{await page.waitForTimeout(2000);assert.deepEqual(await physical(),near);await heading("請取回卡片");});
  await s(t,"F38","點擊露出的金融卡","完成取卡",async()=>{assert(await page.locator("#banknotes").isHidden());await page.locator("#bank-card").click();await heading("操作已結束");});
  await s(t,"F39","查看結束畫面","鏡頭尚未提前拉遠",async()=>{await heading("操作已結束");assert.deepEqual(await physical(),near);});
  await s(t,"F40","等待待機並觀察拉遠","鏡頭經過中間比例",async()=>{
    await heading("歡迎使用吃土銀行 ATM");await page.waitForFunction(()=>{const a=new DOMMatrix(getComputedStyle(document.querySelector(".camera-world")).transform).a;return a>1.04&&a<1.37;});
  });
  await s(t,"F41","等待拉遠完成","待機比例為 1",async()=>{await stable();assert.equal(await scale(),1);});
  if(alternate)await s(t,"F43","他行交易完成後檢查","從插卡到領取、明細及退卡全程完成",async()=>{await heading("歡迎使用吃土銀行 ATM");assert(await page.locator('.test-card[data-card="ridge"]').isVisible());});
}

async function pinExceptions(t) {
  const {page,click,heading,input,key,drag,stable}=t;
  await click("開始使用 Start");await heading("請插入金融卡");await stable();
  await s(t,"E01","不選卡停留在插卡畫面","未自動插卡",async()=>{await page.waitForTimeout(650);await heading("請插入金融卡");});
  await s(t,"E04","插卡前查看數字及確認鍵","交易鍵停用",async()=>{assert(await key("1").isDisabled());assert(await key("確認").isDisabled());});
  const card=page.locator('.test-card[data-card="soil"]');
  const original=await card.boundingBox();
  await s(t,"E02","把卡拖到非卡槽區","落點無有效卡槽高亮",async()=>{await drag("soil",false,true);await heading("請插入金融卡");});
  await s(t,"E03","放開後檢查卡片","回到原位",async()=>assert.deepEqual(await card.boundingBox(),original));
  await drag("soil");await heading("請輸入 PIN 碼");
  await s(t,"E05","空白 PIN 按確認","提示請先輸入數字",async()=>{await click("繼續 Continue");assert.match(await page.locator("#notice").innerText(),/請先輸入數字/);});
  await s(t,"E06","輸入錯誤 PIN","提示 PIN 碼錯誤",async()=>{await t.pin("9999");await heading("PIN 碼錯誤");});
  await s(t,"E07","按重新輸入","重開清空的 PIN 欄位",async()=>{await click(/重新輸入.*Try again/);assert.equal(await input("PIN 碼").inputValue(),"");});
  await s(t,"E08","再輸入錯誤 PIN 兩次","第三次鎖定",async()=>{await t.pin("9999");await heading("PIN 碼錯誤");await click(/重新輸入.*Try again/);await t.pin("9999");await heading("PIN 碼錯誤達三次");});
  await t.takeCard();await t.idle();await t.begin();
  await s(t,"E09","PIN 輸入期間按實體取消","取消交易並等待退卡",t.cancel);
  await t.takeCard();await t.idle();
  await s(t,"E32","完成退卡後重新開始","可再次插卡並輸入 PIN",async()=>{await t.begin();await heading("請輸入 PIN 碼");});
}

async function amountExceptions(t) {
  const {page,click,heading,input,shot}=t;
  await t.begin();await t.pin();await t.custom();
  const message=async()=>assert.match(await page.locator("#notice").innerText(),/請先輸入數字/);
  await s(t,"E10","空白金額確認","不提交金額",async()=>{await click("確認金額 Confirm amount");await message();});
  await s(t,"E11","輸入 0 確認","拒絕零元",async()=>{await t.choose(0);await message();});
  await s(t,"E12","輸入字母後確認","非數字被濾除",async()=>{await input("提款金額").fill("abc");assert.equal(await input("提款金額").inputValue(),"");await click("確認金額 Confirm amount");await message();});
  await s(t,"E13","輸入 105 新土幣並確認提款","無有效配鈔時顯示失敗，現金出口不可領取",async()=>{
    await t.choose(105);await heading("請確認提款資訊");await shot("E13-confirmation");
    await click("確認提款 Confirm withdrawal");await heading("交易失敗");
    assert(await page.locator("#banknotes").isHidden());
    const view=await t.view();
    if(view){assert.equal(view.screen,"failure");assert.deepEqual(view.cashBundle,[]);}
  });
  await t.takeCard();await t.idle();await t.begin();await t.pin();await t.custom();
  await s(t,"E14","自訂金額 60,000","顯示餘額不足",async()=>{await t.choose(60000);await heading("餘額不足");});
  await click(/重新輸入金額/);await t.choose(1000);await heading("請確認提款資訊");
  await s(t,"E17","確認付款前取消","回傳取消狀態並退卡",t.cancel);
  await t.takeCard();await t.idle();
}

async function deviceExceptions(t) {
  const {page,click,heading,view,context}=t;
  await t.begin();await t.pin();await click("1,000 新土幣");
  await s(t,"E27","雙擊確認提款","前端只送出一次有效確認，Java 只進入一次處理",async()=>{
    const seen=[];const listener=r=>{if(r.url().endsWith("/action")&&r.postDataJSON()?.action==="submit")seen.push(r);};
    page.on("request",listener);
    await page.getByRole("button",{name:"確認提款 Confirm withdrawal",exact:true}).dblclick().catch(e=>{if(!String(e).includes("detached"))throw e;});
    await click("不用換鈔 Keep denominations");await heading("是否需要明細");page.off("request",listener);
    if(!t.offline)assert.equal(seen.length,1);
    const data=await view();if(data)assert.equal(data.amount,1000);
  });
  await s(t,"E28","快速點擊列印選項","只記住一次列印選擇",async()=>{await page.getByRole("button",{name:"列印明細表 Print receipt",exact:true}).dblclick().catch(e=>{if(!String(e).includes("detached"))throw e;});await heading("請領取現金");});
  await page.locator("#banknotes").click();
  await click("查看明細表");await click("收起明細表");
  await click("結束交易 End transaction");await heading("請取回卡片");
  await s(t,"E23","不取卡並確認計時","卡片仍可領取且秒數遞減",async()=>{
    const before=Number(await page.locator("#timer").innerText());await page.waitForTimeout(1100);
    assert(Number(await page.locator("#timer").innerText())<before);assert(await page.locator("#bank-card").isVisible());
  });
  await s(t,"E24","等待取卡倒數自然結束","進入逾時，最後返回待機",async()=>{
    await page.getByRole("heading",{name:"操作逾時",exact:true}).waitFor({timeout:42000});
    await t.shot("E24-timeout");await t.idle();
    return "實等 36 秒，展示逾時後回待機";
  });
  await t.begin();await t.pin();await click("1,000 新土幣");
  await click("確認提款 Confirm withdrawal");await click("不用換鈔 Keep denominations");
  await click("列印明細表 Print receipt");await click("結束交易 End transaction");
  await page.locator("#bank-card").click();await heading("請領取現金");
  await s(t,"E21","等 5 秒不領鈔","現金仍待領，未進入明細選擇",async()=>{await page.waitForTimeout(5000);await heading("請領取現金");assert(await page.locator("#banknotes").isVisible());});
  await s(t,"E29","現金尚未領取期間重新整理",t.offline ? "回到待機（離線版限制）" : "維持交易中與出鈔狀態",async()=>{
    if(t.offline){
      // Reload the same standalone document rather than re-inject its runtime state.
      await page.reload({waitUntil:"domcontentloaded"});
      await heading("歡迎使用吃土銀行 ATM");
      return "離線版以頁面記憶體運作，依離線驗收範圍重新整理後回到待機";
    }
    await page.reload({waitUntil:"domcontentloaded"});await heading("請領取現金");
    assert(await page.locator("#banknotes").isVisible());
  }).catch(()=>{});
  if(t.offline) {
    await t.begin();await t.pin();await click("1,000 新土幣");
    await click("確認提款 Confirm withdrawal");await click("不用換鈔 Keep denominations");
    await click("列印明細表 Print receipt");await click("結束交易 End transaction");await page.locator("#bank-card").click();
  }
  await page.locator("#banknotes").click();
  await s(t,"E25","等 5 秒不領紙本","紙本持續留在出單口",async()=>{await heading("請取走明細表");await page.waitForTimeout(5000);assert(await page.locator("#printed-slip").isVisible());});
  await click("查看明細表");await click("收起明細表");await t.idle();
  if(!t.offline){
    await s(t,"E30","中斷瀏覽器到 Java 的 API 連線","顯示連線提示，不冒出交易成功",async()=>{
      await context.route("**/api/mock/**",route=>route.abort("connectionrefused"));
      await page.waitForFunction(()=>document.querySelector("#notice").textContent.includes("無法連線"));
    });
    await s(t,"E31","解除網路阻斷並操作開始","Java 再次正常回覆，警示清除",async()=>{
      await context.unroute("**/api/mock/**");await click("開始使用 Start");await heading("請插入金融卡");
      assert.equal(await page.locator("#notice").innerText(),"");
    });
  }
}

async function soundAcceptance(t) {
  const {page,click,heading,input,key}=t;
  const count=frequency=>page.evaluate(f=>audioEvidence.filter(e=>e.kind==="oscillator"&&e.data.frequency===f).length,frequency);
  const speech=text=>page.evaluate(text=>audioEvidence.filter(e=>e.kind==="utterance"&&e.data.text===text&&e.data.lang==="zh-TW").length,text);
  await s(t,"A02","開始並拖入卡片","讀卡震盪器 240 Hz 啟動一次",async()=>{await t.begin();assert.equal(await count(240),1);});
  await s(t,"A01","按實體鍵盤 1","按鍵聲 740 Hz 啟動",async()=>{await key("1").click();assert.equal(await count(740),1);});
  await input("PIN 碼").fill("1234");await click("繼續 Continue");await click("1,000 新土幣");
  await click("確認提款 Confirm withdrawal");await click("不用換鈔 Keep denominations");
  await click("列印明細表 Print receipt");
  await s(t,"A03","選結束交易","退卡聲 100 Hz 啟動一次",async()=>{await click("結束交易 End transaction");await heading("請取回卡片");assert.equal(await count(100),1);});
  await s(t,"A08","查看退卡語音事件","提交 zh-TW 語音提示",async()=>assert.equal(await speech("請取回您的金融卡"),1));
  await s(t,"A06","留在取卡逾 8 秒","取卡提醒啟動",async()=>{await page.waitForFunction(()=>audioEvidence.some(e=>e.data?.frequency===530),null,{timeout:12000});assert.equal(await count(530),1);});
  await s(t,"A04","取卡後吐鈔","吐鈔聲 126 Hz 啟動一次",async()=>{await page.locator("#bank-card").click();await heading("請領取現金");assert.equal(await count(126),1);});
  await s(t,"A14","取卡後切入領鈔","取消先前的取卡語音提醒",async()=>assert(await page.evaluate(()=>audioEvidence.some(e=>e.kind==="speech-cancel"))));
  await s(t,"A09","查看領鈔語音事件","提交 zh-TW 語音提示",async()=>assert.equal(await speech("請領取您的現金"),1));
  await s(t,"A07","留在領鈔逾 8 秒","領鈔提醒啟動",async()=>{await page.waitForFunction(()=>audioEvidence.filter(e=>e.data?.frequency===530).length>=2,null,{timeout:12000});assert.equal(await count(530),2);});
  await s(t,"A12","等待多次輪詢","吐鈔聲及語音不重播",async()=>{await page.waitForTimeout(1100);assert.equal(await count(126),1);assert.equal(await speech("請領取您的現金"),1);});
  await s(t,"A05","領鈔後出紙本","印表機聲 205 Hz 此時才啟動",async()=>{assert.equal(await count(205),0);await page.locator("#banknotes").click();await heading("請取走明細表");assert.equal(await count(205),1);});
  await s(t,"A13","領鈔後等 8.5 秒","領鈔提醒停止",async()=>{const before=await count(530);await page.waitForTimeout(8500);assert.equal(await count(530),before);});
  await click("查看明細表");await click("收起明細表");
}

(async()=>{
  const browser=await chromium.launch({executablePath:process.env.CHROMIUM_PATH||"/usr/bin/chromium",args:["--no-sandbox"]});
  fs.writeFileSync(path.join(root,"logs","chromium-version.txt"),browser.version());
  try {
    const modes=process.env.ATM_MODE ? [process.env.ATM_MODE] : ["java","offline"];
    const results=await Promise.allSettled(modes.map(async mode=>{
      if(process.env.ATM_SUITE==="audio"){await run(browser,mode,1366,768,"audio",soundAcceptance);return;}
      if(process.env.ATM_SUITE==="amount"){await run(browser,mode,1366,768,"amount-exceptions",amountExceptions);return;}
      if(process.env.ATM_SUITE==="wide"){await run(browser,mode,1920,1080,"transaction",t=>transaction(t,1920));return;}
      if(process.env.ATM_SUITE==="device"){await run(browser,mode,1366,768,"device-exceptions",deviceExceptions);return;}
      for(const [w,h] of [[1366,768],[1440,900],[1920,1080]])await run(browser,mode,w,h,"transaction",t=>transaction(t,w));
      await run(browser,mode,1366,768,"pin-exceptions",pinExceptions);
      await run(browser,mode,1366,768,"amount-exceptions",amountExceptions);
      await run(browser,mode,1366,768,"device-exceptions",deviceExceptions);
    }));
    for(const result of results)if(result.status==="rejected")throw result.reason;
  }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
