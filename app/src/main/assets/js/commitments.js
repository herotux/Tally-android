/*
 * commitments.js — Monthly planning for installments and checks. Commitments stay separate from the ledger until
 * the user confirms an actual payment or collection.
 */
"use strict";

const commitment = id => (S.commitments || []).find(x => x.id === id);

const commitmentPeriod = () => V.commitPeriod || (V.commitPeriod = { period: "month", anchor: today() });
const commitmentRange = () => range(commitmentPeriod());
const commitmentInPeriod = x => { const [s,e] = commitmentRange(); return x.due >= s && x.due <= e; };
const commitmentTotals = (items, direction) => {
  const sums = {};
  items.filter(x => x.direction === direction).forEach(x => sums[x.currency] = rnd((sums[x.currency] || 0) + x.amount));
  return Object.entries(sums).sort((a,b) => mainFirst(a[0],b[0]));
};
const commitmentTotalsHtml = rows => rows.length
  ? rows.map(([cur,n]) => '<b class="plan-money-value">' + figHTML(money(n,cur)) + '</b>').join("")
  : '<span class="muted small">۰</span>';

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
function commitmentCountLabel(n) {
  return n ? groupDigits(String(n)) : "۰";
}
function commitmentSectionTile(id, icon, title, detail, count) {
  return '<button class="plan-category" data-act="commitment-section" data-v="' + id + '">' +
    '<span class="plan-category-icon">' + ic(icon) + '</span><span class="plan-category-copy"><b>' +
    esc(title) + '</b><small>' + esc(detail) + '</small></span><span class="plan-category-count">' +
    commitmentCountLabel(count) + '</span><span class="plan-category-arrow">' + ic("left") + '</span></button>';
}
function commitmentDashboard() {
  const all = S.commitments || [], [start,end] = commitmentRange(), period = commitmentPeriod(),
    dueItems = all.filter(commitmentInPeriod),
    openPeriod = dueItems.filter(x => x.status === "open"),
    paidPeriod = all.filter(x => x.status === "done" && x.settledDate >= start && x.settledDate <= end),
    overdue = all.filter(x => x.status === "open" && x.due < today()),
    overdueChecks = overdue.filter(x => x.kind === "check"),
    loansOpen = (S.loans || []).map(l => ({ loan:l, info:loanInfo(l) })).filter(x => x.info.open),
    overdueLoans = loansOpen.filter(x => x.info.nextDue && x.info.nextDue < today()),
    upcoming = [
      ...openPeriod.filter(x => x.due >= today()).map(x => ({ due:x.due, html:commitmentRow(x) })),
      ...loansOpen.filter(({info}) => info.nextDue && info.nextDue >= start && info.nextDue <= end && info.nextDue >= today()).map(({loan,info}) => ({
        due:info.nextDue,
        html:'<button class="tx stk" data-act="loan-open" data-v="'+esc(loan.id)+'">'+emblem(LOAN_EMB[loan.kind],"em")+
          '<span class="mid"><div class="d" dir="auto">'+esc(loanWho(loan))+'</div><div class="s">'+
          esc(T("loan.rowDue",{date:dayLabel(info.nextDue)}))+'</div></span><span class="a">'+figHTML(money(info.dueAmt,info.cur))+'</span></button>'
      }))
    ].sort((a,b) => cmpDay(a.due,b.due)).slice(0,4),
    goalCount = (S.financialGoals || []).filter(g => g.status !== "completed").length,
    checkCount = dueItems.filter(x => x.kind === "check" && !["cancelled","done"].includes(x.status)).length,
    installmentCount = dueItems.filter(x => x.kind === "installment" && !["cancelled","done"].includes(x.status)).length,
    loanCount = loansOpen.length, overdueCount = overdue.length + overdueLoans.length;
  const label = period.period === "range" ? rangeLabel(start,end) : commitmentMonthTitle(period.anchor || today());
  const chartRows = [
    ["اقساط", installmentCount],
    ["چک‌ها", checkCount],
    ["بدهی‌ها", loansOpen.filter(x=>x.loan.kind==="borrow" && x.info.nextDue && x.info.nextDue>=start && x.info.nextDue<=end).length],
    ["مطالبات", loansOpen.filter(x=>x.loan.kind==="lend" && x.info.nextDue && x.info.nextDue>=start && x.info.nextDue<=end).length]
  ], chartMax = Math.max(1,...chartRows.map(x=>x[1]));

  let h = '<header class="appbar"><h1>'+esc(T("commitments.title"))+'</h1>'+topIcons(false)+'</header>';
  h += '<section class="plan-overview"><div class="plan-overview-head"><div><div class="sec">'+TH("period.title")+
    '</div><button class="plan-period-button" data-act="commitment-period">'+ic("event")+'<b>'+esc(label)+'</b>'+"⌄"+
    '</button></div><span class="plan-overview-mark">'+ic("event")+'</span></div><div class="plan-kpis">'+
    '<div class="plan-kpi pay"><small>سررسید پرداخت در بازه</small>'+commitmentTotalsHtml(commitmentTotals(openPeriod,"pay"))+'</div>'+
    '<div class="plan-kpi receive"><small>سررسید دریافت در بازه</small>'+commitmentTotalsHtml(commitmentTotals(openPeriod,"receive"))+'</div>'+
    '<div class="plan-kpi"><small>پرداخت‌شده در بازه</small>'+commitmentTotalsHtml(commitmentTotals(paidPeriod,"pay"))+'</div>'+
    '<div class="plan-kpi"><small>عقب‌افتاده تا امروز</small><b>'+commitmentCountLabel(overdueCount)+'</b></div></div></section>';
  h += '<div class="plan-section-title"><div class="sec">مدیریت بخش‌ها</div></div><div class="plan-category-list">'+
    commitmentSectionTile("installments","schedule","اقساط","سررسید در "+label,installmentCount)+
    commitmentSectionTile("checks","receipt","چک‌ها","سررسید در "+label,checkCount)+
    commitmentSectionTile("loans","wallet","بدهی‌ها و مطالبات","مانده و برنامه بازپرداخت",loanCount)+
    commitmentSectionTile("goals","savings",T("goals.title"),T("goals.subtitle"),goalCount)+'</div>';
  h += '<section class="plan-chart"><div class="sec">تعداد تعهدات در بازه</div>' +
    chartRows.map(([name,count]) => '<div class="plan-chart-row"><span>'+name+'</span><div class="plan-chart-track"><i style="width:'+
      (count/chartMax*100).toFixed(1)+'%"></i></div><b>'+commitmentCountLabel(count)+'</b></div>').join("") + '</section>';
  h += '<div class="plan-section-title"><div class="sec">موعدهای این بازه</div></div>';
  h += upcoming.length ? '<div class="list commit-list">'+upcoming.map(x=>x.html).join("")+'</div>' :
    '<div class="empty commit-empty">'+ic("check")+'<div>در این بازه موعد پیش‌رو وجود ندارد.</div></div>';
  if (overdueCount) h += '<button class="plan-alert-link" data-act="commitment-section" data-v="installments">'+
    ic("event")+'موارد عقب‌افتاده · '+commitmentCountLabel(overdueCount)+ic("left")+'</button>';
  return h;
}
function commitmentDetail(kind) {
  const isCheck = kind === "checks", type = isCheck ? "check" : "installment",
    [start,end] = commitmentRange(), all = (S.commitments || []).filter(x => x.kind === type),
    inPeriod = all.filter(x => x.due >= start && x.due <= end),
    overdue = all.filter(x => x.status === "open" && x.due < today()),
    upcoming = inPeriod.filter(x => x.status === "open" && x.due >= today()),
    returned = inPeriod.filter(x => x.status === "returned"),
    closed = inPeriod.filter(x => x.status === "done" || x.status === "cancelled"),
    dueIds = new Set(inPeriod.map(x => x.id)),
    settledInPeriod = all.filter(x => x.status === "done" && x.settledDate >= start && x.settledDate <= end && !dueIds.has(x.id));
  let h = '<header class="appbar plan-subbar"><button class="icon" data-act="commitment-back" aria-label="'+
    TH("common.back")+'">'+ic("back")+'</button><h1>'+(isCheck ? "چک‌ها" : "اقساط")+'</h1>'+topIcons(false)+'</header>';
  const periodLabel = commitmentPeriod().period === "range" ? rangeLabel(start,end) : commitmentMonthTitle(commitmentPeriod().anchor);
  h += '<div class="commit-period-strip"><button class="plan-period-button" data-act="commitment-period">'+ic("event")+
    '<b>'+esc(periodLabel)+'</b>'+"⌄"+'</button><span class="muted small">'+dayLabel(start)+' تا '+dayLabel(end)+'</span></div>';
  h += '<div class="commit-actions"><button class="btn tonal" data-act="commitment-new" data-v="'+type+'">'+ic("add")+
    TH(isCheck ? "commitments.addCheck" : "commitments.addInstallment")+'</button></div>';
  const section = (title,rows,empty) => '<div class="commit-section-head"><div class="sec">'+title+
    '</div><span class="muted small">'+rows.length+'</span></div>'+
    (rows.length ? '<div class="list commit-list">'+rows.map(commitmentRow).join("")+'</div>' :
      (empty ? '<div class="empty commit-empty">'+empty+'</div>' : ""));
  if (isCheck) {
    h += section("عقب‌افتاده",overdue,"");
    h += section("سررسید در بازه",upcoming,"در این بازه چکی سررسید نمی‌شود.");
    if (returned.length) h += section("چک‌های برگشتی",returned,"");
    if (closed.length) h += section("تسویه‌شده و لغوشده بر اساس سررسید",closed,"");
    if (settledInPeriod.length) h += section("تسویه‌شده در این بازه",settledInPeriod,"");
  } else {
    const map = new Map();
    all.filter(x => x.groupId).forEach(x => {
      if (!map.has(x.groupId)) map.set(x.groupId, []);
      map.get(x.groupId).push(x);
    });
    const groups = [...map.entries()].map(([,rows]) => {
      rows.sort((a,b) => cmpDay(a.due,b.due) || (a.part||0)-(b.part||0));
      const first=rows[0], paid=rows.filter(x=>x.status==="done").length,
        open=rows.filter(x=>x.status==="open"), late=open.filter(x=>x.due<today()).length,
        paidAmount=rnd(rows.filter(x=>x.status==="done").reduce((n,x)=>n+x.amount,0)),
        leftAmount=rnd(open.reduce((n,x)=>n+x.amount,0));
      return {id,rows,first,paid,late,paidAmount,leftAmount,start:rows[0].due,end:rows[rows.length-1].due};
    }).filter(g => g.rows.some(x=>x.due>=start&&x.due<=end) || g.late>0);
    h += '<div class="commit-section-head"><div class="sec">دوره‌های اقساط</div><span class="muted small">'+groups.length+'</span></div>'+
      '<div class="installment-groups">'+groups.map(g => {
        const pct=g.rows.length?Math.round(g.paid/g.rows.length*100):0;
        return '<button class="installment-group" data-act="commitment-group" data-v="'+esc(g.id)+'">'+
          '<span class="installment-group-head"><b>'+esc(g.first.title)+'</b><small>'+esc(g.first.person||"")+'</small></span>'+
          '<span class="installment-group-stats"><b>'+commitmentCountLabel(g.paid)+' از '+commitmentCountLabel(g.rows.length)+' قسط پرداخت‌شده</b>'+
          '<small>'+(g.late?'عقب‌افتاده: '+commitmentCountLabel(g.late)+' · ':'')+'باقی‌مانده: '+commitmentCountLabel(g.rows.filter(x=>x.status==="open").length)+'</small></span>'+
          '<span class="goal-progress"><i style="width:'+pct+'%"></i></span><span class="installment-group-foot"><b>'+percent(pct)+
          '</b><small>'+esc(dayLabel(g.start)+' تا '+dayLabel(g.end))+'</small></span><span class="muted small">'+
          'پرداخت‌شده '+esc(money(g.paidAmount,g.first.currency))+' · مانده '+esc(money(g.leftAmount,g.first.currency))+'</span></button>';
      }).join("")+'</div>';
    const legacy = inPeriod.filter(x=>!x.groupId);
    h += section("اقساط تکی",legacy,"در این بازه قسطی ثبت نشده است.");
    if (overdue.length) h += section("اقساط عقب‌افتاده",overdue,"");
    if (settledInPeriod.length) h += section("تسویه‌شده در این بازه",settledInPeriod,"");
  }
  return h;
}
function commitmentGroupOpen(id) {
  const rows=(S.commitments||[]).filter(x=>(x.groupId||x.id)===id).sort((a,b)=>cmpDay(a.due,b.due));
  if(!rows.length)return;
  const first=rows[0], paid=rows.filter(x=>x.status==="done").length, open=rows.filter(x=>x.status==="open"),
    amountPaid=rnd(rows.filter(x=>x.status==="done").reduce((n,x)=>n+x.amount,0)),
    amountLeft=rnd(open.reduce((n,x)=>n+x.amount,0)), pct=Math.round(paid/rows.length*100);
  let h='<div class="installment-detail-summary"><div class="goal-detail-amount"><b>'+esc(money(amountPaid,first.currency))+
    '</b><span>پرداخت‌شده از '+esc(money(rnd(rows.reduce((n,x)=>n+x.amount,0)),first.currency))+'</span></div>'+
    '<div class="goal-progress"><i style="width:'+pct+'%"></i></div><div class="goal-detail-meta"><span>'+percent(pct)+
    '</span><span>'+commitmentCountLabel(open.length)+' قسط باقی‌مانده</span></div><div class="muted small">'+
    'شروع: '+dayLabel(rows[0].due)+' · پایان: '+dayLabel(rows[rows.length-1].due)+'</div></div>'+
    '<div class="sec">ریز اقساط</div><div class="list commit-list">'+rows.map(x=>commitmentRow(x)).join("")+'</div>';
  openSheet(first.title,h);
}
function commitmentLoanDueTotals(kind,start,end) {
  const sums={};
  (S.loans||[]).filter(l=>l.kind===kind).forEach(l=>{
    const info=loanInfo(l);
    info.draws.forEach(draw=>{
      const left=info.rem[draw.id]||0;
      if(draw.due && draw.due>=start && draw.due<=end && left>0)
        sums[info.cur]=rnd((sums[info.cur]||0)+left);
    });
  });
  return Object.entries(sums).sort((a,b)=>mainFirst(a[0],b[0]));
}
function commitmentLoanDetail() {
  const [start,end]=commitmentRange(), period=commitmentPeriod(),
    label=period.period==="range"?rangeLabel(start,end):commitmentMonthTitle(period.anchor),
    borrow=commitmentLoanDueTotals("borrow",start,end), lend=commitmentLoanDueTotals("lend",start,end),
    overdueBorrow=(S.loans||[]).filter(l=>l.kind==="borrow").reduce((n,l)=>{
      const i=loanInfo(l); return n+i.draws.filter(t=>t.due&&t.due<today()&&(i.rem[t.id]||0)>0).length;
    },0),
    overdueLend=(S.loans||[]).filter(l=>l.kind==="lend").reduce((n,l)=>{
      const i=loanInfo(l); return n+i.draws.filter(t=>t.due&&t.due<today()&&(i.rem[t.id]||0)>0).length;
    },0);
  return '<header class="appbar plan-subbar"><button class="icon" data-act="commitment-back" aria-label="'+TH("common.back")+'">'+
    ic("back")+'</button><h1>بدهی‌ها و مطالبات</h1>'+topIcons(false)+'</header>'+
    '<div class="commit-period-strip"><button class="plan-period-button" data-act="commitment-period">'+ic("event")+
    '<b>'+esc(label)+'</b>⌄</button><span class="muted small">'+dayLabel(start)+' تا '+dayLabel(end)+'</span></div>'+
    '<div class="debt-period-summary"><div class="debt-period-card"><small>سررسید بدهی در بازه</small>'+
    commitmentTotalsHtml(borrow)+'<span class="muted small">عقب‌افتاده: '+commitmentCountLabel(overdueBorrow)+'</span></div>'+
    '<div class="debt-period-card"><small>سررسید مطالبات در بازه</small>'+commitmentTotalsHtml(lend)+
    '<span class="muted small">عقب‌افتاده: '+commitmentCountLabel(overdueLend)+'</span></div></div>'+
    '<div class="plan-loan-section"><section class="debt-section"><div class="sec">بدهی‌های من · مانده فعلی</div>'+
    loanSection("borrow","بدهی‌ها",T("liabs.loansHint"),T("liabs.borrowBtn"))+'</section>'+
    '<section class="debt-section"><div class="sec">مطالبات من · مانده فعلی</div>'+
    loanSection("lend","مطالبات","مبالغی که دیگران باید به شما برگردانند",T("home.lend"))+'</section></div>';
}
function commitmentsView() {
  const section = V.commitSection || "";
  if (section === "installments" || section === "checks") return commitmentDetail(section);
  if (section === "loans") return commitmentLoanDetail();
  if (section === "goals") return '<header class="appbar plan-subbar"><button class="icon" data-act="commitment-back" aria-label="' +
    TH("common.back") + '">' + ic("back") + '</button><h1>' + esc(T("goals.title")) +
    '</h1>' + topIcons(false) + '</header>' + goalsView();
  return commitmentDashboard();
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
    '</span><select id="cm-currency"' + (old && old.groupId ? " disabled" : "") + '>' +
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
  if (x.statusHistory && x.statusHistory.length) {
    const labels = { open: "در انتظار", done: "تسویه‌شده", returned: "برگشتی", cancelled: "لغوشده" };
    h += '<div class="commit-history"><div class="sec">سوابق وضعیت</div>' +
      x.statusHistory.slice().sort((a,b)=>(a.ts||0)-(b.ts||0)).map(item =>
        '<div class="commit-history-row"><span>'+esc(labels[item.status] || item.status)+'</span><small>'+esc(dayLabel(item.date))+'</small></div>'
      ).join("") + '</div>';
  }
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
  const options = accounts
    .map(
      a =>
        '<button type="button" class="commit-account-option' +
        (a.id === selected ? " selected" : "") +
        '" data-act="commitment-account" data-v="' +
        esc(a.id) +
        '">' +
        '<span class="commit-account-mark">' +
        ic(a.type === "card" ? "credit_card" : "wallet") +
        "</span>" +
        '<span class="commit-account-copy"><b>' +
        esc(a.name) +
        "</b><small>" +
        esc(formCurrencyLabel(a.currency)) +
        "</small></span>" +
        '<span class="commit-account-balance">' +
        figHTML(money(balances()[a.id] || 0, a.currency)) +
        "</span>" +
        (a.id === selected ? '<span class="commit-account-check">' + ic("check") + "</span>" : "") +
        "</button>"
    )
    .join("");
  const date = dateField("cm-paid-date", today(), { max: today(), now: true });
  openSheet(
    T(x.direction === "pay" ? "commitments.payNow" : "commitments.receiveNow"),
    '<div class="field"><span>' +
      TH("common.account") +
      '</span><div class="commit-account-list">' +
      options +
      "</div></div>" +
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
      x.statusHistory = [...(x.statusHistory || []), { status: "done", date, ts: Date.now() }];
    })
  );
}
function commitmentReturn(id) {
  const x = commitment(id);
  if (!x || x.kind !== "check" || x.direction !== "receive" || x.status !== "open") return;
  withUndo(T("commitments.returned"), () => {
    x.status = "returned";
    x.statusHistory = [...(x.statusHistory || []), { status: "returned", date: today(), ts: Date.now() }];
  });
  commitmentOpen(id);
}
function commitmentReopen(id) {
  const x = commitment(id);
  if (!x || x.status !== "returned") return;
  withUndo(T("commitments.reopened"), () => {
    x.status = "open";
    x.statusHistory = [...(x.statusHistory || []), { status: "open", date: today(), ts: Date.now() }];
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
