'use strict';
function freshGoals() {
  return [{id:1,name:'Путешествие',target:9000000,cur:'RUB',due:'2027-03-01',created:'2026-10-01',photo:'',opening:0,
    deposits:[{id:4,date:'2026-10-01',cents:1500000,isInitial:true},{id:1,date:'2026-11-09',cents:1250000},{id:2,date:'2026-11-17',cents:850000}]},
    {id:2,name:'Наушники',target:1800000,cur:'RUB',due:'',created:'2026-09-18',photo:'',opening:0,deposits:[{id:5,date:'2026-09-18',cents:1200000,isInitial:true},{id:3,date:'2026-11-12',cents:600000}]}];
}
let savings;
const goalById=id=>savings.find(g=>g.id===id);
const saved=g=>g.opening+g.deposits.reduce((sum,d)=>sum+d.cents,0);
function goalBalance(g) {
  const total=saved(g),done=total>=g.target,percent=Math.max(0,Math.min(100,Math.floor(total/g.target*100)));
  const due=g.due?(g.due<TODAY?'Срок прошёл · ':'К ')+dateText(g.due)+' '+g.due.slice(0,4):'';
  const status=done?`<div class="eyebrow goal-achieved" data-motion-row="achieved-${g.id}">${icon('check',15)}Цель достигнута</div>`
    :due?'<div class="eyebrow">'+due+'</div>':'';
  const photo=g.photo?'<img class="goal-photo" alt="" src="'+escapeHtml(g.photo)+'">':'';
  return '<div class="goal-hero goal-card">'+photo+status+'<p class="eyebrow">Накоплено</p><div class="big-money">'+motionAmount('saved-'+g.id,total,g.cur)+'</div>'+progressTrack('goal-'+g.id+'-'+g.cur,percent)+'<div class="loan-numbers"><span>из '+amount(g.target,g.cur)+'</span><strong>'+percent+'%</strong></div></div>';
}
function goalDeleteButton(g) {
  return `<button type="button" class="icon-button goal-delete danger" data-act="goal-delete" data-value="${g.id}" aria-label="Удалить цель „${escapeHtml(g.name)}“">${icon('trash',22)}</button>`;
}
function contextActionMenu(description,items,extraClass='') {
  return '<details class="context-actions '+extraClass+'"><summary class="icon-button" aria-label="'+escapeHtml(description)+'">'+icon('more')+'</summary><div class="context-menu">'+items+'</div></details>';
}
function goalMenu(g) {
  return contextActionMenu('Действия с целью '+g.name,
    button('goal-edit','Редактировать цель',g.id,'menu-action','edit')+
    button('goal-delete','Удалить цель',g.id,'menu-action danger','trash'),'goal-actions');
}
function goalListItem(g) {
  const total=saved(g);
  if(total>=g.target) {
    const name=escapeHtml(g.name), caption='Накоплено '+amount(total,g.cur);
    return `<article class="goal-item completed-goal" data-motion-row="done-${g.id}">
      <button class="completed-open" data-act="goal-open" data-value="${g.id}" aria-label="${name}. Цель достигнута. ${caption}. История">
        ${icon('check',20)}<span class="person-text"><strong>${name}</strong><small>${caption}</small></span>${icon('chevron',16)}
      </button>${goalDeleteButton(g)}
    </article>`;
  }
  const percent=Math.max(0,Math.min(100,Math.floor(total/g.target*100)));
  const overdue=g.due && g.due<TODAY;
  const deadline=g.due?`<small class="${overdue?'late':''}">${overdue?'Срок прошёл · ':'К '}${dateText(g.due)} ${g.due.slice(0,4)}</small>`:'';
  return `<article class="goal-item active-goal" data-motion-row="goal-${g.id}">
    <button class="goal-overview" data-act="goal-open" data-value="${g.id}">
      ${g.photo?`<img class="goal-photo" alt="" src="${escapeHtml(g.photo)}">`:''}
      <span class="goal-link"><strong>${escapeHtml(g.name)}</strong>${icon('chevron',18)}</span>
      ${deadline}
      <span class="goal-saved">${motionAmount('saved-'+g.id,total,g.cur)}</span>
      <span class="goal-progress">${progressTrack('goal-'+g.id+'-'+g.cur,percent)}<strong>${percent} %</strong></span>
    </button>
    <div class="goal-overview-footer"><span>из ${amount(g.target,g.cur)}</span>
      ${button('goal-add','Пополнить',g.id,'goal-topup','plus')}</div>
  </article>`;
}
flowViews.goals=f=>{
  const cards=savings.map(goalListItem).join('');
  const hint=started.goals?'<p class="empty">Целей пока нет.</p>':
    firstEntryPrompt('flag','На что вы копите?','Задайте сумму и отмечайте пополнения.');
  return layout(heading('Цели')+(cards||hint),
    {fab:addFab('goal-new',entryLabels.goal,{showLabel:firstRun}),navigation:nav('goals')});
};
flowActions['goal-open']=(i,v)=>{frames[i].goalId=Number(v);go(i,'goalDetail');};
function goalMovementTitle(deposit) {
  if(deposit.isInitial === true) return 'Уже накоплено';
  return deposit.cents > 0 ? 'Пополнение' : 'Снятие';
}
function goalScreenLayout(title,body,{menu='',action=''}={}) {
  return layout(body,{action,topBar:backbar(title,{action:menu,pillTitle:!firstRun})});
}
flowViews.goalDetail=f=>{
  const g=goalById(f.goalId),sum=saved(g),done=sum>=g.target;
  const history=[...g.deposits].sort((a,b)=>b.date.localeCompare(a.date)||b.id-a.id).map(d=>'<div data-motion-row="deposit-'+d.id+'" class="timeline-row'+(d.cents<0?' withdrawal':'')+'"><span class="event-icon">'+icon(d.cents>=0?'take':'give',16)+'</span><span class="event-text"><strong>'+goalMovementTitle(d)+'</strong><small>'+dateText(d.date)+' '+d.date.slice(0,4)+'</small></span><span class="money">'+amount(d.cents,g.cur,true)+'</span></div>').join('');
  const controls=done?'':pairButtons(
    button('goal-add','Пополнить',g.id,firstRun?'btn':'btn secondary','plus'),
    button('goal-sub','Снять',g.id,firstRun?'btn outlined':'btn withdrawal','give')
  );
  const menu=done?goalDeleteButton(g):goalMenu(g);
  return goalScreenLayout(g.name,goalBalance(g)+controls+'<div class="group spaced"><div class="setting"><span>Осталось накопить</span><strong>'+motionAmount('remaining',Math.max(0,g.target-sum),g.cur)+'</strong></div><div class="setting"><span>Создана</span><span>'+dateText(g.created)+' '+g.created.slice(0,4)+'</span></div></div>'+titleRow('История')+(history?'<div class="activity">'+history+'</div>':empty('Пополнения и снятия появятся здесь.')),{menu});
};
function goalAdjustment(i,v,b,sign) {
  const g=goalById(Number(v));if(!g||saved(g)>=g.target)return;
  showDialog(i,sign>0?'Пополнить цель':'Снять с цели',s=>'<p class="note">'+escapeHtml(g.name)+' · Накоплено '+amount(saved(g),g.cur)+'</p>'+editAmount('sheet.sum',s.sum,g.cur),b,(_,s)=>{
    const maximum=sign<0?saved(g):Infinity;
    const n=readMoney(s.sum,g.cur);
    if(!n)return fail(i,'Введите положительную сумму в валюте цели.',{currency:g.cur,maximum});
    if(n>maximum) {
      playHaptic('reject');
      return fail(i,'Сумма превышает накопления.',{currency:g.cur,maximum});
    }
    g.deposits.push({id:newId(),date:TODAY,cents:n*sign});changed(i,sign>0?'Пополнение записано':'Снятие записано');
    if(saved(g)>=g.target) playHaptic('confirm');
  },sign>0?'Пополнить':'Снять',{sum:'',withdrawal:sign<0});
}
flowActions['goal-add']=(i,v,b)=>goalAdjustment(i,v,b,1);
flowActions['goal-sub']=(i,v,b)=>goalAdjustment(i,v,b,-1);
flowActions['goal-new']=i=>{frames[i].goalDraft={id:0,name:'',target:'',saved:'',cur:defaultCurrency(),due:'',photo:''};go(i,'goalForm');};
flowActions['goal-edit']=(i,v)=>{
  const g=goalById(Number(v));if(!g||saved(g)>=g.target)return;
  frames[i].goalId=g.id;frames[i].goalDraft={id:g.id,name:g.name,target:moneyInput(g.target),saved:moneyInput(saved(g)),initialSaved:saved(g),cur:g.cur,due:g.due,photo:g.photo};go(i,'goalForm');
};
flowViews.goalForm=f=>{
  const d=f.goalDraft;
  const preview=d.photo?'<img class="goal-photo" alt="" src="'+escapeHtml(d.photo)+'">':'';
  const photo='<label>'+preview+'<span>'+(d.photo?'Заменить фото':'Выбрать фото')+'</span><input type="file" accept="image/*" data-file="goal-photo"></label>'
    +(d.photo?button('goal-photo-clear','Убрать фото','','text-action danger'):'');
  const name=field('flag','Название',entry('goalDraft.name',d.name,'text','maxlength="100" placeholder="На что копим?"'));
  const target=field('stack','Целевая сумма',entry('goalDraft.target',d.target,'text','inputmode="decimal" placeholder="0"'));
  const details=field('take','Уже накоплено',entry('goalDraft.saved',d.saved,'text','inputmode="decimal" placeholder="0"'))+
    field('pie','Валюта',picker('goalDraft.cur',currencyCodes,d.cur,'Валюта цели'))+
    field('date','Срок · необязательно',entry('goalDraft.due',d.due,'date','min="'+addDays(TODAY,1)+'"'));
  const fields='<div class="group">'+name+target+(firstRun?'</div><div class="group">':'')+details+'</div>';
  return goalScreenLayout(d.id?'Редактировать цель':'Новая цель',
    fields+'<div class="group spaced photo-picker">'+photo+'</div>'+errorText(f),
    {action:primary('goal-save',d.id?'Сохранить цель':entryLabels.goal,'check')});
};
flowActions['goal-photo-clear']=i=>{frames[i].goalDraft.photo='';render(i,true);};
async function readDemoPhoto(file,maxSize) {
    const img=await createImageBitmap(file);
    const scale=Math.min(1,maxSize/Math.max(img.width,img.height));
    const canvas=document.createElement('canvas');
    canvas.width=Math.max(1,Math.round(img.width*scale));canvas.height=Math.max(1,Math.round(img.height*scale));
    canvas.getContext('2d').drawImage(img,0,0,canvas.width,canvas.height);img.close();
    return canvas.toDataURL('image/jpeg',0.8);
}
async function selectPhoto(i,file) {
  const d=frames[i].goalDraft;
  try {
    const photo=await readDemoPhoto(file,720);
    if(frames[i].goalDraft===d&&frames[i].route==='goalForm'){d.photo=photo;render(i,true);}
  } catch {if(frames[i].goalDraft===d)fail(i,'Не удалось прочитать фото. Выберите другое изображение.');}
}
flowActions['goal-save']=i=>{
  const f=frames[i],d=f.goalDraft,n=readMoney(d.target,d.cur),current=readMoney(d.saved||'0',d.cur,true);
  if(!d.name.trim()||!n||current===null||current>=n)return fail(i,'Введите название и целевую сумму. Накопленная сумма должна быть меньше цели.');
  const existing=d.id?goalById(d.id):null;
  if(existing&&saved(existing)!==d.initialSaved)return fail(i,'Накопления изменились в другой панели. Откройте цель заново, чтобы увидеть новый остаток.');
  if(d.due&&d.due<=TODAY&&d.due!==existing?.due)return fail(i,'Выберите будущую дату.');
  const g=existing||{id:newId(),created:TODAY,deposits:[]};
  if(!d.id&&current>0) g.deposits.push({id:newId(),date:g.created,cents:current,isInitial:true});
  Object.assign(g,{name:d.name.trim(),target:n,cur:d.cur,due:d.due,photo:d.photo,opening:current-g.deposits.reduce((sum,x)=>sum+x.cents,0)});
  if(!d.id) {
    savings.unshift(g);
    started.goals=true;
  }
  f.goalId=g.id;
  if(f.trail.at(-1)==='welcome')return finishFirstRun(i,'goalDetail');
  if(firstRun&&!d.id) {
    setRoute(f,'goalDetail','replace');
    return changed(i);
  }
  pop(i,'Цель сохранена');
};
flowActions['goal-delete']=(i,v,b)=>{
  const id=Number(v),g=goalById(id);
  showDialog(i,'Удалить цель?',()=>'<p class="note">'+escapeHtml(g.name)+' и история пополнений и снятий будут удалены.</p>',b,()=>{
    savings=savings.filter(goal=>goal.id!==id);
    changed(i,'Цель удалена');
  },'Удалить',{cancelBelow:true});
};
