// Monthly commitments: installment schedules and issued/received checks remain separate from the ledger until confirmed.
const { chromium, appUrl, launchOptions } = require("./harness");
let fails = 0;
const ok = (c, m) => {
  console.log((c ? "PASS " : "FAIL ") + m);
  if (!c) fails++;
};
(async () => {
  const browser = await chromium.launch(launchOptions);
  const ctx = await browser.newContext({ viewport: { width: 393, height: 852 }, locale: "en-US" });
  const page = await ctx.newPage(),
    errors = [];
  page.on("pageerror", e => errors.push(e.message));
  await page.goto(appUrl);
  await page.evaluate(() => {
    S.settings.cur = "USD";
    S.accounts = [{ id: "bank", name: "Main bank", type: "bank", currency: "USD", opening: 1000, archived: false }];
    S.txns = [];
    S.commitments = [];
    save();
    V.screen = "commitments";
    V.commitMonth = today();
    render();
  });
  await page.waitForTimeout(100);
  ok(!!(await page.$('[data-act="commitment-new"][data-v="installment"]')), "monthly planning screen opens");
  await page.click('[data-act="commitment-new"][data-v="installment"]');
  await page.fill("#cm-title", "Car loan");
  await page.fill("#cm-amount", "250");
  await page.fill("#cm-count", "3");
  await page.evaluate(() => {
    $("#cm-due").dataset.v = today();
  });
  await page.click('[data-act="commitment-save"]');
  await page.waitForTimeout(100);
  let state = await page.evaluate(() => ({
    n: S.commitments.length,
    dates: S.commitments.map(x => x.due),
    sum: S.commitments.reduce((n, x) => n + x.amount, 0),
    balance: balances().bank,
  }));
  ok(state.n === 3, "three installments are generated");
  ok(
    state.dates[0] < state.dates[1] && state.dates[1] < state.dates[2],
    "installment due dates advance monthly: " + state.dates.join(", ")
  );
  ok(state.sum === 750 && state.balance === 1000, "scheduling installments does not change account balance");
  await page.click('[data-act="commitment-new"][data-v="check"]');
  await page.fill("#cm-title", "Rent check");
  await page.selectOption("#cm-direction", "receive");
  await page.fill("#cm-person", "Tenant");
  await page.fill("#cm-amount", "400");
  await page.fill("#cm-checkno", "A-104");
  await page.fill("#cm-bank", "Mellat");
  await page.evaluate(() => {
    $("#cm-due").dataset.v = today();
  });
  await page.click('[data-act="commitment-save"]');
  await page.waitForTimeout(100);
  let check = await page.evaluate(() => S.commitments.find(x => x.kind === "check"));
  ok(
    !!check && check.direction === "receive" && check.checkNo === "A-104",
    "received check is stored with its number and direction"
  );
  await page.click('[data-act="commitment-open"][data-v="' + (check && check.id) + '"]');
  await page.waitForTimeout(50);
  await page.click('[data-act="commitment-return"][data-v="' + (check && check.id) + '"]');
  await page.waitForTimeout(100);
  ok(
    (await page.evaluate(id => commitment(id).status, check.id)) === "returned",
    "received check can be marked returned"
  );
  await page.click('[data-act="commitment-reopen"][data-v="' + check.id + '"]');
  await page.waitForTimeout(100);
  await page.click('[data-act="commitment-settle"][data-v="' + check.id + '"]');
  await page.waitForTimeout(100);
  let before = await page.evaluate(() => balances().bank);
  await page.click('[data-act="commitment-confirm"]');
  await page.waitForTimeout(100);
  let after = await page.evaluate(
    id => ({
      status: commitment(id).status,
      txn: S.txns.find(t => t.id === commitment(id).txnId),
      balance: balances().bank,
    }),
    check.id
  );
  ok(before === 1000, "opening settlement confirmation leaves balance unchanged");
  ok(
    after.status === "done" && after.txn && after.txn.type === "income",
    "confirmed check collection creates an income transaction"
  );
  ok(after.balance === 1400, "confirmed collection updates the selected account balance");
  ok(errors.length === 0, "no page errors: " + JSON.stringify(errors));
  await ctx.close();
  await browser.close();
  console.log(fails ? fails + " FAILED" : "ALL PASSED");
  process.exitCode = fails ? 1 : 0;
})().catch(e => {
  console.error(e);
  process.exit(1);
});
