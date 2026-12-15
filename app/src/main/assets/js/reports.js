/*
 * reports.js — Offline financial reports built from Tally's existing spending and income accounting rules.
 * Transfers are excluded; loan extras/charges follow the same derived rules as Home and Summary.
 */
"use strict";

function reportCategoryRows(kind, cur, start, end) {
  const values = {};
  if (kind === "out") {
    spendItems(cur).forEach(x => {
      if (x.date >= start && x.date <= end) values[x.cat] = (values[x.cat] || 0) + x.amount;
    });
  } else {
    S.txns.forEach(t => {
      if (t.type === "income" && t.date >= start && t.date <= end && inCur(t, cur))
        values[t.cat || "income"] = (values[t.cat || "income"] || 0) + t.amount;
    });
    loanParts().forEach(p => {
      if (p.as === "income" && p.cur === cur && p.date >= start && p.date <= end)
        values.income = (values.income || 0) + p.amount;
    });
  }
  return Object.entries(values).map(([id, amount]) => [id, rnd(amount)]).filter(x => x[1] > 0).sort((a,b) => b[1]-a[1]);
}

function reportRows(rows, total, kind) {
  if (!rows.length) return '<div class="report-note">' + TH("reports.noData") + '</div>';
  const max = Math.max(...rows.map(x => x[1]), 0);
  return '<div class="report-bars">' + rows.map(([id, amount]) => {
    const category = cat(id);
    const name = category ? catName(category) : String(id);
    return '<div class="report-row ' + (kind === "in" ? "income" : "expense") + '">' +
      '<div class="name">' + (category ? emblem(category, "sm") : "") + '<span dir="auto">' + esc(name) + '</span></div>' +
      '<div class="amount">' + esc(money(amount, V.cur || viewCur())) + '</div>' +
      '<div class="track"><div class="fill" style="width:' + (max ? (amount / max * 100).toFixed(1) : 0) + '%"></div></div>' +
      '</div>';
  }).join("") + '</div>';
}

function reportsView() {
  const [start, end] = range(),
    reportCurrencies = viewCurs(),
    cur = reportCurrencies.includes(V.cur) ? V.cur : viewCur();
  V.cur = cur;
  const spent = rnd(spendItems(cur).filter(x => x.date >= start && x.date <= end).reduce((n,x) => n+x.amount,0)),
    income = gotIn(cur, start, end),
    net = rnd(income - spent),
    expenseRows = reportCategoryRows("out", cur, start, end),
    incomeRows = reportCategoryRows("in", cur, start, end),
    fmt = value => money(value, cur);
  let h = '<div class="report-period"><button class="fieldbtn" data-act="period-open" aria-haspopup="dialog"><span>' +
    esc(periodLabel()) + '</span>' + ic("down") + '</button><span class="muted small">' +
    TH("reports.period") + '</span></div>';
  if (reportCurrencies.length > 1) h += '<div class="seg">' + reportCurrencies.map(c =>
    '<button data-act="report-cur" data-v="' + esc(c) + '" aria-pressed="' + (c === cur) + '">' + esc(formCurrencyLabel(c)) + '</button>'
  ).join("") + '</div>';
  h += '<div class="report-grid">' +
    '<div class="report-card"><div class="t">' + TH("reports.income") + '</div><div class="v">' + esc(fmt(income)) + '</div></div>' +
    '<div class="report-card"><div class="t">' + TH("reports.expense") + '</div><div class="v">' + esc(fmt(spent)) + '</div></div>' +
    '<div class="report-card primary"><div class="t">' + TH("reports.net") + '</div><div class="v">' + esc(fmt(net)) + '</div></div>' +
    '</div>';
  h += '<div class="sec">' + TH("reports.expenseBreakdown") + '</div>' + reportRows(expenseRows, spent, "out");
  h += '<div class="gap"></div><div class="sec">' + TH("reports.incomeBreakdown") + '</div>' + reportRows(incomeRows, income, "in");
  h += '<div class="gap"></div><button class="btn tonal" data-act="summary">' + TH("summary.title") + '</button>';
  return subBar(T("reports.title")) + h;
}
