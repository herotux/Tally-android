/*
 * planner.js — Personal action planning: tasks, habits, goal planning and financial follow-through.
 * Completing a task never settles a commitment or creates a ledger entry.
 */
"use strict";

let PLANNER_TAB = "today";
let PLANNER_CAL_DAY = today();
let PLANNER_CAL_MONTH = today();
let PLANNER_FORM = null;
const plannerTasks = () => S.tasks || (S.tasks = []);
const plannerHabits = () => S.habits || (S.habits = []);
const plannerEvents = () => S.events || (S.events = []);
const plannerEvent = id => plannerEvents().find(x => x.id === id);
const plannerTask = id => plannerTasks().find(x => x.id === id);
const plannerHabit = id => plannerHabits().find(x => x.id === id);
const plannerOpenTasks = () => plannerTasks().filter(x => x.status === "open");
const plannerDoneOn = (h, d) => (h.logs || []).includes(d);
const plannerLastDays = n => Array.from({length:n}, (_,i)=>addDays(today(), i-(n-1)));
const calendarDayNumber = d => String(jalaliCalendar() ? jalaliParts(d).day : parseISO(d).getDate());
const plannerTaskLabel = x => x.linkType === "goal"
  ? ((S.financialGoals || []).find(g=>g.id===x.linkId)||{}).name || "هدف حذف‌شده"
  : x.linkType === "commitment"
    ? ((S.commitments || []).find(c=>c.id===x.linkId)||{}).title || "تعهد مالی حذف‌شده"
    : x.linkType === "loan"
      ? ((S.loans || []).find(l=>l.id===x.linkId)||{}).person || "بدهی حذف‌شده"
      : "";
function plannerTaskRow(x) {
  const late = x.due && x.due < today(), when = x.due ? dayLabel(x.due)+(x.time ? " · "+x.time : "") : "بدون زمان‌بندی";
  const linked = plannerTaskLabel(x);
  return '<article class="planner-task'+(late?' is-late':'')+(x.status==="done"?' is-done':'')+'">'+
    '<button class="planner-check" data-act="planner-toggle" data-v="'+esc(x.id)+'" aria-label="'+(x.status==="done"?'بازگردانی کار':'انجام شد')+'">'+
    (x.status==="done" ? ic("check") : ic("checklist"))+'</button><button class="planner-task-main" data-act="planner-edit" data-v="'+esc(x.id)+'">'+
    '<b>'+esc(x.title)+'</b><small>'+esc(when)+(linked?' · '+esc(linked):'')+'</small></button>'+
    '<span class="planner-priority p'+x.priority+'">'+(x.priority===1?'کم':x.priority===3?'زیاد':'معمولی')+'</span></article>';
}
function plannerEventRow(x) {
  return '<article class="planner-task planner-event"><span class="planner-event-icon">'+ic("event")+'</span><button class="planner-task-main" data-act="planner-event-edit" data-v="'+esc(x.id)+'"><b>'+esc(x.title)+'</b><small>'+esc(dayLabel(x.date)+(x.time?" · "+x.time:""))+(x.note?" · "+esc(x.note):"")+'</small></button><button class="btn tonal small-btn" data-act="planner-event-toggle" data-v="'+esc(x.id)+'">'+(x.status==="done"?"برگزار شد":"انجام شد")+'</button></article>';
}
function plannerHabitCard(h) {
  const days=plannerLastDays(7), done=days.filter(d=>plannerDoneOn(h,d)).length, pct=Math.min(100,Math.round(done/h.targetPerWeek*100));
  return '<article class="planner-habit"><div class="planner-habit-head"><span class="planner-habit-icon">'+ic("schedule")+'</span><div><b>'+esc(h.title)+'</b><small>'+done+' از ۷ روز گذشته · هدف '+h.targetPerWeek+' روز در هفته</small></div>'+
    '<button class="btn tonal small-btn" data-act="habit-edit" data-v="'+esc(h.id)+'">ویرایش</button></div>'+
    '<div class="planner-week">'+days.map(d=>'<button class="'+(plannerDoneOn(h,d)?'hit':'')+'" data-act="habit-check" data-v="'+esc(h.id)+'" data-day="'+d+'"><i></i><small>'+esc(dayLabel(d))+'</small></button>').join("")+'</div>'+
    '<div class="goal-progress"><i style="width:'+pct+'%"></i></div></article>';
}
function plannerView() {
  const todayKey=today(), open=plannerOpenTasks(), done=plannerTasks().filter(x=>x.status==="done"),
    events=plannerEvents().filter(x=>x.status==="open"),
    overdue=open.filter(x=>x.due&&x.due<todayKey).sort((a,b)=>cmpDay(a.due,b.due)),
    todayItems=open.filter(x=>x.due===todayKey).sort((a,b)=>(a.time||"").localeCompare(b.time||"")),
    unscheduled=open.filter(x=>!x.due),
    todayEvents=events.filter(x=>x.date===todayKey).sort((a,b)=>(a.time||"").localeCompare(b.time||"")),
    upcomingEvents=events.filter(x=>x.date>todayKey).sort((a,b)=>cmpDay(a.date,b.date)).slice(0,3),
    upcoming=open.filter(x=>x.due>todayKey).sort((a,b)=>cmpDay(a.due,b.due)).slice(0,5),
    habits=plannerHabits(), activeHabits=habits.filter(x=>x.status!=="paused"),
    habitsDone=activeHabits.filter(x=>plannerDoneOn(x,todayKey)).length,
    week=plannerLastDays(7);
  const section=(title,body,action)=>'<section class="planner-section"><div class="planner-section-head"><h2>'+title+'</h2>'+(action||'')+'</div>'+body+'</section>';
  const empty=(title,detail,action)=>'<div class="planner-empty-card"><b>'+title+'</b><span>'+detail+'</span>'+(action||'')+'</div>';
  let h='<header class="appbar"><h1>کارها و یادآورها</h1>'+topIcons(false)+'</header>'+
    '<section class="planner-summary"><div class="planner-summary-main"><div><small>کارهای باقی‌مانده</small><b>'+open.length+'</b></div>'+
    '<span class="planner-summary-date">'+esc(dayName(todayKey))+'</span></div><div class="planner-summary-stats">'+
    '<div><small>عقب‌افتاده</small><b class="'+(overdue.length?'spent':'')+'">'+overdue.length+'</b></div>'+
    '<div><small>رویداد امروز</small><b>'+todayEvents.length+'</b></div>'+
    '<div><small>عادت انجام‌شده</small><b>'+habitsDone+' از '+activeHabits.length+'</b></div></div></section>'+
    '<div class="planner-tabs" role="tablist">'+[["today","امروز"],["calendar","تقویم مالی"],["tasks","کارها"],["events","رویدادها"],["habits","عادت‌ها"],["review","مرور هفته"]].map(([k,n])=>'<button role="tab" data-act="planner-tab" data-v="'+k+'"'+(PLANNER_TAB===k?' aria-current="page"':'')+'>'+n+'</button>').join("")+'</div>';
  if(PLANNER_TAB==="calendar") {
    const [ms,me]=commitmentMonthRange(PLANNER_CAL_MONTH), offset=(parseISO(ms).getDay()-S.settings.week+7)%7,
      days=Array.from({length:offset+daysBetween(ms,me)+1},(_,i)=>i<offset?"":addDays(ms,i-offset)),
      items=[];
    plannerTasks().filter(x=>x.status==="open"&&x.due).forEach(x=>items.push({date:x.due,type:"task",title:x.title,id:x.id,icon:"check",meta:"کار"}));
    plannerEvents().filter(x=>x.status==="open").forEach(x=>items.push({date:x.date,type:"event",title:x.title,id:x.id,icon:"event",meta:"رویداد"}));
    (S.commitments||[]).filter(x=>x.status==="open").forEach(x=>items.push({date:x.due,type:"commitment",title:x.title,id:x.id,icon:x.kind==="check"?"receipt":"schedule",meta:x.kind==="check"?"چک":"قسط"}));
    (S.loans||[]).forEach(x=>{const i=loanInfo(x);if(i.open&&i.nextDue)items.push({date:i.nextDue,type:"loan",title:loanWho(x),id:x.id,icon:"wallet",meta:"سررسید بدهی"});});
    const byDate=new Map();items.forEach(x=>byDate.set(x.date,(byDate.get(x.date)||0)+1));
    const weekNames=["یکشنبه","دوشنبه","سه‌شنبه","چهارشنبه","پنجشنبه","جمعه","شنبه"], weekLabels=Array.from({length:7},(_,i)=>weekNames[(S.settings.week+i)%7]);
    const cells=days.map(d=>d?'<button class="planner-cal-day'+(d===PLANNER_CAL_DAY?" selected":"")+(d===today()?" today":"")+'" data-act="planner-calendar-day" data-v="'+d+'"><b>'+esc(calendarDayNumber(d))+'</b>'+(byDate.has(d)?'<i>'+byDate.get(d)+'</i>':'')+'</button>':'<span class="planner-cal-blank"></span>').join("");
    const selected=items.filter(x=>x.date===PLANNER_CAL_DAY).sort((a,b)=>a.type.localeCompare(b.type));
    const rows=selected.map(x=>'<button class="planner-cal-item" data-act="planner-calendar-open" data-v="'+esc(x.type+"|"+x.id)+'"><span>'+ic(x.icon)+'</span><span><b>'+esc(x.title)+'</b><small>'+esc(x.meta)+'</small></span>'+ic("left")+'</button>').join("");
    const monthTitle=commitmentMonthTitle(PLANNER_CAL_MONTH);
    h+='<section class="planner-calendar"><div class="planner-calendar-head"><button class="icon" data-act="planner-calendar-shift" data-v="-1" aria-label="ماه قبل">'+ic("right")+'</button><b>'+esc(monthTitle)+'</b><button class="icon" data-act="planner-calendar-shift" data-v="1" aria-label="ماه بعد">'+ic("left")+'</button></div><div class="planner-cal-week">'+weekLabels.map(x=>'<span>'+x.slice(0,1)+'</span>').join("")+'</div><div class="planner-cal-grid">'+cells+'</div></section>'+
      section("برنامهٔ "+dayLabel(PLANNER_CAL_DAY),rows?'<div class="planner-cal-list">'+rows+'</div>':empty("موردی برای این روز نیست","برای این روز کار، رویداد یا سررسید مالی ثبت نشده است."),"");
  } else if(PLANNER_TAB==="today") {
    h+='<div class="planner-actions"><button class="btn" data-act="planner-new">'+ic("add")+' کار جدید</button><button class="btn tonal" data-act="habit-new">'+ic("add")+' عادت جدید</button></div>';
    if(overdue.length) h+=section('نیازمند رسیدگی','<div class="planner-list">'+overdue.slice(0,4).map(plannerTaskRow).join("")+'</div>'+
      (overdue.length>4?'<button class="planner-more" data-act="planner-tab" data-v="tasks">نمایش همهٔ '+overdue.length+' کار عقب‌افتاده</button>':''),'');
    else h+=section('وضعیت کارهای عقب‌افتاده',empty('کاری عقب نیفتاده','همهٔ کارها به‌روز هستند؛ همین روند را حفظ کن.'),'');
    h+=section('برنامهٔ امروز',todayItems.length?'<div class="planner-list">'+todayItems.map(plannerTaskRow).join("")+'</div>':
      empty('برای امروز کاری ثبت نشده','اگر کاری داری، همین‌جا زمان‌بندی‌اش کن.','<button class="btn tonal small-btn" data-act="planner-new">افزودن کار امروز</button>'),
      '<button class="planner-text-action" data-act="planner-tab" data-v="tasks">همهٔ کارها</button>');
    h+=section('رویدادهای امروز',todayEvents.length?'<div class="planner-list">'+todayEvents.map(plannerEventRow).join("")+'</div>':
      empty('رویدادی برای امروز نداری','قرارها و رویدادهای مهمت را ثبت کن.','<button class="btn tonal small-btn" data-act="planner-event-new">افزودن رویداد</button>'),
      '<button class="planner-text-action" data-act="planner-tab" data-v="events">همهٔ رویدادها</button>');
    if(upcoming.length) h+=section('روزهای پیش رو','<div class="planner-list">'+upcoming.map(plannerTaskRow).join("")+'</div>','');
    if(upcomingEvents.length) h+=section('رویدادهای آینده','<div class="planner-list">'+upcomingEvents.map(plannerEventRow).join("")+'</div>','');
    if(unscheduled.length) h+=section('کارهای بدون زمان‌بندی','<div class="planner-list">'+unscheduled.slice(0,3).map(plannerTaskRow).join("")+'</div>','');
    if(activeHabits.length) h+=section('عادت‌های امروز','<div class="planner-habit-grid">'+activeHabits.slice(0,2).map(plannerHabitCard).join("")+'</div>',
      '<button class="planner-text-action" data-act="planner-tab" data-v="habits">همهٔ عادت‌ها</button>');
  } else if(PLANNER_TAB==="tasks") {
    h+='<div class="planner-actions"><button class="btn" data-act="planner-new">'+ic("add")+' افزودن کار</button></div>'+
      section('کارهای باز',open.length?'<div class="planner-list">'+open.slice().sort((a,b)=>(a.due||"9999").localeCompare(b.due||"9999")).map(plannerTaskRow).join("")+'</div>':
      empty('فهرست کارها خالی است','کارهای مهمت را ثبت و اولویت‌بندی کن.','<button class="btn tonal small-btn" data-act="planner-new">ساخت اولین کار</button>'),'')+
      section('انجام‌شده‌ها',done.length?'<div class="planner-list">'+done.slice().sort((a,b)=>b.updatedAt-a.updatedAt).slice(0,20).map(plannerTaskRow).join("")+'</div>':
      empty('هنوز کاری تکمیل نشده','پس از انجام کارها، سابقهٔ آن‌ها اینجا می‌ماند.'),'');
  } else if(PLANNER_TAB==="events") {
    const finished=plannerEvents().filter(x=>x.status==="done");
    h+='<div class="planner-actions"><button class="btn" data-act="planner-event-new">'+ic("add")+' افزودن رویداد</button></div>'+
      section('رویدادهای پیش رو',events.length?'<div class="planner-list">'+events.slice().sort((a,b)=>cmpDay(a.date,b.date)).map(plannerEventRow).join("")+'</div>':
      empty('رویدادی ثبت نشده','قرارها، پیگیری‌ها و زمان‌های مهمت را یک‌جا نگه دار.','<button class="btn tonal small-btn" data-act="planner-event-new">ثبت اولین رویداد</button>'),'')+
      (finished.length?section('رویدادهای برگزارشده','<div class="planner-list">'+finished.slice().sort((a,b)=>b.updatedAt-a.updatedAt).map(plannerEventRow).join("")+'</div>',''):'');
  } else if(PLANNER_TAB==="habits") {
    h+='<div class="planner-actions"><button class="btn" data-act="habit-new">'+ic("add")+' عادت جدید</button></div>'+
      (habits.length?'<div class="planner-habit-grid">'+habits.map(plannerHabitCard).join("")+'</div>':
      empty('هنوز عادتی نساخته‌ای','یک عادت کوچک و قابل‌تکرار انتخاب کن و پیشرفتش را ثبت کن.','<button class="btn tonal small-btn" data-act="habit-new">ساخت اولین عادت</button>'));
  } else {
    const total=week.length*activeHabits.length, checked=activeHabits.reduce((n,x)=>n+week.filter(d=>plannerDoneOn(x,d)).length,0),
      weekTasks=plannerTasks().filter(x=>x.status==="done"&&x.updatedAt>=Date.now()-7*86400000),
      pct=total?Math.round(checked/total*100):0;
    h+='<section class="planner-review"><div class="planner-review-head"><div><small>پیشرفت عادت‌ها در ۷ روز گذشته</small><b>'+pct+'٪</b></div>'+
      '<div><small>کارهای تکمیل‌شده</small><b>'+weekTasks.length+'</b></div></div>'+
      '<div class="goal-progress"><i style="width:'+pct+'%"></i></div>'+
      (activeHabits.length?'<div class="planner-review-habits">'+activeHabits.map(x=>'<div><span>'+esc(x.title)+'</span><b>'+week.filter(d=>plannerDoneOn(x,d)).length+' از ۷</b></div>').join("")+'</div>':
      '<p>برای مشاهدهٔ روند عادت‌ها، ابتدا یک عادت تعریف کن.</p>')+
      '<p>مرور هفتگی برای دیدن روند و انتخاب یک تغییر کوچک است؛ نه سرزنش بابت روزهای ازدست‌رفته.</p></section>';
  }
  return h;
}
function plannerEventForm(id) {
  const old=id?plannerEvent(id):null; if(id&&!old)return;
  const x=old||{title:"",note:"",date:today(),time:"09:00",remind:true,status:"open",linkId:""};
  PLANNER_FORM={eventId:id||""};
  const links='<option value="">بدون پیوند</option>'+
    (S.commitments||[]).filter(c=>c.status==="open").map(c=>'<option value="'+esc(c.id)+'"'+(x.linkId===c.id?' selected':'')+'>'+esc(c.title)+'</option>').join("")+
    (S.loans||[]).filter(l=>loanInfo(l).open).map(l=>'<option value="'+esc(l.id)+'"'+(x.linkId===l.id?' selected':'')+'>بدهی: '+esc(loanWho(l))+'</option>').join("");
  openSheet(old?"ویرایش رویداد":"رویداد جدید",'<div class="planner-form"><label class="field"><span>عنوان رویداد</span><input id="pe-title" maxlength="100" value="'+esc(x.title)+'"></label>'+
    '<label class="field"><span>توضیحات</span><textarea id="pe-note" maxlength="500">'+esc(x.note||"")+'</textarea></label>'+
    '<label class="field"><span>تاریخ</span>'+dateField("pe-date",x.date)+'</label>'+
    '<label class="field"><span>ساعت</span><input id="pe-time" type="time" value="'+esc(x.time||"09:00")+'"></label>'+
    '<label class="planner-switch"><input id="pe-remind" type="checkbox"'+(x.remind?' checked':'')+'> یادآوری رویداد</label>'+
    '<label class="field"><span>پیوند به قسط، چک یا بدهی</span><select id="pe-link">'+links+'</select></label>'+
    '<p class="planner-form-note">یادآوری رویداد مستقل از ثبت پرداخت یا دریافت مالی است.</p><button class="btn primary" data-act="planner-event-save">ذخیره رویداد</button>'+
    (old?'<button class="btn text danger" data-act="planner-event-delete" data-v="'+esc(old.id)+'">حذف رویداد</button>':'')+'</div>');
}
function plannerEventSave() {
  if(!PLANNER_FORM)return;
  const title=$("#pe-title").value.trim(),date=$("#pe-date").dataset.v||"",time=$("#pe-time").value||"09:00",
    remind=$("#pe-remind").checked,raw=$("#pe-link").value;
  if(!title)return snack("عنوان رویداد را وارد کن.");
  if(!date)return snack("تاریخ رویداد را مشخص کن.");
  const cm=(S.commitments||[]).find(x=>x.id===raw),loanItem=(S.loans||[]).find(x=>x.id===raw),
    old=PLANNER_FORM.eventId&&plannerEvent(PLANNER_FORM.eventId),now=Date.now();
  const item={...(old||{}),id:old?old.id:newId(),title:title.slice(0,100),note:$("#pe-note").value.trim().slice(0,500),
    date,time,remind,status:old?old.status:"open",linkType:cm?"commitment":loanItem?"loan":"",linkId:cm?cm.id:loanItem?loanItem.id:"",
    createdAt:old?old.createdAt:now,updatedAt:now};
  if(old)Object.assign(old,item);else plannerEvents().push(item);
  PLANNER_FORM=null;closeSheet();commit();if(remind)askNotify();snack(old?"رویداد ویرایش شد":"رویداد ثبت شد");
}
function plannerEventToggle(id) { const x=plannerEvent(id);if(!x)return;x.status=x.status==="done"?"open":"done";x.updatedAt=Date.now();commit(); }
function plannerEventDelete(id) { const x=plannerEvent(id); if(!x)return; askDialog("حذف رویداد؟","فقط رویداد و یادآوری آن حذف می‌شود؛ اطلاعات مالی تغییر نمی‌کند. پس از حذف امکان بازگردانی کوتاه‌مدت وجود دارد.","حذف",()=>{closeSheet();withUndo("رویداد حذف شد",()=>{S.events=S.events.filter(e=>e.id!==id);});},{cancel:T("common.cancel"),danger:true}); }

function plannerForm(id, seed) {
  const old=id?plannerTask(id):null;
  if(id&&!old)return;
  const x=old||Object.assign({title:"",note:"",due:"",time:"09:00",priority:2,remind:false,linkType:"",linkId:""},seed||{});
  PLANNER_FORM={id:id||""};
  const lockedCommitment=!!(!old&&seed&&seed.linkType==="commitment"&&seed.linkId),
    linkedCommitment=lockedCommitment?commitment(seed.linkId):null;
  const goals=(S.financialGoals||[]).filter(g=>g.status!=="completed").map(g=>'<option value="' + esc(g.id) + '"' + (x.linkType==="goal"&&x.linkId===g.id?" selected":"") + '>هدف: ' + esc(g.name) + "</option>").join("");
  const commitments=(S.commitments||[]).filter(c=>c.status==="open").map(c=>'<option value="' + esc(c.id) + '"' + (x.linkType==="commitment"&&x.linkId===c.id?" selected":"") + '>' + esc(c.title) + " · " + esc(dayLabel(c.due)) + "</option>").join("");
  const loans=(S.loans||[]).filter(l=>loanInfo(l).open).map(l=>'<option value="' + esc(l.id) + '"' + (x.linkType==="loan"&&x.linkId===l.id?" selected":"") + '>بدهی: ' + esc(loanWho(l)) + "</option>").join("");
  const links='<option value="">بدون پیوند</option>'+goals+commitments+loans;
  const linkField=lockedCommitment&&linkedCommitment ? '<div class="planner-form-note">پیوند خودکار به قسط «' + esc(linkedCommitment.title) + '» · سررسید ' + esc(dayLabel(linkedCommitment.due)) + "</div><input type=\"hidden\" id=\"pl-link\" value=\"" + esc(linkedCommitment.id) + "\">" : '<label class="field"><span>پیوند به هدف یا تعهد مالی</span><select id="pl-link" data-old="' + esc(x.linkType||"") + "|" + esc(x.linkId||"") + '">' + links + "</select></label>";
  const h='<div class="planner-form"><label class="field"><span>عنوان کار</span><input id="pl-title" maxlength="100" value="' + esc(x.title) + '" placeholder="مثلاً تماس با بانک"></label>' +
    '<label class="field"><span>توضیحات</span><textarea id="pl-note" maxlength="500">' + esc(x.note||"") + "</textarea></label>" +
    '<label class="field"><span>تاریخ انجام</span>' + dateField("pl-date",x.due||"",{opt:true,none:"بدون تاریخ"}) + "</label>" +
    '<label class="field"><span>ساعت یادآوری</span><input id="pl-time" type="time" value="' + esc(x.time||"09:00") + '"></label>' +
    '<label class="planner-switch"><input id="pl-remind" type="checkbox"' + (x.remind?" checked":"") + '> یادآوری در زمان تعیین‌شده</label>' +
    '<label class="field"><span>اولویت</span><select id="pl-priority"><option value="1"' + (x.priority===1?" selected":"") + '>کم</option><option value="2"' + (x.priority===2?" selected":"") + '>معمولی</option><option value="3"' + (x.priority===3?" selected":"") + '>زیاد</option></select></label>' + linkField +
    '<p class="planner-form-note">انجام این کار فقط وضعیت کار را تغییر می‌دهد؛ پرداخت قسط، تسویهٔ چک یا ثبت تراکنش مالی فقط از بخش مالی و با تأیید جداگانه انجام می‌شود.</p>' +
    '<button class="btn primary" data-act="planner-save">' + (old?"ذخیره تغییرات":"افزودن کار") + "</button>" +
    (old?'<button class="btn text danger" data-act="planner-delete" data-v="' + esc(old.id) + '">حذف کار</button>':"") + "</div>";
  openSheet(old?"ویرایش کار":lockedCommitment?"کار یا یادآور قسط":"کار جدید",h);
  const sel=$("#pl-link"); if(sel) sel.value=x.linkId||"";
}
function plannerCommitmentTask(id) {
  const x=commitment(id); if(!x)return;
  plannerForm("",{title:"پیگیری قسط: "+x.title,note:"",due:x.due,time:"09:00",priority:2,remind:true,linkType:"commitment",linkId:x.id});
}
function plannerSave() {
  if(!PLANNER_FORM)return;
  const title=$("#pl-title").value.trim(), due=$("#pl-date").dataset.v||"", time=$("#pl-time").value||"09:00",
    remind=$("#pl-remind").checked, raw=$("#pl-link").value, priority=+$("#pl-priority").value;
  if(!title)return snack("عنوان کار را وارد کن.");
  if(remind&&!due)return snack("برای یادآوری، ابتدا تاریخ انجام را مشخص کن.");
  const goal=(S.financialGoals||[]).find(g=>g.id===raw), cm=(S.commitments||[]).find(c=>c.id===raw), loanItem=(S.loans||[]).find(l=>l.id===raw),
    old=PLANNER_FORM.id&&plannerTask(PLANNER_FORM.id), now=Date.now();
  const item={...(old||{}),id:old?old.id:newId(),title:title.slice(0,100),note:$("#pl-note").value.trim().slice(0,500),
    due,time,remind,priority:[1,2,3].includes(priority)?priority:2,status:old?old.status:"open",
    linkType:goal?"goal":cm?"commitment":loanItem?"loan":"",linkId:goal?goal.id:cm?cm.id:loanItem?loanItem.id:"",createdAt:old?old.createdAt:now,updatedAt:now};
  closeSheet(); if(old)Object.assign(old,item);else plannerTasks().push(item);
  PLANNER_FORM=null; commit(); if(remind)askNotify(); snack(old?"کار ویرایش شد":"کار اضافه شد");
}
function plannerToggle(id) {
  const x=plannerTask(id); if(!x)return;
  x.status=x.status==="done"?"open":"done"; x.updatedAt=Date.now();
  commit(); snack(x.status==="done"?"کار انجام‌شده ثبت شد":"کار به فهرست بازگشت");
}
function plannerDelete(id) {
  const x=plannerTask(id); if(!x)return;
  askDialog("حذف کار؟","این کار از برنامه حذف می‌شود. اطلاعات مالی مرتبط دست‌نخورده می‌ماند و پس از حذف می‌توانی آن را بازگردانی کنی.","حذف",()=>{
    closeSheet(); withUndo("کار حذف شد",()=>{S.tasks=S.tasks.filter(t=>t.id!==id);});
  },{cancel:T("common.cancel"),danger:true});
}
function habitForm(id) {
  const old=id?plannerHabit(id):null; if(id&&!old)return;
  const h=old||{title:"",targetPerWeek:5,status:"active"};
  PLANNER_FORM={habitId:id||""};
  openSheet(old?"ویرایش عادت":"عادت جدید",'<div class="planner-form"><label class="field"><span>نام عادت</span><input id="ph-title" maxlength="70" value="'+esc(h.title)+'" placeholder="مثلاً ۲۰ دقیقه پیاده‌روی"></label>'+
    '<label class="field"><span>هدف هفتگی</span><select id="ph-target">'+[1,2,3,4,5,6,7].map(n=>'<option value="'+n+'"'+(h.targetPerWeek===n?' selected':'')+'>'+n+' روز در هفته</option>').join("")+'</select></label>'+
    '<button class="btn primary" data-act="habit-save">ذخیره</button>'+(old?'<button class="btn text" data-act="habit-pause" data-v="'+esc(old.id)+'">'+(old.status==="paused"?"ادامه عادت":"توقف موقت")+'</button><button class="btn text danger" data-act="habit-delete" data-v="'+esc(old.id)+'">حذف عادت</button>':'')+'</div>');
}
function habitSave() {
  if(!PLANNER_FORM)return;
  const title=$("#ph-title").value.trim(), targetPerWeek=+$("#ph-target").value, id=PLANNER_FORM.habitId;
  if(!title)return snack("نام عادت را وارد کن.");
  const old=id&&plannerHabit(id), now=Date.now(), item={...(old||{}),id:old?old.id:newId(),title:title.slice(0,70),targetPerWeek,
    status:old?old.status:"active",logs:old?old.logs:[],createdAt:old?old.createdAt:now,updatedAt:now};
  if(old)Object.assign(old,item);else plannerHabits().push(item);
  PLANNER_FORM=null;closeSheet();commit();snack("عادت ذخیره شد");
}
function habitCheck(id,day) {
  const h=plannerHabit(id); if(!h||h.status==="paused")return;
  h.logs=h.logs||[]; h.logs=h.logs.includes(day)?h.logs.filter(d=>d!==day):[...h.logs,day].sort();
  h.updatedAt=Date.now(); commit();
}
function habitPause(id) { const h=plannerHabit(id);if(!h)return;h.status=h.status==="paused"?"active":"paused";h.updatedAt=Date.now();commit(); }
function habitDelete(id) { const h=plannerHabit(id); if(!h)return; askDialog("حذف عادت؟","با حذف عادت، همهٔ روزهای ثبت‌شدهٔ آن هم پاک می‌شود. پس از حذف می‌توانی عادت و سابقه‌اش را بازگردانی.","حذف",()=>{closeSheet();withUndo("عادت و سابقهٔ آن حذف شد",()=>{S.habits=S.habits.filter(x=>x.id!==id);});},{cancel:T("common.cancel"),danger:true}); }
function goalWoopForm(id) {
  const g=(S.financialGoals||[]).find(x=>x.id===id);if(!g)return;
  PLANNER_FORM={woopId:id};
  openSheet("برنامهٔ رسیدن به هدف",'<div class="planner-form"><p class="planner-form-note">هدف را به نتیجهٔ روشن، مانع واقعی و یک برنامهٔ «اگر… آنگاه…» تبدیل کن.</p>'+
    '<label class="field"><span>خواستهٔ من چیست؟</span><textarea id="wo-wish" maxlength="300">'+esc(g.wish||g.name)+'</textarea></label>'+
    '<label class="field"><span>اگر به آن برسم چه نتیجه‌ای دارد؟</span><textarea id="wo-outcome" maxlength="300">'+esc(g.outcome||"")+'</textarea></label>'+
    '<label class="field"><span>مهم‌ترین مانع درونی من چیست؟</span><textarea id="wo-obstacle" maxlength="300">'+esc(g.obstacle||"")+'</textarea></label>'+
    '<label class="field"><span>اگر این مانع پیش آمد، چه می‌کنم؟</span><textarea id="wo-plan" maxlength="300">'+esc(g.ifThen||"")+'</textarea></label>'+
    '<button class="btn primary" data-act="woop-save">ذخیره برنامه</button></div>');
}
function goalWoopSave() {
  if(!PLANNER_FORM)return; const g=(S.financialGoals||[]).find(x=>x.id===PLANNER_FORM.woopId);if(!g)return;
  g.wish=$("#wo-wish").value.trim();g.outcome=$("#wo-outcome").value.trim();g.obstacle=$("#wo-obstacle").value.trim();g.ifThen=$("#wo-plan").value.trim();g.updatedAt=Date.now();
  PLANNER_FORM=null;closeSheet();commit();snack("برنامهٔ هدف ذخیره شد");
}
