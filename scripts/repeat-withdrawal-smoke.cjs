const { chromium } = require("playwright");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");

const base = process.env.ATM_BASE_URL || "http://127.0.0.1:18080";
const capture = process.env.ATM_CAPTURE;
const preview = process.env.ATM_PREVIEW;

async function run(browser, offline) {
  const label = offline ? "offline" : "java";
  const page = await browser.newPage({viewport:{width:1366,height:768},deviceScaleFactor:2,offline,reducedMotion:"reduce"});
  const h = name => page.getByRole("heading",{name,exact:true}).waitFor();
  const click = name => page.getByRole("button",{name,exact:true}).click();
  const shot = (name, region = page) => capture && region.screenshot({path:path.join(capture,"repeat-"+label,name+".png")});
  const hidden = async selector => assert(await page.locator(selector).isHidden(), selector);
  const view = async () => (await page.request.get(base+"/api/mock/screen")).json();
  const errors = [];
  page.on("pageerror", error => errors.push(error.message));
  try {
    if (offline) await page.setContent(fs.readFileSync(preview,"utf8"));
    else await page.goto(base);
    await click("開始使用 Start");
    await h("請插入金融卡");
    const from = await page.locator('.test-card[data-card="ridge"]').boundingBox();
    const to = await page.locator("#reader").boundingBox();
    await page.mouse.move(from.x+from.width/2,from.y+from.height/2);
    await page.mouse.down();
    await page.mouse.move(to.x+to.width/2,to.y+to.height/2,{steps:10});
    await page.mouse.up();
    await h("請輸入 PIN 碼");
    await page.getByLabel("PIN 碼",{exact:true}).fill("1234");
    await page.locator('#physical-keys [data-key="確認"]').click();

    const cases = [
      {amount:"1,000",bundle:[{denomination:100,count:10}],exchange:true,receipt:"不列印也不顯示 Skip receipt",mode:"skip"},
      {amount:"2,000",bundle:[{denomination:1000,count:2}],exchange:false,receipt:"不列印，顯示於螢幕 Display on screen",mode:"screen"},
      {amount:"3,000",bundle:[{denomination:1000,count:3}],exchange:false,receipt:"列印明細表 Print receipt",mode:"print"},
    ];
    const references = [];
    for (const entry of cases) {
      const {amount,bundle,exchange,receipt,mode} = entry;
      await h("選擇服務");
      await click(amount+" 新土幣");
      await click("確認提款 Confirm withdrawal");
      await click(exchange ? "要換百元鈔 Use 100 notes" : "不用換鈔 Keep denominations");
      await h("是否需要明細");
      await click(receipt);
      await h("請領取現金");
      await hidden("#bank-card");
      await hidden("#printed-slip");
      assert.equal(await page.getByRole("button",{name:"繼續服務 More services"}).count(),0);
      await page.waitForTimeout(1300);
      await h("請領取現金");
      if (!offline) {
        const state = await view();
        assert.equal(state.cardId,"ridge");
        assert.deepEqual(state.cashBundle,bundle);
      }
      await shot(mode+"-waiting-cash");
      await page.locator("#banknotes").click();
      if (mode !== "skip") {
        const screen = mode === "screen";
        await h(screen ? "交易明細" : "請取走明細表");
        assert.equal(await page.getByRole("button",{name:"繼續服務 More services"}).count(),0);
        if (!screen) {
          await shot(mode+"-paper-outlet");
          await click("查看明細表");
          assert(await page.locator(".paper-center").isVisible());
        }
        const fields = page.locator((screen ? ".receipt-panel" : "#printed-slip") + " .receipt-fields");
        assert((await fields.innerText()).includes(amount+" 新土幣"));
        assert((await fields.innerText()).includes("5 新土幣"));
        assert((await fields.innerText()).includes("0000****2027"));
        const reference = await fields.locator("div").filter({has:page.getByText("交易序號",{exact:true})}).locator("dd").innerText();
        assert(reference && reference !== "—");
        references.push(reference);
        await shot(mode+"-receipt");
        if (screen) await shot(mode+"-detail",page.locator(".bezel"));
        await click(screen ? "繼續 Continue" : "收起明細表");
      }
      await h("是否需要其他服務");
      await hidden("#printed-slip");
      await hidden("#banknotes");
      if (!offline) {
        const state = await view();
        assert.equal(state.cardId,"ridge");
        assert.equal(state.amount,null);
        assert.equal(state.transactionTime,null);
        assert.equal(state.receiptDetails,null);
        assert.equal(state.withdrawalReady,false);
        assert.deepEqual(state.cashBundle,[]);
      }
      await click("繼續服務 More services");
      await h("選擇服務");
      assert(await page.locator(".quick-column button").evaluateAll(buttons=>buttons.every(button=>!button.disabled)));
      assert(await page.getByRole("button",{name:/提款.*Withdrawal/}).isEnabled());
      await shot(mode+"-ready-menu");
      console.log("PASS",label,mode,amount);
    }
    assert.equal(new Set(references).size,2);
    await click("取消 / 退卡 Cancel / Eject card");
    await h("請取回卡片");
    await page.locator("#bank-card").click();
    await h("操作已結束");
    assert.deepEqual(errors,[]);
    console.log("PASS",label,"same card, three withdrawals and one final card collection");
  } finally {
    await page.close();
  }
}

(async () => {
  const browser = await chromium.launch({executablePath:process.env.CHROMIUM_PATH || "/usr/bin/chromium",args:["--no-sandbox"]});
  try {
    await Promise.all(preview ? [run(browser,false),run(browser,true)] : [run(browser,false)]);
  } finally {
    await browser.close();
  }
})().catch(error=>{console.error(error);process.exitCode=1;});
