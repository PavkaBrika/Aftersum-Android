'use strict';

flowNames.welcome='Первая запись';
flowNames.guideResult='Запись сохранена';

flowViews.welcome=()=>layout(`
  <section class="guide-intro">
    <h2>Что хотите записать?</h2>
    <p>Попробуйте Aftersum на одной своей записи. Выберите, с чего начать.</p>
  </section>
  <div class="group guide-options">
    ${guideOption('expense','pie','Покупку','Посмотреть, сколько потратили и на что.')}
    ${guideOption('debt','book','Долг','Запомнить, кто кому должен и сколько.')}
  </div>`,{action:button('guide-skip','Пока пропустить','','guide-skip')});

function guideOption(value,symbol,title,description) {
  return `<button class="guide-option" data-act="guide-start" data-value="${value}">
    <span class="settings-icon">${icon(symbol,20)}</span>
    <span><strong>${title}</strong><small>${description}</small></span>${icon('chevron',18)}
  </button>`;
}

flowActions['guide-start']=(i,choice)=>{
  const f=frames[i];
  f.guided=true;
  if(choice==='debt') {
    f.d=draft();
    f.back='home';
    go(i,'new');
  } else {
    f.financeDir='Расходы';
    f.day=TODAY;
    flowActions['record-new'](i);
  }
};

flowActions['guide-skip']=i=>{
  started.introSeen=true;
  setRoute(frames[i],'finance','forward');
  persistDemo();
  render(i);
};

function showGuideResult(i,title,value,description,destination,label) {
  const f=frames[i];
  f.guided=false;
  f.trail=[];
  f.guideResult={title,value,description,destination,label};
  started.introSeen=true;
  setRoute(f,'guideResult','forward');
  changed(i);
}

flowViews.guideResult=f=>{
  const result=f.guideResult;
  return layout(`<section class="guide-intro"><h2>${escapeHtml(result.title)}</h2></section>
    <section class="balance guide-receipt"><strong>${escapeHtml(result.value)}</strong>
    <p>${escapeHtml(result.description)}</p></section>`,
    {action:primary('guide-finish',result.label,'chevron')});
};

flowActions['guide-finish']=i=>{
  const f=frames[i];
  setRoute(f,f.guideResult.destination,'forward');
  f.guideResult=null;
  render(i);
};
