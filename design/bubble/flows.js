'use strict';
// Classic scripts keep the design review usable offline from index.html.
const flowViews = {}, flowActions = {};
const demoMode = new URLSearchParams(location.search).get('demo');
const journalDemo = demoMode === 'journal';
const firstRun = demoMode === 'onboarding';
const demoStorageKey = firstRun ? 'simpledebt-first-run' : journalDemo ? 'simpledebt-journal-demo' : 'simpledebt-bubble-v2';
const copiesStorageKey = firstRun ? 'simpledebt-first-run-copies' : 'simpledebt-review-copies';
const flowNames = {personEdit:'Редактировать человека',categoryHistory:'История категории', financeForm:'Финансовая запись', categoryForm:'Новая категория', goalDetail:'Детали цели', goalForm:'Форма цели', backup:'Резервная копия',backupRestore:'Восстановить из копии',backupRestoreDrive:'Копии в Drive', security:'Защита', pin:'Вход по PIN', recovery:'Восстановление PIN'};
const flowRoots = {welcome:'intro',personEdit:'home',categoryHistory:'finance',financeForm:'finance',categoryForm:'finance',goalDetail:'goals',goalForm:'goals',backup:'settings',backupRestore:'intro',backupRestoreDrive:'backupRestore',security:'settings',pin:'settings',recovery:'settings'};
const currencyCodes = 'USD EUR RUB BYN UAH KZT JPY GBP AUD CAD CHF CNY SEK MXN PLN AED RON SAR RSD TJS TRY UZS MNT CZK AZN AMD BGN ILS VND BRL INR KRW IDR THB TWD NZD SGD HKD'.split(' ');
function featureFrame() {
  return {financeDir:'Расходы',financeCur:defaultCurrency(),period:'День',day:TODAY,goalId:null,categoryId:null,trail:[],peopleOrder:prefs.peopleOrder,historyOrder:prefs.historyOrder,historyFilter:'all',personSection:'open'};
}
function go(i, route) {
  const f=frames[i]; f.trail.push(f.route); setRoute(f,route,'forward'); render(i);
}
function pop(i, savedMessage) {
  const f=frames[i]; setRoute(f,f.trail.pop() || flowRoots[f.route] || 'home','back'); repairRoute(f);
  if (savedMessage) changed(i,savedMessage); else render(i);
}
function button(action,label,value='',className='chip',symbol='') {
  return `<button class="${className}" data-act="${action}" data-value="${escapeHtml(value)}">${symbol?icon(symbol,16):''}${escapeHtml(label)}</button>`;
}
function pairButtons(...buttons) { return '<div class="button-pair">'+buttons.join('')+'</div>'; }
function errorText(f) {return f.error?'<p role="alert" class="error">'+escapeHtml(f.error)+'</p>':'';}
function empty(text) {return '<div class="group empty">'+escapeHtml(text)+'</div>';}
function picker(scope, values, value, label) {
  return `<select aria-label="${escapeHtml(label)}" data-field="${scope}">${values.map(v=>`<option ${v===value?'selected':''}>${escapeHtml(v)}</option>`).join('')}</select>`;
}
function entry(scope, value='', type='text', extra='') {
  return `<input type="${type}" data-field="${scope}" value="${escapeHtml(value)}" ${extra}>`;
}
function rowAction(action,label,value='',detail='',symbol='chevron') {
  return `<button class="setting menu-row" data-act="${action}" data-value="${escapeHtml(value)}"><strong>${escapeHtml(label)}</strong><span>${escapeHtml(detail)} ${icon(symbol,15)}</span></button>`;
}
function segment(action, options, current) {
  return '<div class="segment">'+options.map(option=>
    `<button data-act="${action}" data-value="${escapeHtml(option)}" class="${current===option?'active':''}" aria-pressed="${current===option}">${escapeHtml(option)}</button>`
  ).join('')+'</div>';
}
function amountFieldLayout(inputHtml, currencyHtml) {
  return '<div class="amount-field"><span class="eyebrow">Сумма</span><div class="amount-line">'+inputHtml+currencyHtml+'</div></div>';
}
function addFab(action, label, {showLabel=false}={}) {
  return `<button class="add-fab" data-act="${action}" aria-label="${label}" title="${label}">${icon('plus',24)}${showLabel ? '<span>'+escapeHtml(label)+'</span>' : ''}</button>`;
}
function firstEntryPrompt(symbol,title,description) {
  return `<section class="first-entry">
    ${icon(symbol,28)}
    <h3>${escapeHtml(title)}</h3>
    <p>${escapeHtml(description)}</p>
  </section>`;
}
function balanceSummary(title, currency, currencyPicker, incoming, outgoing, incomingLabel, outgoingLabel) {
  const flow = (label, symbol, value) => `<div class="balance-flow">
    <span class="legend">${icon(symbol,16)}${label}</span>
    <strong>${motionAmount(symbol,value,currency)}</strong>
  </div>`;
  const total = incoming + outgoing;
  const split = total > 0 ? `<span style="flex-grow:${incoming}"></span><i style="flex-grow:${outgoing}"></i>` : '';
  return `<section class="hero summary-card">
    <div class="summary-heading"><div><h3 class="eyebrow">${title}</h3>
      <div class="summary-amount">${motionAmount('net',incoming-outgoing,currency,true)}</div></div>
      <span class="unit-picker">${currencyPicker}${icon('chevron',16)}</span>
    </div>
    <div class="balance-split" aria-hidden="true">${split}</div>
    <div class="summary-grid">${flow(incomingLabel,'take',incoming)}${flow(outgoingLabel,'give',outgoing)}</div>
  </section>`;
}
function editAmount(scope,value,cur) {
  return amountFieldLayout(entry(scope,value,'text','inputmode="decimal" aria-label="Сумма" placeholder="0"'), '<strong>'+escapeHtml(cur)+'</strong>');
}
function showDialog(i,title,content,b,submit=null,cta='Сохранить',fields={}) {
  openSheet(i,{kind:'flow',title,content,submit,cta,...fields},b);
}
function confirmAction(i,b,title,description,submit,label='Удалить') {
  showDialog(i,title,()=>'<p class="note">'+escapeHtml(description)+'</p>',b,submit,label);
}
function flowDialog(f) {
  const s=f.sheet;
  const close=s.cancelBelow?'':iconButton('close','Закрыть','close');
  const footer=s.cancelBelow
    ?button('flow-submit',s.cta,'','btn destructive')+button('close','Отмена','','btn secondary')
    :s.submit?primary('flow-submit',s.cta,'check'):'';
  return '<div class="overlay"><section class="sheet'+(s.withdrawal?' withdrawal':'')+'" role="dialog" aria-modal="true" aria-label="'+escapeHtml(s.title)+'"><div class="sheet-head"><h3>'+escapeHtml(s.title)+'</h3>'+close+'</div>'+s.content(s)+errorText(f)+footer+'</section></div>';
}
flowActions['flow-submit']=(i)=>frames[i].sheet.submit(i,frames[i].sheet);
function setField(event,el,i) {
  const [scope,key]=el.dataset.field.split('.');
  const state=scope==='frame'?frames[i]:frames[i][scope];
  if(!state)return;
  state[key]=el.type==='checkbox'?el.checked:el.value;
  if(scope==='sheet'&&key==='query'&&event.type==='input'){
    const rows=sections[i].querySelector('[data-contacts]');if(rows)rows.innerHTML=contactRows(el.value);
  }
  if(scope==='categoryDraft'&&key==='name')sections[i].querySelector('.category-sample strong').textContent=el.value||'Категория';
  if(event.type==='change' && (scope==='frame'||key==='emojiGroup'||el.dataset.refresh)) {
    const previous=key==='includeSettled'?sections[i].querySelector('.statement-preview'):null;
    const previousHeight=previous?.offsetHeight;
    render(i,true);
    if(previous) {
      const current=sections[i].querySelector('.statement-preview');
      if(current) {
        current.scrollTop=previous.scrollTop;
        if(!reducedMotion.matches&&previousHeight!==current.offsetHeight) {
          current.animate([{height:previousHeight+'px'},{height:current.offsetHeight+'px'}],{duration:240,easing:'ease-in-out'});
        }
      }
    }
    if(el.dataset.refresh) sections[i].querySelector('[data-field="'+CSS.escape(el.dataset.field)+'"]')?.focus({preventScroll:true});
  }
}
function persistDemo() {
  try {localStorage.setItem(demoStorageKey,JSON.stringify(demoSnapshot()));return true;} catch {return false;}
}
function demoSnapshot() {
  return {format:'SimpleDebt-design-2',people,finance:ledger,goals:savings,preferences:{...prefs},serial,started:{...started}};
}
function applySnapshot(data) {
  const {defaultCur,theme,delay,peopleOrder=defaultPrefs().peopleOrder,historyOrder=defaultPrefs().historyOrder}=data.preferences;
  people=data.people;ledger=data.finance;savings=data.goals;prefs={defaultCur,theme,delay,peopleOrder,historyOrder};serial=data.serial;
  const hasRecords=ledger.entries.length > 0 || people.length > 0 || savings.length > 0;
  started = {
    introSeen: started.introSeen || hasRecords || data.started?.introSeen === true,
    finance: started.finance || ledger.entries.length > 0 || data.started?.finance === true,
    debts: started.debts || people.length > 0 || data.started?.debts === true,
    goals: started.goals || savings.length > 0 || data.started?.goals === true,
  };
}
function baseRoute(route) {return flowRoots[route] || (route==='person'||route==='new'?'home':route);}
function repairRoute(f) {
    const missingPerson=!people.some(p=>p.id===f.personId);
    if((f.route==='person'||f.route==='personEdit'||(f.route==='new'&&f.d.fixed))&&missingPerson)setRoute(f,'home');
    if((f.route==='goalDetail'||(f.route==='goalForm'&&f.goalDraft?.id))&&!savings.some(g=>g.id===f.goalId))setRoute(f,'goals');
    if(f.route==='categoryHistory'&&!ledger.categories.some(c=>c.id===f.categoryId))setRoute(f,'finance');
    if(f.route==='financeForm'&&f.record?.id&&!ledger.entries.some(e=>e.id===f.record.id))setRoute(f,'finance');
    if(!Object.hasOwn(flowRoots,f.route)&&f.route!=='person'&&f.route!=='new')f.trail=[];
}
function syncFrames(i) {
  frames.forEach((f,j)=>{
    if(j!==i || f.sheet?.kind==='flow') f.sheet=null;
    repairRoute(f);
  });
}
function changed(i,message) {
  frames[i].error='';syncFrames(i);
  const stored=persistDemo();
  renderAll(true,true);
  if(!stored)toast(i,'Изменения сохранены только в этой вкладке');
  else if(message)toast(i,message);
}
function newId(){return serial++;}
function moneyInput(cents){return String(cents/100).replace('.',',');}
function readMoney(text,cur,zero=false) {
  const trimmed=String(text).trim().replace(/[\s\u00a0]/g,'');
  const digits=cur==='JPY'?0:2;
  if(!(digits?/^\d{1,10}([.,]\d{1,2})?$/:/^\d{1,10}$/).test(trimmed))return null;
  const cents=parseAmount(trimmed);
  return cents > 0 || zero ? cents : null;
}
// Review controls sit outside the phone and only affect the displayed list state.
const reviewableLists=['home','person','finance','categoryHistory','goals','goalDetail'];
function listStateControl(f){
  if(!reviewableLists.includes(f.route))return '';
  return '<label class="state-picker">Вид списка <select data-list-state aria-label="Состояние списка">'+['Данные','Загрузка','Пусто','Ошибка'].map(state=>'<option '+(state===(f.listState||'Данные')?'selected':'')+'>'+state+'</option>').join('')+'</select></label>';
}
function reviewList(f){
  const root=baseRoute(f.route), main=f.route===root;
  const titles={home:'Долги',finance:'Финансы',goals:'Цели',person:people.find(p=>p.id===f.personId)?.name,categoryHistory:categoryById(f.categoryId)?.name,goalDetail:goalById(f.goalId)?.name};
  const title=titles[f.route];
  const withHeader=(body,action='')=>layout((main?heading(title):'')+body,{
    action:main||!action?'':primary(...action,'plus'),
    fab:main&&action?addFab(...action):'',navigation:main?nav(root):'',
    topBar:main?'':backbar(title,{pillTitle:f.route==='goalDetail'})
  });
  if(f.listState==='Загрузка')return withHeader('<div class="skeleton" role="status" aria-label="Загрузка"><i></i><i></i><i></i></div>');
  if(f.listState==='Ошибка')return withHeader(empty('Не удалось загрузить записи.')+primary('list-retry','Повторить','reset',true));
  const labels={home:'В книге пока нет долгов.',finance:'За этот период записей нет.',goals:'Целей пока нет.',person:'История долгов пуста.',categoryHistory:'Операций пока нет.',goalDetail:'Пополнений и снятий пока нет.'};
  const actions={home:['new','Новый долг'],finance:['record-new',f.financeDir==='Расходы'?'Добавить расход':'Добавить доход'],goals:['goal-new','Новая цель'],person:['new','Новый долг'],categoryHistory:['record-new','Добавить операцию']};
  const journal=f.route==='person'&&people.find(p=>p.id===f.personId)?.journal;
  if(journal)labels.person='В журнале пока нет записей.';
  const action=journal?['journal-entry','Добавить запись']:actions[f.route];
  return withHeader(empty(labels[f.route]),action);
}
flowActions['list-retry']=i=>{frames[i].listState='Данные';render(i);};
