/*
 * reports.js — Offline financial reports, calculated from the same entries as Home and Summary.
 * Transfers are excluded. Loan income, charges and extras follow the existing accounting rules.
 */
"use strict";

const REPORT_COLORS = ["#5488d8", "#e18b45", "#43a58b", "#9b78c8", "#d66b83", "#8b9a55"];
function reportCategoryRows(kind, cur, start, end) {
  const values = /** @type {Record<string, number>} */ ({});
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
  return Object.entries(values)
    .map(([id, amount]) => /** @type {[string, number]} */ ([id, rnd(amount)]))
    .filter(x => x[1] > 0)
    .sort((a, b) => b[1] - a[1]);
}
function reportRows(rows, total, kind) {
  if (!rows.length) return '<div class="report-note">' + TH("reports.noData") + "</div>";
  const max = Math.max(...rows.map(x => x[1]), 0);
  return (
    '<div class="report-bars">' +
    rows
      .map(([id, amount]) => {
        const category = cat(id),
          name = category ? catName(category) : String(id);
        return (
          '<div class="report-row ' +
          (kind === "in" ? "income" : "expense") +
          '">' +
          '<div class="name">' +
          (category ? emblem(category, "sm") : "") +
          '<span dir="auto">' +
          esc(name) +
          "</span></div>" +
          '<div class="amount">' +
          esc(money(amount, V.cur || viewCur())) +
          "</div>" +
          '<div class="track"><div class="fill" style="width:' +
          (max ? ((amount / max) * 100).toFixed(1) : 0) +
          '%"></div></div>' +
          "</div>"
        );
      })
      .join("") +
    "</div>"
  );
}
function reportBuckets(start, end, cur) {
  const days = Math.max(1, daysBetween(start, end) + 1),
    out = [];
  if (days <= 31) {
    for (let i = 0; i < days; i++) {
      const d = addDays(start, i);
      out.push({ s: d, e: d, label: parseISO(d).toLocaleDateString(dateLocale(), { day: "numeric", month: "short" }) });
    }
  } else {
    let m = start.slice(0, 7),
      last = end.slice(0, 7);
    while (m <= last && out.length < 24) {
      const s = m + "-01",
        e = monthEnd(m);
      out.push({ s: s < start ? start : s, e: e > end ? end : e, label: monthLabel(m) });
      m = shiftMonth(m, 1);
    }
  }
  const expenses = spendItems(cur);
  return out.map(b => ({
    ...b,
    out: rnd(expenses.filter(x => x.date >= b.s && x.date <= b.e).reduce((n, x) => n + x.amount, 0)),
    in: rnd(gotIn(cur, b.s, b.e)),
  }));
}
function reportTrendChart(buckets, cur) {
  if (!buckets.some(b => b.in || b.out)) return '<div class="report-note">' + TH("reports.noData") + "</div>";
  if (buckets.length === 1) {
    const b = buckets[0], max = Math.max(b.in, b.out, 1);
    const metric = (label, value, kind) =>
      '<div class="report-single-metric ' + kind + '"><div><i></i><span>' + label +
      '</span><b>' + esc(money(value, cur)) + '</b></div><div class="track"><i style="width:' +
      ((value / max) * 100).toFixed(1) + '%"></i></div></div>';
    return '<div class="report-single-day"><div class="report-single-day-date">' +
      esc(b.label) + '</div><div class="report-single-day-metrics">' +
      metric(TH("reports.expense"), b.out, "expense") +
      metric(TH("reports.income"), b.in, "income") +
      '</div></div>';
  }
  const w = 620, h = 190, p = 24,
    max = Math.max(1, ...buckets.flatMap(b => [b.in, b.out]));
  const point = (v, i) =>
    (p + (i * (w - 2 * p)) / Math.max(1, buckets.length - 1)).toFixed(1) + "," +
    (h - p - (v / max) * (h - 2 * p)).toFixed(1);
  const ins = buckets.map((b, i) => point(b.in, i)).join(" "),
    outs = buckets.map((b, i) => point(b.out, i)).join(" ");
  const ticks = [0, 0.5, 1].map(k =>
    '<line x1="' + p + '" y1="' + (h - p - k * (h - 2 * p)) +
    '" x2="' + (w - p) + '" y2="' + (h - p - k * (h - 2 * p)) + '" class="rgrid"/>'
  ).join("");
  return '<div class="report-chart"><svg viewBox="0 0 ' + w + " " + h +
    '" role="img" aria-label="' + esc(TH("reports.trend")) + '">' + ticks +
    '<polyline points="' + outs + '" class="rline rout"/><polyline points="' + ins +
    '" class="rline rin"/>' +
    buckets.map((b, i) => '<circle cx="' +
      (p + (i * (w - 2 * p)) / Math.max(1, buckets.length - 1)) + '" cy="' +
      (h - p - (b.out / max) * (h - 2 * p)) + '" r="3" class="rdot expense-dot"/>' +
      '<circle cx="' + (p + (i * (w - 2 * p)) / Math.max(1, buckets.length - 1)) +
      '" cy="' + (h - p - (b.in / max) * (h - 2 * p)) +
      '" r="3" class="rdot income-dot"/>').join("") +
    '</svg><div class="report-legend"><span class="expense">' + TH("reports.expense") +
    '</span><span class="income">' + TH("reports.income") +
    '</span></div><div class="report-axis"><span>' + esc(buckets[0].label) +
    "</span><span>" + esc(buckets[buckets.length - 1].label) + "</span></div></div>";
}
function reportCategoryName(id) {
  const item = cat(id);
  return item ? catName(item) : String(id);
}
function reportDonut(rows, total) {
  if (!rows.length || !total) return '<div class="report-note">' + TH("reports.noData") + "</div>";
  if (rows.length === 1) {
    const [id, value] = rows[0];
    return '<div class="report-single-category"><span class="dot"></span><div><b>' +
      esc(reportCategoryName(id)) + '</b><small>۱۰۰٪ از هزینه‌های این بازه</small></div><strong>' +
      esc(money(value, V.cur)) + '</strong></div>';
  }
  let at = 0;
  const stops = rows.slice(0, 6).map(([id, v], i) => {
    const from = at;
    at += (v / total) * 100;
    return REPORT_COLORS[i % REPORT_COLORS.length] + " " + from.toFixed(2) + "% " + at.toFixed(2) + "%";
  });
  return '<div class="report-donut-wrap"><div class="report-donut" style="background:conic-gradient(' +
    stops.join(",") + ')"><span>' + esc(money(total, V.cur)) + '</span></div>' +
    '<div class="report-donut-key">' + rows.slice(0, 6).map(([id, v], i) =>
      '<div><i style="background:' + REPORT_COLORS[i % REPORT_COLORS.length] +
      '"></i><span>' + esc(reportCategoryName(id)) + '</span><b>' +
      esc(money(v, V.cur)) + '</b></div>').join("") + '</div></div>';
}
function reportPercent(value) {
  try {
    return new Intl.NumberFormat(LOC.fmt, { maximumFractionDigits: 1 }).format(value) + "٪";
  } catch (e) {
    return value.toFixed(1) + "%";
  }
}
function reportsView() {
  const [start, end] = range(),
    reportCurrencies = viewCurs(),
    cur = reportCurrencies.includes(V.cur) ? V.cur : viewCur();
  V.cur = cur;
  const days = Math.max(1, daysBetween(start, end) + 1),
    spent = rnd(
      spendItems(cur)
        .filter(x => x.date >= start && x.date <= end)
        .reduce((n, x) => n + x.amount, 0)
    ),
    income = gotIn(cur, start, end),
    net = rnd(income - spent),
    expenseRows = reportCategoryRows("out", cur, start, end),
    incomeRows = reportCategoryRows("in", cur, start, end),
    buckets = reportBuckets(start, end, cur),
    avg = rnd(spent / days),
    rate = income > 0 ? (net / income) * 100 : 0,
    prevEnd = addDays(start, -1),
    prevStart = addDays(start, -days),
    prevSpent = rnd(
      spendItems(cur)
        .filter(x => x.date >= prevStart && x.date <= prevEnd)
        .reduce((n, x) => n + x.amount, 0)
    ),
    prevIncome = gotIn(cur, prevStart, prevEnd),
    change = (now, prev) => (prev ? ((now - prev) / Math.abs(prev)) * 100 : null),
    delta = (now, prev) => {
      const c = change(now, prev);
      return c === null ? "" : (c > 0 ? "+" : "") + reportPercent(c);
    };
  let h =
    '<div class="report-period"><button class="fieldbtn" data-act="period-open" aria-haspopup="dialog"><span>' +
    esc(periodLabel()) +
    "</span>" +
    ic("down") +
    '</button><span class="muted small">' +
    TH("reports.period") +
    "</span></div>";
  if (reportCurrencies.length > 1)
    h +=
      '<div class="report-currency"><span class="muted small">' +
      TH("reports.currency") +
      '</span><div class="seg">' +
      reportCurrencies
        .map(
          c =>
            '<button data-act="report-cur" data-v="' +
            esc(c) +
            '" aria-pressed="' +
            (c === cur) +
            '">' +
            esc(formCurrencyLabel(c)) +
            "</button>"
        )
        .join("") +
      "</div></div>";
  h +=
    '<div class="report-grid">' +
    '<div class="report-card"><div class="t">' +
    TH("reports.income") +
    '</div><div class="v">' +
    esc(money(income, cur)) +
    '</div><div class="s">' +
    (prevIncome ? esc(delta(income, prevIncome)) + " " + TH("reports.compared") : esc(TH("reports.noCompare"))) +
    "</div></div>" +
    '<div class="report-card"><div class="t">' +
    TH("reports.expense") +
    '</div><div class="v">' +
    esc(money(spent, cur)) +
    '</div><div class="s">' +
    (prevSpent ? esc(delta(spent, prevSpent)) + " " + TH("reports.compared") : esc(TH("reports.noCompare"))) +
    "</div></div>" +
    '<div class="report-card primary"><div class="t">' +
    TH("reports.net") +
    '</div><div class="v">' +
    esc(money(net, cur)) +
    '</div><div class="s">' +
    esc(reportPercent(rate)) +
    " " +
    TH("reports.savingsRate") +
    "</div></div></div>";
  h +=
    '<section class="report-section"><div class="sec">' +
    TH("reports.trend") +
    "</div>" +
    reportTrendChart(buckets, cur) +
    "</section>";
  h +=
    '<div class="report-grid report-smallgrid"><div class="report-card"><div class="t">' +
    TH("reports.average") +
    '</div><div class="v">' +
    esc(money(avg, cur)) +
    '</div><div class="s">' +
    TH("reports.perDay") +
    "</div></div>" +
    '<div class="report-card"><div class="t">' +
    TH("reports.bestExpense") +
    '</div><div class="v">' +
    esc(expenseRows.length ? reportCategoryName(expenseRows[0][0]) : "—") +
    '</div><div class="s">' +
    esc(expenseRows.length ? money(expenseRows[0][1], cur) : TH("reports.noData")) +
    "</div></div></div>";
  h +=
    '<section class="report-section"><div class="sec">' +
    TH("reports.expenseBreakdown") +
    "</div>" +
    reportDonut(expenseRows, spent) +
    reportRows(expenseRows, spent, "out") +
    "</section>";
  h +=
    '<section class="report-section"><div class="sec">' +
    TH("reports.incomeBreakdown") +
    "</div>" +
    reportRows(incomeRows, income, "in") +
    "</section>";
  h += '<div class="gap"></div><button class="btn tonal" data-act="summary">' + TH("summary.title") + "</button>";
  return subBar(T("reports.title")) + h;
}
