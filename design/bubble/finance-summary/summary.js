'use strict';

// Keep the example ledger in memory and its one preference separate from Bubble.
let variant = 'timeline';
const query = new URLSearchParams(location.search);
if (query.has('capture')) document.body.classList.add('capture');
const variantButtons = document.querySelectorAll('[data-variant]');
if ([...variantButtons].some(b => b.dataset.variant === query.get('variant'))) variant = query.get('variant');
const hasTimeline = () => variant === 'timeline' || variant === 'classic';
const periodKey = 'aftersum.finance-summary.feed-period';
function preferredPeriod() {
  try {
    const saved = localStorage.getItem(periodKey);
    if (periods.includes(saved)) return saved;
  } catch { /* Storage may be disabled for local previews. */ }
  return 'Месяц';
}

const studioFab = addFab;
addFab = (action, label, options) => studioFab(action, label, action === 'record-new' ? { showLabel: true } : options);
const bubbleFrame = featureFrame;
featureFrame = () => ({
  ...bubbleFrame(), period: variant === 'timeline' ? preferredPeriod() : 'Месяц',
  financeCur: 'RUB', timelineFilter: 'Все',
});
loadDemo = () => {
  categoryById(9).color = categoryColors[3];
  const rows = [
    ['10-05', 10, 43000, 'Зарплата'], ['10-07', 1, 6200, 'Супермаркет'],
    ['10-09', 6, 5000, 'Коммунальные услуги'], ['10-15', 3, 3600, 'Обед'],
    ['11-01', 10, 42000, 'Зарплата'], ['11-03', 6, 4500, 'Коммунальные услуги'],
    ['11-05', 1, 4380, 'Закупка на неделю'], ['11-07', 3, 2340, 'Ужин с друзьями'],
    ['11-18', 9, 180, ''], ['11-19', 2, 2520, 'Проездной'],
    ['11-20', 1, 2820, 'Рынок'], ['11-20', 12, 6000, 'Дивиденды'],
    ['11-20', 3, 1260, 'Обед'], ['11-20', 1, 35, 'Фрукты', 'USD'],
  ];
  ledger.entries = rows.map(([day, category, units, note, cur = 'RUB'], i) => ({
    id: i + 1, date: '2026-' + day, category, cents: units * 100, cur, note,
  }));
};
persistDemo = () => true;
saveCopies = () => {};
resetDemo = () => {
  try { localStorage.removeItem(periodKey); } catch { /* No stored preference. */ }
  location.reload();
};

const variantPicker = document.querySelector('.variant-picker');
variantPicker.onchange = () => document.querySelector('[data-variant="' + variantPicker.value + '"]').click();
variantButtons.forEach(control => {
  variantPicker.add(new Option(control.textContent, control.dataset.variant, false, control.dataset.variant === variant));
  control.setAttribute('aria-pressed', String(control.dataset.variant === variant));
  control.onclick = () => {
    variant = control.dataset.variant;
    variantPicker.value = variant;
    for (const button of variantButtons) {
      button.setAttribute('aria-pressed', String(button === control));
    }
    const f = frames[0];
    setRoute(f, 'finance');
    f.trail = [];
    f.financeSharesOpen = false;
    render(0);
  };
});

// The Android picker also accepts an inclusive custom range.
const rangeLabel = 'Диапазон';
const standardRange = periodRange;
// Anchor a custom range at its end. Substituting TODAY also gives the
// comparison view the correct "current period" for the same duration.
periodRange = f => f.period === rangeLabel ? [addDays(f.day, 1 - f.rangeDays), f.day] : standardRange(f);
const standardText = periodText;
const fullDate = day => dateText(day) + ' ' + day.slice(0, 4);
periodText = (f, start, end) => {
  if (f.period === rangeLabel) return fullDate(start) + ' — ' + fullDate(end);
  const label = standardText(f, start, end);
  return label[0].toUpperCase() + label.slice(1);
};
// A report starts from the feed's range, then owns its dates until Back.
function periodTarget(frame) {
  return frame.route === 'analytics' ? frame.report : frame;
}

flowActions['period-pick'] = (i, value, trigger) => {
  const frame = frames[i];
  const f = periodTarget(frame);
  showDialog(i, 'Период', s => {
    const range = s.period === rangeLabel;
    return '<div class="group">' +
      field('date', 'Интервал', '<select data-field="sheet.period" data-refresh="true" aria-label="Интервал">' +
        options([...periods, rangeLabel], s.period) + '</select>') +
      field('date', range ? 'С' : 'Дата в периоде', entry('sheet.day', s.day, 'date')) +
      (range ? field('date', 'По', entry('sheet.endDay', s.endDay, 'date')) : '') +
      '</div>';
  }, trigger, (_, s) => {
    if (!s.day || (s.period === rangeLabel && (!s.endDay || s.day > s.endDay))) {
      return fail(i, 'Проверьте даты периода.');
    }
    f.period = s.period;
    f.day = s.period === rangeLabel ? s.endDay : s.day;
    if (s.period === rangeLabel) f.rangeDays = (dateUTC(s.endDay) - dateUTC(s.day)) / 86400000 + 1;
    else if (frame.route === 'finance' && variant === 'timeline') {
      try { localStorage.setItem(periodKey, s.period); } catch { /* Continue in memory. */ }
    }
    frame.selectedId = null;
    closeSheet(i);
    resetFeedOffset(i);
  }, 'Показать', { period: f.period, day: f.period === rangeLabel ? periodRange(f)[0] : f.day, endDay: periodRange(f)[1] });
};

function changePeriod(i, step) {
  const f = periodTarget(frames[i]);
  if (!step) f.day = TODAY;
  else if (f.period === 'Месяц' || f.period === 'Год') {
    const anchor = dateUTC(f.day);
    anchor.setUTCDate(1);
    anchor.setUTCMonth(anchor.getUTCMonth() + step * (f.period === 'Год' ? 12 : 1));
    f.day = isoDay(anchor);
  } else {
    const days = f.period === rangeLabel ? f.rangeDays : f.period === 'Неделя' ? 7 : 1;
    f.day = addDays(f.day, step * days);
  }
  frames[i].selectedId = null;
  render(i, true);
  resetFeedOffset(i);
  if (variant === 'timeline') {
    if (step) restoreActionFocus(sections[i], 'period-step', String(step));
    else restoreActionFocus(sections[i], 'period-pick');
  }
}
flowActions['period-step'] = (i, value) => changePeriod(i, Number(value));
flowActions['period-today'] = i => changePeriod(i, 0);

flowActions['record-new'] = i => {
  const f = frames[i];
  if (f.route === 'finance' && hasTimeline()) return startTimelineRecord(i);
  beginRecord(i, f.financeDir);
};

// Keep the range when saving inside it. Outside, move only far enough
// to include the entry, mirroring FinancePeriod.including().
const saveEntry = flowActions['record-save'];
flowActions['record-save'] = i => {
  const f = frames[i];
  const [start, end] = periodRange(f);
  const record = f.record;
  const fromReport = f.trail.includes('analytics');
  const feed = { day: f.day, financeCur: f.financeCur, financeDir: f.financeDir };
  saveEntry(i);
  if (f.route === 'financeForm') return;
  if (fromReport) {
    Object.assign(f, feed);
    render(i, true);
    return;
  }
  if (f.period === rangeLabel && f.day < end) {
    f.day = f.day < start ? addDays(f.day, f.rangeDays - 1) : end;
    render(i, true);
  }
  if (hasTimeline() && f.route === 'finance') revealSavedRecord(i, record);
};

const currentPeriodLabels = {
  'День': 'Сегодня', 'Неделя': 'Эта неделя', 'Месяц': 'Этот месяц',
  'Год': 'Этот год', [rangeLabel]: 'Сегодня',
};

function compactPeriodLabel(f, start, end) {
  if (f.period !== rangeLabel && f.period !== 'Неделя') return periodText(f, start, end).replace(/ г\.$/, '');
  // Keep the year unambiguous even for a week that crosses New Year.
  const short = day => day.slice(8) + '.' + day.slice(5, 7);
  if (start.slice(0, 4) === end.slice(0, 4)) return short(start) + '–' + short(end) + ' ' + end.slice(0, 4);
  return short(start) + '.' + start.slice(2, 4) + ' – ' + short(end) + '.' + end.slice(2, 4);
}

function periodControls(f, start, end, currency = '') {
  const current = f.period === rangeLabel ? end === TODAY : start <= TODAY && TODAY <= end;
  const suffix = currency ? ' · ' + currency : '';
  const label = periodText(f, start, end) + suffix;
  const prev = `<button class="period-step previous" data-act="period-step" data-value="-1" aria-label="Предыдущий период">${icon('chevron')}</button>`;
  const next = `<button class="period-step" data-act="period-step" data-value="1" aria-label="Следующий период">${icon('chevron')}</button>`;
  if (variant !== 'timeline') {
    const date = button('period-pick', label, '', 'period-current', 'date');
    const reset = current ? '' : iconButton('period-today', 'К текущему периоду', 'reset');
    return `<div class="period-line" data-range="${start}/${end}">${prev}${date}${next}${reset}</div>`;
  }

  // The shortcut shares the centre with the date. The outer buttons never move.
  const date = `<button class="period-current" data-act="period-pick" aria-label="Выбрать период, ${label}">
    ${icon('date', 16)}<span>${current ? label : compactPeriodLabel(f, start, end) + suffix}</span>
  </button>`;
  const destination = f.period === rangeLabel ? 'Закончить диапазон сегодня, сохранив его длину' : 'Вернуться к текущему периоду';
  const reset = current ? '' : `<button class="period-return" data-act="period-today"
    title="${destination}">${currentPeriodLabels[f.period]}</button>`;
  return `<div class="period-line period-nav" data-range="${start}/${end}">${prev}${date}${reset}${next}</div>`;
}

function categoryList(rows, currency) {
  return rows.map(({ category, cents, percent }) => `
    <button class="person-row" data-act="category-view" data-value="${category.id}" data-motion-row="category-${category.id}">
      ${badge(category)}
      <span class="person-text"><strong>${escapeHtml(category.name)}</strong><small>${percent}% от суммы</small></span>
      <span class="money">${motionAmount('category-' + category.id, cents, currency)}</span>${icon('chevron', 16)}
    </button>`).join('');
}

function entryList(entries) {
  return entries.slice().sort((a, b) => b.date.localeCompare(a.date) || b.id - a.id).map(e => {
    const category = categoryById(e.category);
    const detail = (e.note ? escapeHtml(category.name) + ' · ' : '') + fullDate(e.date);
    return `<button class="person-row" data-act="record-actions" data-value="${e.id}">
      ${badge(category)}
      <span class="person-text"><strong>${escapeHtml(e.note || category.name)}</strong><small>${detail}</small></span>
      <span class="money">${amount(e.cents, e.cur)}</span>${icon('chevron', 16)}
    </button>`;
  }).join('');
}

function shareRing(rows, selectedId) {
  let start = 0;
  const slices = rows.map(({category, share, percent}) => {
    const size = share * 100;
    const gap = rows.length === 1 ? 0 : Math.min(.65, size * .25);
    const arc = `<circle cx="60" cy="60" r="49" pathLength="100" fill="none"
      stroke="${category.color}" stroke-width="${category.id === selectedId ? 19 : 15}"
      stroke-dasharray="${size - gap} 100" stroke-dashoffset="-${start + gap / 2}"
      transform="rotate(-90 60 60)" data-act="sector" data-value="${category.id}"/>`;
    const angle = (start + size / 2) * Math.PI / 50;
    start += size;
    if (size < 10) return arc;
    return arc + `<text x="${60 + 49 * Math.sin(angle)}" y="${60 - 49 * Math.cos(angle)}">${percent}%</text>`;
  });
  return svg(slices.join(''), '0 0 120 120', 'class="distribution"');
}

function chart(f, rows, direction = f.financeDir) {
  const selected = rows.find(row => row.category.id === f.selectedId) || rows[0];
  const next = rows[(rows.indexOf(selected) + 1) % rows.length];
  return `<div class="chart" role="group" aria-label="${direction} по категориям">
    ${shareRing(rows, selected.category.id)}
    <div class="chart-value" aria-live="polite" aria-atomic="true">
      <span>${escapeHtml(selected.category.name)}</span>
      <strong>${selected.percent}%</strong>
      <span>${amount(selected.cents, f.financeCur)}</span>
      ${rows.length > 1 ? `<button data-act="sector" data-value="${next.category.id}" aria-label="Следующий сектор">${icon('chevron')}</button>` : ''}
    </div>
  </div>`;
}

flowActions['sector'] = (i, value, trigger) => {
  frames[i].selectedId = Number(value);
  render(i, true);
  if (trigger.matches('button')) sections[i].querySelector('.chart-value button').focus({ preventScroll: true });
};

flowActions['toggle-chart'] = i => {
  const f = frames[i], panel = sections[i];
  const scroller = panel.querySelector('.scroll');
  const timing = { duration: 200, easing: settleEase };
  const reveal = [{ opacity: 0, transform: 'scale(.93)' }, { opacity: 1, transform: 'scale(1)' }];
  const close = () => {
    if (!scroller.isConnected) return;
    f.financeSharesOpen = false;
    render(i, true);
    panel.querySelector('.scroll').scrollTop = f.beforeChart;
    restoreActionFocus(panel, 'toggle-chart');
  };
  if (f.financeSharesOpen) {
    if (reducedMotion.matches) return close();
    scroller.querySelector('.chart').animate(reveal.reverse(), timing).onfinish = close;
    return;
  }
  f.beforeChart = scroller.scrollTop;
  f.financeSharesOpen = true;
  f.selectedId = null;
  render(i, true);
  restoreActionFocus(panel, 'toggle-chart');
  const chart = panel.querySelector('.chart');
  if (!reducedMotion.matches) chart.animate(reveal, timing);
  const viewport = panel.querySelector('.scroll');
  const room = panel.querySelector('.screen-dock').getBoundingClientRect().top;
  if (chart.getBoundingClientRect().bottom > room) {
    const tabs = panel.querySelector('.finance-direction');
    viewport.scrollBy({
      top: tabs.getBoundingClientRect().top - panel.querySelector('.screen-top').getBoundingClientRect().bottom - 4,
      behavior: reducedMotion.matches ? 'instant' : 'smooth',
    });
  }
};

function financePeriodData(f) {
  const [start, end] = periodRange(f);
  const entries = ledger.entries.filter(e => e.cur === f.financeCur && start <= e.date && e.date <= end);
  const byDirection = dir => entries.filter(e => categoryById(e.category).dir === dir);
  return { start, end, entries, byDirection };
}

function entrySum(items) {
  return items.reduce((total, e) => total + e.cents, 0);
}

function categoryTotals(active, formatPercent = Math.round) {
  const total = entrySum(active);
  const amounts = new Map();
  for (const e of active) amounts.set(e.category, (amounts.get(e.category) || 0) + e.cents);
  return Array.from(amounts, ([id, cents]) => {
    const category = categoryById(id);
    const share = cents / total;
    return { category, cents, share, percent: formatPercent(cents * 100 / total) };
  }).sort((a, b) => b.cents - a.cents);
}

const studioFinance = flowViews.finance;
flowViews.finance = f => {
  const period = financePeriodData(f);
  const { start, end, byDirection } = period;
  const currency = picker('frame.financeCur', currencyCodes, f.financeCur, 'Валюта финансов');
  const income = entrySum(byDirection('Доходы'));
  const spending = entrySum(byDirection('Расходы'));
  let summary = balanceSummary('Баланс за период', f.financeCur, currency,
    income, spending, 'Доходы', 'Расходы');
  if (variant === 'timeline') {
    // Long balances must not move the period controls down by a line.
    const netChars = amount(income - spending, f.financeCur, true).length;
    const flowChars = Math.max(amount(income, f.financeCur).length, amount(spending, f.financeCur).length);
    summary = `<div class="feed-balance" style="--net-chars:${netChars};--flow-chars:${flowChars}">${summary}</div>`;
  }
  if (hasTimeline()) return timelineView(f, period, summary);

  const active = byDirection(f.financeDir);
  const rows = categoryTotals(active);
  const key = [start, end, f.financeDir, f.financeCur].join('/');
  if (key !== f.chartKey || !rows.length) {
    f.chartKey = key;
    f.financeSharesOpen = false;
    f.selectedId = null;
  }
  if (variant === 'original') return studioFinance(f);

  const expense = f.financeDir === 'Расходы';
  const tabs = `<div class="finance-direction ${expense ? 'expense' : 'income'}">
    ${segment('finance-dir', directions, f.financeDir)}</div>`;
  const feed = variant === 'entries';
  const toggle = !rows.length ? '' : `<button class="chart-toggle" data-act="toggle-chart" aria-expanded="${f.financeSharesOpen}">
    ${shareRing(rows)} Доли ${icon('down', 16)}
  </button>`;
  const title = `<div class="section-title"><h3>${feed ? 'Операции' : 'Категории'}</h3>${toggle}</div>`;
  const list = !rows.length ? empty('За этот период записей нет.') :
    `<div class="people">${feed ? entryList(active) : categoryList(rows, f.financeCur)}</div>`;
  const body = periodControls(f, start, end) + summary + tabs + title +
    (f.financeSharesOpen ? chart(f, rows) : '') + list;
  return layout(body, {
    topBar: '<div class="finance-header">' + heading('Финансы') + '</div>',
    fab: addFab('record-new', expense ? entryLabels.expense : entryLabels.income),
    navigation: nav('finance'),
  });
};
