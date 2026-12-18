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
function commitmentEmblem(x) { const bank=x.bankLogoId && BANK_BY_ID[x.bankLogoId]; return { i:x.icon || "event", e:x.iconEmoji || "", c:x.iconColor || "#0288d1", logo:bank && bank.logo || "" }; }
function commitmentBankLogoPicker() { const banks=IRANIAN_BANKS.filter(b=>b.logo); return '<div class="lbl">لوگوی بانک وام</div><div class="bank-logo-picker commitment-bank-logo-picker"><button type="button" class="bank-logo-option' + (!F.bankLogoId ? " selected" : "") + '" data-act="commitment-bank-logo" data-v="" aria-pressed="' + (!F.bankLogoId) + '">بدون لوگو</button>' + banks.map(b=>'<button type="button" class="bank-logo-option' + (F.bankLogoId===b.id ? " selected" : "") + '" data-act="commitment-bank-logo" data-v="' + esc(b.id) + '" aria-label="' + esc(b.name) + '" aria-pressed="' + (F.bankLogoId===b.id) + '" ><img src="banks/' + esc(b.logo) + '" alt=""><span>' + esc(b.name.replace(/^بانک /,"")) + '</span></button>').join("") + "</div>"; }
function commitmentRow(x) {
  const part = x.part && x.parts ? T("commitments.part", { part: x.part, parts: x.parts }) : "";
  const meta = [commitmentTypeText(x), x.person, part, dayLabel(x.due)].filter(Boolean).join(" · ");
  const status = commitmentStatusText(x);
  return (
    '<button class="tx stk" data-act="commitment-open" data-v="' +
    esc(x.id) +
    '">' +
    (x.kind === "installment" ? emblem(commitmentEmblem(x), "em") : emblem({ i: x.direction === "pay" ? "receipt_long" : "receipt", c: x.direction === "pay" ? "#d97706" : "#0d9488" }, "em")) +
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
  const all=S.commitments||[],[start,end]=commitmentRange(),period=commitmentPeriod(),
    dueItems=all.filter(commitmentInPeriod),
    openPeriod=dueItems.filter(x=>x.status==="open"),
    paidPeriod=all.filter(x=>x.status==="done"&&x.settledDate>=start&&x.settledDate<=end),
    overdue=all.filter(x=>x.status==="open"&&x.due<today()).sort((a,b)=>cmpDay(a.due,b.due)),
    loansOpen=(S.loans||[]).map(loanItem=>({loan:loanItem,info:loanInfo(loanItem)})).filter(x=>x.info.open),
    overdueLoans=loansOpen.filter(x=>x.info.nextDue&&x.info.nextDue<today()),
    goalCount=(S.financialGoals||[]).filter(g=>g.status!=="completed").length,
    checkCount=openPeriod.filter(x=>x.kind==="check").length,
    installmentCount=openPeriod.filter(x=>x.kind==="installment").length,
    loanDue=loansOpen.filter(x=>x.info.nextDue&&x.info.nextDue>=start&&x.info.nextDue<=end&&x.info.nextDue>=today()),
    overdueCount=overdue.length+overdueLoans.length;
  const label=period.period==="range"?rangeLabel(start,end):commitmentMonthTitle(period.anchor||today()),
    payDue=commitmentTotals(openPeriod,"pay"),receiveDue=commitmentTotals(openPeriod,"receive"),
    paid=commitmentTotals(paidPeriod,"pay"),received=commitmentTotals(paidPeriod,"receive"),
    nextItems=[
      ...openPeriod.filter(x=>x.due>=today()).map(x=>({due:x.due,html:commitmentRow(x)})),
      ...loanDue.map(({loan:loanItem,info})=>({due:info.nextDue,html:'<button class="tx stk" data-act="loan-open" data-v="'+esc(loanItem.id)+'">'+
        emblem(LOAN_EMB[loanItem.kind],"em")+'<span class="mid"><div class="d" dir="auto">'+esc(loanWho(loanItem))+
        '</div><div class="s">'+esc(T("loan.rowDue",{date:dayLabel(info.nextDue)}))+'</div></span><span class="a">'+
        figHTML(money(info.dueAmt,info.cur))+'</span></button>'}))
    ].sort((a,b)=>cmpDay(a.due,b.due)).slice(0,5);
  const kpi=(title,rows,kind)=>'<div class="finance-kpi '+(kind||'')+'"><small>'+title+'</small>'+
    (rows.length?rows.map(([cur,n])=>'<b>'+figHTML(money(n,cur))+'</b>').join(""):'<b class="muted">۰</b>')+'</div>';
  const section=(title,detail,content)=>'<section class="finance-section"><div class="finance-section-head"><div><h2>'+title+'</h2>'+
    (detail?'<small>'+detail+'</small>':'')+'</div></div>'+content+'</section>';
  let h='<header class="appbar"><h1>'+esc(T("commitments.title"))+'</h1>'+topIcons(false)+'</header>'+
    '<section class="finance-overview"><div class="finance-overview-top"><div><small>برنامهٔ مالی برای</small>'+
    '<button class="plan-period-button" data-act="commitment-period">'+ic("event")+'<b>'+esc(label)+'</b>'+"⌄"+'</button></div>'+
    '<span class="finance-overview-icon">'+ic("wallet")+'</span></div>'+
    '<div class="finance-kpis">'+kpi("پرداختنی‌های باز",payDue,"pay")+kpi("دریافتنی‌های باز",receiveDue,"receive")+
    kpi("پرداخت‌شده در بازه",paid,"")+kpi("دریافت‌شده در بازه",received,"")+'</div>'+
    '<div class="finance-overdue-line"><span>موارد عقب‌افتاده تا امروز</span><b class="'+(overdueCount?"spent":"")+'">'+commitmentCountLabel(overdueCount)+'</b></div></section>';
  h+=section("نمای کلی تعهدات","بر اساس تاریخ سررسید در "+label,
    '<div class="finance-shortcuts">'+
    commitmentSectionTile("installments","schedule","اقساط",commitmentCountLabel(installmentCount)+" قسط در بازه",installmentCount)+
    commitmentSectionTile("checks","receipt","چک‌ها",commitmentCountLabel(checkCount)+" چک در بازه",checkCount)+
    commitmentSectionTile("loans","wallet","بدهی‌ها و مطالبات","مانده و سررسید وام‌ها",loansOpen.length)+
    commitmentSectionTile("goals","savings",T("goals.title"),"پیشرفت و برنامهٔ پس‌انداز",goalCount)+'</div>');
  h+=section("موعدهای پیش رو","تعهدات و اقساطی که هنوز تسویه نشده‌اند",
    nextItems.length?'<div class="list commit-list">'+nextItems.map(x=>x.html).join("")+'</div>':
    '<div class="finance-empty"><span class="finance-empty-icon">'+ic("check")+'</span><b>موعد پیش‌رویی ثبت نشده</b><small>در این بازه پرداخت یا دریافتیِ باز نداری.</small></div>');
  if(overdue.length) h+=section("نیازمند رسیدگی","تعهدهایی که از تاریخ سررسیدشان گذشته است",
    '<div class="list commit-list">'+overdue.slice(0,5).map(commitmentRow).join("")+'</div>'+
    (overdue.length>5?'<button class="planner-more" data-act="commitment-section" data-v="installments">نمایش همهٔ موارد عقب‌افتاده</button>':''));
  if(overdueLoans.length) h+='<button class="plan-alert-link" data-act="commitment-section" data-v="loans">'+
    ic("event")+'قسط عقب‌افتاده در '+commitmentCountLabel(overdueLoans.length)+' بدهی یا وام'+ic("left")+'</button>';
  h+='<p class="finance-footnote">ثبت برنامه یا سررسید به‌تنهایی موجودی حساب را تغییر نمی‌دهد. فقط با تأیید پرداخت یا دریافت، تراکنش مالی ثبت می‌شود.</p>';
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
  const commitmentPeriodLabel = commitmentPeriod().period === "range" ? rangeLabel(start,end) : commitmentMonthTitle(commitmentPeriod().anchor);
  h += '<div class="commit-period-strip"><button class="plan-period-button" data-act="commitment-period">'+ic("event")+
    '<b>'+esc(commitmentPeriodLabel)+'</b>'+"⌄"+'</button><span class="muted small">'+dayLabel(start)+' تا '+dayLabel(end)+'</span></div>';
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
    const groups = [...map.entries()].map(([groupId,rows]) => {
      rows.sort((a,b) => cmpDay(a.due,b.due) || (a.part||0)-(b.part||0));
      const first=rows[0], paid=rows.filter(x=>x.status==="done").length,
        open=rows.filter(x=>x.status==="open"), late=open.filter(x=>x.due<today()).length,
        paidAmount=rnd(rows.filter(x=>x.status==="done").reduce((n,x)=>n+x.amount,0)),
        leftAmount=rnd(open.reduce((n,x)=>n+x.amount,0));
      return {id:groupId,rows,first,paid,late,paidAmount,leftAmount,start:rows[0].due,end:rows[rows.length-1].due};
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
    pct=Math.round(paid/rows.length*100);
  const interestTotal=rnd(rows.reduce((n,x)=>n+(x.interestPart||0),0)), principal=first.principal||0;
  let h='<div class="installment-detail-summary"><div class="goal-detail-amount"><b>'+esc(money(amountPaid,first.currency))+
    '</b><span>پرداخت‌شده از '+esc(money(rnd(rows.reduce((n,x)=>n+x.amount,0)),first.currency))+'</span></div>'+
    '<div class="goal-progress"><i style="width:'+pct+'%"></i></div><div class="goal-detail-meta"><span>'+percent(pct)+
    '</span><span>'+commitmentCountLabel(open.length)+' قسط باقی‌مانده</span></div><div class="muted small">'+
    'شروع: '+dayLabel(rows[0].due)+' · پایان: '+dayLabel(rows[rows.length-1].due)+'</div>'+
    (first.scheduleMethod?'<div class="muted small">'+esc(commitmentMethodLabel(first.scheduleMethod))+(principal?' · اصل تسهیلات: '+esc(money(principal,first.currency)):'')+(interestTotal?' · مجموع سود محاسباتی: '+esc(money(interestTotal,first.currency)):'')+'</div>':'')+
    '</div><div class="sec">ریز اقساط</div><div class="list commit-list">'+rows.map(x=>commitmentRow(x)).join("")+'</div>';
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
function commitmentSchedulePlan(method, firstAmount, principal, annualRate, count, stepAmount) {
  const n = Math.max(1, Math.min(360, Math.floor(+count || 1))),
    first = rnd(+firstAmount || 0), p = rnd(+principal || 0), rate = Math.max(0, +annualRate || 0),
    step = rnd(+stepAmount || 0), monthlyRate = rate / 1200;
  if (method === "equal" || method === "manual") {
    if (!(first > 0)) return null;
    return Array.from({ length: n }, () => ({ amount: first, principalPart: 0, interestPart: 0, balanceAfter: 0 }));
  }
  if (method === "stepDown" || method === "stepUp") {
    if (!(first > 0) || !(step > 0)) return null;
    const rows = Array.from({ length: n }, (_, i) => ({ amount: rnd(first + (method === "stepDown" ? -1 : 1) * Math.floor(i / 12) * step), principalPart: 0, interestPart: 0, balanceAfter: 0 }));
    return rows.every(x => x.amount > 0) ? rows : null;
  }
  if (!(p > 0)) return null;
  let balance = p, payment = 0, flatInterest = 0;
  if (method === "annuity") payment = monthlyRate ? p * monthlyRate / (1 - Math.pow(1 + monthlyRate, -n)) : p / n;
  else if (method === "flat2400") { flatInterest = p * rate * (n + 1) / 2400; payment = (p + flatInterest) / n; }
  else if (method !== "equalPrincipal") return null;
  const rows = [];
  for (let i = 0; i < n; i++) {
    const interest = method === "flat2400" ? flatInterest / n : balance * monthlyRate,
      principalPart = i === n - 1 ? balance : method === "equalPrincipal" ? Math.min(balance, p / n) : Math.min(balance, payment - interest),
      amount = i === n - 1 ? principalPart + interest : method === "equalPrincipal" ? principalPart + interest : payment;
    balance = Math.max(0, rnd(balance - principalPart));
    rows.push({ amount: rnd(amount), principalPart: rnd(principalPart), interestPart: rnd(interest), balanceAfter: balance });
  }
  return rows;
}
const commitmentMethodLabel = method => ({ equal:"اقساط مساوی", manual:"برنامه دستی", stepDown:"پلکانی کاهشی سالانه", stepUp:"پلکانی افزایشی سالانه", annuity:"اقساط مساوی بانکی (آنیوتی)", flat2400:"سود ساده (فرمول ۲۴۰۰)", equalPrincipal:"اصل مساوی با سود مانده بدهی" }[method] || "اقساط مساوی");
function commitmentMonthsBetween(first, last) {
  if (!first || !last) return -1;
  const a=commitmentMonthKey(first).split("-").map(Number), b=commitmentMonthKey(last).split("-").map(Number);
  return (b[0]-a[0])*12+b[1]-a[1];
}
function commitmentMethodFieldsSync() {
  const method=$("#cm-method")?.value;
  document.querySelectorAll("[data-commitment-method]").forEach(el => { el.hidden=el.dataset.commitmentMethod!==method; });
  const label=$("#cm-amount-label"), amountField=$("#cm-amount-field");
  const calculated=["annuity","flat2400","equalPrincipal"].includes(method);
  if(label) label.textContent=method==="equal"?"مبلغ هر قسط":method==="manual"?"مبلغ پیشنهادی قسط اول":method==="stepDown"||method==="stepUp"?"مبلغ قسط اول":"مبلغ قسط اول";
  if(amountField) amountField.hidden=calculated;
}
function commitmentForm(kind, id) {
  const old = id ? commitment(id) : null;
  if (id && !old) return;
  const type = old ? old.kind : kind, grouped = !!(old && old.groupId),
    x = old || { kind:type, direction:"pay", title:"", person:"", amount:"", currency:S.settings.cur || currencies()[0] || "USD", due:today(), checkNo:"", bank:"", note:"", part:0, parts:0 };
  F = { kind:"commitmentf", id:id || "", type, i:x.icon || "event", e:x.iconEmoji || "", col:x.iconColor || "#0288d1", bankLogoId:x.bankLogoId || "", iSet:!!(x.icon || x.iconEmoji), cSet:!!x.iconColor };
  const curOptions = [...new Set([x.currency,...currencies()])].map(c => '<option value="' + esc(c) + '"' + (c===x.currency?" selected":"") + ">" + esc(formCurrencyLabel(c)) + "</option>").join("");
  let h = '<label class="field"><span>' + TH("commitments.titleField") + '</span><input id="cm-title" maxlength="60" value="' + esc(x.title) + '" placeholder="' + TH(type==="check"?"commitments.checkExample":"commitments.installmentExample") + '"></label>' +
    '<label class="field"><span>' + TH("commitments.direction") + '</span><select id="cm-direction"><option value="pay"' + (x.direction==="pay"?" selected":"") + ">" + TH("commitments.pay") + '</option><option value="receive"' + (x.direction==="receive"?" selected":"") + ">" + TH("commitments.receive") + "</option></select></label>" +
    '<label class="field"><span>' + TH("commitments.person") + '</span><input id="cm-person" maxlength="60" value="' + esc(x.person) + '" placeholder="' + TH("commitments.personHint") + '"></label>' +
    '<div class="row" style="gap:10px"><label class="field" id="cm-amount-field"><span id="cm-amount-label">' + (type==="installment"?(grouped?"مبلغ این قسط":"مبلغ قسط اول"):TH("common.amount")) + '</span><input id="cm-amount" inputmode="decimal" value="' + esc(x.amount===""?"":groupDigits(String(x.amount))) + '"></label><label class="field"><span>' + TH("common.currency") + '</span><select id="cm-currency"' + (grouped?" disabled":"") + ">" + curOptions + "</select></label></div>";
  if(type==="installment"){
    if(!grouped){
      const method=x.scheduleMethod||"equal", first=x.due||today(), count=Math.max(1,x.parts||12),
        last=x.lastDue||commitmentNextDue(first,count-1);
      h += '<div class="lbl">نشان و لوگوی وام</div>' + emblemEditor({i:F.i,e:F.e,c:F.col,logo:(BANK_BY_ID[F.bankLogoId]||{}).logo}) + commitmentBankLogoPicker() + '<label class="field"><span>روش محاسبه اقساط</span><select id="cm-method">' +
        [["equal","اقساط مساوی با مبلغ ثابت"],["stepDown","پلکانی کاهشی سالانه"],["stepUp","پلکانی افزایشی سالانه"],["annuity","اقساط مساوی بانکی (آنیوتی)"],["flat2400","سود ساده (فرمول ۲۴۰۰)"],["equalPrincipal","اصل مساوی با سود مانده بدهی"],["manual","برنامه دستی؛ مبلغ هر قسط را بعداً ویرایش می‌کنم"]].map(([v,l])=>'<option value="' + v + '"' + (method===v?" selected":"") + ">" + l + "</option>").join("") + "</select></label>" +
        '<div class="row" style="gap:10px"><label class="field"><span>تاریخ سررسید قسط اول</span>' + dateField("cm-first-date",first) + '</label><label class="field"><span>تاریخ سررسید قسط آخر</span>' + dateField("cm-last-date",last) + '</label></div>' +
        '<p class="hint" id="cm-count-hint">تعداد اقساط از فاصلهٔ تاریخ اول تا آخر، ماهانه محاسبه می‌شود.</p>' +
        '<div data-commitment-method="equal"><p class="hint">فقط مبلغ ثابت هر قسط را وارد کن.</p></div>' +
        '<div data-commitment-method="stepDown" hidden><label class="field"><span>مبلغ کاهش قسط در هر سال</span><input id="cm-step-down" inputmode="decimal" value="' + (x.stepAmount?esc(groupDigits(String(x.stepAmount))):"") + '" placeholder="مثلاً ۸٬۵۷۱٬۶۴۰"></label><p class="hint">مبلغ قسط هر ۱۲ ماه به همین اندازه کمتر می‌شود.</p></div>' +
        '<div data-commitment-method="stepUp" hidden><label class="field"><span>مبلغ افزایش قسط در هر سال</span><input id="cm-step-up" inputmode="decimal" value="' + (x.stepAmount?esc(groupDigits(String(x.stepAmount))):"") + '" placeholder="مثلاً ۱٬۰۰۰٬۰۰۰"></label><p class="hint">مبلغ قسط هر ۱۲ ماه به همین اندازه بیشتر می‌شود.</p></div>' +
        '<div data-commitment-method="annuity" hidden><label class="field"><span>اصل تسهیلات</span><input id="cm-principal-annuity" inputmode="decimal" value="' + (x.principal?esc(groupDigits(String(x.principal))):"") + '"></label><label class="field"><span>نرخ سود سالانه (درصد)</span><input id="cm-rate-annuity" inputmode="decimal" value="' + (x.annualRate!=null?esc(String(x.annualRate)):"") + '" placeholder="مثلاً ۱۸"></label></div>' +
        '<div data-commitment-method="flat2400" hidden><label class="field"><span>اصل تسهیلات</span><input id="cm-principal-flat" inputmode="decimal" value="' + (x.principal?esc(groupDigits(String(x.principal))):"") + '"></label><label class="field"><span>نرخ سود سالانه (درصد)</span><input id="cm-rate-flat" inputmode="decimal" value="' + (x.annualRate!=null?esc(String(x.annualRate)):"") + '" placeholder="مثلاً ۴"></label></div>' +
        '<div data-commitment-method="equalPrincipal" hidden><label class="field"><span>اصل تسهیلات</span><input id="cm-principal-equal" inputmode="decimal" value="' + (x.principal?esc(groupDigits(String(x.principal))):"") + '"></label><label class="field"><span>نرخ سود سالانه (درصد)</span><input id="cm-rate-equal" inputmode="decimal" value="' + (x.annualRate!=null?esc(String(x.annualRate)):"") + '" placeholder="مثلاً ۱۸"></label></div>' +
        '<div data-commitment-method="manual" hidden><p class="hint">مبلغ قسط اول برای ساخت پیش‌نویس لازم است؛ بعد از ساخت می‌توانی مبلغ هر قسط را جداگانه ویرایش کنی.</p></div>' +
        '<div class="field"><span>وضعیت پرداخت اقساط قبلی</span><select id="cm-paid-mode"><option value="none">هنوز قسطی پرداخت نشده</option><option value="date">پرداخت اقساط تا یک تاریخ مشخص</option><option value="count">تعداد مشخصی قسط پرداخت شده</option></select></div>' +
        '<div id="cm-paid-date-wrap" hidden><label class="field"><span>پرداخت‌شده تا تاریخ</span>' + dateField("cm-paid-date",today(),{max:today(),now:true}) + '</label></div>' +
        '<div id="cm-paid-count-wrap" hidden><label class="field"><span>تعداد اقساط پرداخت‌شده</span><input id="cm-paid-count" type="number" min="0" max="360" value="0"></label></div>' +
        '<p class="hint">اقساطی که قبلاً پرداخت‌شده علامت‌گذاری می‌شوند؛ برای آن‌ها تراکنش یا برداشت ساختگی از حساب ایجاد نمی‌شود.</p>';
    }
  }
  if(type==="installment"&&grouped) h += '<div class="lbl">نشان و لوگوی وام</div>' + emblemEditor({i:F.i,e:F.e,c:F.col,logo:(BANK_BY_ID[F.bankLogoId]||{}).logo}) + commitmentBankLogoPicker();
  if(type==="check") h += '<label class="field"><span>' + TH("commitments.dueDate") + "</span>" + dateField("cm-due",x.due) + "</label>" +
    '<div class="row" style="gap:10px"><label class="field"><span>' + TH("commitments.checkNo") + '</span><input id="cm-checkno" maxlength="40" value="' + esc(x.checkNo||"") + '"></label><label class="field"><span>' + TH("commitments.bank") + '</span><input id="cm-bank" maxlength="40" value="' + esc(x.bank||"") + '"></label></div>';
  h += '<label class="field"><span>' + TH("common.note") + '</span><input id="cm-note" maxlength="240" value="' + esc(x.note||"") + '"></label><div class="gap"></div><button class="btn" data-act="commitment-save">' + ic("check") + TH(old?"common.save":"common.add") + "</button>";
  openSheet(T(old?"commitments.edit":type==="check"?"commitments.newCheck":"commitments.newInstallment"),h);
  if(type==="installment"&&!grouped){
    commitmentMethodFieldsSync();
    const methodSelect=$("#cm-method");
    if(methodSelect) methodSelect.addEventListener("change",commitmentMethodFieldsSync);
    const mode=$("#cm-paid-mode"), dateWrap=$("#cm-paid-date-wrap"), countWrap=$("#cm-paid-count-wrap");
    if(mode){mode.addEventListener("change",()=>{dateWrap.hidden=mode.value!=="date";countWrap.hidden=mode.value!=="count";});}
  }
}
function commitmentSave() {
  if(!F || F.kind!=="commitmentf") return;
  const title=$("#cm-title").value.trim(), direction=$("#cm-direction").value, currency=$("#cm-currency").value,
    type=F.type, id=F.id, person=$("#cm-person").value.trim(), note=$("#cm-note").value.trim(), old=id?commitment(id):null;
  if(!title) return snack(T("commitments.needTitle"));
  if(type==="installment"&&!old){
    const method=$("#cm-method").value, firstDate=$("#cm-first-date").dataset.v||"", lastDate=$("#cm-last-date").dataset.v||"",
      monthSpan=commitmentMonthsBetween(firstDate,lastDate), count=monthSpan+1;
    if(!firstDate) return snack("تاریخ قسط اول را مشخص کن.");
    if(!lastDate) return snack("تاریخ قسط آخر را مشخص کن.");
    if(monthSpan<0) return snack("تاریخ قسط آخر نمی‌تواند قبل از قسط اول باشد.");
    if(count<1||count>360) return snack("فاصلهٔ تاریخ‌ها باید بین ۱ تا ۳۶۰ قسط ماهانه باشد.");
    if(commitmentNextDue(firstDate,count-1)!==lastDate) return snack("تاریخ قسط آخر با فاصلهٔ ماهانهٔ تاریخ اول هماهنگ نیست؛ تاریخ‌ها را بررسی کن.");
    const readAmount=fieldId=>{const el=$("#"+fieldId);return el?evalAmt(el.value):0;},
      amount=readAmount("cm-amount"),
      principal=readAmount("cm-principal-"+(method==="annuity"?"annuity":method==="flat2400"?"flat":"equal")),
      annualRate=readAmount("cm-rate-"+(method==="annuity"?"annuity":method==="flat2400"?"flat":"equal")),
      stepAmount=readAmount("cm-step-"+(method==="stepUp"?"up":"down"));
    let firstAmount=amount;
    if(method==="annuity"||method==="flat2400"||method==="equalPrincipal") firstAmount=0;
    const errors={
      equal: !(firstAmount>0)?"مبلغ هر قسط را وارد کن.":"",
      manual: !(firstAmount>0)?"مبلغ پیشنهادی قسط اول را وارد کن.":"",
      stepDown: !(firstAmount>0)?"مبلغ قسط اول را وارد کن.":!(stepAmount>0)?"مبلغ کاهش سالانه را وارد کن.":"",
      stepUp: !(firstAmount>0)?"مبلغ قسط اول را وارد کن.":!(stepAmount>0)?"مبلغ افزایش سالانه را وارد کن.":"",
      annuity: !(principal>0)?"اصل تسهیلات را وارد کن.":annualRate==null||annualRate<0?"نرخ سالانه را به‌درستی وارد کن.":"",
      flat2400: !(principal>0)?"اصل تسهیلات را وارد کن.":annualRate==null||annualRate<0?"نرخ سالانه را به‌درستی وارد کن.":"",
      equalPrincipal: !(principal>0)?"اصل تسهیلات را وارد کن.":annualRate==null||annualRate<0?"نرخ سالانه را به‌درستی وارد کن.":""
    };
    if(errors[method]) return snack(errors[method]);
    const plan=commitmentSchedulePlan(method,firstAmount,principal,annualRate,count,stepAmount);
    if(!plan) return snack(method==="stepDown"?"با این مبلغ کاهش، مبلغ یکی از اقساط صفر یا منفی می‌شود؛ مبلغ‌ها را اصلاح کن.":"با اطلاعات واردشده برنامهٔ اقساط قابل محاسبه نیست؛ فیلدهای همین روش را بررسی کن.");
    const mode=$("#cm-paid-mode").value, through=mode==="date"?($("#cm-paid-date").dataset.v||""):"";
    let paidCount=0;
    if(mode==="date"){
      if(!through) return snack("تاریخ آخرین پرداخت را مشخص کن.");
      paidCount=plan.filter((_,i)=>commitmentNextDue(firstDate,i)<=through).length;
    } else if(mode==="count"){
      paidCount=Number($("#cm-paid-count").value);
      if(!Number.isInteger(paidCount)||paidCount<0||paidCount>count) return snack("تعداد اقساط پرداخت‌شده باید بین صفر تا تعداد کل اقساط باشد.");
    }
    const groupId=newId(), now=Date.now(), common={kind:type,direction,title,person,currency,note,scheduleMethod:method,principal:principal||0,annualRate:annualRate||0,stepAmount:stepAmount||0,firstDue:firstDate,lastDue:lastDate,paidCount,icon:F.i||"event",iconEmoji:F.e||"",iconColor:F.cSet?F.col:"",bankLogoId:F.bankLogoId||""};
    const additions=plan.map((row,i)=>{
      const due=commitmentNextDue(firstDate,i), paid=i<paidCount;
      return {...common,id:newId(),groupId,due,part:i+1,parts:count,amount:row.amount,principalPart:row.principalPart,interestPart:row.interestPart,balanceAfter:row.balanceAfter,status:paid?"done":"open",
        ...(paid?{settledDate:due,statusHistory:[{status:"done",date:due,ts:now}]}:{})};
    });
    closeSheet(); withUndo(T("commitments.added"),()=>S.commitments.push(...additions)); return;
  }
  const amount=evalAmt($("#cm-amount").value),
    due=type==="check"?$("#cm-due").dataset.v:old.due;
  if(!(amount>0)) return snack(T("commitments.needAmount"));
  if(!due) return snack(T("commitments.needDate"));
  const common={kind:type,direction,title,person,amount,currency,due,status:"open",note,
    ...(type==="installment"?{icon:F.i||"event",iconEmoji:F.e||"",iconColor:F.cSet?F.col:"",bankLogoId:F.bankLogoId||""}:{})};
  if(type==="check") Object.assign(common,{checkNo:$("#cm-checkno").value.trim(),bank:$("#cm-bank").value.trim()});
  const item=old?{...old,...common,id:old.id}:{...common,id:newId()};
  closeSheet(); withUndo(T(id?"common.saved":"commitments.added"),()=>{if(old){const at=S.commitments.findIndex(c=>c.id===id);if(at>=0)S.commitments[at]=item;if(old.groupId){const logo={icon:item.icon,iconEmoji:item.iconEmoji,iconColor:item.iconColor,bankLogoId:item.bankLogoId};S.commitments.forEach(row=>{if(row.groupId===old.groupId)Object.assign(row,logo);});}}else S.commitments.push(item);});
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
  ].filter(Boolean).join(" · ");
  let h =
    '<div class="hero">' +
    (x.kind === "installment" ? '<div class="commitment-hero-emblem">' + emblem(commitmentEmblem(x), "em") + "</div>" : "") +
    '<div class="t">' + esc(meta) + '</div><div class="v">' + figHTML(money(x.amount, x.currency)) +
    '</div><div class="t">' + esc(commitmentStatusText(x)) + "</div></div>";
  if (x.scheduleMethod) h += '<p class="hint">' + esc(commitmentMethodLabel(x.scheduleMethod)) +
    (x.principal ? " · اصل تسهیلات: " + esc(money(x.principal,x.currency)) : "") +
    (x.interestPart ? " · سهم سود این قسط: " + esc(money(x.interestPart,x.currency)) : "") + "</p>";
  if (x.note) h += '<p class="hint">' + esc(x.note) + "</p>";
  if (x.statusHistory && x.statusHistory.length) {
    const labels = { open: "در انتظار", done: "تسویه‌شده", returned: "برگشتی", cancelled: "لغوشده" };
    h += '<div class="commit-history"><div class="sec">سوابق وضعیت</div>' +
      x.statusHistory.slice().sort((a,b)=>(a.ts||0)-(b.ts||0)).map(item =>
        '<div class="commit-history-row"><span>'+esc(labels[item.status] || item.status)+'</span><small>'+esc(dayLabel(item.date))+'</small></div>'
      ).join("") + '</div>';
  }
  let primary = "";
  if (x.kind === "installment") primary += '<button class="btn tonal" data-act="commitment-task" data-v="' + esc(x.id) + '">' + ic("event") + "افزودن کار یا یادآور</button>";
  if (x.status === "open") primary += '<button class="btn" data-act="commitment-settle" data-v="' + esc(x.id) + '">' +
    ic("check") + TH(x.direction === "pay" ? "commitments.markPaid" : "commitments.markReceived") + "</button>";
  if (x.status === "returned") primary += '<button class="btn tonal" data-act="commitment-reopen" data-v="' + esc(x.id) + '">' +
    ic("refresh") + TH("commitments.reopen") + "</button>";
  if (x.kind === "check" && x.direction === "receive" && x.status === "open") primary +=
    '<button class="btn tonal" data-act="commitment-return" data-v="' + esc(x.id) + '">' + ic("undo") + TH("commitments.markReturned") + "</button>";
  if (primary) h += '<div class="commitment-detail-actions"><div class="commitment-detail-primary">' + primary + "</div>";
  if (x.status !== "done" && x.status !== "cancelled") {
    h += '<div class="commitment-detail-management"><button class="btn text" data-act="commitment-edit" data-v="' +
      esc(x.id) + '">' + ic("edit") + TH("common.edit") + "</button>" +
      '<button class="btn danger" data-act="commitment-delete" data-v="' + esc(x.id) + '">' +
      ic("delete") + TH("common.delete") + "</button></div>";
  }
  if (primary) h += "</div>";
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
