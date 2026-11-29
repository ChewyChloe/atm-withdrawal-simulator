const assert = require("node:assert/strict");
const fs = require("node:fs");
const { chromium } = require("playwright");

(async () => {
  const browser = await chromium.launch({
    executablePath: process.env.CHROMIUM_PATH,
    args: ["--no-sandbox"],
  });
  try {
    const offline = process.env.ATM_PREVIEW;
    const errors = [];
    for (const [width, height] of [[1366,768],[1440,900],[1920,1080]]) {
      const page = await browser.newPage({ viewport: { width, height }, offline: Boolean(offline) });
      page.on("pageerror", error => errors.push(error.message));
      if (offline) await page.setContent(fs.readFileSync(offline, "utf8"));
      else await page.goto(process.env.ATM_BASE_URL || "http://127.0.0.1:18086");
      const heading = name => page.getByRole("heading", { name, exact: true }).waitFor();
      const click = name => page.getByRole("button", { name, exact: true }).click();
      const bounds = async () => page.locator(".machine").boundingBox();
      await heading("歡迎使用吃土銀行 ATM");
      if (process.env.ATM_CAPTURE) await page.screenshot({path:process.env.ATM_CAPTURE + "-idle-" + width + ".png"});
      const initial = await bounds();
      const camera = page.locator(".camera-world");
      const scale = () => camera.evaluate(world => new DOMMatrix(getComputedStyle(world).transform).a);
      const capture = async phase => {
        if (process.env.ATM_CAPTURE) await page.screenshot({path:process.env.ATM_CAPTURE + "-" + phase + "-" + width + ".png"});
      };
      const inside = async selector => {
        const box = await page.locator(selector).boundingBox();
        assert(box && box.x >= 0 && box.y >= 0 &&
          box.x + box.width <= width + 1 && box.y + box.height <= height + 1, selector);
      };
      assert.equal(await scale(),1);
      assert(await page.evaluate(() => document.documentElement.scrollHeight <= innerHeight && document.documentElement.scrollWidth <= innerWidth));
      for (const id of ["reader","banknotes","physical-keys","wallet"]) {
        if (id === "banknotes") continue;
        const box = await page.locator("#" + id).boundingBox();
        assert(box && box.y + box.height <= height && box.x + box.width <= width, id);
      }
      await click("開始使用 Start");
      await heading("請插入金融卡");
      await page.waitForFunction(() => new DOMMatrix(getComputedStyle(document.querySelector(".camera-world")).transform).a > 1.02);
      assert(await scale() < 1.35, "camera must pass through intermediate scales");
      await page.waitForFunction(() => !document.querySelector(".camera-world").getAnimations().length);
      const near = await bounds();
      const zoom = await scale();
      assert(zoom >= 1.38 && zoom <= 1.7, `interaction zoom: ${zoom}`);
      for (const selector of [".bezel","#reader","#wallet","#physical-keys",".cash-mask",".return-mask"]) await inside(selector);
      await capture("interaction");
      const card = page.locator(".test-card[data-card=ridge]");
      const cardBox = await card.boundingBox();
      const reader = await page.locator("#reader").boundingBox();
      const drag = async (x,y) => {
        await page.mouse.move(cardBox.x+cardBox.width/2,cardBox.y+cardBox.height/2);
        await page.mouse.down();
        await page.mouse.move(x,y,{steps:12});
        const moved = await card.boundingBox();
        if (await page.locator("#reader.near").count()) {
          const lip = await page.locator(".return-mask").boundingBox();
          assert(Math.abs(moved.x-lip.x)<1 && Math.abs(moved.y-lip.y)<1 && Math.abs(moved.width-lip.width)<1);
        } else {
          assert(Math.abs(moved.x + moved.width/2 - x) < 2 && Math.abs(moved.y + moved.height/2 - y) < 2);
        }
        await page.mouse.up();
      };
      await drag(25,25);
      assert.deepEqual(await card.boundingBox(),cardBox);
      await drag(reader.x+reader.width/2,reader.y+reader.height/2);
      await heading("請輸入 PIN 碼");
      await capture("pin");
      await page.locator("#physical-keys [data-key='1']").click();
      assert.equal(await page.getByLabel("PIN 碼",{exact:true}).inputValue(),"1");
      await page.locator(".keypad").getByRole("button",{name:"2",exact:true}).click();
      await page.keyboard.press("3");
      await page.keyboard.press("4");
      await page.locator("#physical-keys [data-key='確認']").click();
      await heading("選擇服務");
      assert.deepEqual(await bounds(), near);
      await capture("menu");
      await page.getByRole("button",{name:/提款.*Withdrawal/}).click();
      await heading("請選擇提款金額");
      if (width === 1440) {
        await page.getByRole("button",{name:/其他金額/}).click();
        await heading("請輸入提款金額");
        await page.getByLabel("提款金額",{exact:true}).fill("1000");
        await page.getByRole("button",{name:/確認金額/}).click();
      } else {
        await click("1,000 新土幣");
      }
      await click("確認提款 Confirm withdrawal");
      await click(width === 1366 ? "要換百元鈔 Use 100 notes" : "不用換鈔 Keep denominations");
      await heading("是否需要明細");
      assert(await page.locator("#banknotes").isHidden());
      await click(width===1366 ? "列印明細表 Print receipt" : width===1440 ? "不列印，顯示於螢幕 Display on screen" : "不列印也不顯示 Skip receipt");
      assert(await page.locator("#printed-slip").isHidden());
      await heading("請領取現金");
      await page.locator("#banknotes").evaluate(el => Promise.all(el.getAnimations().map(animation => animation.finished)));
      await inside("#banknotes");
      await capture("cash");
      await page.waitForTimeout(4700);
      await heading("請領取現金");
      assert.equal((await page.locator("#banknotes").innerText()).trim(),"");
      if (width === 1366) assert.equal(await page.locator("#banknotes img").count(),3);
      await page.locator("#banknotes").click();
      if (width === 1366) {
        await heading("請取走明細表");
        await page.waitForTimeout(4700);
        await inside("#printed-slip");
        await capture("print");
        await click("查看明細表");
        await click("收起明細表");
      } else if (width === 1440) {
        await heading("交易明細");
        await click("繼續 Continue");
      }
      await heading("是否需要其他服務");
      if (width === 1920) {
        await click("繼續服務 More services");
        await heading("選擇服務");
        assert.deepEqual(await bounds(), near);
        assert(await page.getByRole("button",{name:/提款.*Withdrawal/}).isEnabled());
        await click("取消 / 退卡 Cancel / Eject card");
      } else {
        await click("結束交易 End transaction");
      }
      await heading("請取回卡片");
      await page.waitForTimeout(4700);
      await heading("請取回卡片");
      const returned = page.locator("#bank-card");
      assert.match(await returned.locator("img").getAttribute("src"), /tahang-bank|data:image/);
      await inside("#bank-card");
      assert.deepEqual(await bounds(),near);
      await capture("card");
      assert(await page.locator("#banknotes").isHidden());
      await returned.click();
      await heading("操作已結束");
      assert.deepEqual(await bounds(), near);
      await heading("歡迎使用吃土銀行 ATM");
      await page.waitForFunction(() => {
        const world = document.querySelector(".camera-world");
        const a = new DOMMatrix(getComputedStyle(world).transform).a;
        return a > 1.02 && a < 1.35;
      });
      await page.waitForFunction(() => !document.querySelector(".camera-world").getAnimations().length);
      assert.deepEqual(await bounds(),initial);
      await page.close();
    }
    assert.deepEqual(errors, []);
    console.log("PASS: three desktop sizes, real drag and invalid drop, three input methods, explicit cash/paper/card collection, three receipt choices, camera animation in both directions, fixed interaction framing, no page errors");
  } finally { await browser.close(); }
})().catch(error => { console.error(error); process.exitCode = 1; });
