'use strict';

flowNames.intro='Добро пожаловать';
flowNames.welcome='Первый запуск';
flowNames.guideExample='Пример';

const entryLabels={expense:'Записать расход',income:'Записать доход',debt:'Записать долг',goal:'Создать цель'};

flowViews.intro=()=>layout(`
  <div class="intro-art" aria-hidden="true">
    <img src="../../app/src/main/res/drawable-nodpi/aftersum_launcher_mark.png" alt="" width="432" height="432">
  </div>
  <section class="intro-copy">
    <h2>Добро пожаловать<br>в Aftersum</h2>
    <p>Записывайте расходы и доходы, следите за долгами и копите на цели.</p>
  </section>`,{
  action:primary('guide-continue','Начать','')+
    '<div class="intro-links">'+button('backup-restore-open','Восстановить из копии','','text-action')+
    button('guide-skip','Пропустить','','text-action guide-link')+'</div>'
});

flowActions['guide-continue']=i=>go(i,'welcome');

flowViews.welcome=()=>layout(`
  <div class="guide-choice-heading">
    ${iconButton('back','Назад','back')}
    <h2 class="guide-title">С чего хотите начать?</h2>
  </div>
  <div class="group guide-options">
    ${guideOption('expense','give','Увидеть, на что ушли деньги')}
    ${guideOption('income','take','Учесть зарплату и другие поступления')}
    ${guideOption('debt','book','Запомнить, кто кому должен и сколько')}
    ${guideOption('goal','flag','Следить, сколько осталось накопить')}
  </div>
  ${button('guide-example','Посмотреть пример','','text-action guide-link')}`,
  {action:button('guide-skip','Пропустить','','text-action guide-link')});

function guideOption(value,symbol,description) {
  return `<button class="guide-option" data-act="guide-start" data-value="${value}">
    <span class="guide-option-icon">${icon(symbol,20)}</span>
    <span><strong>${entryLabels[value]}</strong><small>${description}</small></span>${icon('chevron',18)}
  </button>`;
}

function startGuideDebt(i) {
  const f=frames[i];
  f.d=draft();
  go(i,'new');
}

flowActions['guide-start']=(i,choice)=>{
  if(choice==='debt')return startGuideDebt(i);
  if(choice==='goal')return flowActions['goal-new'](i);
  newFinanceRecord(i,choice==='expense'?'Расходы':'Доходы');
};

function finishFirstRun(i,route,message) {
  const f=frames[i];
  started.introSeen=true;
  f.trail=[];
  f.returnPoints.clear();
  setRoute(f,route,'replace');
  changed(i,message);
}

flowActions['guide-skip']=i=>finishFirstRun(i,'finance');

flowActions['guide-example']=i=>{
  const f=frames[i];
  f.examplePerson={id:1,name:'Саша',art:0,cur:'RUB',
    loans:[{id:1,principal:200000,date:TODAY,note:'',due:'',reminder:'',returns:[]}]};
  f.personSection='open';
  f.historyFilter='all';
  go(i,'guideExample');
};

flowViews.guideExample=f=>{
  const p=f.examplePerson;
  const practiced=p.loans.some(loan=>loan.returns.length);
  return layout(`<section class="guide-example-note">
      <strong>Пример</strong>
      <p>Можно попробовать возврат. Ваши записи не изменятся.</p>
    </section>
    ${personBalance(p)}
    ${history(p,f,true)}
    <div class="guide-example-actions">
      ${button('guide-own-debt','Записать свой долг','',practiced?'btn':'btn outlined','plus')}
      ${button('guide-back','Вернуться к выбору','','text-action guide-link')}
    </div>`,{
    topBar:backbar(p.name,{avatar:personAvatar(p)})
  });
};

flowActions['guide-back']=i=>{
  frames[i].examplePerson=null;
  pop(i);
};

flowActions['guide-own-debt']=i=>{
  const f=frames[i];
  f.examplePerson=null;
  f.d=draft();
  setRoute(f,'new','replace');
  render(i);
};
