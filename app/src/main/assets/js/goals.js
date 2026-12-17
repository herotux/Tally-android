/*
 * goals.js — Private, virtual savings envelopes. Allocations are earmarks of existing money, never transactions or
 * transfers. The goal ledger is reversible through withUndo() and travels with the normal Tally backup.
 */
"use strict";

let GF = null;
const goalById = id => (S.financialGoals || []).find(g => g.id === id);
const goalMovesFor = id => (S.goalMoves || []).filter(m => m.goalId === id).sort((a, b) => cmpDay(a.date, b.date) || a.ts - b.ts);
function goalSaved(id) {
  return rnd(goalMovesFor(id).reduce((n, m) => n + (m.direction === "add" ? m.amount : -m.amount), 0));
}
function goalTotalAllocated(cur) {
  return rnd((S.financialGoals || []).filter(g => g.currency === cur).reduce((n, g) => n + goalSaved(g.id), 0));
}
function goalCashBalance(cur) {
  const b = balances();
  return rnd(activeAccounts().filter(a => a.currency === cur && a.type !== "card").reduce((n, a) => n + (b[a.id] || 0), 0));
}
function goalUnallocated(cur) {
  return rnd(Math.max(0, goalCashBalance(cur) - goalTotalAllocated(cur)));
}
function goalProgress(g) {
  const saved = goalSaved(g.id);
  return { saved, remaining: rnd(Math.max(0, g.target - saved)), pct: g.target > 0 ? Math.min(100, Math.max(0, (saved / g.target) * 100)) : 0 };
}
function goalMonthlyTarget(g) {
  const [start, end] = commitmentMonthRange(today());
  const income = gotIn(g.currency, start, today());
  const byPercent = g.incomePercent == null ? 0 : income * g.incomePercent / 100;
  const fixed = g.monthlyFixed == null ? 0 : g.monthlyFixed;
  return { income, byPercent: rnd(byPercent), fixed, target: rnd(Math.max(byPercent, fixed)) };
}
function goalCurrencyList() {
  const all = [...new Set([S.settings.cur, ...S.accounts.filter(a => !a.archived).map(a => a.currency)].filter(Boolean))];
  return all.sort(mainFirst);
}
function goalCard(g) {
  const p = goalProgress(g), monthly = goalMonthlyTarget(g), paused = g.status === "paused";
  const date = g.targetDate ? dayLabel(g.targetDate) : "";
  return '<button class="goal-card' + (paused ? " is-paused" : "") + '" data-act="goal-open" data-v="' + esc(g.id) + '">' +
    '<span class="goal-card-top"><span class="goal-name">' + esc(g.name) + '</span><span class="goal-state">' +
    TH(paused ? "goals.paused" : g.status === "completed" ? "goals.completed" : "goals.active") + '</span></span>' +
    '<span class="goal-figures"><b>' + esc(money(p.saved, g.currency)) + '</b><span>' +
    TH("goals.ofTarget", { amount: money(g.target, g.currency) }) + '</span></span>' +
    '<span class="goal-progress" role="progressbar" aria-valuemin="0" aria-valuemax="100" aria-valuenow="' + Math.round(p.pct) +
    '"><i style="width:' + p.pct.toFixed(2) + '%"></i></span>' +
    '<span class="goal-card-bottom"><b>' + esc(percent(Math.round(p.pct))) + '</b><span>' +
    TH("goals.left", { amount: money(p.remaining, g.currency) }) + '</span></span>' +
    '<span class="goal-card-meta">' + esc([date, monthly.target > 0 ? T("goals.monthly", { amount: money(monthly.target, g.currency) }) : ""].filter(Boolean).join(" · ")) + '</span>' +
    "</button>";
}
function goalsView() {
  const goals = (S.financialGoals || []).slice().sort((a, b) =>
    (a.status === "active" ? 0 : a.status === "paused" ? 1 : 2) - (b.status === "active" ? 0 : b.status === "paused" ? 1 : 2) ||
    a.priority - b.priority || a.createdAt - b.createdAt
  );
  const totals = goalCurrencyList().map(cur => {
    const allocated = goalTotalAllocated(cur), cash = goalCashBalance(cur);
    return '<div class="goal-fund-row"><span>' + esc(formCurrencyLabel(cur)) + '</span><b>' +
      esc(money(allocated, cur)) + '</b><span class="muted small">' +
      TH("goals.unallocated", { amount: money(Math.max(0, cash - allocated), cur) }) + '</span>' +
      (allocated > cash ? '<span class="goal-warning">' + TH("goals.overallocated", { amount: money(allocated - cash, cur) }) + '</span>' : "") +
      '</div>';
  }).join("");
  return '<section class="goals-panel"><div class="goal-section-head"><div><div class="sec">' + TH("goals.title") +
    '</div><div class="muted small">' + TH("goals.subtitle") + '</div></div><button class="btn tonal" data-act="goal-new">' +
    ic("add") + TH("goals.new") + '</button></div>' +
    (goals.length ? '<div class="goal-grid">' + goals.map(goalCard).join("") + '</div>' :
      '<div class="goal-empty">' + ic("wallet") + '<b>' + TH("goals.empty") + '</b><span class="muted small">' +
      TH("goals.emptyHint") + '</span></div>') +
    (totals ? '<div class="goal-fund-summary"><div class="muted small">' + TH("goals.fundTitle") + '</div>' + totals + '</div>' : "") +
    '<p class="goal-virtual-note">' + TH("goals.virtualNote") + '</p></section>';
}
function goalForm(id) {
  const old = id ? goalById(id) : null;
  if (id && !old) return;
  const cur = old ? old.currency : S.settings.cur || goalCurrencyList()[0] || "";
  GF = { id, targetDate: old && old.targetDate || "" };
  const currencies = goalCurrencyList();
  const opts = currencies.map(c => '<option value="' + esc(c) + '"' + (c === cur ? " selected" : "") + ">" +
    esc(formCurrencyLabel(c)) + "</option>").join("");
  const h = '<div class="form">' +
    '<label class="field"><span>' + TH("goals.name") + '</span><input id="goal-name" maxlength="60" value="' +
    esc(old ? old.name : "") + '" placeholder="' + esc(T("goals.nameHint")) + '"></label>' +
    '<label class="field"><span>' + TH("goals.targetAmount") + '</span><input id="goal-target" inputmode="decimal" placeholder="' +
    esc(T("common.amount")) + '" value="' + esc(old ? String(old.target) : "") + '"></label>' +
    '<label class="field"><span>' + TH("common.currency") + '</span><select id="goal-currency">' + opts + '</select></label>' +
    '<div class="goal-form-caption">' + TH("goals.monthlyRule") + '</div>' +
    '<div class="goal-form-grid"><label class="field"><span>' + TH("goals.fixedMonthly") +
    '</span><input id="goal-fixed" inputmode="decimal" placeholder="' + esc(T("goals.optional")) + '" value="' +
    esc(old && old.monthlyFixed != null ? String(old.monthlyFixed) : "") + '"></label>' +
    '<label class="field"><span>' + TH("goals.percentIncome") +
    '</span><input id="goal-percent" inputmode="decimal" placeholder="' + esc(T("goals.optionalPercent")) + '" value="' +
    esc(old && old.incomePercent != null ? String(old.incomePercent) : "") + '"></label></div>' +
    '<div class="field"><span>' + TH("goals.targetDate") + '</span>' +
    dateField("goal-date", GF.targetDate, { opt: true, none: T("goals.noDate") }) + '</div>' +
    '<div class="goal-form-caption">' + TH("goals.targetHelp") + '</div>' +
    '<button class="btn primary block" data-act="goal-save">' + TH(old ? "common.saveChanges" : "goals.create") + '</button></div>';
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
  const item = { ...(old || {}), id: old ? old.id : newId(), name: name.slice(0, 60), target: rnd(target), currency,
    ...(fixed == null ? {} : { monthlyFixed: rnd(fixed) }), ...(fixed == null ? { monthlyFixed: null } : {}),
    ...(pct == null ? {} : { incomePercent: rnd(pct) }), ...(pct == null ? { incomePercent: null } : {}),
    ...(targetDate ? { targetDate } : {}), status: old ? old.status : "active",
    priority: old ? old.priority : 3, createdAt: old ? old.createdAt : now, updatedAt: now };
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
  const h = '<div class="form"><div class="goal-move-context">' + esc(g.name) + '<b>' +
    esc(money(max, g.currency)) + '</b></div><label class="field"><span>' +
    TH(direction === "add" ? "goals.addAmount" : "goals.releaseAmount") + '</span><input id="goal-move-amount" inputmode="decimal" placeholder="' +
    esc(T("common.amount")) + '"></label><label class="field"><span>' + TH("common.note") +
    '</span><input id="goal-move-note" maxlength="120" placeholder="' + esc(T("goals.noteHint")) + '"></label>' +
    '<p class="goal-form-caption">' + TH("goals.virtualNote") + '</p><button class="btn primary block" data-act="goal-move-save">' +
    TH("common.save") + '</button></div>';
  openSheet(T(direction === "add" ? "goals.add" : "goals.release"), h);
}
function goalMoveSave() {
  if (!GF) return;
  const g = goalById(GF.id), direction = GF.direction, amount = evalAmt($("#goal-move-amount").value),
    note = $("#goal-move-note").value.trim();
  if (!g) return;
  if (!(amount > 0)) return snack(T("goals.needMove"));
  if (direction === "add" && amount > goalUnallocated(g.currency)) return snack(T("goals.notEnoughFree", { amount: money(goalUnallocated(g.currency), g.currency) }));
  if (direction === "release" && amount > goalProgress(g).saved) return snack(T("goals.notEnoughSaved", { amount: money(goalProgress(g).saved, g.currency) }));
  const move = { id: newId(), goalId: g.id, direction, amount: rnd(amount), date: today(), ts: Date.now(), note: note.slice(0, 120) };
  closeSheet();
  withUndo(T(direction === "add" ? "goals.added" : "goals.released"), () => S.goalMoves.push(move));
  GF = null;
}
function goalOpen(id) {
  const g = goalById(id);
  if (!g) return;
  const p = goalProgress(g), monthly = goalMonthlyTarget(g), history = goalMovesFor(id).slice().reverse().slice(0, 8);
  const historyHtml = history.length ? '<div class="list goal-history">' + history.map(m =>
    '<div class="goal-history-row"><span>' + esc(dayLabel(m.date)) + '<small>' + esc(m.note || T(m.direction === "add" ? "goals.add" : "goals.release")) +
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
      esc(T("goals.monthlyCalculation", { fixed: money(monthly.fixed, g.currency), pct: money(monthly.byPercent, g.currency) })) +
      '</small></div>' : "") +
    (g.targetDate ? '<div class="muted small">' + TH("goals.targetDateValue", { date: dayLabel(g.targetDate) }) + '</div>' : "") +
    '<div class="goal-detail-actions">' + (g.status !== "completed" ? '<button class="btn tonal" data-act="goal-add" data-v="' + esc(g.id) + '">' + TH("goals.add") + '</button>' : "") + '<button class="btn tonal" data-act="goal-release" data-v="' + esc(g.id) + '">' + TH("goals.release") + '</button></div><div class="sec">' + TH("goals.history") + '</div>' + historyHtml +
    '<div class="goal-management"><button class="btn text" data-act="goal-edit" data-v="' + esc(g.id) + '">' +
    TH("common.edit") + '</button>' + (g.status !== "completed" ? '<button class="btn text" data-act="goal-toggle" data-v="' + esc(g.id) + '">' + TH(g.status === "paused" ? "goals.resume" : "goals.pause") + '</button>' : "") +
    (g.status !== "completed" ? '<button class="btn text" data-act="goal-complete" data-v="' + esc(g.id) + '">' + TH("goals.complete") + '</button>' : "") +
    '<button class="btn text danger" data-act="goal-delete" data-v="' + esc(g.id) + '">' + TH("common.delete") + '</button></div></div>';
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
  }, { cancel: T("common.cancel") });
}
