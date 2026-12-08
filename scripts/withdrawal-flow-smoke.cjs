const { chromium } = require("playwright");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const mobile = process.env.ATM_MOBILE === "1";
const dimensions = mobile ? [[360,740],[390,844],[430,932],[515,760]]
  : [[1024,600],[1280,720],[1366,768],[1440,900],[1920,1080],[2560,1440]];
const base = process.env.ATM_BASE_URL || "http://127.0.0.1:18080";
const preview = process.env.ATM_PREVIEW;
const evidence = process.env.ATM_CAPTURE;

async function checkFlow(browser, width, height, offline, index, receipt) {
  const page = await browser.newPage({viewport:{width,height},deviceScaleFactor:evidence ? 2 : 1,offline,isMobile:mobile,hasTouch:mobile,reducedMotion:"reduce"});
  const label = `${offline ? "offline" : "java"}-${width}x${height}`;
  const main = receipt === index % 2;
  const errors = [];
  page.on("pageerror", error => errors.push(error.message));
  page.setDefaultTimeout(7000);
  const h = (name, options) => page.getByRole("heading",{name,exact:true}).waitFor(options);
  const click = name => page.getByRole("button",{name,exact:typeof name === "string"}).click();
  const key = name => page.locator("#physical-keys").getByRole("button",{name,exact:true});
  const amount = page.getByLabel("提款金額",{exact:true});
  const pin = page.getByLabel("PIN 碼",{exact:true});
  async function verify(phase, selectors = []) {
    await page.evaluate(async () => {
      await new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)));
      await Promise.all(document.getAnimations()
        .filter(animation => animation.effect?.getTiming().iterations === 1)
        .map(animation => animation.finished.catch(() => {})));
    });
    const problems = await page.evaluate(selectors => {
      const issues = [];
      const viewport = {left:0,top:0,right:innerWidth,bottom:innerHeight};
      const inside = (box,outer) => box.left >= outer.left-1 && box.top >= outer.top-1
        && box.right <= outer.right+1 && box.bottom <= outer.bottom+1;
      if (document.documentElement.scrollWidth > innerWidth || document.documentElement.scrollHeight > innerHeight) issues.push("page overflow");
      const cash = document.querySelector("#banknotes:not([hidden])");
      if (cash && !inside(cash.getBoundingClientRect(),cash.parentElement.getBoundingClientRect())) issues.push("cash outlet crop");
      for(const selector of selectors) {
        const node = document.querySelector(selector);
        if(!node || !inside(node.getBoundingClientRect(),viewport))issues.push(selector);
      }
      const terminal = document.querySelector(".terminal");
      const box = terminal.getBoundingClientRect();
      for (const item of terminal.querySelectorAll("h1,h2,button,input,.receipt-panel dt,.receipt-panel dd")) {
        if (!item.getClientRects().length || getComputedStyle(item).clipPath !== "none") continue;
        const itemBox=item.getBoundingClientRect();
        if(!inside(itemBox,box))issues.push(item.textContent || item.getAttribute("aria-label"));
        const range=document.createRange();
        range.selectNodeContents(item);
        for(const r of range.getClientRects()){
          if(r.width>0 && r.height>0 && (r.left<itemBox.left-1 || r.right>itemBox.right+1 || r.top<box.top-1 || r.bottom>box.bottom+1))issues.push("text overflow: "+item.textContent);
        }
      }
      return issues;
    },selectors);
    if(evidence && (main || phase.startsWith("11-") || problems.length))await page.screenshot({path:path.join(evidence,label,phase+(problems.length?"-failure":"")+".png")});
    assert.deepEqual(problems,[],label+" "+phase);
  }
  async function centered(selector) {
    const box=await page.locator(selector).boundingBox();
    assert(box);
    assert(Math.abs(box.x+box.width/2-width/2)<1 && Math.abs(box.y+box.height/2-height/2)<1,selector);
  }

  try {
    if (evidence)fs.mkdirSync(path.join(evidence,label),{recursive:true});
    if (offline) await page.setContent(fs.readFileSync(preview,"utf8"));
    else await page.goto(base,{waitUntil:"domcontentloaded"});
    await h("是否開始使用 ATM？",{timeout:15000});
    await centered(".start-panel");
    await verify("01-start",mobile ? [".start-panel"] : [".start-panel",".bank-sign"]);
    await click("開始使用 Start");
    await h("請插入金融卡");
    await verify("02-insert",[".bezel","#reader","#wallet","#physical-keys",".cash-mask"]);
    const card=page.locator(".test-card[data-card=soil]");
    const source=await card.boundingBox(), target=await page.locator("#reader").boundingBox();
    const from = {x:source.x+source.width/2,y:source.y+source.height/2};
    const to = {x:target.x+target.width/2,y:target.y+target.height/2};
    if (mobile) {
      const cdp = await page.context().newCDPSession(page);
      await cdp.send("Input.dispatchTouchEvent",{type:"touchStart",touchPoints:[from]});
      for (let step=1; step<=10; step++) {
        const x=from.x+(to.x-from.x)*step/10;
        const y=from.y+(to.y-from.y)*step/10;
        await cdp.send("Input.dispatchTouchEvent",{type:"touchMove",touchPoints:[{x,y}]});
      }
      await cdp.send("Input.dispatchTouchEvent",{type:"touchEnd",touchPoints:[]});
      await cdp.detach();
    } else {
      await page.mouse.move(from.x,from.y);
      await page.mouse.down();
      await page.mouse.move(to.x,to.y,{steps:10});
      await page.mouse.up();
    }
    await h("請輸入 PIN 碼");
    await verify("03-pin",[".entry",".keypad","#physical-keys"]);
    if (mobile) {
      const cabinet = await page.locator(".machine").boundingBox();
      assert(Math.abs(cabinet.x + cabinet.width / 2 - width / 2) < 1, label + " cabinet is not centered after insertion");
    }
    const widths=await page.locator(".keypad button").evaluateAll(keys=>keys.map(key=>key.getBoundingClientRect().width));
    assert(Math.max(...widths)-Math.min(...widths)<1);

    const touch=page.locator(".keypad").getByRole("button",{name:"1",exact:true});
    await touch.click();
    assert.equal(await pin.inputValue(),"1");
    assert.equal(await page.locator("#physical-keys .pressed").count(),0);
    await page.keyboard.press("2");
    assert.equal(await pin.inputValue(),"12");
    assert.equal(await page.locator("#physical-keys .pressed").count(),0);
    await key("3").click();
    assert.equal(await pin.inputValue(),"123");
    await pin.fill("1234");
    await key("確認").click();
    await h("選擇服務");
    await verify("04-menu",[".balance",".service-grid"]);
    const quickColumn = await page.locator(".quick-column").boundingBox();
    const services = await page.locator(".services").boundingBox();
    for (const quickButton of await page.locator(".quick-column button").all()) {
      const box = await quickButton.boundingBox();
      assert(box.x + box.width <= quickColumn.x + quickColumn.width + 1, label + " quick withdrawal button overflows");
      assert(box.x + box.width < services.x, label + " quick withdrawal overlaps services");
    }
    await click(/提款.*Withdrawal/);
    await h("請選擇提款金額");
    await verify("05-quick",[".amounts"]);
    await click("其他金額 Other amount");
    await h("請輸入提款金額");
    await verify("06-custom",[".entry",".keypad"]);
    assert.equal(await page.locator(".split .caption").innerText(),"金額單位：新土幣");
    await amount.fill("2000"); await key("確認").click();
    await h("請確認提款資訊");
    await verify("07-confirm");
    assert.equal(await page.getByRole("checkbox").count(),0);
    const exchange=page.getByRole("dialog",{name:/是否將 1,000/});
    await exchange.waitFor();
    await verify("08-exchange",[".exchange-dialog"]);
    await click(index%2 ? "不用換鈔 Keep denominations" : "要換百元鈔 Use 100 notes");
    await key("確認").click();
    await h("交易處理中");
    await verify("09-processing");
    await h("請取回您的金融卡");
    assert(await page.locator("#banknotes").isHidden());
    assert(await page.locator("#printed-slip").isHidden());
    await verify("14-card",["#bank-card"]);
    await page.locator("#bank-card").click();
    await h("請領取您的現金");
    assert(await page.locator("#bank-card").isHidden());
    assert(await page.locator("#printed-slip").isHidden());
    if(!offline){
      const view=await (await page.request.get(base+"/api/mock/screen")).json();
      assert.deepEqual(view.cashBundle,index%2?[{denomination:1000,count:2}]:[{denomination:1000,count:1},{denomination:100,count:10}]);
    }
    await verify("15-cash",["#banknotes"]);
    assert.equal((await page.locator("#banknotes").innerText()).trim(),"");
    assert(await page.locator("#printed-slip").isHidden());
    await page.locator("#banknotes").click();
    await h("交易明細");
    assert(await page.locator("#banknotes").isHidden());
    await verify("10-receipt-options");
    async function checkDetails(selector) {
      const fields = page.locator(selector + " .receipt-fields");
      for (const field of ["交易時間","機台代號","設置地點","提款機銀行代號","發卡銀行代號","帳號","交易類別","交易金額","手續費","帳戶餘額","交易序號","交易結果"]) {
        assert(await fields.getByText(field,{exact:true}).isVisible(),field);
      }
      const text=await fields.innerText();
      assert.match(text,/\d{2}:\d{2}:\d{2}/);
      assert(text.includes("0 新土幣"));
      assert(text.includes("0000****2026"));
      if(selector === ".receipt-panel") assert(text.includes("********"));
    }
    if (receipt===0) {
      await click("列印明細表 Print receipt");
      await h("請取走明細表");
      assert(await page.locator(".paper-center").isHidden());
      await verify("11-outlet-paper",[".paper-outlet #printed-slip"]);
      await click("查看明細表");
      await centered("#printed-slip");
      await checkDetails("#printed-slip");
      await verify("11-centered-paper",["#printed-slip"]);
      await click("收起明細表");
    } else if (receipt===1) {
      await h("交易明細");
      await checkDetails(".receipt-panel");
      await verify("11-screen-receipt",[".receipt-panel"]);
      const layout = await page.locator(".terminal-receipt").evaluate(terminal => {
        const stage = terminal.querySelector(".stage");
        const panel = stage.querySelector(".receipt-panel");
        const dock = terminal.querySelector("#dock");
        const rows = [...panel.querySelectorAll(".receipt-fields > div")];
        return {
          background: getComputedStyle(terminal).backgroundColor,
          overflow: stage.scrollHeight > stage.clientHeight + 1 || stage.scrollWidth > stage.clientWidth + 1,
          overlaps: panel.getBoundingClientRect().bottom > dock.getBoundingClientRect().top + 1,
          rowsOverlap: rows.filter(row => !row.matches(".receipt-result, .receipt-total"))
            .some(row => row.querySelector("dt").getBoundingClientRect().right > row.querySelector("dd").getBoundingClientRect().left),
        };
      });
      assert.deepEqual(layout, {background:"rgb(245, 240, 232)",overflow:false,overlaps:false,rowsOverlap:false});
      if (evidence) {
        await page.locator(".bezel").screenshot({path:path.join(evidence,label,"11-screen-detail.png")});
      }
      await click("不列印明細表 No receipt");
    }
    await h("操作已結束");
    assert(await page.getByRole("button",{name:"再次服務 More services",exact:true}).isDisabled());
    await verify("16-complete");
    await h("是否開始使用 ATM？",{timeout:15000});
    await click("開始使用 Start");
    await h("請插入金融卡");
    assert.deepEqual(errors,[]);
    console.log("PASS",label,["print","screen"][receipt]);
  } finally {await page.close();}
}

(async()=>{
  const browser=await chromium.launch({executablePath:process.env.CHROMIUM_PATH || "/usr/bin/chromium",args:["--no-sandbox"]});
  try {
    const modes = process.env.ATM_OFFLINE_ONLY ? [true] : preview ? [false,true] : [false];
    await Promise.all(modes.map(async offline=>{
      for(const [index,[width,height]] of dimensions.entries()){
        // 每個尺寸都從初始帳戶與鈔票庫存開始，避免累積提款耗盡單日額度或百元鈔
        if(!offline){
          const reset=await fetch(base+"/api/mock/reset",{method:"POST"});
          assert(reset.ok,"reset failed: "+reset.status);
        }
        const choices = process.env.ATM_SCREEN_ONLY ? [1] : [0,1];
        await Promise.all(choices.map(receipt=>checkFlow(browser,width,height,offline,index,receipt)));
      }
    }));
  } finally {await browser.close();}
})().catch(error=>{console.error(error);process.exitCode=1;});
