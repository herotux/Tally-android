const { chromium } = require("playwright");

let failed = 0;
let browser;
const ok = (condition, label) => {
  console.log((condition ? "PASS " : "FAIL ") + label);
  if (!condition) failed++;
};

(async () => {
  browser = await chromium.launch({ headless: true });
  const page = await browser.newPage();
  page.on("pageerror", e => {
    console.error("PAGE ERROR", e);
    failed++;
  });
  await page.addInitScript(() => {
    localStorage.setItem("tally:v1", JSON.stringify({
      v: 11,
      settings: { cur: "USD", calendar: "gregorian" },
      accounts: [
        { id: "cash", name: "Cash", type: "bank", currency: "USD", opening: 5000 },
        { id: "euro", name: "Euro", type: "bank", currency: "EUR", opening: 10000 },
      ],
      txns: [],
      loans: [],
      assets: [],
      commitments: [],
      financialGoals: [],
      goalMoves: [],
    }));
  });
  await page.goto(process.env.TALLY_URL);
  await page.waitForSelector('#nav [data-act="tab"][data-v="commitments"]');
  await page.click('#nav [data-act="tab"][data-v="commitments"]');
  await page.waitForSelector(".goals-panel");

  const createGoal = async (name, target, fixed, currency = "USD") => {
    await page.click('[data-act="goal-new"]');
    await page.fill("#goal-name", name);
    await page.fill("#goal-target", String(target));
    await page.fill("#goal-fixed", String(fixed));
    await page.selectOption("#goal-currency", currency);
    await page.click('[data-act="goal-save"]');
    await page.waitForFunction(
      n => [...document.querySelectorAll(".goal-card .goal-name")].some(x => x.textContent === n),
      name
    );
  };
  const openGoal = async name => {
    await page.locator(".goal-card").filter({ hasText: name }).click();
    await page.waitForSelector("#sheet [data-act='goal-add']");
  };
  const allocate = async amount => {
    await page.click('#sheet [data-act="goal-add"]');
    await page.fill("#goal-move-amount", String(amount));
    await page.click('#sheet [data-act="goal-move-save"]');
    await page.waitForSelector(".goals-panel");
  };

  await createGoal("Emergency fund", 10000, 1000);
  await createGoal("Travel", 20000, 500);
  await createGoal("Euro trip", 15000, 1000, "EUR");
  ok(await page.locator(".goal-card").count() === 3, "multiple independent goals can coexist");

  await openGoal("Emergency fund");
  await allocate(3000);
  await openGoal("Emergency fund");
  ok(
    (await page.locator("#sheet .goal-detail-amount").innerText()).includes("3,000"),
    "first goal keeps its own virtual balance"
  );
  ok(
    (await page.locator("#sheet .goal-detail-meta").innerText()).includes("30"),
    "goal progress is calculated from its own allocation and target"
  );
  await page.click('#sheet [data-act="goal-edit"]');
  ok(await page.locator("#goal-currency").isDisabled(), "goal currency is locked after allocation history exists");
  await page.click('#sheet [data-act="close"]');
  await openGoal("Travel");
  await allocate(1500);
  await openGoal("Travel");
  ok(
    (await page.locator("#sheet .goal-detail-amount").innerText()).includes("1,500"),
    "second goal has an independent balance"
  );
  await page.click('#sheet [data-act="close"]');
  await openGoal("Euro trip");
  await allocate(9000);
  await openGoal("Euro trip");
  ok(
    (await page.locator("#sheet .goal-detail-amount").innerText()).includes("9,000"),
    "a goal keeps its own currency balance"
  );
  ok(
    (await page.locator("#sheet .goal-progress i").getAttribute("style")).includes("60.00%"),
    "progress percentage is rendered independently for the euro goal"
  );

  await page.click('#sheet [data-act="close"]');
  await openGoal("Travel");
  await page.click('#sheet [data-act="goal-add"]');
  await page.fill("#goal-move-amount", "1000");
  await page.click('#sheet [data-act="goal-move-save"]');
  ok((await page.locator("#snack").innerText()).length > 0, "allocation beyond unallocated cash is rejected");
  await page.click('#sheet [data-act="close"]');
  await page.waitForSelector(".goals-panel");
  const saved = await page.evaluate(() => {
    const s = JSON.parse(localStorage.getItem("tally:v1"));
    const totals = Object.fromEntries(
      s.financialGoals.map(g => [
        g.name,
        s.goalMoves
          .filter(m => m.goalId === g.id)
          .reduce((n, m) => n + (m.direction === "add" ? m.amount : -m.amount), 0),
      ])
    );
    return { totals, balances: s.accounts.map(a => [a.currency, a.opening]), transactions: s.txns.length };
  });
  ok(
    saved.totals["Emergency fund"] === 3000 && saved.totals.Travel === 1500,
    "rejected allocation does not change either goal"
  );
  ok(
    saved.balances.find(x => x[0] === "USD")[1] === 5000 && saved.balances.find(x => x[0] === "EUR")[1] === 10000,
    "virtual allocations never change real account balances"
  );
  ok(saved.transactions === 0, "virtual allocations never create ledger transactions");

  await openGoal("Emergency fund");
  await page.click('#sheet [data-act="goal-release"]');
  await page.fill("#goal-move-amount", "500");
  await page.click('#sheet [data-act="goal-move-save"]');
  await page.waitForSelector(".goals-panel");
  const afterRelease = await page.evaluate(() => {
    const s = JSON.parse(localStorage.getItem("tally:v1"));
    const g = s.financialGoals.find(x => x.name === "Emergency fund");
    return s.goalMoves
      .filter(m => m.goalId === g.id)
      .reduce((n, m) => n + (m.direction === "add" ? m.amount : -m.amount), 0);
  });
  ok(afterRelease === 2500, "releasing savings reduces only the selected goal");

  await openGoal("Travel");
  await allocate(100);
  await page.click('#snack [data-act="undo"]');
  const undone = await page.evaluate(() => {
    const s = JSON.parse(localStorage.getItem("tally:v1"));
    const g = s.financialGoals.find(x => x.name === "Travel");
    const saved = s.goalMoves
      .filter(m => m.goalId === g.id)
      .reduce((n, m) => n + (m.direction === "add" ? m.amount : -m.amount), 0);
    return saved === 1500 && s.goalMoves.length === 4;
  });
  ok(undone, "undo restores the goal balance and allocation history");

  await page.reload();
  await page.waitForSelector('#nav [data-act="tab"][data-v="commitments"]');
  await page.click('#nav [data-act="tab"][data-v="commitments"]');
  await page.waitForSelector(".goal-card");
  const persisted = await page.evaluate(() => {
    const s = JSON.parse(localStorage.getItem("tally:v1"));
    return s.v === 11 && s.financialGoals.length === 3 && s.goalMoves.length === 4;
  });
  ok(persisted, "goals and allocation history survive a reload and use data version 11");
  const backupRoundTrip = await page.evaluate(() => {
    const saved = JSON.parse(localStorage.getItem("tally:v1"));
    const restored = migrate(JSON.parse(JSON.stringify(saved)));
    return restored.financialGoals.length === 3 && restored.goalMoves.length === 4;
  });
  ok(backupRoundTrip, "the normal backup migration preserves goals and allocation history");

  await browser.close();
  console.log(failed ? failed + " FAILED" : "ALL PASSED");
  process.exitCode = failed ? 1 : 0;
})().catch(async e => {
  console.error(e);
  if (browser) await browser.close();
  process.exitCode = 1;
});
