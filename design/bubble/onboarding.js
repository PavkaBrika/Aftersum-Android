'use strict';

flowNames.intro='Добро пожаловать';
flowNames.welcome='Первый запуск';

const entryLabels={expense:'Записать расход',income:'Записать доход',debt:'Записать долг',goal:'Создать цель'};
const isGuideScene=route=>route==='intro'||route==='welcome';
const isGuideRoute=route=>isGuideScene(route)||route==='backupRestore'||route==='backupRestoreDrive';
const guideEase='cubic-bezier(.30,.72,.28,1)';
const guideRouteDuration=650;
const guideSheetExitDuration=500;

function guideScene(content) {
  // The four-point silhouette matches the stars in the Aftersum paywall.
  const star=svg('<path fill="currentColor" d="M12 0C13.56 7.92 16.08 10.44 24 12C16.08 13.56 13.56 16.08 12 24C10.44 16.08 7.92 13.56 0 12C7.92 10.44 10.44 7.92 12 0Z"/>');
  return layout(`
    <div class="guide-art" aria-hidden="true">
      <div class="guide-artwork">
        <div class="guide-aura"><i class="guide-coin"></i>
          <span class="guide-star guide-star-large">${star}</span>
          <span class="guide-star guide-star-small">${star}</span>
          <i class="guide-orbit-dot"></i>
        </div>
        <img class="guide-mark" src="../../app/src/main/res/drawable-nodpi/aftersum_launcher_mark.png" alt="" width="432" height="432">
      </div>
    </div>
    <section class="guide-panel">
      <div class="guide-surface" aria-hidden="true"></div>
      <div class="guide-content">${content}</div>
    </section>`);
}

flowViews.intro=()=>guideScene(`
  <h2 class="intro-title">Добро пожаловать<br>в Aftersum</h2>
  <p class="intro-description">Записывайте расходы и доходы, следите за долгами и копите на цели.</p>
  <div class="intro-actions">
    ${primary('guide-continue','Начать','')}
    ${button('backup-restore-open','Восстановить из копии','','text-action')}
  </div>`);

flowActions['guide-continue']=i=>{
  playHaptic('selection');
  go(i,'welcome');
};

flowViews.welcome=()=>guideScene(`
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
  ${button('guide-skip','Пропустить','','text-action guide-skip')}`);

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
  playHaptic('selection');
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

function guideBounds(panel) {
  const artwork=panel.querySelector('.guide-artwork');
  const surface=panel.querySelector('.guide-surface');
  if(artwork&&surface)return {
    art:artwork.getBoundingClientRect(),
    sheet:surface.getBoundingClientRect(),
    content:panel.querySelector('.guide-content'),
  };
}

function animateGuideLaunch(panel) {
  if(reducedMotion.matches||!panel.getClientRects().length)return;
  const phone=panel.querySelector('.phone');
  const artwork=phone.querySelector('.guide-artwork');
  const mark=phone.querySelector('.guide-mark');
  const sheet=phone.querySelector('.guide-panel');
  const launch=document.createElement('div');
  launch.className='guide-launch';
  launch.setAttribute('aria-hidden','true');
  const cover=document.createElement('div');
  cover.className='guide-launch-cover';
  launch.append(cover);
  phone.prepend(launch);

  const {art}=guideBounds(panel);
  const viewport=phone.getBoundingClientRect();
  const dy=viewport.top+viewport.height/2-art.top-art.height/2;
  const launchMarkScale=1.5*cover.offsetWidth/mark.offsetWidth;
  const revealMark={delay:160,duration:680,easing:guideEase};
  const fade=launch.animate([{opacity:1},{opacity:0}],revealMark);
  const removeLaunch=()=>launch.remove();
  fade.finished.then(removeLaunch,removeLaunch);
  phone.querySelector('.status').animate([{color:'var(--soft)'},{color:'var(--hero-ink)'}],
    {...revealMark,fill:'backwards'});
  mark.animate([{scale:launchMarkScale},{scale:1}],{...revealMark,fill:'backwards'});
  phone.querySelector('.guide-aura').animate([{opacity:0,scale:.84},{opacity:1,scale:1}],
    {delay:335,duration:790,easing:guideEase,fill:'backwards'});

  const lift={delay:840,duration:950,easing:guideEase,fill:'backwards'};
  const dock=phone.querySelector('.screen-bottom-fade');
  const dockDelay=lift.delay+60;
  dock.animate([{visibility:'hidden'},{visibility:'visible'}],
    {delay:dockDelay,duration:1,fill:'backwards'});
  dock.querySelector('.gesture').animate([{opacity:0},{opacity:1}],
    {delay:dockDelay,duration:500,fill:'backwards'});
  artwork.animate([{transform:`translateY(${dy}px)`},{transform:'none'}],lift);
  sheet.inert=true;
  const arrival=sheet.animate([{transform:`translateY(${sheet.offsetHeight}px)`},{transform:'none'}],lift);
  const enableActions=()=>{sheet.inert=false;};
  arrival.finished.then(enableActions,enableActions);
}

function animateGuideTransition(panel,previous) {
  if(reducedMotion.matches||!previous)return;
  const current=guideBounds(panel);
  const distance=previous.sheet.top-current.sheet.top;
  const movement={duration:1000,easing:guideEase};
  const sheet=panel.querySelector('.guide-panel');
  sheet.animate([{transform:`translateY(${distance}px)`},{transform:'none'}],movement);
  panel.querySelector('.guide-surface').animate([{scale:`1 ${previous.sheet.height/current.sheet.height}`},{scale:'1 1'}],movement);
  const dy=previous.art.top+previous.art.height/2-current.art.top-current.art.height/2;
  const scale=previous.art.width/current.art.width;
  panel.querySelector('.guide-artwork').animate([{transform:`translateY(${dy}px) scale(${scale})`},{transform:'none'}],movement);
  // Keep the departing text on the paper until the new step has begun to rise.
  const outgoing=previous.content;
  outgoing.classList.add('guide-content-leaving');
  outgoing.inert=true;
  outgoing.setAttribute('aria-hidden','true');
  for(const control of outgoing.querySelectorAll('[data-act]'))control.removeAttribute('data-act');
  sheet.append(outgoing);
  const swapAt=movement.duration/2;
  const departure=outgoing.animate([{opacity:1},{opacity:0}],{duration:swapAt,easing:'ease-in',fill:'forwards'});
  const removeOutgoing=()=>outgoing.remove();
  departure.finished.then(removeOutgoing,removeOutgoing);
  current.content.animate([{opacity:0},{opacity:1}],{delay:swapAt,duration:swapAt,easing:guideEase,fill:'backwards'});
}
