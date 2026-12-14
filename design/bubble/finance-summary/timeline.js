'use strict';

const timelineFilters = ['Все', ...directions];
const dayHeading = new Intl.DateTimeFormat('ru-RU', {day: 'numeric', month: 'long', timeZone: 'UTC'});

function timelineDay(day) {
  if (day === TODAY) return 'Сегодня';
  if (day === addDays(TODAY, -1)) return 'Вчера';
  return day.slice(0, 4) === TODAY.slice(0, 4) ? dayHeading.format(dateUTC(day)) : fullDate(day);
}

function timelineRows(entries, { showCategory = true, totalLabel } = {}) {
  if (!entries.length) return empty('За этот период записей нет.');
  const days = new Map();
  const sorted = entries.slice().sort((a, b) => b.date.localeCompare(a.date) || b.id - a.id);
  for (const e of sorted) {
    if (!days.has(e.date)) days.set(e.date, { rows: [], cents: 0, currency: e.cur });
    const day = days.get(e.date);
    const c = categoryById(e.category);
    const income = c.dir === 'Доходы';
    const signed = income ? e.cents : -e.cents;
    day.cents += signed;
    day.rows.push(`<button class="person-row" data-act="record-actions"
      data-value="${e.id}" data-motion-row="record-${e.id}">
      ${badge(c)}
      <span class="person-text"><strong>${escapeHtml(e.note || c.name)}</strong>
        ${e.note && showCategory ? `<small>${escapeHtml(c.name)}</small>` : ''}
      </span>
      <span class="money ${income ? 'pos' : 'neg'}">${motionAmount('record-' + e.id, signed, e.cur, true)}</span>
    </button>`);
  }
  return Array.from(days, ([day, { rows, cents, currency }]) => {
    const total = totalLabel ? `<span class="day-total" title="${totalLabel}">
      ${motionAmount('day-' + day, cents, currency, true)}
    </span>` : '';
    return `<section class="entry-day">
      <h4><time datetime="${day}">${timelineDay(day)}</time>${total}</h4>
      <div class="people">${rows.join('')}</div>
    </section>`;
  }).join('');
}

function timelineView(f, period, summary) {
  const filter = f.timelineFilter;
  const all = filter === 'Все';
  const entries = all ? period.entries : period.byDirection(filter);
  const action = all ? 'Добавить запись' : filter === 'Доходы' ? entryLabels.income : entryLabels.expense;
  const filters = `<div class="finance-direction timeline-filters">
    ${segment('timeline-filter', timelineFilters, filter)}
  </div>`;
  const title = `<div class="section-title"><h3>Операции</h3>
    ${button('analytics', 'Аналитика', '', 'open-analytics', 'pie')}
  </div>`;
  const top = summary + periodControls(f, period.start, period.end);
  const dock = { fab: addFab('record-new', action), navigation: nav('finance') };
  if (variant === 'classic') {
    return layout(top + filters + title + timelineRows(entries), {
      ...dock, topBar: '<div class="finance-header">' + heading('Финансы') + '</div>',
    });
  }
  const totalLabel = all ? 'Доходы минус расходы за день' : filter + ' за день';
  const rows = timelineRows(entries, { totalLabel });
  const card = `<div class="timeline-space">
    <section class="pref-group timeline-card">${title}${filters}${rows}</section>
  </div>`;
  return layout(heading('Финансы') + top + card, dock);
}

// Start a new selection at its first row without expanding a collapsed header.
function resetFeedOffset(i) {
  const card = sections[i].querySelector('.timeline-card');
  if (!card) return;
  const title = card.querySelector('.section-title');
  const tabs = card.querySelector('.timeline-filters');
  const hidden = tabs.getBoundingClientRect().top - title.getBoundingClientRect().bottom;
  if (hidden > 0) card.closest('.scroll').scrollTop -= hidden;
}

flowActions['timeline-filter'] = (i, value) => {
  const f = frames[i];
  const from = timelineFilters.indexOf(f.timelineFilter);
  f.timelineFilter = value;
  if (value !== 'Все') f.financeDir = value;
  render(i, true);
  resetFeedOffset(i);
  const segment = sections[i].querySelector('.timeline-filters .segment');
  segment.style.setProperty('--slide-from', (from - timelineFilters.indexOf(value)) * 100 + '%');
};

function startTimelineRecord(i) {
  const f = frames[i];
  if (f.timelineFilter !== 'Все') return beginRecord(i, f.timelineFilter);
  const opener = sections[i].querySelector('[data-act="record-new"]');
  showDialog(i, 'Добавить запись', () => `<div class="group entry-choices">
    ${directions.map((dir, index) => `<button class="person-row" data-act="choose-direction" data-value="${dir}">
      <span class="event-icon">${icon(index ? 'take' : 'give')}</span>
      <span class="person-text"><strong>${index ? 'Доход' : 'Расход'}</strong></span>
      ${icon('chevron', 16)}
    </button>`).join('')}
  </div>`, opener);
}

function beginRecord(i, direction) {
  const f = frames[i];
  const [start, end] = periodRange(f);
  newFinanceRecord(i, direction);
  if (f.period !== rangeLabel && !hasTimeline()) return;
  f.record.date = start <= TODAY && TODAY <= end ? TODAY : start;
  sections[i].querySelector('[data-field="record.date"]').value = f.record.date;
}
flowActions['choose-direction'] = beginRecord;

function revealSavedRecord(i, record) {
  const f = frames[i];
  if (f.timelineFilter !== 'Все' && f.timelineFilter !== record.dir) {
    f.timelineFilter = record.dir;
    render(i);
  }
  const id = record.id || ledger.entries.at(-1).id;
  const row = sections[i].querySelector(`[data-act="record-actions"][data-value="${id}"]`);
  row?.scrollIntoView({block: 'nearest', behavior: reducedMotion.matches ? 'instant' : 'smooth'});
}

// Drill-downs read the same period as the report, even after several steps.
flowRoots.analytics = 'finance';
flowNames.analytics = 'Аналитика';
flowActions.analytics = i => {
  const f = frames[i];
  f.report = { period: f.period, day: f.day, rangeDays: f.rangeDays, financeCur: f.financeCur };
  const { entries, byDirection } = financePeriodData(f);
  const incomeOnly = entries.length && !byDirection('Расходы').length;
  f.analyticsDir = f.timelineFilter === 'Все' ? (incomeOnly ? 'Доходы' : 'Расходы') : f.timelineFilter;
  f.selectedId = null;
  go(i, 'analytics');
};

flowActions['analytics-dir'] = (i, value) => {
  frames[i].analyticsDir = value;
  frames[i].selectedId = null;
  render(i, true);
};

function reportPeriod(f, { start, end }) {
  return `<div class="report-period">${icon('date', 16)} ${periodText(f, start, end)} · ${f.financeCur}</div>`;
}

const reportPercent = new Intl.NumberFormat('ru-RU', { maximumFractionDigits: 1 });
flowViews.analytics = f => {
  const period = financePeriodData(f.report);
  const active = period.byDirection(f.analyticsDir);
  const rows = categoryTotals(active, reportPercent.format);
  const tabs = `<div class="finance-direction ${f.analyticsDir === 'Расходы' ? 'expense' : 'income'}">
    ${segment('analytics-dir', directions, f.analyticsDir)}
  </div>`;
  const detail = rows.length
    ? chart(f, rows, f.analyticsDir) + titleRow('Категории', amount(entrySum(active), f.financeCur)) +
      `<div class="people">${categoryList(rows, f.financeCur)}</div>`
    : empty('За этот период записей нет.');
  const dates = variant === 'classic' ? reportPeriod(f.report, period)
    : periodControls(f.report, period.start, period.end, f.report.financeCur);
  return layout(dates + tabs + detail, { topBar: backbar('Аналитика', { pillTitle: true }) });
};

// Keep the all-time history reachable without mixing it into period totals.
flowNames.periodCategory = 'Операции категории';
flowRoots.periodCategory = 'analytics';
const allTimeHistory = flowActions['category-view'];
flowActions['category-view'] = (i, value) => {
  const f = frames[i];
  if (f.route !== 'analytics') return allTimeHistory(i, value);
  f.categoryId = Number(value);
  go(i, 'periodCategory');
};
flowActions['all-time'] = i => allTimeHistory(i, frames[i].categoryId);
flowViews.periodCategory = f => {
  const category = categoryById(f.categoryId);
  if (!category) return layout(empty('Категория удалена.'), { topBar: backbar('Операции', { pillTitle: true }) });
  const period = financePeriodData(f.report);
  const entries = period.entries.filter(e => e.category === category.id);
  const header = `<div class="section-title category-result"><h3>${amount(entrySum(entries), f.financeCur)}</h3>
    ${button('all-time', 'За всё время', '', 'chip', 'history')}</div>`;
  return layout(reportPeriod(f.report, period) + header + timelineRows(entries, { showCategory: false }), {
    topBar: backbar(category.name, { pillTitle: true }),
  });
};
