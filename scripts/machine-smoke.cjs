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
      if (process.env.ATM_CAPTURE) await page.screenshot({path:process.env.ATM_CAPTURE + "-" + width + ".png"});
      const initial = await bounds();
      assert(await page.evaluate(() => document.documentElement.scrollHeight <= innerHeight && document.documentElement.scrollWidth <= innerWidth));
      for (const id of ["reader","banknotes","physical-keys","wallet","mute"]) {
        if (id === "banknotes") continue;
        const box = await page.locator("#" + id).boundingBox();
        assert(box && box.y + box.height <= height && box.x + box.width <= width, id);
      }
      await page.locator("#mute").click();
      assert.equal(await page.locator("#mute").getAttribute("aria-pressed"), "true");
      await click("開始使用 Start");
      await heading("請插入金融卡");
      const card = page.locator(".test-card[data-card=ridge]");
      const cardBox = await card.boundingBox();
      const reader = await page.locator("#reader").boundingBox();
      const drag = async (x,y) => {
        await page.mouse.move(cardBox.x+cardBox.width/2,cardBox.y+cardBox.height/2);
        await page.mouse.down();
        await page.mouse.move(x,y,{steps:12});
        await page.mouse.up();
      };
      await drag(25,25);
      assert.deepEqual(await card.boundingBox(),cardBox);
      await drag(reader.x+reader.width/2,reader.y+reader.height/2);
      await heading("請輸入 PIN 碼");
      await page.locator("#physical-keys [data-key='1']").click();
      assert.equal(await page.getByLabel("PIN 碼",{exact:true}).inputValue(),"1");
      await page.locator(".keypad").getByRole("button",{name:"2",exact:true}).click();
      await page.keyboard.press("3");
      await page.keyboard.press("4");
      await page.locator("#physical-keys [data-key='確認']").click();
      await heading("選擇服務");
      assert.deepEqual(await bounds(), initial);
      await click("1,000 新土幣");
      await click("確認提款 Confirm withdrawal");
      await heading("請領取現金");
      await page.waitForTimeout(4700);
      await heading("請領取現金");
      assert.match(await page.locator("#banknotes").innerText(), /1,000 新土幣/);
      await page.locator("#banknotes").click();
      await heading("交易成功");
      if (width === 1366) {
        await click("列印明細表 Print receipt");
        await heading("請取走明細表");
        await page.waitForTimeout(4700);
        await heading("請取走明細表");
        await page.locator("#printed-slip").click();
      } else if (width === 1440) {
        await click("不列印，顯示於螢幕 Display on screen");
        await heading("交易明細");
        await click("繼續 Continue");
      } else {
        await click("不列印也不顯示 Skip receipt");
      }
      await heading("是否需要其他服務");
      await click("結束交易 End transaction");
      await heading("請取回卡片");
      await page.waitForTimeout(4700);
      await heading("請取回卡片");
      const returned = page.locator("#bank-card");
      assert.match(await returned.locator("img").getAttribute("src"), /tahang-bank|data:image/);
      await returned.click();
      await heading("操作已結束");
      await page.close();
    }
    assert.deepEqual(errors, []);
    console.log("PASS: three desktop sizes, real drag and invalid drop, three input methods, explicit cash/paper/card collection, three receipt choices, mute, fixed housing, no page errors");
  } finally { await browser.close(); }
})().catch(error => { console.error(error); process.exitCode = 1; });
