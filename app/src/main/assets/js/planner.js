/*
 * planner.js — Personal action planning: tasks, habits, goal planning and financial follow-through.
 * Completing a task never settles a commitment or creates a ledger entry.
 */
"use strict";

let PLANNER_TAB = "today";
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
    (x.status==="done" ? ic("check") : "")+'</button><button class="planner-task-main" data-act="planner-edit" data-v="'+esc(x.id)+'">'+
    '<b>'+esc(x.title)+'</b><small>'+esc(when)+(linked?' · '+esc(linked):'')+'</small></button>'+
    '<span class="planner-priority p'+x.priority+'">'+(x.priority===1?'کم':x.priority===3?'زیاد':'معمولی')+'</span></article>';
}
function plannerEventRow(x) {
  return '<article class="planner-task planner-event"><span class="planner-event-icon">'+ic("event")+'</span><button class="planner-task-main" data-act="planner-event-edit" data-v="'+esc(x.id)+'"><b>'+esc(x.title)+'</b><small>'+esc(dayLabel(x.date)+(x.time?" · "+x.time:""))+(x.note?" · "+esc(x.note):"")+'</small></button><button class="btn tonal small-btn" data-act="planner-event-toggle" data-v="'+esc(x.id)+'">'+(x.status==="done"?"برگزار شد":"انجام شد")+'</button></article>';
}
function plannerHabitCard(h) {
  const days=plannerLastDays(7), done=days.filter(d=>plannerDoneOn(h,d)).length, pct=Math.min(100,Math.round(done/h.targetPerWeek*100));
  return '<article class="planner-habit"><div class="planner-habit-head"><div><b>'+esc(h.title)+'</b><small>'+done+' از ۷ روز گذشته · هدف '+h.targetPerWeek+' روز در هفته</small></div>'+
    '<button class="btn tonal small-btn" data-act="habit-edit" data-v="'+esc(h.id)+'">ویرایش</button></div>'+
    '<div class="planner-week">'+days.map(d=>'<button class="'+(plannerDoneOn(h,d)?'hit':'')+'" data-act="habit-check" data-v="'+esc(h.id)+'" data-day="'+d+'"><i></i><small>'+esc(dayLabel(d))+'</small></button>').join("")+'</div>'+
    '<div class="goal-progress"><i style="width:'+pct+'%"></i></div></article>';
}
function plannerView() {
  const open=plannerOpenTasks(), done=plannerTasks().filter(x=>x.status==="done"), events=plannerEvents().filter(x=>x.status==="open"),
    overdue=open.filter(x=>x.due && x.due<today()).sort((a,b)=>cmpDay(a.due,b.due)),
    todayItems=open.filter(x=>x.due===today()).sort((a,b)=>a.time.localeCompare(b.time)),
    todayEvents=events.filter(x=>x.date===today()).sort((a,b)=>a.time.localeCompare(b.time)),
    upcomingEvents=events.filter(x=>x.date>today()).sort((a,b)=>cmpDay(a.date,b.date)).slice(0,5),
    upcoming=open.filter(x=>x.due>today()).sort((a,b)=>cmpDay(a.due,b.due)).slice(0,8),
    week=plannerLastDays(7), habits=plannerHabits();
  let h='<header class="appbar"><h1>برنامه و اقدام</h1>'+topIcons(false)+'</header>'+
    '<section class="planner-hero"><div><small>کارهای باز</small><b>'+open.length+'</b></div><div><small>عقب‌افتاده</small><b class="'+(overdue.length?'spent':'')+'">'+overdue.length+'</b></div><div><small>عادت‌ها</small><b>'+habits.length+'</b></div></section>'+
    '<div class="planner-tabs">'+[["today","امروز"],["tasks","کارها"],["events","رویدادها"],["habits","عادت‌ها"],["review","مرور هفته"]].map(([k,n])=>'<button data-act="planner-tab" data-v="'+k+'"'+(PLANNER_TAB===k?' aria-current="page"':'')+'>'+n+'</button>').join("")+'</div>';
  if(PLANNER_TAB==="today") {
    h+='<div class="planner-actions"><button class="btn" data-act="planner-new">'+ic("add")+' کار جدید</button><button class="btn tonal" data-act="habit-new">'+ic("add")+' عادت جدید</button></div>';
    h+='<div class="sec">عقب‌افتاده</div>'+(overdue.length?overdue.map(plannerTaskRow).join(""):'<div class="planner-empty">کاری عقب نیفتاده؛ همین روند را حفظ کن.</div>');
    h+='<div class="sec">امروز</div>'+(todayItems.length?todayItems.map(plannerTaskRow).join(""):'<div class="planner-empty">برای امروز کاری ثبت نشده است.</div>');
    h+='<div class="sec">رویدادهای امروز</div>'+(todayEvents.length?todayEvents.map(plannerEventRow).join(""):'<div class="planner-empty">رویدادی برای امروز ثبت نشده است.</div>');
    h+='<div class="sec">روزهای آینده</div>'+(upcoming.length?upcoming.map(plannerTaskRow).join(""):'<div class="planner-empty">کار زمان‌بندی‌شده‌ای در آینده نداری.</div>');
    if(upcomingEvents.length) h+='<div class="sec">رویدادهای آینده</div>'+upcomingEvents.map(plannerEventRow).join("");
    if(habits.length) h+='<div class="sec">عادت‌های امروز</div>'+habits.filter(x=>x.status!=="paused").map(plannerHabitCard).join("");
  } else if(PLANNER_TAB==="tasks") {
    h+='<div class="planner-actions"><button class="btn" data-act="planner-new">'+ic("add")+' افزودن کار</button></div>'+
      '<div class="sec">کارهای باز</div>'+(open.length?open.slice().sort((a,b)=>(a.due||"9999").localeCompare(b.due||"9999")).map(plannerTaskRow).join(""):'<div class="planner-empty">فهرست کارها خالی است.</div>')+
      '<div class="sec">انجام‌شده‌ها</div>'+(done.length?done.slice().sort((a,b)=>b.updatedAt-a.updatedAt).slice(0,20).map(plannerTaskRow).join(""):'<div class="planner-empty">هنوز کاری تکمیل نشده است.</div>');
  } else if(PLANNER_TAB==="events") {
    const allEvents=plannerEvents(), finished=allEvents.filter(x=>x.status==="done");
    h+='<div class="planner-actions"><button class="btn" data-act="planner-event-new">'+ic("add")+' افزودن رویداد</button></div>'+
      (events.length?events.slice().sort((a,b)=>cmpDay(a.date,b.date)).map(plannerEventRow).join(""):'<div class="planner-empty">رویدادی ثبت نشده است.</div>')+
      (finished.length?'<div class="sec">رویدادهای برگزارشده</div>'+finished.slice().sort((a,b)=>b.updatedAt-a.updatedAt).map(plannerEventRow).join(""):'');
  } else if(PLANNER_TAB==="habits") {
    h+='<div class="planner-actions"><button class="btn" data-act="habit-new">'+ic("add")+' عادت جدید</button></div>'+
      (habits.length?habits.map(plannerHabitCard).join(""):'<div class="planner-empty">برای ساختن یک عادت کوچک و قابل‌تکرار شروع کن.</div>');
  } else {
    const total=week.length*habits.length, checked=habits.reduce((n,x)=>n+week.filter(d=>plannerDoneOn(x,d)).length,0),
      weekTasks=plannerTasks().filter(x=>x.status==="done"&&x.updatedAt>=Date.now()-7*86400000);
    h+='<section class="planner-review"><div class="planner-review-score"><small>پیشرفت عادت‌ها در ۷ روز گذشته</small><b>'+ (total?Math.round(checked/total*100):0)+'٪</b><span>'+checked+' ثبت از '+total+' فرصت</span></div>'+
      '<div class="goal-progress"><i style="width:'+(total?checked/total*100:0)+'%"></i></div><div class="planner-review-score"><small>کارهای تکمیل‌شده در این هفته</small><b>'+weekTasks.length+'</b></div>'+
      '<p>به‌جای سرزنش خودت، ببین چه چیزی کمک کرد پیش بروی و چه مانعی تکرار شد. برای هفتهٔ بعد فقط یک تغییر کوچک انتخاب کن.</p></section>';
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
function plannerEventDelete(id) { askDialog("حذف رویداد؟","فقط رویداد و یادآوری آن حذف می‌شود؛ اطلاعات مالی تغییر نمی‌کند.","حذف",()=>{S.events=S.events.filter(x=>x.id!==id);closeSheet();commit();},{cancel:T("common.cancel")}); }

function plannerForm(id) {
  const old=id?plannerTask(id):null;
  if(id&&!old)return;
  const x=old||{title:"",note:"",due:"",time:"09:00",priority:2,remind:false,linkType:"",linkId:""};
  PLANNER_FORM={id:id||""};
  const goals=(S.financialGoals||[]).filter(g=>g.status!=="completed").map(g=>'<option value="'+esc(g.id)+'"'+(x.linkType==="goal"&&x.linkId===g.id?' selected':'')+'>هدف: '+esc(g.name)+'</option>').join("");
  const commitments=(S.commitments||[]).filter(c=>c.status==="open").map(c=>'<option value="'+esc(c.id)+'"'+(x.linkType==="commitment"&&x.linkId===c.id?' selected':'')+'>'+esc(c.title)+' · '+esc(dayLabel(c.due))+'</option>').join("");
  const loans=(S.loans||[]).filter(l=>loanInfo(l).open).map(l=>'<option value="'+esc(l.id)+'"'+(x.linkType==="loan"&&x.linkId===l.id?' selected':'')+'>بدهی: '+esc(loanWho(l))+'</option>').join("");
  const links='<option value="">بدون پیوند</option>'+goals+commitments+loans;
  const h='<div class="planner-form"><label class="field"><span>عنوان کار</span><input id="pl-title" maxlength="100" value="'+esc(x.title)+'" placeholder="مثلاً تماس با بانک"></label>'+
    '<label class="field"><span>توضیحات</span><textarea id="pl-note" maxlength="500">'+esc(x.note||"")+'</textarea></label>'+
    '<label class="field"><span>تاریخ انجام</span>'+dateField("pl-date",x.due||"",{opt:true,none:"بدون تاریخ"})+'</label>'+
    '<label class="field"><span>ساعت یادآوری</span><input id="pl-time" type="time" value="'+esc(x.time||"09:00")+'"></label>'+
    '<label class="planner-switch"><input id="pl-remind" type="checkbox"'+(x.remind?' checked':'')+'> یادآوری در زمان تعیین‌شده</label>'+
    '<label class="field"><span>اولویت</span><select id="pl-priority"><option value="1"'+(x.priority===1?' selected':'')+'>کم</option><option value="2"'+(x.priority===2?' selected':'')+'>معمولی</option><option value="3"'+(x.priority===3?' selected':'')+'>زیاد</option></select></label>'+
    '<label class="field"><span>پیوند به هدف یا تعهد مالی</span><select id="pl-link" data-old="'+esc(x.linkType||"")+'|'+esc(x.linkId||"")+'">'+links+'</select></label>'+
    '<p class="planner-form-note">انجام این کار فقط وضعیت کار را تغییر می‌دهد؛ پرداخت قسط، تسویهٔ چک یا ثبت تراکنش مالی فقط از بخش مالی و با تأیید جداگانه انجام می‌شود.</p>'+
    '<button class="btn primary" data-act="planner-save">'+(old?'ذخیره تغییرات':'افزودن کار')+'</button>'+
    (old?'<button class="btn text danger" data-act="planner-delete" data-v="'+esc(old.id)+'">حذف کار</button>':'')+'</div>';
  openSheet(old?"ویرایش کار":"کار جدید",h);
  const sel=$("#pl-link"); if(sel) sel.value=x.linkType==="goal"?x.linkId:x.linkType==="commitment"?x.linkId:"";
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
  askDialog("حذف کار؟","این کار از برنامه حذف می‌شود. اطلاعات مالی مرتبط دست‌نخورده می‌ماند.","حذف",()=>{
    S.tasks=S.tasks.filter(t=>t.id!==id); closeSheet(); commit(); snack("کار حذف شد");
  },{cancel:T("common.cancel")});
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
function habitDelete(id) { askDialog("حذف عادت؟","سابقهٔ ثبت این عادت نیز حذف می‌شود.","حذف",()=>{S.habits=S.habits.filter(h=>h.id!==id);closeSheet();commit();},{cancel:T("common.cancel")}); }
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
