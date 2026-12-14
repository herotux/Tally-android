// Persian polish: selectable calendar, ungrouped years, Persian digits, RTL form fields and تومان labels.
const { chromium, appUrl, launchOptions } = require("./harness");
let fails = 0;
const ok = (condition, message) => {
  console.log((condition ? "PASS " : "FAIL ") + message);
  if (!condition) fails++;
};
(async () => {
  const browser = await chromium.launch(launchOptions);
  const ctx = await browser.newContext({ viewport: { width: 393, height: 852 }, locale: "fa-IR", uiLang: "fa" });
  const page = await ctx.newPage();
  const errors = [];
  page.on("pageerror", e => errors.push(e.message));
  await page.goto(appUrl);
  await page.waitForTimeout(100);

  const initial = await page.evaluate(() => ({
    language: LOC.ui,
    calendar: S.settings.calendar,
    dateLocale: dateLocale(),
    year: jalaliYearLabel(1405),
    digits: groupDigits("1234567.5"),
    form: amtField("probe", "IRT", "1234567"),
  }));
  ok(initial.language === "fa", "Persian catalogue is active");
  ok(
    initial.calendar === "jalali" && initial.dateLocale === "fa-IR-u-ca-persian",
    "Persian starts with the Jalali calendar"
  );
  ok(initial.year === "۱۴۰۵" && !/[٬,]/.test(initial.year), "Jalali year is not grouped: " + initial.year);
  ok(
    /[۰-۹]/.test(initial.digits) && !/[0-9]/.test(initial.digits),
    "amount fields use Persian digits: " + initial.digits
  );
  ok(
    initial.form.includes("تومان") && /[۰-۹]/.test(initial.form),
    "IRT amount field says تومان and uses Persian digits"
  );
  ok(initial.form.includes('placeholder="۰"'), "amount placeholders use Persian zero");

  await page.evaluate(() => {
    V.screen = "settings";
    render();
  });
  ok(!!(await page.$('[data-act="calendar"][data-v="gregorian"]')), "calendar choices are visible in Settings");
  await page.click('[data-act="calendar"][data-v="gregorian"]');
  const gregorian = await page.evaluate(() => ({
    selected: S.settings.calendar,
    jalali: jalaliCalendar(),
    locale: dateLocale(),
    year: calendarYearLabel(2026),
  }));
  ok(gregorian.selected === "gregorian" && !gregorian.jalali, "Gregorian calendar preference is saved");
  ok(gregorian.locale === "fa-IR-u-ca-gregory" && gregorian.year === "۲۰۲۶", "Gregorian dates keep Persian digits");

  await page.click('[data-act="calendar"][data-v="jalali"]');
  const back = await page.evaluate(() => ({ selected: S.settings.calendar, locale: dateLocale() }));
  ok(back.selected === "jalali" && back.locale === "fa-IR-u-ca-persian", "switching back restores the Jalali calendar");
  const years = await page.evaluate(() => {
    V.period = "year";
    V.anchor = today();
    periodDialog(V);
    PD.tab = "year";
    pdRender();
    return {
      header: $("#pd .cal-h b").textContent,
      items: [...document.querySelectorAll('#pd [data-act="pd-yr"]')].map(b => b.textContent),
    };
  });
  ok(
    !/[٬,]/.test(years.header) && years.items.every(y => !/[٬,]/.test(y)),
    "date picker years never use amount grouping: " + years.header
  );
  await page.evaluate(() => closePop());

  const ui = await page.evaluate(() => {
    const text = document.createElement("input");
    text.placeholder = "راهنما";
    document.body.appendChild(text);
    const amount = document.createElement("input");
    amount.setAttribute("inputmode", "decimal");
    document.body.appendChild(amount);
    S = blank();
    S.settings.cur = "IRT";
    S.accounts.push({ id: "a", name: "حساب", type: "cash", currency: "IRT", opening: 0, archived: false });
    return {
      textDirection: getComputedStyle(text).direction,
      textAlign: getComputedStyle(text).textAlign,
      amountAlign: getComputedStyle(amount).textAlign,
      arrowLeft: balBar({ a: 0 }, 0).includes(P.left),
      arrowRight: balBar({ a: 0 }, 0).includes(P.right),
      currency: formCurrencyLabel("IRT"),
    };
  });
  ok(ui.textDirection === "rtl" && ui.textAlign === "right", "Persian text fields and placeholders are right-to-left");
  ok(ui.amountAlign === "right", "numeric fields align to the right in Persian forms");
  ok(ui.arrowLeft && !ui.arrowRight, "Home's entries arrow points left in Persian");
  ok(ui.currency === "تومان", "Persian forms display تومان instead of IRT");

  ok(errors.length === 0, "no page errors: " + JSON.stringify(errors));
  await ctx.close();
  await browser.close();
  console.log(fails ? fails + " FAILED" : "ALL PASSED");
  process.exitCode = fails ? 1 : 0;
})().catch(e => {
  console.error(e);
  process.exit(1);
});
