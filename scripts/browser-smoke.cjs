// Optional developer check: npm install --no-save --package-lock=false playwright
// Linux: CHROMIUM_PATH=/usr/bin/chromium node scripts/browser-smoke.cjs
const { chromium } = require("playwright");
const assert = require("node:assert/strict");
const fs = require("node:fs");
(async () => {
  const browser = await chromium.launch({
    headless: true,
    ...(process.env.CHROMIUM_PATH
      ? { executablePath: process.env.CHROMIUM_PATH }
      : {}),
    args: ["--no-sandbox"],
  });
  const context = await browser.newContext();
  const page = await context.newPage();
  let errors = [],
    external = [];
  page.on("pageerror", (e) => errors.push(e.message));
  await context.route("**/*", (route) => {
    const u = new URL(route.request().url());
    if (u.hostname !== "127.0.0.1") {
      external.push(u.hostname);
      return route.abort();
    }
    return route.continue();
  });
  const base = process.env.ATM_BASE_URL || "http://127.0.0.1:18080";
  await page.goto(base);
  await page.getByRole("button", { name: "開始使用 Start", exact: true }).click();
  await page.locator("#reader").click();
  assert.equal(
    await page.getByLabel("PIN 碼").getAttribute("type"),
    "password",
  );
  await page.getByLabel("PIN 碼", { exact: true }).fill("1234");
  await page.getByRole("button", { name: "繼續" }).click();
  await page.getByRole("heading", { name: "選擇服務" }).waitFor();
  assert.equal(await page.getByRole("button", { name: /未開放/ }).count(), 6);
  assert.ok((await page.locator("footer").innerText()).includes("********"));
  await page.getByRole("button", { name: /提款.*Withdrawal/ }).click();
  await page.getByRole("button", { name: "其他金額" }).click();
  await page.getByLabel("提款金額").fill("2500");
  await page.getByRole("button", { name: "確認金額" }).click();
  await page.getByRole("button", { name: "確認提款" }).click();
  await page.getByRole("heading", { name: "請領取現金" }).waitFor();
  await page.locator("#banknotes").click();
  await page.getByRole("heading", { name: "交易成功" }).waitFor();
  await page.getByRole("button", { name: /不列印，顯示於螢幕.*Display on screen/ }).click();
  await page.getByRole("heading", { name: "交易明細" }).waitFor();
  await page.getByRole("button", { name: "繼續 Continue", exact: true }).click();
  await page.getByRole("button", { name: "結束交易" }).click();
  await page.getByRole("heading", { name: "請取回卡片" }).waitFor();
  let count = Number(await page.locator("#timer").innerText());
  assert.ok(count > 0 && count <= 36);
  await page.waitForTimeout(1100);
  await page.reload();
  await page.locator("#timer").waitFor();
  assert.ok(Number(await page.locator("#timer").innerText()) < count);
  await page.locator("#bank-card").click();
  await page.getByRole("heading", { name: "歡迎使用吃土銀行 ATM" }).waitFor();
  const screens = [
    "standby",
    "insert",
    "pin",
    "pinError",
    "locked",
    "insufficient",
    "menu",
    "quick",
    "amount",
    "confirm",
    "processing",
    "cash",
    "receiptPrompt",
    "receipt",
    "printingReceipt",
    "services",
    "card",
    "complete",
    "failure",
    "cancelled",
    "timeout",
  ];
  fs.mkdirSync("artifacts/screenshots", { recursive: true });
  for (const size of [
    { width: 1024, height: 720 },
    { width: 1280, height: 800 },
    { width: 768, height: 600 },
    { width: 390, height: 844 },
  ]) {
    await page.setViewportSize(size);
    for (const screen of screens) {
      await context.request.post(base + "/api/mock/preview", {
        data: { screen, scenario: "normal" },
      });
      await page.reload();
      await page.locator("#stage h1").waitFor();
      assert.ok(
        await page.evaluate(
          () => document.documentElement.scrollWidth <= innerWidth,
        ),
        `horizontal clipping ${screen} ${size.width}`,
      );
      const bad = await page.locator(".terminal button").evaluateAll((buttons) =>
        buttons
          .filter((b) => {
            const r = b.getBoundingClientRect();
            return (
              r.width < 60 ||
              r.height < 44 ||
              r.left < 0 ||
              r.right > innerWidth
            );
          })
          .map((b) => b.textContent),
      );
      assert.deepEqual(bad, [], `button geometry ${screen} ${size.width}`);
      if (size.width === 1024)
        await page.screenshot({
          path: `artifacts/screenshots/${screen}.png`,
          fullPage: true,
        });
    }
  }
  for (const [scenario, title] of [
    ["dispenseFailure", "交易失敗"],
    ["timeout", "操作逾時"],
  ]) {
    await context.request.post(base + "/api/mock/preview", {
      data: { screen: "processing", scenario },
    });
    await page.reload();
    await page.getByRole("heading", { name: title }).waitFor();
  }
  await page.goto(base + "/dev.html");
  await page.locator("#screen").selectOption("menu");
  await page.getByRole("button", { name: "套用展示畫面" }).click();
  await page.getByText("已套用，ATM 分頁將同步顯示。").waitFor();
  assert.deepEqual(external, []);
  assert.deepEqual(errors, []);
  console.log(
    "PASS: Mock journey, masked PIN entry, balance masking, reload-safe countdown, screen coverage across four viewports, failure/timeout, developer preview, zero external requests or page errors",
  );
  await browser.close();
})().catch((e) => {
  console.error(e);
  process.exit(1);
});
