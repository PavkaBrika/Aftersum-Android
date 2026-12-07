'use strict';
const directions=['Расходы','Доходы'];
const periods=['День','Неделя','Месяц','Год'];
const categoryColors=['#f1d4bd','#d7e7c1','#d6e6f1','#e4d7ef','#f1e5bf','#bfe3d7','#eed0d3','#ccd6ec'];
const emojiGroups={"Еда": ["🍽", "🍔", "🍕", "☕", "🎂", "🍜", "🍦", "🍷", "🍺", "🍪"], "Покупки": ["🎁", "💈", "🛒", "👕", "👟", "👜", "💄", "🛍", "🍭", "🍩"], "Досуг": ["❤", "🎬", "🎉", "🔥", "🎮", "🎵", "🎸", "🎨", "⭐", "🥂"], "Здоровье": ["🏋", "⚽", "🏀", "🎾", "💊", "🩺", "💉", "🏃", "🚴", "🧘"], "Учёба": ["🎓", "📚", "📖", "✏", "💻", "📱", "📷", "🔬", "🧪", "📝"], "Финансы": ["🏛", "🏦", "💰", "💳", "💸", "💼", "📈", "📊", "🔔", "🧾"], "Дом": ["🏠", "🏢", "🏭", "⚡", "💡", "🔧", "🔨", "🚗", "✈", "🔑"], "Природа": ["🐶", "🐱", "🌳", "🌻", "🏖", "🌍", "🕯", "🌸", "🦋", "🍄"]};
const categoryPalette=["#EF9A9A", "#F48FB1", "#CE93D8", "#B39DDB", "#9FA8DA", "#90CAF9", "#81D4FA", "#80DEEA", "#80CBC4", "#A5D6A7", "#C5E1A5", "#E6EE9C", "#FFF59D", "#FFE082", "#FFCC80", "#FFAB91", "#BCAAA4", "#EEEEEE", "#B0BEC5", "#FF8A80", "#FF80AB", "#EA80FC", "#A7FFEB", "#B9F6CA"];
function freshLedger() {
  const defs=[['Продукты','🍽️'],['Транспорт','🚇'],['Кафе','☕'],['Здоровье','❤️'],['Развлечения','🎬'],['Дом','🏠'],['Образование','🎓'],['Подарки','🎁'],['Другое','🛍️'],['Зарплата','💵'],['Подарки','🎁'],['Инвестиции','💼'],['Другое','🏦']];
  const categories=defs.map(([name,emoji],i)=>({id:i+1,name,emoji,color:categoryColors[i%categoryColors.length],dir:directions[Number(i>=9)]}));
  const entries=[[1,285000,'Продукты на неделю'],[1,80000,'Рынок'],[2,124000,'Проездной'],[3,96000,'Обед'],[10,7400000,'Аванс']].map(([category,cents,note],i)=>({id:i+1,category,cents,note,date:TODAY,cur:'RUB'}));
  return {categories,entries};
}
let ledger;
function dateUTC(day){return new Date(day+'T12:00:00Z');}
function isoDay(date){return date.toISOString().slice(0,10);}
function addDays(day,n){const d=dateUTC(day);d.setUTCDate(d.getUTCDate()+n);return isoDay(d);}
function periodRange(f) {
  const first=f.day.slice(0,8)+'01';
  if(f.period==='Неделя'){const start=addDays(f.day,-((dateUTC(f.day).getUTCDay()+6)%7));return [start,addDays(start,6)];}
  if(f.period==='Месяц'){const d=dateUTC(first);d.setUTCMonth(d.getUTCMonth()+1,0);return [first,isoDay(d)];}
  if(f.period==='Год')return [f.day.slice(0,4)+'-01-01',f.day.slice(0,4)+'-12-31'];
  return [f.day,f.day];
}
function periodText(f,start,end) {
  if(f.period==='Месяц')return new Intl.DateTimeFormat('ru-RU',{month:'long',year:'numeric',timeZone:'UTC'}).format(dateUTC(start));
  if(f.period==='Год')return start.slice(0,4);
  if(f.period==='Неделя')return dateText(start)+' — '+dateText(end)+' '+end.slice(0,4);
  return dateText(start)+' '+start.slice(0,4);
}
const categoryById=id=>ledger.categories.find(c=>c.id===id);
function badge(c){return `<span class="category-icon" style="background:${c.color||'var(--fill)'}">${escapeHtml(c.emoji||'◇')}</span>`;}
function categoryShares(f,categories,totals,total) {
  const open=f.financeSharesOpen;
  const selected=categories[(f.financeShareIndex||0)%categories.length];
  let from=0;
  const colors=categories.map(c=>{
    const to=from+totals.get(c.id)/total*100;
    const stop=`${c.color} ${from}% ${to}%`;
    from=to;
    return stop;
  });
  // A full ring also needs a start and an end in browsers that require two color stops.
  if(colors.length===1)colors.push(colors[0]);
  return `<div class="finance-shares${open?' expanded':''}">
    <button class="share-ring" data-act="finance-shares" aria-expanded="${Boolean(open)}"
      aria-label="${open?'Свернуть доли категорий':'Показать доли категорий'}"
      style="--shares:conic-gradient(${colors.join(',')})">
      <span>Доли ${icon('chevron',14)}</span>
    </button>
    ${open?`<div class="share-detail"><div><strong>${escapeHtml(selected.name)}</strong>
      <small>${Math.round(totals.get(selected.id)/total*100)}% · ${amount(totals.get(selected.id),f.financeCur)}</small></div>
      ${categories.length>1?iconButton('finance-next-share','Следующая категория','chevron'):''}</div>`:''}
  </div>`;
}
flowViews.finance=f=>{
  const [start,end]=periodRange(f);
  const totals=new Map();
  for(const e of ledger.entries)if(e.cur===f.financeCur&&e.date>=start&&e.date<=end)totals.set(e.category,(totals.get(e.category)||0)+e.cents);
  const categories=ledger.categories.filter(c=>totals.has(c.id));
  const cats=categories.filter(c=>c.dir===f.financeDir).sort((a,b)=>totals.get(b.id)-totals.get(a.id));
  const incoming=categories.reduce((sum,c)=>sum+(c.dir==='Доходы'?totals.get(c.id):0),0);
  const outgoing=categories.reduce((sum,c)=>sum+(c.dir==='Расходы'?totals.get(c.id):0),0);
  const total=cats.reduce((s,c)=>s+totals.get(c.id),0);
  const firstEntry = !started.finance && f.financeCur===defaultCurrency() && start<=TODAY && TODAY<=end;
  const expense = f.financeDir === 'Расходы';
  const addLabel = expense ? entryLabels.expense : entryLabels.income;
  const fab=addFab('record-new',addLabel,{showLabel:firstRun});
  const currency=picker('frame.financeCur',currencyCodes,f.financeCur,'Валюта финансов');
  const headingCurrency=firstEntry?`<span class="unit-picker empty-currency">${currency}${icon('chevron',16)}</span>`:'';
  const summary=firstEntry?'':balanceSummary('Баланс за период',f.financeCur,currency,incoming,outgoing,'Доходы','Расходы');
  const topBar=`<div class="finance-header">${heading('Финансы',headingCurrency)}${summary}
    <div class="finance-direction ${expense?'expense':'income'}">${segment('finance-dir',directions,f.financeDir)}</div>
  </div>`;
  const [currentStart]=periodRange({...f,day:TODAY});
  const today=start===currentStart?'':button('period-today','К текущему периоду','','period-today','date');
  const period=`<div class="period-line" data-range="${start}/${end}">
      <button class="period-step previous" data-act="period-step" data-value="-1" aria-label="Предыдущий период">${icon('chevron',22)}</button>
      ${button('period-pick',periodText(f,start,end),'','period-current','date')}
      <button class="period-step" data-act="period-step" data-value="1" aria-label="Следующий период">${icon('chevron',22)}</button>
    </div>${today}`;
  if(firstEntry) {
    const hint=expense
      ?firstEntryPrompt('give','Запишите первую покупку.','Здесь появятся расходы за день по категориям.')
      :firstEntryPrompt('take','Запишите первое поступление.','Здесь будет видно, сколько денег пришло и из каких источников.');
    return layout(period+hint,{topBar,fab,navigation:nav('finance')});
  }
  const card=`<section class="finance-period${cats.length?' has-shares':''}">
    <div class="finance-period-summary">
      <div><h3 class="eyebrow">${f.financeDir}</h3><div class="big-money">${motionAmount('total',total,f.financeCur)}</div></div>
      ${cats.length?categoryShares(f,cats,totals,total):''}
    </div>${period}
  </section>`;
  const body = card + titleRow('Категории',f.period)+(cats.length?'<div class="people">'+cats.map(c=>`<button class="person-row" data-motion-row="category-${c.id}" data-act="category-view" data-value="${c.id}">${badge(c)}<span class="person-text"><strong>${escapeHtml(c.name)}</strong><small>${Math.round(totals.get(c.id)/total*100)}% от суммы</small></span><span class="money">${motionAmount('category-'+c.id,totals.get(c.id),f.financeCur)}</span>${icon('chevron',16)}</button>`).join('')+'</div>':'<p class="empty">За этот период записей нет.</p>');
  return layout(body,{topBar,fab,navigation:nav('finance')});
};
flowActions['finance-shares']=i=>{
  const f=frames[i];
  f.financeSharesOpen=!f.financeSharesOpen;
  render(i,true);
  restoreActionFocus(sections[i],'finance-shares');
};
flowActions['finance-next-share']=i=>{
  const f=frames[i];
  f.financeShareIndex=(f.financeShareIndex||0)+1;
  render(i,true);
  restoreActionFocus(sections[i],'finance-next-share');
};
flowActions['period-pick']=(i,v,b)=>{
  const f=frames[i]; showDialog(i,'Период',s=>'<div class="group">'+field('date','Интервал',picker('sheet.period',periods,s.period,'Интервал'))+field('date','Дата в периоде',entry('sheet.day',s.day,'date'))+'</div>',b,(_,s)=>{
    if(!s.day)return fail(i,'Выберите дату.');f.period=s.period;f.day=s.day;closeSheet(i);
  },'Показать',{period:f.period,day:f.day});
};
flowActions['period-step']=(i,v)=>{
  const f=frames[i], step=Number(v),d=dateUTC(f.day);
  if(f.period==='День'||f.period==='Неделя')f.day=addDays(f.day,step*(f.period==='День'?1:7));
  else {d.setUTCDate(1); if(f.period==='Месяц')d.setUTCMonth(d.getUTCMonth()+step);else d.setUTCFullYear(d.getUTCFullYear()+step);f.day=isoDay(d);}
  render(i,true);
};
flowActions['period-today']=i=>{frames[i].day=TODAY;render(i,true);};
flowActions['category-view']=(i,v)=>{frames[i].categoryId=Number(v);go(i,'categoryHistory');};
flowViews.categoryHistory=f=>{
  const c=categoryById(f.categoryId);
  const list=ledger.entries.filter(e=>e.category===c.id&&e.cur===f.financeCur).sort((a,b)=>b.date.localeCompare(a.date)||b.id-a.id);
  const rows=list.map(e=>{
    const label=escapeHtml(e.note||c.name);
    return `<div class="finance-line" data-motion-row="record-${e.id}"><button class="person-row" data-act="record-actions" data-value="${e.id}">
      <span class="event-icon">${icon('note',16)}</span><span class="person-text"><strong>${label}</strong><small>${dateText(e.date)} ${e.date.slice(0,4)}</small></span>
      <span class="money">${amount(e.cents,e.cur)}</span></button>
      <button class="row-edit" data-act="record-edit" data-value="${e.id}" aria-label="Редактировать операцию: ${label}" title="Редактировать операцию">${icon('edit',17)}</button></div>`;
  }).join('');
  return layout('<div class="balance"><span class="eyebrow">За всё время · '+c.dir.toLowerCase()+'</span><div class="big-money">'+motionAmount('total',list.reduce((s,e)=>s+e.cents,0),f.financeCur)+'</div></div>'+titleRow('Операции',String(list.length))+(rows?'<div class="people">'+rows+'</div>':empty('Операций пока нет.')),
    {action:primary('record-new','Добавить операцию','plus'),topBar:backbar(c.name)});
};
function newFinanceRecord(i,dir=frames[i].financeDir) {
  const f=frames[i],c=f.route==='categoryHistory'?categoryById(f.categoryId):null;
  f.record={id:0,dir:c?.dir||dir,category:c?.id||0,cur:firstRun?defaultCurrency():f.financeCur,
    sum:'',date:firstRun?TODAY:f.day,note:''};
  go(i,'financeForm');
}
flowActions['record-new']=i=>newFinanceRecord(i);
flowActions['record-actions']=(i,v,b)=>{
  const e=ledger.entries.find(e=>e.id===Number(v));
  showDialog(i,amount(e.cents,e.cur),()=>'<p class="note">'+escapeHtml(e.note||categoryById(e.category).name)+' · '+dateText(e.date)+'</p><div class="group">'+rowAction('record-edit','Редактировать',v)+rowAction('record-delete','Удалить операцию',v)+'</div>',b);
};
flowActions['record-edit']=(i,v)=>{
  const e=ledger.entries.find(e=>e.id===Number(v));frames[i].record={...e,dir:categoryById(e.category).dir,sum:moneyInput(e.cents)};go(i,'financeForm');
};
flowActions['record-delete']=(i,v,b)=>confirmAction(i,b,'Удалить операцию?','Сумма категории будет пересчитана.',()=>{ledger.entries=ledger.entries.filter(e=>e.id!==Number(v));changed(i,'Операция удалена');});
flowViews.financeForm=f=>{
  const r=f.record,cats=ledger.categories.filter(c=>c.dir===r.dir);
  const choices=cats.map(c=>`<button class="chip category-choice ${c.id===r.category?'active':''}" aria-pressed="${c.id===r.category}" data-act="record-category" data-value="${c.id}">${badge(c)}${escapeHtml(c.name)}</button>`).join('');
  const selected=categoryById(r.category);
  const categoryMenu=firstRun&&selected?contextActionMenu('Действия с категорией '+selected.name,
    button('category-delete','Удалить категорию',selected.id,'menu-action danger','trash')):'';
  const categoryHeading=firstRun
    ?`<div class="section-title"><h3>Категория</h3><div class="category-actions">
        ${iconButton('category-new','Новая категория','plus')}${categoryMenu}
      </div></div>`
    :titleRow('Категория');
  const addCategory=firstRun?'':button('category-new','Категория','','chip','plus');
  const deleteCategory=!firstRun&&selected?button('category-delete','Удалить выбранную категорию',selected.id,'text-action danger'):'';
  const category=r.id?'<div class="setting group"><span>Категория</span><strong>'+escapeHtml(selected.name)+'</strong></div>':
    categoryHeading+'<div class="category-grid">'+choices+addCategory+'</div>'+deleteCategory;
  const expense=r.dir==='Расходы';
  const direction=r.id?'':segment('record-dir',directions,r.dir);
  const directionStyle=firstRun&&!r.id
    ?`<div class="finance-direction ${expense?'expense':'income'}">${direction}</div>`
    :direction;
  const details='<div class="group spaced">'+field('date','Дата операции',entry('record.date',r.date,'date'))+
    field('note','Комментарий',entry('record.note',r.note,'text','maxlength="180" placeholder="Необязательно"'))+'</div>';
  return layout(directionStyle+editAmount('record.sum',r.sum,r.cur)+
    category+details+errorText(f),{
    action:primary('record-save',r.id?'Сохранить операцию':expense?entryLabels.expense:entryLabels.income,'check'),
    topBar:backbar(r.id?'Редактировать операцию':expense?'Новый расход':'Новый доход')
  });
};
flowActions['record-dir']=(i,v)=>{const r=frames[i].record;r.dir=v;r.category=0;render(i,true);};
flowActions['record-category']=(i,v)=>{
  frames[i].record.category=Number(v);
  frames[i].error='';
  render(i,true);
  restoreActionFocus(sections[i],'record-category',v);
};
flowActions['record-save']=i=>{
  const f=frames[i],r=f.record,c=categoryById(r.category),n=readMoney(r.sum,r.cur);
  if(!n)return fail(i,'Введите сумму больше нуля.');
  if(!c||c.dir!==r.dir)return fail(i,'Выберите категорию.');
  if(!r.date)return fail(i,'Укажите дату операции.');
  const e={id:r.id||newId(),category:c.id,cents:n,note:r.note.trim(),date:r.date,cur:r.cur};
  if(r.id)ledger.entries[ledger.entries.findIndex(old=>old.id===r.id)]=e;else ledger.entries.push(e);
  started.finance = true;
  f.financeDir=c.dir;f.financeCur=r.cur;f.day=r.date;
  if(f.trail.at(-1)==='welcome')return finishFirstRun(i,'finance');
  pop(i,'Операция сохранена');
};
flowActions['category-new']=i=>{frames[i].categoryDraft={name:'',emoji:'',color:'',emojiGroup:'Еда'};go(i,'categoryForm');};
flowViews.categoryForm=f=>{
  const d=f.categoryDraft;
  return layout('<div class="category-sample">'+badge(d)+'<strong>'+escapeHtml(d.name||'Категория')+'</strong></div><div class="group">'+field('note','Название',entry('categoryDraft.name',d.name,'text','maxlength="60"'))+'</div>'+titleRow('Значок')+field('flag','Набор значков',picker('categoryDraft.emojiGroup',Object.keys(emojiGroups),d.emojiGroup,'Набор значков'))+'<div class="choices">'+emojiGroups[d.emojiGroup].map(v=>button('category-emoji',v,v,'swatch '+(v===d.emoji?'picked':''))).join('')+'</div>'+titleRow('Цвет')+'<div class="choices">'+categoryPalette.map((v,index)=>`<button class="swatch ${v===d.color?'picked':''}" data-act="category-color" aria-label="Цвет ${index+1}" data-value="${v}" style="background:${v}">${v===d.color?icon('check',17):''}</button>`).join('')+'</div>'+errorText(f),
    {action:primary('category-save','Сохранить категорию','check'),topBar:backbar('Новая категория')});
};
flowActions['category-emoji']=(i,v)=>{frames[i].categoryDraft.emoji=v;render(i,true);};
flowActions['category-color']=(i,v)=>{frames[i].categoryDraft.color=v;render(i,true);};
flowActions['category-save']=i=>{
  const f=frames[i],d=f.categoryDraft;if(!d.name.trim()||!d.emoji||!d.color)return fail(i,'Введите название, выберите значок и цвет.');
  const c={name:d.name.trim(),emoji:d.emoji,color:d.color,dir:f.record.dir,id:newId()};ledger.categories.push(c);f.record.category=c.id;pop(i,'Категория добавлена');
};
flowActions['category-delete']=(i,v,b)=>{
  const id=Number(v),c=categoryById(id),count=ledger.entries.filter(e=>e.category===id).length;
  confirmAction(i,b,'Удалить категорию?',c.name+' · Будут удалены все операции этой категории ('+count+'), во всех валютах.',()=>{
    ledger.categories=ledger.categories.filter(c=>c.id!==id);ledger.entries=ledger.entries.filter(e=>e.category!==id);
    frames.forEach(f=>{if(f.record?.category===id)f.record.category=0;});changed(i,'Категория удалена');
  });
};
