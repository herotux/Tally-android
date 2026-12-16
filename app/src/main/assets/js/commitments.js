/*
 * commitments.js — Monthly planning for installments and checks. Commitments stay separate from the ledger until
 * the user confirms an actual payment or collection.
 */
"use strict";

const commitment = id => (S.commitments || []).find(x => x.id === id);
const commitmentMonthKey = d => (jalaliCalendar() ? jalaliMonthOf(d) : d.slice(0, 7));
function commitmentShiftMonth(date, n) {
  if (jalaliCalendar()) {
    const [y, m] = shiftMonth(jalaliMonthOf(date), n).split("-").map(Number);
    return jalaliMonthStart(y, m);
  }
  const d = parseISO(date),
    day = d.getDate();
  d.setDate(1);
  d.setMonth(d.getMonth() + n);
  const m = iso(d).slice(0, 7);
  d.setDate(Math.min(day, monthDays(m)));
  return iso(d);
}
function commitmentMonthRange(date) {
  if (jalaliCalendar()) {
    const [y, m] = jalaliMonthOf(date).split("-").map(Number);
    const start = jalaliMonthStart(y, m);
    return [start, addDays(start, jalaliMonthDays(y, m) - 1)];
  }
  const m = date.slice(0, 7);
  return [m + "-01", monthEnd(m)];
}
function commitmentMonthTitle(date) {
  const m = commitmentMonthKey(date);
  return jalaliCalendar() ? jalaliMonthLabel(...m.split("-").map(Number)) : monthLabel(m, true);
}
function commitmentNextDue(date, n) {
  if (jalaliCalendar()) {
    const [y, m] = shiftMonth(jalaliMonthOf(date), n).split("-").map(Number);
    const first = jalaliMonthStart(y, m);
    return addDays(
      first,
      Math.min(
        daysBetween(jalaliMonthStart(...jalaliMonthOf(date).split("-").map(Number)), date),
        jalaliMonthDays(y, m) - 1
      )
    );
  }
  const d = parseISO(date),
    day = d.getDate();
  d.setDate(1);
  d.setMonth(d.getMonth() + n);
  const m = iso(d).slice(0, 7);
  d.setDate(Math.min(day, monthDays(m)));
  return iso(d);
}
function commitmentStatusText(x) {
  if (x.status === "done") return T("commitments.done");
  if (x.status === "returned") return T("commitments.returned");
  if (x.status === "cancelled") return T("commitments.cancelled");
  if (x.due < today()) return T("commitments.overdue");
  return x.kind === "check" && x.direction === "receive" ? T("commitments.held") : T("commitments.pending");
}
function commitmentTypeText(x) {
  if (x.kind === "check") return x.direction === "pay" ? T("commitments.issuedCheck") : T("commitments.receivedCheck");
  return x.direction === "pay" ? T("commitments.payInstallment") : T("commitments.receiveInstallment");
}
function commitmentSums(items, direction) {
  const sums = {};
  items
    .filter(x => x.direction === direction && x.status === "open")
    .forEach(x => {
      sums[x.currency] = rnd((sums[x.currency] || 0) + x.amount);
    });
  return Object.entries(sums).sort((a, b) =>
    a[0] === S.settings.cur ? -1 : b[0] === S.settings.cur ? 1 : a[0].localeCompare(b[0])
  );
}
function commitmentLoanSumHtml(kind) {
  const sums = {};
  S.loans
    .filter(l => l.kind === kind)
    .forEach(l => {
      const i = loanInfo(l);
      if (i.open) sums[i.cur] = rnd((sums[i.cur] || 0) + i.left);
    });
  const rows = Object.entries(sums).sort((a, b) =>
    a[0] === S.settings.cur ? -1 : b[0] === S.settings.cur ? 1 : a[0].localeCompare(b[0])
  );
  return rows.length
    ? rows.map(([c, n]) => '<div class="big" style="font-size:1.05rem">' + figHTML(money(n, c)) + "</div>").join("")
    : '<div class="muted small">' + TH("commitments.none") + "</div>";
}
function commitmentSumHtml(items, direction) {
  const rows = commitmentSums(items, direction);
  return rows.length
    ? rows.map(([c, n]) => '<div class="big" style="font-size:1.15rem">' + figHTML(money(n, c)) + "</div>").join("")
    : '<div class="muted small">' + TH("commitments.none") + "</div>";
}
function commitmentRow(x) {
  const part = x.part && x.parts ? T("commitments.part", { part: x.part, parts: x.parts }) : "";
  const meta = [commitmentTypeText(x), x.person, part, dayLabel(x.due)].filter(Boolean).join(" · ");
  const status = commitmentStatusText(x);
  return (
    '<button class="tx stk" data-act="commitment-open" data-v="' +
    esc(x.id) +
    '">' +
    '<span class="em">' +
    (x.kind === "check" ? "▤" : "◷") +
    "</span>" +
    '<span class="mid"><div class="d" dir="auto">' +
    esc(x.title) +
    '</div><div class="s">' +
    esc(meta) +
    "</div>" +
    '<div class="s muted">' +
    esc(status) +
    (x.checkNo ? " · " + esc(T("commitments.checkNoShort", { no: x.checkNo })) : "") +
    "</div></span>" +
    '<span class="a">' +
    figHTML(money(x.amount, x.currency)) +
    "</span></button>"
  );
}
function commitmentsView() {
  const period = V.commitPeriod || { period: "month", anchor: today() };
  const [start, end] = period.period === "range" ? [period.rs, period.re] : commitmentMonthRange(period.anchor || today());
  const monthItems = (S.commitments || []).filter(x => x.due >= start && x.due <= end);
  const openItems = monthItems.filter(x => x.status === "open");
  const overdue = (S.commitments || []).filter(x => x.status === "open" && x.due < today() && x.due < start).sort((x, y) => cmpDay(x.due, y.due));
  const returned = monthItems.filter(x => x.status === "returned").sort((x, y) => cmpDay(x.due, y.due));
  const dueItems = monthItems.slice().sort((x, y) => cmpDay(x.due, y.due) || x.title.localeCompare(y.title));
  const label = period.period === "range" ? rangeLabel(start, end) : commitmentMonthTitle(period.anchor || today());
  const isMonth = period.period !== "range";
  let h = '<header class="appbar"><h1>' + esc(T("commitments.title")) + "</h1>" + topIcons(false) + "</header>";
  h += '<section class="commit-period-card"><div class="commit-period-head"><div><div class="muted small">' +
    TH("commitments.periodLabel") + '</div><button class="commit-period-value" data-act="commitment-period">' +
    ic("event") + '<span>' + esc(label) + "</span>⌄</button></div>" +
    (isMonth ? '<div class="commit-month-nav"><button class="icon" data-act="commitment-month" data-v="-1" aria-label="' +
      TH("picker.prevMonth") + '">' + ic("right") + '</button><button class="icon" data-act="commitment-month" data-v="1" aria-label="' +
      TH("picker.nextMonth") + '">' + ic("left") + "</button></div>" : "") + "</div>" +
    '<div class="commit-summary-grid"><article class="commit-summary-card pay"><span class="commit-summary-icon">' +
    ic("payments") + '</span><div class="muted small">' + TH("commitments.toPay") + "</div>" +
    commitmentSumHtml(openItems, "pay") + '<div class="commit-summary-foot">' +
    TH("commitments.openItems", { count: openItems.filter(x => x.direction === "pay").length }) + "</div></article>" +
    '<article class="commit-summary-card receive"><span class="commit-summary-icon">' + ic("account_balance_wallet") +
    '</span><div class="muted small">' + TH("commitments.toReceive") + "</div>" +
    commitmentSumHtml(openItems, "receive") + '<div class="commit-summary-foot">' +
    TH("commitments.openItems", { count: openItems.filter(x => x.direction === "receive").length }) + "</div></article></div>" +
    '<div class="commit-summary-note">' + TH("commitments.netHint") + "</div></section>";
  h += '<div class="commit-actions"><button class="btn tonal" data-act="commitment-new" data-v="installment">' +
    ic("add") + TH("commitments.addInstallment") + "</button><button class="btn tonal" data-act="commitment-new" data-v="check">' +
    ic("add") + TH("commitments.addCheck") + "</button></div>";
  h += '<div class="commit-section-head"><div class="sec">' + TH("commitments.monthDue", { month: label }) +
    '</div><span class="muted small">' + dueItems.length + "</span></div>";
  h += dueItems.length ? '<div class="list commit-list">' + dueItems.map(commitmentRow).join("") + "</div>" :
    '<div class="empty commit-empty">' + ic("event") + "<div>" + TH("commitments.monthEmpty") + "</div></div>";
  if (overdue.length) h += '<div class="commit-section-head overdue-head"><div class="sec">' +
    TH("commitments.overdueTitle", { count: overdue.length }) + '</div></div><div class="list commit-list">' +
    overdue.map(commitmentRow).join("") + "</div>";
  if (returned.length) h += '<div class="commit-section-head"><div class="sec">' +
    TH("commitments.returnedTitle", { count: returned.length }) + '</div></div><div class="list commit-list">' +
    returned.map(commitmentRow).join("") + "</div>";
  return h;
}
function commitmentForm(kind, id) {
  const old = id ? commitment(id) : null;
  if (id && !old) return;
  const type = old ? old.kind : kind;
  const x = old || {
    kind: type,
    direction: "pay",
    title: "",
    person: "",
    amount: "",
    currency: S.settings.cur || currencies()[0] || "USD",
    due: today(),
    checkNo: "",
    bank: "",
    note: "",
    part: 0,
    parts: 0,
  };
  F = { kind: "commitmentf", id: id || "", type };
  const curOptions = [...new Set([x.currency, ...currencies()])]
    .map(
      c =>
        '<option value="' +
        esc(c) +
        '"' +
        (c === x.currency ? " selected" : "") +
        ">" +
        esc(formCurrencyLabel(c)) +
        "</option>"
    )
    .join("");
  let h =
    '<label class="field"><span>' +
    TH("commitments.titleField") +
    '</span><input id="cm-title" maxlength="60" value="' +
    esc(x.title) +
    '" placeholder="' +
    TH(type === "check" ? "commitments.checkExample" : "commitments.installmentExample") +
    '"></label>' +
    '<label class="field"><span>' +
    TH("commitments.direction") +
    '</span><select id="cm-direction"><option value="pay"' +
    (x.direction === "pay" ? " selected" : "") +
    ">" +
    TH("commitments.pay") +
    '</option><option value="receive"' +
    (x.direction === "receive" ? " selected" : "") +
    ">" +
    TH("commitments.receive") +
    "</option></select></label>" +
    '<label class="field"><span>' +
    TH("commitments.person") +
    '</span><input id="cm-person" maxlength="60" value="' +
    esc(x.person) +
    '" placeholder="' +
    TH("commitments.personHint") +
    '"></label>' +
    '<div class="row" style="gap:10px"><label class="field"><span>' +
    TH("common.amount") +
    '</span><input id="cm-amount" inputmode="decimal" value="' +
    esc(x.amount === "" ? "" : groupDigits(String(x.amount))) +
    '"></label>' +
    '<label class="field"><span>' +
    TH("common.currency") +
    '</span><select id="cm-currency">' +
    curOptions +
    "</select></label></div>" +
    '<label class="field"><span>' +
    TH("commitments.dueDate") +
    "</span>" +
    dateField("cm-due", x.due) +
    "</label>";
  if (type === "installment")
    h +=
      '<label class="field"><span>' +
      TH("commitments.installmentCount") +
      '</span><input id="cm-count" type="number" min="1" max="360" value="' +
      esc(String(x.parts || 12)) +
      '" ' +
      (old ? "disabled" : "") +
      "></label>";
  if (type === "check")
    h +=
      '<div class="row" style="gap:10px"><label class="field"><span>' +
      TH("commitments.checkNo") +
      '</span><input id="cm-checkno" maxlength="40" value="' +
      esc(x.checkNo || "") +
      '"></label>' +
      '<label class="field"><span>' +
      TH("commitments.bank") +
      '</span><input id="cm-bank" maxlength="40" value="' +
      esc(x.bank || "") +
      '"></label></div>';
  h +=
    '<label class="field"><span>' +
    TH("common.note") +
    '</span><input id="cm-note" maxlength="240" value="' +
    esc(x.note || "") +
    '"></label>' +
    '<div class="gap"></div><button class="btn" data-act="commitment-save">' +
    ic("check") +
    TH(old ? "common.save" : "common.add") +
    "</button>";
  openSheet(T(old ? "commitments.edit" : type === "check" ? "commitments.newCheck" : "commitments.newInstallment"), h);
}
function commitmentSave() {
  if (!F || F.kind !== "commitmentf") return;
  const title = $("#cm-title").value.trim(),
    amount = evalAmt($("#cm-amount").value),
    due = $("#cm-due").dataset.v;
  const direction = $("#cm-direction").value,
    currency = $("#cm-currency").value;
  if (!title) return snack(T("commitments.needTitle"));
  if (!(amount > 0)) return snack(T("commitments.needAmount"));
  if (!due) return snack(T("commitments.needDate"));
  const type = F.type,
    id = F.id,
    person = $("#cm-person").value.trim(),
    note = $("#cm-note").value.trim();
  const common = { kind: type, direction, title, person, amount, currency, due, status: "open", note };
  if (type === "check")
    Object.assign(common, { checkNo: $("#cm-checkno").value.trim(), bank: $("#cm-bank").value.trim() });
  let additions = [];
  if (!id && type === "installment") {
    const count = Math.max(1, Math.min(360, parseInt($("#cm-count").value, 10) || 1)),
      groupId = newId();
    for (let i = 0; i < count; i++)
      additions.push({ ...common, id: newId(), groupId, due: commitmentNextDue(due, i), part: i + 1, parts: count });
  } else
    additions = [
      { ...common, id: id || newId(), ...(id && commitment(id).groupId ? { groupId: commitment(id).groupId } : {}) },
    ];
  closeSheet();
  withUndo(T(id ? "common.saved" : "commitments.added"), () => {
    if (id) {
      const at = S.commitments.findIndex(c => c.id === id);
      if (at >= 0) S.commitments[at] = additions[0];
    } else S.commitments.push(...additions);
  });
}
function commitmentOpen(id) {
  const x = commitment(id);
  if (!x) return;
  const meta = [
    commitmentTypeText(x),
    x.person,
    dayLabel(x.due),
    x.checkNo ? T("commitments.checkNoShort", { no: x.checkNo }) : "",
    x.bank,
  ]
    .filter(Boolean)
    .join(" · ");
  let h =
    '<div class="hero"><div class="t">' +
    esc(meta) +
    '</div><div class="v">' +
    figHTML(money(x.amount, x.currency)) +
    '</div><div class="t">' +
    esc(commitmentStatusText(x)) +
    "</div></div>";
  if (x.note) h += '<p class="hint">' + esc(x.note) + "</p>";
  if (x.status === "open")
    h +=
      '<button class="btn" data-act="commitment-settle" data-v="' +
      esc(x.id) +
      '">' +
      ic("check") +
      TH(x.direction === "pay" ? "commitments.markPaid" : "commitments.markReceived") +
      "</button>";
  if (x.status === "returned")
    h +=
      '<button class="btn tonal" data-act="commitment-reopen" data-v="' +
      esc(x.id) +
      '">' +
      TH("commitments.reopen") +
      "</button>";
  if (x.kind === "check" && x.direction === "receive" && x.status === "open")
    h +=
      '<button class="btn text" data-act="commitment-return" data-v="' +
      esc(x.id) +
      '">' +
      TH("commitments.markReturned") +
      "</button>";
  if (x.status !== "done" && x.status !== "cancelled")
    h +=
      '<div class="gap"></div><button class="btn text" data-act="commitment-edit" data-v="' +
      esc(x.id) +
      '">' +
      ic("edit") +
      TH("common.edit") +
      "</button>" +
      '<button class="btn danger" data-act="commitment-delete" data-v="' +
      esc(x.id) +
      '">' +
      ic("delete") +
      TH("common.delete") +
      "</button>";
  openSheet(x.title, h);
}
function commitmentSettle(id) {
  const x = commitment(id);
  if (!x || x.status !== "open") return;
  const accounts = activeAccounts().filter(a => a.currency === x.currency);
  if (!accounts.length) return snack(T("commitments.noAccount", { currency: formCurrencyLabel(x.currency) }));
  const selected = F && F.kind === "commitmentsettle" && F.id === id ? F.account : accounts[0].id;
  F = { kind: "commitmentsettle", id, account: selected };
  const options = accounts.map(a =>
    '<button type="button" class="commit-account-option' + (a.id === selected ? " selected" : "") +
    '" data-act="commitment-account" data-v="' + esc(a.id) + '">' +
    '<span class="commit-account-mark">' + ic(a.type === "card" ? "credit_card" : "wallet") + "</span>" +
    '<span class="commit-account-copy"><b>' + esc(a.name) + '</b><small>' + esc(formCurrencyLabel(a.currency)) + "</small></span>" +
    '<span class="commit-account-balance">' + figHTML(money(balances()[a.id] || 0, a.currency)) + "</span>" +
    (a.id === selected ? '<span class="commit-account-check">' + ic("check") + "</span>" : "") + "</button>"
  ).join("");
  const date = dateField("cm-paid-date", today(), { max: today(), now: true });
  openSheet(
    T(x.direction === "pay" ? "commitments.payNow" : "commitments.receiveNow"),
    '<div class="field"><span>' + TH("common.account") + '</span><div class="commit-account-list">' + options +
    "</div></div>" +
    '<label class="field"><span>' + TH("common.date") + "</span>" + date + "</label>" +
    '<div class="hint">' + TH("commitments.settleHint") + '</div><button class="btn" data-act="commitment-confirm">' +
    ic("check") + TH("common.ok") + "</button>"
  );
}
function commitmentAccountPick(id) {
  if (!F || F.kind !== "commitmentsettle") return;
  F.account = id;
  commitmentSettle(F.id);
}
function commitmentConfirm() {
  if (!F || F.kind !== "commitmentsettle") return;
  const x = commitment(F.id),
    account = F.account,
    date = $("#cm-paid-date").dataset.v,
    a = acc(account);
  if (!x || x.status !== "open" || !a || a.currency !== x.currency || !date) return;
  const txnId = newId(),
    txn = {
      id: txnId,
      ts: Date.now(),
      date,
      type: x.direction === "pay" ? "expense" : "income",
      amount: x.amount,
      account,
      cat: x.direction === "pay" ? "other" : "income",
      note: (x.kind === "check" ? T("commitments.checkPrefix") : T("commitments.installmentPrefix")) + " " + x.title,
    };
  closeSheet();
  const addTransaction = () => S.txns.push(txn);
  guardOverdraw(addTransaction, date, () =>
    withUndo(T("commitments.settled"), () => {
      S.txns.push(txn);
      x.status = "done";
      x.settledDate = date;
      x.txnId = txnId;
    })
  );
}
function commitmentReturn(id) {
  const x = commitment(id);
  if (!x || x.kind !== "check" || x.direction !== "receive" || x.status !== "open") return;
  withUndo(T("commitments.returned"), () => {
    x.status = "returned";
  });
  commitmentOpen(id);
}
function commitmentReopen(id) {
  const x = commitment(id);
  if (!x || x.status !== "returned") return;
  withUndo(T("commitments.reopened"), () => {
    x.status = "open";
  });
  commitmentOpen(id);
}
function commitmentDelete(id) {
  const x = commitment(id);
  if (!x) return;
  askDialog(
    T("commitments.deleteTitle"),
    T("commitments.deleteBody", { title: x.title }),
    T("common.delete"),
    () => {
      closeSheet();
      withUndo(T("common.deleted"), () => {
        S.commitments = S.commitments.filter(c => c.id !== id);
      });
    },
    { cancel: T("common.cancel") }
  );
}
