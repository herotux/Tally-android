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
  const anchor = V.commitMonth || today(),
    [start, end] = commitmentMonthRange(anchor);
  const monthItems = (S.commitments || []).filter(x => x.due >= start && x.due <= end);
  const openItems = monthItems.filter(x => x.status === "open");
  const overdue = (S.commitments || [])
    .filter(x => x.status === "open" && x.due < today() && (x.due < start || x.due > end))
    .sort((a, b) => cmpDay(a.due, b.due));
  const returned = (S.commitments || []).filter(x => x.status === "returned").sort((a, b) => cmpDay(a.due, b.due));
  const dueItems = monthItems.slice().sort((a, b) => cmpDay(a.due, b.due) || a.title.localeCompare(b.title));
  let h =
    '<header class="appbar"><button class="icon" data-act="home" aria-label="' +
    TH("common.back") +
    '">' +
    ic("back") +
    "</button><h1>" +
    esc(T("commitments.title")) +
    "</h1>" +
    topIcons(false) +
    "</header>";
  h +=
    '<div class="card" style="padding:16px;margin:8px 0 16px;border-radius:20px;background:var(--surface-container)">' +
    '<div class="row" style="align-items:center;justify-content:space-between"><button class="icon" data-act="commitment-month" data-v="-1">' +
    ic("left") +
    "</button><strong>" +
    esc(commitmentMonthTitle(anchor)) +
    '</strong><button class="icon" data-act="commitment-month" data-v="1">' +
    ic("right") +
    "</button></div>" +
    '<div style="display:grid;grid-template-columns:1fr 1fr;gap:10px;margin-top:14px">' +
    '<div class="soft" style="padding:12px;border-radius:14px"><div class="muted small">' +
    TH("commitments.toPay") +
    "</div>" +
    commitmentSumHtml(openItems, "pay") +
    "</div>" +
    '<div class="soft" style="padding:12px;border-radius:14px"><div class="muted small">' +
    TH("commitments.toReceive") +
    "</div>" +
    commitmentSumHtml(openItems, "receive") +
    "</div></div>" +
    '<div class="muted small" style="margin-top:10px">' +
    TH("commitments.netHint") +
    "</div>" +
    '<div style="display:grid;grid-template-columns:1fr 1fr;gap:10px;margin-top:12px">' +
    '<div class="soft" style="padding:10px;border-radius:12px"><div class="muted small">' +
    TH("liabs.owe") +
    "</div>" +
    commitmentLoanSumHtml("borrow") +
    "</div>" +
    '<div class="soft" style="padding:10px;border-radius:12px"><div class="muted small">' +
    TH("assets.owedToYou") +
    "</div>" +
    commitmentLoanSumHtml("lend") +
    "</div></div></div>";
  h +=
    '<div class="row" style="gap:8px;margin-bottom:16px;flex-wrap:wrap">' +
    '<button class="btn tonal" data-act="commitment-new" data-v="installment">' +
    ic("add") +
    TH("commitments.addInstallment") +
    "</button>" +
    '<button class="btn tonal" data-act="commitment-new" data-v="check">' +
    ic("add") +
    TH("commitments.addCheck") +
    "</button></div>";
  h += '<div class="sec">' + TH("commitments.monthDue", { month: commitmentMonthTitle(anchor) }) + "</div>";
  h += dueItems.length
    ? '<div class="list">' + dueItems.map(commitmentRow).join("") + "</div>"
    : '<div class="empty">' + TH("commitments.monthEmpty") + "</div>";
  h += '<div class="sec" style="margin-top:22px">' + TH("commitments.nextMonths") + "</div>";
  for (let i = 1; i <= 6; i++) {
    const date = commitmentShiftMonth(anchor, i),
      [s, e] = commitmentMonthRange(date);
    const items = (S.commitments || []).filter(x => x.due >= s && x.due <= e && x.status === "open");
    const pay = commitmentSums(items, "pay"),
      receive = commitmentSums(items, "receive");
    const fmt = a => (a.length ? a.map(([c, n]) => money(n, c)).join(" · ") : T("commitments.none"));
    h +=
      '<div class="row" style="justify-content:space-between;align-items:center;padding:10px 0;border-bottom:1px solid var(--outline-variant)"><div><strong>' +
      esc(commitmentMonthTitle(date)) +
      '</strong><div class="small muted">' +
      TH("commitments.monthSummary", { pay: fmt(pay), receive: fmt(receive) }) +
      '</div></div><span class="muted small">' +
      items.length +
      "</span></div>";
  }
  if (overdue.length)
    h +=
      '<div class="sec" style="margin-top:22px">' +
      TH("commitments.overdueTitle", { count: overdue.length }) +
      '</div><div class="list">' +
      overdue.map(commitmentRow).join("") +
      "</div>";
  if (returned.length)
    h +=
      '<div class="sec" style="margin-top:22px">' +
      TH("commitments.returnedTitle", { count: returned.length }) +
      '</div><div class="list">' +
      returned.map(commitmentRow).join("") +
      "</div>";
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
  F = { kind: "commitmentsettle", id };
  const options = accounts.map(a => '<option value="' + esc(a.id) + '">' + esc(a.name) + "</option>").join("");
  const date = dateField("cm-paid-date", today(), { max: today(), now: true });
  openSheet(
    T(x.direction === "pay" ? "commitments.payNow" : "commitments.receiveNow"),
    '<label class="field"><span>' +
      TH("common.account") +
      '</span><select id="cm-account">' +
      options +
      "</select></label>" +
      '<label class="field"><span>' +
      TH("common.date") +
      "</span>" +
      date +
      "</label>" +
      '<div class="hint">' +
      TH("commitments.settleHint") +
      '</div><button class="btn" data-act="commitment-confirm">' +
      ic("check") +
      TH("common.ok") +
      "</button>"
  );
}
function commitmentConfirm() {
  if (!F || F.kind !== "commitmentsettle") return;
  const x = commitment(F.id),
    account = $("#cm-account").value,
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
