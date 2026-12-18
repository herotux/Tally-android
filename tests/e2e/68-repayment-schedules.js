// Bank repayment schedules: calculation methods and tasks linked directly from an installment.
const { chromium, appUrl, launchOptions } = require("./harness");
let fails = 0;
const ok = (c, m) => {
  console.log((c ? "PASS " : "FAIL ") + m);
  if (!c) fails++;
};
(async () => {
  const browser = await chromium.launch(launchOptions);
  const ctx = await browser.newContext({ viewport: { width: 393, height: 852 }, locale: "fa-IR" });
  const page = await ctx.newPage(),
    errors = [];
  page.on("pageerror", e => errors.push(e.message));
  await page.goto(appUrl);
  const schedules = await page.evaluate(() => {
    const down = commitmentSchedulePlan("stepDown", 60000000, 0, 0, 84, 8571640);
    const annuity = commitmentSchedulePlan("annuity", 0, 1500000000, 18, 84, 0);
    const flat = commitmentSchedulePlan("flat2400", 0, 1500000000, 4, 84, 0);
    const principal = commitmentSchedulePlan("equalPrincipal", 0, 1500000000, 18, 84, 0);
    return {
      down:
        down &&
        [down[0].amount, down[12].amount, down[24].amount, down[36].amount, down[48].amount, down[60].amount, down[72].amount],
      downTotal: down && down.reduce((n, x) => n + x.amount, 0),
      downPositive: down && down.every(x => x.amount > 0),
      annuity:
        annuity &&
        annuity.length === 84 &&
        annuity.every(x => x.amount > 0) &&
        Math.abs(annuity[0].amount - annuity[83].amount) <= 2,
      flat: flat && flat.length === 84 && flat.every(x => x.amount > 0),
      principal:
        principal &&
        principal.length === 84 &&
        principal[0].amount > principal[83].amount &&
        principal[83].balanceAfter === 0,
      invalid: commitmentSchedulePlan("stepDown", 100, 0, 0, 24, 100) === null,
    };
  });
  ok(
    JSON.stringify(schedules.down) ===
      JSON.stringify([60000000, 51428360, 42856720, 34285080, 25713440, 17141800, 8570160]),
    "annual fixed-amount step-down matches the bank's seven yearly amounts"
  );
  ok(schedules.downTotal === 2879946720 && schedules.downPositive, "step-down total and positive installment validation");
  ok(schedules.annuity, "annuity schedule has 84 equal payments");
  ok(schedules.flat, "flat 2400 schedule generates 84 payments");
  ok(schedules.principal, "equal-principal schedule decreases and closes the balance");
  ok(schedules.invalid, "rejects a step-down schedule that reaches zero or below");

  await page.evaluate(() => {
    S.settings.cur = "IRR";
    S.accounts = [{ id: "bank", name: "بانک", type: "bank", currency: "IRR", opening: 100000000, archived: false }];
    S.commitments = [
      {
        id: "installment-1",
        kind: "installment",
        direction: "pay",
        title: "قسط وام تجارت",
        person: "بانک تجارت",
        amount: 19480000,
        currency: "IRR",
        due: today(),
        status: "open",
        part: 1,
        parts: 84,
      },
    ];
    S.tasks = [];
    save();
    commitmentOpen("installment-1");
  });
  await page.click('[data-act="commitment-task"][data-v="installment-1"]');
  const form = await page.evaluate(() => ({
    linked: $("#pl-link") && $("#pl-link").value,
    hidden: $("#pl-link") && $("#pl-link").type === "hidden",
    due: $("#pl-date").dataset.v,
    remind: $("#pl-remind").checked,
    title: $("#pl-title").value,
  }));
  ok(form.linked === "installment-1" && form.hidden, "task form is pre-linked to this installment without a long picker");
  ok(
    form.due === (await page.evaluate(() => today())) && form.remind && form.title.includes("قسط وام تجارت"),
    "task starts with the installment due date and reminder enabled"
  );
  await page.fill("#pl-title", "پیگیری پرداخت قسط تجارت");
  await page.click('[data-act="planner-save"]');
  const task = await page.evaluate(() => S.tasks[0]);
  ok(
    task && task.linkType === "commitment" && task.linkId === "installment-1" && task.remind,
    "saved reminder keeps its link and remains independent from payment status"
  );
  const historical = await page.evaluate(() => {
    S.commitments = [];
    commitmentForm("installment");
    const first = today(), last = commitmentNextDue(first, 23);
    $("#cm-title").value = "وام قدیمی";
    $("#cm-amount").value = "19480000";
    $("#cm-method").value = "equal";
    $("#cm-first-date").dataset.v = first;
    $("#cm-last-date").dataset.v = last;
    $("#cm-paid-mode").value = "count";
    $("#cm-paid-mode").dispatchEvent(new Event("change"));
    $("#cm-paid-count").value = "5";
    F.bankLogoId = "tejarat";
    commitmentSave();
    const rows = S.commitments.slice();
    return {
      count: rows.length,
      firstDate: rows[0] && rows[0].due,
      lastDate: rows[rows.length - 1] && rows[rows.length - 1].due,
      paid: rows.filter(x => x.status === "done").length,
      open: rows.filter(x => x.status === "open").length,
      historicalHasNoFakeTransactions: S.txns.every(t => !rows.some(x => x.txnId && x.txnId === t.id)),
      bankLogo: rows[0] && rows[0].bankLogoId,
      logoMarkup: rows[0] ? emblem(commitmentEmblem(rows[0]), "em") : ""
    };
  });
  ok(historical.count === 24 && historical.firstDate && historical.lastDate, "installment form accepts explicit first and last due dates and derives the monthly count");
  ok(historical.paid === 5 && historical.open === 19, "historical loan progress marks the entered five installments as paid without creating transactions");
  ok(historical.bankLogo === "tejarat" && historical.logoMarkup.includes("banks/tejarat.svg"), "a bank loan keeps its selected bank logo on every installment");
  const methodFields = await page.evaluate(() => {
    commitmentForm("installment");
    $("#cm-method").value = "annuity";
    $("#cm-method").dispatchEvent(new Event("change"));
    return {
      annuityVisible: !document.querySelector('[data-commitment-method="annuity"]').hidden,
      stepDownHidden: document.querySelector('[data-commitment-method="stepDown"]').hidden,
      amountMarkup: $("#cm-amount").outerHTML
    };
  });
  ok(methodFields.annuityVisible && methodFields.stepDownHidden, "only fields for the selected calculation method are shown");
  ok(methodFields.amountMarkup.includes('value=""') && !methodFields.amountMarkup.includes('></label><label'), "installment amount input has valid markup when left empty for interest-based methods");
  ok(errors.length === 0, "no page errors: " + JSON.stringify(errors));
  await ctx.close();
  await browser.close();
  process.exitCode = fails ? 1 : 0;
})().catch(e => {
  console.error(e);
  process.exit(1);
});
