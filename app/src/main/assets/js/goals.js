/*
 * goals.js — Private, virtual savings envelopes. Allocations are earmarks of existing money, never transactions or
 * transfers. The goal ledger is reversible through withUndo() and travels with the normal Tally backup.
 */
"use strict";

let GF = null;
const goalById = id => (S.financialGoals || []).find(g => g.id === id);
const goalMovesFor = id =>
  (S.goalMoves || [])
    .filter(m => m.goalId === id)
    .sort((a, b) => cmpDay(a.date, b.date) || a.ts - b.ts);
function goalSaved(id) {
  return rnd(goalMovesFor(id).reduce((n, m) => n + (m.direction === "add" ? m.amount : -m.amount), 0));
}
function goalTotalAllocated(cur) {
  return rnd((S.financialGoals || []).filter(g => g.currency === cur).reduce((n, g) => n + goalSaved(g.id), 0));
}
function goalCashBalance(cur) {
  const b = balances();
  return rnd(
    activeAccounts()
      .filter(a => a.currency === cur && a.type !== "card")
      .reduce((n, a) => n + (b[a.id] || 0), 0)
  );
}
function goalUnallocated(cur) {
  return rnd(Math.max(0, goalCashBalance(cur) - goalTotalAllocated(cur)));
}
function goalProgress(g) {
  const saved = goalSaved(g.id);
  return {
    saved,
    remaining: rnd(Math.max(0, g.target - saved)),
    pct: g.target > 0 ? Math.min(100, Math.max(0, (saved / g.target) * 100)) : 0,
  };
}
function goalMonthlyTarget(g) {
  const start = commitmentMonthRange(today())[0];
  const income = gotIn(g.currency, start, today());
  const byPercent = g.incomePercent == null ? 0 : income * g.incomePercent / 100;
  const fixed = g.monthlyFixed == null ? 0 : g.monthlyFixed;
  return { income, byPercent: rnd(byPercent), fixed, target: rnd(Math.max(byPercent, fixed)) };
}
function goalMonthMetrics(cur, start, end) {
  const spending = spendItems(cur).filter(x => x.date >= start && x.date <= end), income = gotIn(cur, start, end);
  return {
    income,
    spent: rnd(spending.reduce((n, x) => n + x.amount, 0)),
    entries: spending.length + (income > 0 ? 1 : 0),
  };
}
function goalMedian(values) {
  const a = values.slice().sort((x, y) => x - y);
  if (!a.length) return 0;
  const mid = Math.floor(a.length / 2);
  return rnd(a.length % 2 ? a[mid] : (a[mid - 1] + a[mid]) / 2);
}
function goalSixMonthSummary(cur) {
  const currentStart = commitmentMonthRange(today())[0], months = [];
  for (let i = 6; i >= 1; i--) {
    const [start, end] = commitmentMonthRange(commitmentShiftMonth(currentStart, -i));
    months.push({ ...goalMonthMetrics(cur, start, end), start, end });
  }
  const activeMonths = months.filter(m => m.entries > 0 || m.income > 0);
  const avg = key => activeMonths.length ? rnd(activeMonths.reduce((n, m) => n + m[key], 0) / activeMonths.length) : 0;
  return {
    count: activeMonths.length,
    averageIncome: avg("income"),
    averageSpend: avg("spent"),
    medianIncome: goalMedian(activeMonths.map(m => m.income)),
    medianSpend: goalMedian(activeMonths.map(m => m.spent)),
    confidence: activeMonths.length < 3 ? "low" : activeMonths.length < 6 ? "medium" : "high",
  };
}
function goalPlanSummary(cur) {
  const [start, end] = commitmentMonthRange(today()), current = goalMonthMetrics(cur, start, today());
  const loanDueItems = S.loans.filter(l => l.kind === "borrow").map(loanInfo)
    .filter(i => i.open && i.cur === cur && i.nextDue && i.nextDue <= end)
    .map(i => ({ due: i.nextDue, amount: i.dueAmt }));
  const planItems = (S.commitments || []).filter(x =>
    x.currency === cur && x.status === "open" && x.direction === "pay" && x.due <= end
  );
  /* If a Plan item exactly mirrors a loan's next due amount and date, count it once. */
  const matchedLoanDues = new Set();
  const planDue = rnd(planItems.filter(x => {
    const match = loanDueItems.findIndex((l, i) =>
      !matchedLoanDues.has(i) && l.due === x.due && l.amount === x.amount
    );
    if (match < 0) return true;
    matchedLoanDues.add(match);
    return false;
  }).reduce((n, x) => n + x.amount, 0));
  const loanDue = rnd(loanDueItems.reduce((n, x) => n + x.amount, 0));
  const due = rnd(planDue + loanDue);
  const target = rnd((S.financialGoals || []).filter(g => g.currency === cur && g.status === "active")
    .reduce((n, g) => n + goalMonthlyTarget(g).target, 0));
  const buffer = rnd(current.income * 0.1);
  const available = rnd(Math.max(0, current.income - current.spent - due - buffer));
  return { ...current, due, target, buffer, available, shortfall: rnd(Math.max(0, target - available)) };
}
function goalCoachOverview(cur) {
  const history = goalSixMonthSummary(cur), plan = goalPlanSummary(cur);
  const confidence = T(
    history.confidence === "low"
      ? "goals.confidenceLow"
      : history.confidence === "medium"
        ? "goals.confidenceMedium"
        : "goals.confidenceHigh"
  );
  const h = '<section class="goal-coach-card"><div class="goal-coach-head"><div><div class="sec">' +
    TH("goals.sixMonthSummary") + '</div><div class="muted small">' +
    TH("goals.historyCoverage", { count: history.count }) +
    ' · ' +
    esc(confidence) +
    '</div></div><span class="goal-currency">' +
    esc(formCurrencyLabel(cur)) + '</span></div>' +
    (history.count ? '<div class="goal-coach-stats"><div><small>' + TH("goals.averageIncome") + '</small><b>' +
      esc(money(history.averageIncome, cur)) + '</b></div><div><small>' + TH("goals.averageSpend") + '</small><b>' +
      esc(money(history.averageSpend, cur)) + '</b></div></div>' :
      '<div class="muted small">' + TH("goals.noHistoryData") + '</div>') +
    '<div class="goal-current-title">' + TH("goals.currentMonth") + '</div>' +
    '<div class="goal-plan-grid"><div><small>' + TH("goals.received") + '</small><b>' + esc(money(plan.income, cur)) +
      '</b></div><div><small>' + TH("goals.spent") + '</small><b>' + esc(money(plan.spent, cur)) +
      '</b></div><div><small>' + TH("goals.dueCommitments") + '</small><b>' + esc(money(plan.due, cur)) +
      '</b></div><div><small>' + TH("goals.goalPlan") + '</small><b>' + esc(money(plan.target, cur)) +
      '</b></div><div><small>' + TH("goals.safeBuffer") + '</small><b>' + esc(money(plan.buffer, cur)) +
      '</b></div><div><small>' + TH("goals.availableForGoals") + '</small><b>' + esc(money(plan.available, cur)) +
      '</b></div></div>' +
    (plan.shortfall > 0
      ? '<div class="goal-plan-warning">' + TH("goals.planShortfall", { amount: money(plan.shortfall, cur) }) +
      '</div>' : '<div class="goal-plan-ok">' + TH("goals.planFeasible") + '</div>') +
    '<div class="goal-coach-foot">' + TH("goals.planCaveat") + '</div></section>';
  return h;
}
function goalCurrencyList() {
  const all = [
    ...new Set([
      S.settings.cur,
      ...S.accounts.filter(a => !a.archived).map(a => a.currency),
      ...(S.financialGoals || []).map(g => g.currency),
    ].filter(Boolean)),
  ];
  return all.sort(mainFirst);
}
function goalCard(g) {
  const p = goalProgress(g), monthly = goalMonthlyTarget(g), paused = g.status === "paused";
  const date = g.targetDate ? dayLabel(g.targetDate) : "";
  if (paused || g.status === "completed") monthly.target = 0;
  return (
    '<button class="goal-card' +
    (paused ? " is-paused" : "") +
    '" data-act="goal-open" data-v="' +
    esc(g.id) +
    '">' +
    '<span class="goal-card-top">' + emblem({ i: "savings", c: "#8b5cf6" }, "sm") + '<span class="goal-name">' + esc(g.name) + '</span><span class="goal-state">' +
    TH(paused ? "goals.paused" : g.status === "completed" ? "goals.completed" : "goals.active") + '</span></span>' +
    '<span class="goal-figures"><b>' + esc(money(p.saved, g.currency)) + '</b><span>' +
    TH("goals.ofTarget", { amount: money(g.target, g.currency) }) + '</span></span>' +
    '<span class="goal-progress" role="progressbar" aria-valuemin="0" aria-valuemax="100" aria-valuenow="' +
    Math.round(p.pct) +
    '"><i style="width:' + p.pct.toFixed(2) + '%"></i></span>' +
    '<span class="goal-card-bottom"><b>' + esc(percent(Math.round(p.pct))) + '</b><span>' +
    TH("goals.left", { amount: money(p.remaining, g.currency) }) + '</span></span>' +
    '<span class="goal-card-meta">' +
    esc(
      [date, monthly.target > 0 ? T("goals.monthly", { amount: money(monthly.target, g.currency) }) : ""]
        .filter(Boolean)
        .join(" · ")
    ) +
    '</span>' +
    "</button>"
  );
}
function goalsView() {
  const goals = (S.financialGoals || []).slice().sort((a, b) =>
    (a.status === "active" ? 0 : a.status === "paused" ? 1 : 2) -
      (b.status === "active" ? 0 : b.status === "paused" ? 1 : 2) ||
    a.priority - b.priority || a.createdAt - b.createdAt
  );
  const totals = goalCurrencyList().map(cur => {
    const allocated = goalTotalAllocated(cur), cash = goalCashBalance(cur);
    return '<div class="goal-fund-row"><span>' + esc(formCurrencyLabel(cur)) + '</span><b>' +
      esc(money(allocated, cur)) + '</b><span class="muted small">' +
      TH("goals.unallocated", { amount: money(Math.max(0, cash - allocated), cur) }) + '</span>' +
      (allocated > cash
        ? '<span class="goal-warning">' +
          TH("goals.overallocated", { amount: money(allocated - cash, cur) }) +
          '</span>'
        : "") +
      '</div>';
  }).join("");
  return '<section class="goals-page"><div class="goal-section-head"><div><div class="sec">' + TH("goals.title") +
    '</div><div class="muted small">' +
    TH("goals.subtitle") +
    '</div></div><button class="btn tonal" data-act="goal-new">' +
    ic("add") + TH("goals.new") + '</button></div>' +
    (goals.length ? '<div class="goal-grid">' + goals.map(goalCard).join("") + '</div>' :
      '<div class="goal-empty">' + ic("wallet") + '<b>' + TH("goals.empty") + '</b><span class="muted small">' +
      TH("goals.emptyHint") + '</span></div>') +
    (goals.some(g => g.status !== "completed") ? '<div class="planner-goal-links"><div class="sec">برنامهٔ اقدام برای هدف‌ها</div>' + goals.filter(g => g.status !== "completed").map(g => '<div class="planner-goal-row"><span>' + esc(g.name) + '</span><button class="btn tonal small-btn" data-act="goal-woop" data-v="' + esc(g.id) + '">برنامهٔ رسیدن</button></div>').join("") + '</div>' : "") +
    (totals
      ? '<div class="goal-fund-summary"><div class="muted small">' +
        TH("goals.fundTitle") +
        '</div>' +
        totals +
        '</div>'
      : "") +
    goalCurrencyList().map(goalCoachOverview).join("") +
    '<p class="goal-virtual-note">' + TH("goals.virtualNote") + '</p></section>';
}
function goalForm(id) {
  const old = id ? goalById(id) : null;
  if (id && !old) return;
  const cur = old ? old.currency : S.settings.cur || goalCurrencyList()[0] || "",
    currencyLocked = !!(old && goalMovesFor(old.id).length);
  GF = { id, targetDate: old && old.targetDate || "" };
  const goalCurrencies = goalCurrencyList();
  const opts = goalCurrencies.map(c => '<option value="' + esc(c) + '"' + (c === cur ? " selected" : "") + ">" +
    esc(formCurrencyLabel(c)) + "</option>").join("");
  const h = '<div class="goal-form">' +
    '<label class="field"><span>' + TH("goals.name") + '</span><input id="goal-name" maxlength="60" value="' +
    esc(old ? old.name : "") + '" placeholder="' + esc(T("goals.nameHint")) + '"></label>' +
    '<label class="field"><span>' +
    TH("goals.targetAmount") +
    '</span><input id="goal-target" inputmode="decimal" placeholder="' +
    esc(T("common.amount")) + '" value="' + esc(old ? String(old.target) : "") + '"></label>' +
    '<label class="field"><span>' +
    TH("common.currency") +
    '</span><select id="goal-currency"' +
    (currencyLocked ? " disabled" : "") +
    '>' +
    opts +
    '</select></label>' +
    (currencyLocked ? '<p class="goal-form-caption">' + TH("goals.currencyLocked") + '</p>' : "") +
    '<div class="goal-form-caption">' + TH("goals.monthlyRule") + '</div>' +
    '<div class="goal-form-grid"><label class="field"><span>' + TH("goals.fixedMonthly") +
    '</span><input id="goal-fixed" inputmode="decimal" placeholder="' + esc(T("goals.optional")) + '" value="' +
    esc(old && old.monthlyFixed != null ? String(old.monthlyFixed) : "") + '"></label>' +
    '<label class="field"><span>' + TH("goals.percentIncome") +
    '</span><input id="goal-percent" inputmode="decimal" placeholder="' +
    esc(T("goals.optionalPercent")) +
    '" value="' +
    esc(old && old.incomePercent != null ? String(old.incomePercent) : "") + '"></label></div>' +
    '<div class="field"><span>' + TH("goals.targetDate") + '</span>' +
    dateField("goal-date", GF.targetDate, { opt: true, none: T("goals.noDate") }) + '</div>' +
    '<div class="goal-form-caption">' + TH("goals.targetHelp") + '</div>' +
    '<button class="btn primary goal-submit" data-act="goal-save">' +
    TH(old ? "common.saveChanges" : "goals.create") +
    '</button></div>';
  openSheet(T(old ? "goals.edit" : "goals.new"), h);
}
function goalSave() {
  if (!GF) return;
  const name = $("#goal-name").value.trim(), target = evalAmt($("#goal-target").value),
    fixedText = $("#goal-fixed").value.trim(), pctText = $("#goal-percent").value.trim(),
    fixed = fixedText ? evalAmt(fixedText) : null, pct = pctText ? evalAmt(pctText) : null,
    currency = $("#goal-currency").value, targetDate = $("#goal-date").dataset.v || "";
  if (!name) return snack(T("goals.needName"));
  if (!(target > 0)) return snack(T("goals.needTarget"));
  if (fixedText && !(fixed > 0)) return snack(T("goals.needFixed"));
  if (pctText && (!(pct > 0) || pct > 100)) return snack(T("goals.needPercent"));
  if (fixed == null && pct == null) return snack(T("goals.needMonthly"));
  if (!currency || !goalCurrencyList().includes(currency)) return snack(T("common.currency"));
  const id = GF.id, old = id && goalById(id), now = Date.now();
  if (old && goalMovesFor(old.id).length && currency !== old.currency) return snack(T("goals.currencyLocked"));
  const item = { ...(old || {}), id: old ? old.id : newId(), name: name.slice(0, 60), target: rnd(target), currency,
    ...(fixed == null ? {} : { monthlyFixed: rnd(fixed) }), ...(fixed == null ? { monthlyFixed: null } : {}),
    ...(pct == null ? {} : { incomePercent: rnd(pct) }), ...(pct == null ? { incomePercent: null } : {}),
    ...(targetDate ? { targetDate } : {}), status: old ? old.status : "active",
    priority: old ? old.priority : 3, createdAt: old ? old.createdAt : now, updatedAt: now };
  if (!targetDate) delete item.targetDate;
  closeSheet();
  withUndo(T("goals.saved"), () => {
    if (old) S.financialGoals[S.financialGoals.findIndex(g => g.id === id)] = item;
    else S.financialGoals.push(item);
  });
  GF = null;
}
function goalMoveForm(id, direction) {
  const g = goalById(id);
  if (!g || (g.status === "completed" && direction === "add")) return;
  GF = { id, direction };
  const p = goalProgress(g), max = direction === "add" ? goalUnallocated(g.currency) : p.saved;
  if (max <= 0)
    return snack(
      direction === "add"
        ? T("goals.notEnoughFree", { amount: money(0, g.currency) })
        : T("goals.notEnoughSaved", { amount: money(0, g.currency) })
    );
  const h = '<div class="goal-form"><div class="goal-move-context">' + esc(g.name) + '<b>' +
    esc(money(max, g.currency)) + '</b></div><label class="field"><span>' +
    TH(direction === "add" ? "goals.addAmount" : "goals.releaseAmount") +
    '</span><input id="goal-move-amount" inputmode="decimal" placeholder="' +
    esc(T("common.amount")) + '"></label><label class="field"><span>' + TH("common.note") +
    '</span><input id="goal-move-note" maxlength="120" placeholder="' + esc(T("goals.noteHint")) + '"></label>' +
    '<p class="goal-form-caption">' +
    TH("goals.virtualNote") +
    '</p><button class="btn primary goal-submit" data-act="goal-move-save">' +
    TH("common.save") + '</button></div>';
  openSheet(T(direction === "add" ? "goals.add" : "goals.release"), h);
}
function goalMoveSave() {
  if (!GF) return;
  const g = goalById(GF.id), direction = GF.direction, amount = evalAmt($("#goal-move-amount").value),
    note = $("#goal-move-note").value.trim();
  if (!g) return;
  if (!(amount > 0)) return snack(T("goals.needMove"));
  if (direction === "add" && amount > goalUnallocated(g.currency))
    return snack(T("goals.notEnoughFree", { amount: money(goalUnallocated(g.currency), g.currency) }));
  if (direction === "release" && amount > goalProgress(g).saved)
    return snack(T("goals.notEnoughSaved", { amount: money(goalProgress(g).saved, g.currency) }));
  const move = {
    id: newId(),
    goalId: g.id,
    direction,
    amount: rnd(amount),
    date: today(),
    ts: Date.now(),
    note: note.slice(0, 120),
  };
  closeSheet();
  withUndo(T(direction === "add" ? "goals.added" : "goals.released"), () => S.goalMoves.push(move));
  GF = null;
}
function goalOpen(id) {
  const g = goalById(id);
  if (!g) return;
  const p = goalProgress(g),
    monthly = g.status === "active" ? goalMonthlyTarget(g) : { target: 0 },
    history = goalMovesFor(id).slice().reverse().slice(0, 8);
  const historyHtml = history.length ? '<div class="list goal-history">' + history.map(m =>
    '<div class="goal-history-row"><span>' +
    esc(dayLabel(m.date)) +
    '<small>' +
    esc(m.note || T(m.direction === "add" ? "goals.add" : "goals.release")) +
    '</small></span><b class="' + (m.direction === "add" ? "received" : "spent") + '">' +
    (m.direction === "add" ? "+" : "−") + esc(money(m.amount, g.currency)) + '</b></div>').join("") + '</div>' :
    '<div class="muted small goal-history-empty">' + TH("goals.noHistory") + '</div>';
  const h = '<div class="goal-detail"><div class="goal-detail-amount"><b>' + esc(money(p.saved, g.currency)) +
    '</b><span>' + TH("goals.ofTarget", { amount: money(g.target, g.currency) }) + '</span></div>' +
    '<div class="goal-progress"><i style="width:' + p.pct.toFixed(2) + '%"></i></div><div class="goal-detail-meta">' +
    '<span>' + TH("goals.progress", { pct: percent(Math.round(p.pct)) }) + '</span><span>' +
    TH("goals.left", { amount: money(p.remaining, g.currency) }) + '</span></div>' +
    (monthly.target > 0 ? '<div class="goal-monthly-box"><span>' + TH("goals.monthlyTarget") + '</span><b>' +
      esc(money(monthly.target, g.currency)) + '</b><small>' +
      esc(
        T("goals.monthlyCalculation", {
          fixed: money(monthly.fixed, g.currency),
          pct: money(monthly.byPercent, g.currency),
        })
      ) +
      '</small></div>' : "") +
    (g.targetDate
      ? '<div class="muted small">' + TH("goals.targetDateValue", { date: dayLabel(g.targetDate) }) + '</div>'
      : "") +
    '<div class="goal-detail-actions">' +
    (g.status !== "completed" && goalUnallocated(g.currency) > 0
      ? '<button class="btn tonal" data-act="goal-add" data-v="' + esc(g.id) + '">' + TH("goals.add") + '</button>'
      : "") +
    (p.saved > 0
      ? '<button class="btn tonal" data-act="goal-release" data-v="' +
        esc(g.id) +
        '">' +
        TH("goals.release") +
        '</button>'
      : "") +
    '</div><div class="sec">' +
    TH("goals.history") +
    '</div>' +
    historyHtml +
    '<div class="goal-management"><button class="btn text" data-act="goal-edit" data-v="' + esc(g.id) + '">' +
    TH("common.edit") +
    '</button>' +
    (g.status !== "completed"
      ? '<button class="btn text" data-act="goal-toggle" data-v="' +
        esc(g.id) +
        '">' +
        TH(g.status === "paused" ? "goals.resume" : "goals.pause") +
        '</button>'
      : "") +
    (g.status !== "completed"
      ? '<button class="btn text" data-act="goal-complete" data-v="' +
        esc(g.id) +
        '">' +
        TH("goals.complete") +
        '</button>'
      : "") +
    '<button class="btn text danger" data-act="goal-delete" data-v="' +
    esc(g.id) +
    '">' +
    TH("common.delete") +
    '</button></div></div>';
  openSheet(g.name, h);
}
function goalStatus(id, status) {
  const g = goalById(id);
  if (!g || !["active", "paused", "completed"].includes(status)) return;
  closeSheet();
  withUndo(T("goals.statusSaved"), () => { g.status = status; g.updatedAt = Date.now(); });
}
function goalDelete(id) {
  const g = goalById(id);
  if (!g) return;
  if (goalProgress(g).saved > 0) return snack(T("goals.releaseBeforeDelete"));
  askDialog(T("goals.deleteTitle"), T("goals.deleteBody", { name: g.name }), T("common.delete"), () => {
    closeSheet();
    withUndo(T("common.deleted"), () => {
      S.financialGoals = S.financialGoals.filter(x => x.id !== id);
      S.goalMoves = S.goalMoves.filter(x => x.goalId !== id);
    });
  }, { cancel: T("common.cancel"), danger: true });
}
