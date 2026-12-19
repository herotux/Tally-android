// Tasks, habits, WOOP plans and financial isolation.
const { chromium, appUrl, launchOptions } = require("./harness");
let fails = 0;
const ok = (c, m) => { console.log((c ? "PASS " : "FAIL ") + m); if (!c) fails++; };
(async () => {
  const browser = await chromium.launch(launchOptions);
  const ctx = await browser.newContext({ viewport: { width: 393, height: 852 }, locale: "en-US" });
  const page = await ctx.newPage(), errors = [];
  page.on("pageerror", e => errors.push(e.message));
  await page.addInitScript(() => { window.Android = { setReminders: json => { window.__reminders = JSON.parse(json); } }; });
  await page.goto(appUrl);
  await page.evaluate(() => {
    S.settings.cur = "USD";
    S.accounts = [{ id:"bank", name:"Main bank", type:"bank", currency:"USD", opening:5000, archived:false }];
    S.commitments = [{id:"due1",kind:"installment",direction:"pay",title:"Car installment",amount:250,currency:"USD",due:today(),status:"open"}];
    S.financialGoals = [{id:"goal1",name:"Emergency fund",target:10000,currency:"USD",status:"active",priority:1,createdAt:Date.now(),updatedAt:Date.now()}];
    S.txns = [];
    save(); V.screen = "planner"; render();
  });
  await page.waitForSelector('[data-act="planner-new"]');
  const navLayout = await page.evaluate(() => {
    const nav = document.querySelector("#nav .in");
    const items = [...nav.querySelectorAll("button")].map(x => x.getBoundingClientRect());
    return {
      columns: getComputedStyle(nav).gridTemplateColumns.split(" ").length,
      sameRow: items.every(x => Math.abs(x.top - items[0].top) < 1),
      count: items.length,
    };
  });
  ok(navLayout.count === 4 && navLayout.columns === 4 && navLayout.sameRow,
    "all four bottom-navigation items stay in one row");
  const navLabels = await page.locator("#nav .in button").allTextContents();
  ok(navLabels[3].trim() === "کارها", "bottom navigation labels the planner tab as کارها");
  ok(await page.locator(".appbar h1").textContent() === "کارها و یادآورها",
    "planner page heading explains tasks and reminders");
  const plannerLayout = await page.evaluate(() => ({
    summary: !!document.querySelector(".planner-summary"),
    tabs: document.querySelectorAll(".planner-tabs button").length,
    sections: document.querySelectorAll(".planner-section").length,
    emptyCards: document.querySelectorAll(".planner-empty-card").length,
    actions: document.querySelectorAll(".planner-actions .btn").length,
  }));
  ok(plannerLayout.summary && plannerLayout.tabs === 6 && plannerLayout.sections >= 3 &&
    plannerLayout.emptyCards > 0 && plannerLayout.actions === 2,
    "planner overview has a compact summary, five tabs, grouped sections and actionable empty states: " + JSON.stringify(plannerLayout));
  await page.click('[data-act="planner-tab"][data-v="calendar"]');
  const calendarReady = await page.evaluate(() => ({
    grid: !!document.querySelector(".planner-cal-grid"),
    days: document.querySelectorAll(".planner-cal-day").length,
    hasDue: !!document.querySelector('.planner-cal-day[data-v="' + today() + '"]'),
  }));
  ok(calendarReady.grid && calendarReady.days >= 28 && calendarReady.hasDue,
    "financial calendar renders the Jalali/Gregorian month grid and selects today: " + JSON.stringify(calendarReady));
  await page.click('[data-act="planner-calendar-day"][data-v="' + await page.evaluate(() => today()) + '"]');
  ok(await page.locator(".planner-calendar-head").isVisible(), "calendar day selection keeps the calendar visible");
  await page.evaluate(() => { V.screen = "commitments"; V.commitSection = ""; render(); });
  const financeLayout = await page.evaluate(() => ({
    overview: !!document.querySelector(".finance-overview"),
    period: !!document.querySelector(".finance-overview .plan-period-button"),
    kpis: document.querySelectorAll(".finance-kpi").length,
    shortcuts: document.querySelectorAll(".finance-shortcuts .plan-category").length,
    upcoming: !!document.querySelector(".finance-section"),
    navCount: document.querySelectorAll("#nav .in button").length,
  }));
  ok(financeLayout.overview && financeLayout.period && financeLayout.kpis === 4 &&
    financeLayout.shortcuts === 4 && financeLayout.upcoming && financeLayout.navCount === 4,
    "financial plan dashboard shows period-scoped KPIs, four management shortcuts and upcoming items: " + JSON.stringify(financeLayout));
  const reportStates = await page.evaluate(() => {
    const trend = reportTrendChart([{label:"Today",in:0,out:450}], "USD");
    const breakdown = reportDonut([["food",450]], 450);
    const tabs = document.querySelector(".planner-tabs");
    return {
      oneDay: trend.includes("report-single-day"),
      oneCategory: breakdown.includes("report-single-category") && !breakdown.includes("report-donut-wrap"),
      tabOverflow: tabs ? getComputedStyle(tabs).overflowX : "missing",
      tabWrap: tabs ? getComputedStyle(tabs).flexWrap : "missing",
    };
  });
  ok(reportStates.oneDay, "single-day reports use readable income/expense metrics instead of overlapping chart points");
  ok(reportStates.oneCategory, "single-category expense reports use a compact breakdown instead of an oversized donut");
  ok(reportStates.tabOverflow === "auto" && reportStates.tabWrap === "nowrap",
    "planner tabs remain a single horizontally scrollable RTL row: " + JSON.stringify(reportStates));
  await page.evaluate(() => { V.screen = "planner"; render(); });
  await page.click('[data-act="planner-new"]');
  const selectStyle = await page.evaluate(() => [...document.querySelectorAll(".planner-form select")].map(x => ({
    hidden: getComputedStyle(x).display === "none",
    trigger: !!document.querySelector('.native-select-trigger[data-v="' + x.id + '"]'),
  })));
  ok(selectStyle.length === 2 && selectStyle.every(x => x.hidden && x.trigger),
    "planner selectors are replaced by app-styled bottom-sheet triggers: " + JSON.stringify(selectStyle));
  await page.fill("#pl-title","Call the bank");
  await page.fill("#pl-note","Ask about the installment");
  await page.evaluate(() => { $("#pl-date").dataset.v = today(); });
  await page.check("#pl-remind");
  const linkIndex = await page.locator("#pl-link option").evaluateAll(options => options.findIndex(o => o.value === "due1"));
  await page.locator('.native-select-trigger[data-v="pl-link"]').click();
  ok(await page.locator("#sheet2 .native-option-list").isVisible(),
    "opening a selector shows the shared bottom sheet instead of the Android popup");
  await page.locator('#sheet2 [data-act="native-select-pick"][data-v="' + linkIndex + '"]').click();
  ok(await page.locator("#pl-link").inputValue() === "due1",
    "choosing a bottom-sheet option updates the original form field");
  await page.click('[data-act="planner-save"]');
  await page.waitForSelector(".planner-task");
  let state = await page.evaluate(() => ({tasks:S.tasks.length, reminder:S.tasks[0].remind, link:S.tasks[0].linkId, txns:S.txns.length, due:S.commitments[0].status}));
  ok(state.tasks===1 && state.reminder && state.link==="due1","task saves its reminder and link to a financial commitment");
  const scheduled = await page.evaluate(() => (window.__reminders.dues || []).some(x => x.task && x.id === "task-" + S.tasks[0].id));
  ok(scheduled,"task reminder is handed to the Android alarm scheduler");
  await page.click('[data-act="planner-toggle"]');
  state = await page.evaluate(() => ({status:S.tasks[0].status,txns:S.txns.length,due:S.commitments[0].status}));
  ok(state.status==="done" && state.txns===0 && state.due==="open","completing a task does not pay or settle the linked commitment");
  await page.click('[data-act="planner-tab"][data-v="events"]');
  await page.click('[data-act="planner-event-new"]');
  await page.fill("#pe-title","Visit the bank");
  await page.fill("#pe-note","Bring identification");
  await page.evaluate(() => { $("#pe-date").dataset.v = today(); });
  await page.check("#pe-remind");
  await page.selectOption("#pe-link","due1");
  await page.click('[data-act="planner-event-save"]');
  const eventState = await page.evaluate(() => ({n:S.events.length, reminder:S.events[0].remind, link:S.events[0].linkId,
    scheduled:(window.__reminders.dues||[]).some(x=>x.task&&x.id==="event-"+S.events[0].id)}));
  ok(eventState.n===1&&eventState.reminder&&eventState.link==="due1"&&eventState.scheduled,"standalone event stores a financial link and schedules its own reminder");
  await page.click('[data-act="planner-event-toggle"]');
  ok(await page.evaluate(() => S.events[0].status==="done" && S.commitments[0].status==="open"),"completing an event does not settle its linked commitment");
  await page.click('[data-act="planner-tab"][data-v="habits"]');
  await page.click('[data-act="habit-new"]');
  await page.fill("#ph-title","Walk for 20 minutes");
  await page.selectOption("#ph-target","5");
  await page.click('[data-act="habit-save"]');
  await page.waitForSelector(".planner-habit");
  await page.locator('[data-act="habit-check"]').last().click();
  const habit = await page.evaluate(() => S.habits[0].logs.includes(today()));
  ok(habit,"daily habit check-in is stored");
  await page.evaluate(() => { V.screen="commitments";V.commitSection="goals";render(); });
  await page.waitForSelector('[data-act="goal-woop"]');
  await page.click('[data-act="goal-woop"]');
  await page.fill("#wo-wish","Build an emergency fund");
  await page.fill("#wo-outcome","Feel financially secure");
  await page.fill("#wo-obstacle","Impulse spending");
  await page.fill("#wo-plan","If I want an impulse purchase, then I wait 24 hours");
  await page.click('[data-act="woop-save"]');
  const woop = await page.evaluate(() => S.financialGoals[0].ifThen);
  ok(woop.includes("24 hours"),"WOOP implementation intention is saved on the selected goal");
  const migrated = await page.evaluate(() => {
    const copy=JSON.parse(JSON.stringify(S)), restored=migrate(copy);
    return restored.tasks.length===1 && restored.events.length===1 && restored.habits.length===1 && restored.financialGoals[0].obstacle==="Impulse spending";
  });
  ok(migrated,"tasks, habit logs and WOOP data survive backup migration");
  ok(errors.length===0,"no browser errors: "+JSON.stringify(errors));
  await ctx.close(); await browser.close();
  console.log(fails ? fails+" FAILED" : "ALL PASSED"); process.exitCode=fails?1:0;
})().catch(e=>{console.error(e);process.exit(1);});
