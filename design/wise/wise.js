'use strict';

const TODAY = '2026-11-20';
const currencySigns = { RUB: '₽', USD: '$', EUR: '€', GBP: '£' };
const currencyCodes = Object.keys(currencySigns);
const directions = ['Расходы', 'Доходы'];
const periods = ['День', 'Неделя', 'Месяц', 'Год'];
const tabs = [
  ['home', 'Долги', 'book'],
  ['finance', 'Финансы', 'pie'],
  ['goals', 'Цели', 'flag'],
  ['settings', 'Настройки', 'settings']
];

const categoryColors = ['#e2f6d5', '#fff4c2', '#e4ecf7', '#f5e4ee', '#f3e9d8', '#dff3ef'];

const shapes = {
  book: '<path d="M3 5.5c3-1 6.5-.1 9 2 2.5-2.1 6-3 9-2v13c-3-1-6.5 0-9 2-2.5-2-6-3-9-2zM12 8v12"/>',
  pie: '<path d="M10 3.5a8.8 8.8 0 1 0 10.5 10H10zM14 2.5v7.4h7.4A8 8 0 0 0 14 2.5z"/>',
  flag: '<path d="M5 21V4c5-4 9 4 15 0v10c-6 4-10-4-15 0"/>',
  settings: '<path d="M3 6h6m4 0h8M3 12h11m4 0h3M3 18h3m4 0h11"/><circle cx="11" cy="6" r="2"/><circle cx="16" cy="12" r="2"/><circle cx="8" cy="18" r="2"/>',
  search: '<circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 5 5"/>',
  plus: '<path d="M12 5v14M5 12h14"/>',
  back: '<path d="m13 5-7 7 7 7M6 12h15"/>',
  down: '<path d="m6 9 6 6 6-6"/>',
  chevron: '<path d="m9 5 7 7-7 7"/>',
  close: '<path d="m6 6 12 12M6 18 18 6"/>',
  check: '<path d="m4 12 5 5L20 6"/>',
  give: '<path d="M5 17 17 5M8 5h9v9"/>',
  take: '<path d="M18 5 6 17m0-9v9h9"/>',
  date: '<rect x="3" y="5" width="18" height="16" rx="4"/><path d="M7 3v4m10-4v4M3 10h18"/>',
  user: '<circle cx="12" cy="8" r="4"/><path d="M4 21a8 8 0 0 1 16 0"/>',
  note: '<path d="M5 3h14a2 2 0 0 1 2 2v10l-6 6H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2zM14 21v-6h6M7 8h10M7 12h6"/>',
  trash: '<path d="M4 6h16M9 6V3h6v3M6 6l1 15h10l1-15M10 10v7m4-7v7"/>',
  edit: '<path d="m4 16-1 5 5-1L20 8l-4-4zM14 6l4 4"/>',
  share: '<circle cx="6" cy="12" r="2.7"/><circle cx="18" cy="5" r="2.7"/><circle cx="18" cy="19" r="2.7"/><path d="m8.4 10.6 7.2-4.2m-7.2 7 7.2 4.2"/>',
  moon: '<path d="M20.5 14A8.8 8.8 0 0 1 10 3.5 9 9 0 1 0 20.5 14z"/>',
  sun: '<circle cx="12" cy="12" r="4"/><path d="M12 2v2m0 16v2M2 12h2m16 0h2M5 5l1.5 1.5m11 11L19 19M5 19l1.5-1.5m11-11L19 5"/>',
  reset: '<path d="M3 10a9 9 0 1 1 1 7M3 4v6h6"/>',
  sliders: '<path d="M4 7h10M18 7h2M4 17h2M10 17h10"/><circle cx="16" cy="7" r="2"/><circle cx="8" cy="17" r="2"/>'
};

const esc = v => String(v ?? '').replace(/[&<>"']/g, ch => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[ch]));
const svg = (body, view = '0 0 24 24', attrs = '') => `<svg xmlns="http://www.w3.org/2000/svg" aria-hidden="true" viewBox="${view}" ${attrs}>${body}</svg>`;
const icon = (name, size = 19) => svg(shapes[name], '0 0 24 24', `width="${size}" height="${size}" fill="none" stroke="currentColor" stroke-width="1.85" stroke-linecap="round" stroke-linejoin="round"`);

function motif(index) {
  const palettes = [
    ['#e2f6d5', '#054d28'],
    ['#e4ecf7', '#1d3d6a'],
    ['#fff4c2', '#6a5200'],
    ['#fdeaea', '#a72027'],
    ['#ece8f6', '#4a357a']
  ];
  const [bg, ink] = palettes[index % palettes.length];
  const marks = [
    `<circle cx="24" cy="24" r="10" fill="${ink}" opacity="0.18"/><path d="M18 24h12M24 18v12" stroke="${ink}" stroke-width="3" stroke-linecap="round"/>`,
    `<path d="M13 31 31 13M18 35l17-17M13 21l8-8" stroke="${ink}" stroke-width="3" stroke-linecap="round"/>`,
    `<rect x="14" y="15" width="20" height="5" rx="2.5" fill="${ink}"/><rect x="14" y="23" width="14" height="5" rx="2.5" fill="${ink}" opacity="0.65"/><rect x="14" y="31" width="20" height="5" rx="2.5" fill="${ink}"/>`,
    `<path d="m24 11 4 9 9 4-9 4-4 9-4-9-9-4 9-4z" fill="${ink}"/>`
  ];
  return `<span class="motif">${svg(`<circle cx="24" cy="24" r="24" fill="${bg}"/>${marks[index % marks.length]}`, '0 0 48 48')}</span>`;
}

const statusBar = `<div class="status" aria-hidden="true"><span>9:41</span><div class="status-icons">${
  svg('<path fill="currentColor" d="M1 11h2v3H1zm4-3h2v6H5zm4-3h2v9H9zm4-3h2v12h-2z"/>', '0 0 17 16') +
  svg('<path fill="currentColor" d="M0 5Q8-1 16 5l-8 9z"/>', '0 0 16 16') +
  svg('<rect x="1" y="3" width="19" height="10" rx="2" fill="none" stroke="currentColor"/><rect x="3" y="5" width="14" height="6" rx="1" fill="currentColor"/><path d="M22 6v4" stroke="currentColor" stroke-width="2"/>', '0 0 24 16')
}</div></div>`;

const gestureBar = '<div class="gesture" aria-hidden="true"></div>';
const numFmt = new Intl.NumberFormat('ru-RU', { maximumFractionDigits: 2 });
const amount = (cents, cur, withSign = false) => {
  const sign = cents < 0 ? '−' : (withSign && cents > 0 ? '+' : '');
  return `${sign}${numFmt.format(Math.abs(cents) / 100)}\u00a0${currencySigns[cur] || cur}`;
};
const dateText = day => new Intl.DateTimeFormat('ru-RU', { day: 'numeric', month: 'short', timeZone: 'UTC' }).format(new Date(`${day}T12:00:00Z`)).replace(/\.$/, '');
const parseAmount = raw => {
  const s = String(raw || '').replace(/[\s\u00a0]/g, '').replace(',', '.');
  if (!/^\d{1,10}([.]\d{1,2})?$/.test(s)) return 0;
  const [w, p = ''] = s.split('.');
  return Number(w) * 100 + Number(p.padEnd(2, '0'));
};

let dark = new URLSearchParams(location.search).get('dark') === '1';
let currentPanel = 0;
let serial = 50;
let people, ledger, savings, frames;

function resetDemoData() {
  people = [
    { id: 1, name: 'Анна Соколова', cur: 'RUB', art: 0, loans: [{ id: 1, principal: 1600000, note: 'Поездка в Казань', date: '2026-11-05', due: '2026-11-21', returns: [{ id: 11, amount: 360000, date: '2026-11-14', cancelled: false }] }] },
    { id: 2, name: 'Михаил Орлов', cur: 'RUB', art: 1, loans: [{ id: 2, principal: -420000, note: 'Билеты', date: '2026-11-07', due: '2026-11-18', returns: [] }] },
    { id: 3, name: 'Елена Ким', cur: 'RUB', art: 2, loans: [{ id: 3, principal: 750000, note: 'За жильё', date: '2026-11-10', due: '', returns: [] }] },
    { id: 4, name: 'Илья Волков', cur: 'RUB', art: 3, loans: [{ id: 4, principal: 260000, note: 'Ужин', date: '2026-11-15', due: '', returns: [] }] },
    { id: 5, name: 'Дарья Ли', cur: 'USD', art: 1, loans: [{ id: 5, principal: 8000, note: 'Книги', date: '2026-11-12', due: '', returns: [] }] }
  ];
  ledger = {
    categories: [
      { id: 1, name: 'Продукты', emoji: '🍽️', color: categoryColors[0], dir: 'Расходы' },
      { id: 2, name: 'Транспорт', emoji: '🚇', color: categoryColors[1], dir: 'Расходы' },
      { id: 3, name: 'Кафе', emoji: '☕', color: categoryColors[2], dir: 'Расходы' },
      { id: 4, name: 'Здоровье', emoji: '❤️', color: categoryColors[3], dir: 'Расходы' },
      { id: 10, name: 'Зарплата', emoji: '💵', color: categoryColors[0], dir: 'Доходы' },
      { id: 11, name: 'Инвестиции', emoji: '💼', color: categoryColors[2], dir: 'Доходы' }
    ],
    entries: [
      { id: 1, category: 1, cents: 285000, note: 'Продукты на неделю', date: TODAY, cur: 'RUB' },
      { id: 2, category: 1, cents: 80000, note: 'Рынок', date: TODAY, cur: 'RUB' },
      { id: 3, category: 2, cents: 124000, note: 'Проездной', date: TODAY, cur: 'RUB' },
      { id: 4, category: 3, cents: 96000, note: 'Обед', date: TODAY, cur: 'RUB' },
      { id: 5, category: 10, cents: 7400000, note: 'Аванс', date: TODAY, cur: 'RUB' }
    ]
  };
  savings = [
    {
      id: 1, name: 'Путешествие', target: 9000000, cur: 'RUB', due: '2027-03-01', created: '2026-10-01',
      deposits: [
        { id: 1, date: '2026-10-01', cents: 1500000, initial: true },
        { id: 2, date: '2026-11-09', cents: 1250000 },
        { id: 3, date: '2026-11-17', cents: 850000 }
      ]
    },
    {
      id: 2, name: 'Наушники', target: 1800000, cur: 'RUB', due: '', created: '2026-09-18',
      deposits: [
        { id: 4, date: '2026-09-18', cents: 1200000, initial: true },
        { id: 5, date: '2026-11-12', cents: 600000 }
      ]
    }
  ];
  frames = ['home', 'finance', 'goals'].map(route => ({
    route,
    stack: [],
    cur: 'RUB',
    filter: 'all',
    search: false,
    query: '',
    personId: 1,
    personSection: 'open',
    financeDir: 'Расходы',
    financeCur: 'RUB',
    period: 'День',
    day: TODAY,
    categoryId: 1,
    goalId: 1,
    sheet: null,
    error: '',
    toast: '',
    draftDebt: { dir: 1, sum: '', name: '', note: '', cur: 'RUB', due: '' },
    draftFin: { dir: 'Расходы', sum: '', category: 1, cur: 'RUB', date: TODAY, note: '' },
    draftGoal: { name: '', target: '', saved: '', cur: 'RUB', due: '' }
  }));
}

const remaining = l => Math.abs(l.principal) - l.returns.reduce((s, r) => s + (r.cancelled ? 0 : r.amount), 0);
const balance = p => p.loans.reduce((s, l) => s + Math.sign(l.principal) * remaining(l), 0);
const saved = g => g.deposits.reduce((s, d) => s + d.cents, 0);

function dueInfo(l) {
  if (remaining(l) === 0) return { text: 'Погашено', cls: 'badge-pos' };
  if (!l.due) return { text: 'Без срока', cls: '' };
  if (l.due < TODAY) return { text: `Просрочен · ${dateText(l.due)}`, cls: 'is-late' };
  if (l.due === TODAY) return { text: 'Срок сегодня', cls: 'is-soon' };
  if (l.due === '2026-11-21') return { text: 'Срок завтра', cls: 'is-soon' };
  return { text: `До ${dateText(l.due)}`, cls: '' };
}

function addDays(day, n) {
  const d = new Date(`${day}T12:00:00Z`);
  d.setUTCDate(d.getUTCDate() + n);
  return d.toISOString().slice(0, 10);
}

function periodRange(f) {
  if (f.period === 'Неделя') {
    const d = new Date(`${f.day}T12:00:00Z`);
    const start = addDays(f.day, -((d.getUTCDay() + 6) % 7));
    return [start, addDays(start, 6)];
  }
  if (f.period === 'Месяц') {
    const first = `${f.day.slice(0, 8)}01`;
    const d = new Date(`${first}T12:00:00Z`);
    d.setUTCMonth(d.getUTCMonth() + 1, 0);
    return [first, d.toISOString().slice(0, 10)];
  }
  if (f.period === 'Год') return [`${f.day.slice(0, 4)}-01-01`, `${f.day.slice(0, 4)}-12-31`];
  return [f.day, f.day];
}

function periodLabel(f, start, end) {
  if (f.period === 'Месяц') return new Intl.DateTimeFormat('ru-RU', { month: 'long', year: 'numeric', timeZone: 'UTC' }).format(new Date(`${start}T12:00:00Z`));
  if (f.period === 'Год') return start.slice(0, 4);
  if (f.period === 'Неделя') return `${dateText(start)} — ${dateText(end)}`;
  return `${dateText(start)} ${start.slice(0, 4)}`;
}

function navBar(activeRoute) {
  return `<nav class="nav" aria-label="Разделы">${tabs.map(([key, label, sym]) => `
    <button data-act="nav" data-value="${key}" ${activeRoute === key ? 'aria-current="page"' : ''}>
      ${icon(sym, 20)}<span>${label}</span>
    </button>`).join('')}</nav>`;
}

function backBar(title, trailing = '') {
  return `<header class="detailhead">
    <button class="icon-button" data-act="back" aria-label="Назад">${icon('back', 19)}</button>
    <div class="detail-title"><h2>${esc(title)}</h2></div>
    ${trailing || '<span class="detailhead-spacer"></span>'}
  </header>`;
}

function layout(body, { topBar = '', action = '', navigation = '' } = {}) {
  const cta = action ? `<div class="sticky-action">${action}</div>` : '';
  return `<div class="screen-top">${statusBar}${topBar}</div>
    <div class="scroll"><div class="screen-body">${body}</div></div>
    <div class="screen-dock">${navigation ? cta : ''}<div class="screen-bottom-fade">${navigation || cta}${gestureBar}</div></div>`;
}

function viewHome(f) {
  const list = people.filter(p => p.cur === f.cur);
  const plus = list.reduce((s, p) => s + Math.max(0, balance(p)), 0);
  const minus = list.reduce((s, p) => s + Math.max(0, -balance(p)), 0);
  const net = plus - minus;

  const topBar = `<div class="apphead">${f.search
    ? `<div class="people-search"><input data-bind="query" placeholder="Найти человека" value="${esc(f.query)}"><button class="icon-button" data-act="search-close" aria-label="Закрыть">${icon('close', 18)}</button></div>`
    : `<h2>Долги</h2><button class="icon-button" data-act="search-open" aria-label="Поиск">${icon('search', 18)}</button>`
  }</div>`;

  const currencies = [...new Set(['RUB', ...people.map(p => p.cur)])];
  const hero = f.search ? '' : `
    <section class="hero-dark">
      <div class="hero-top">
        <span class="eyebrow">Общий баланс</span>
        <span class="unit-picker">
          <select data-bind="cur" aria-label="Валюта">${currencies.map(c => `<option value="${c}" ${c === f.cur ? 'selected' : ''}>${c}</option>`).join('')}</select>
          ${icon('down', 14)}
        </span>
      </div>
      <div class="hero-money">${amount(net, f.cur, true)}</div>
      <div class="hero-grid">
        <div>
          <span class="hero-legend"><span class="dot-pos">${icon('take', 14)}</span>Мне должны</span>
          <strong>${amount(plus, f.cur)}</strong>
        </div>
        <div>
          <span class="hero-legend"><span class="dot-neg">${icon('give', 14)}</span>Я должен</span>
          <strong>${amount(minus, f.cur)}</strong>
        </div>
      </div>
    </section>`;

  const filtered = list.filter(p => {
    const b = balance(p);
    const matchDir = f.filter === 'all' || (f.filter === 'pos' ? b > 0 : b < 0);
    const matchQ = p.name.toLocaleLowerCase('ru').includes(f.query.trim().toLocaleLowerCase('ru'));
    return matchDir && matchQ;
  });

  const rows = filtered.length ? `<div class="card-group">${filtered.map(p => {
    const b = balance(p);
    const next = p.loans.filter(l => remaining(l) > 0 && l.due).sort((a, b) => a.due.localeCompare(b.due))[0];
    const d = next ? dueInfo(next) : { text: b === 0 ? 'Расчёт завершён' : 'Без срока', cls: '' };
    return `<button class="list-row" data-act="open-person" data-value="${p.id}">
      ${motif(p.art)}
      <span class="row-text"><strong>${esc(p.name)}</strong><small class="${d.cls}">${d.text}</small></span>
      <span class="money ${b < 0 ? 'neg' : 'pos'}">${amount(b, p.cur, true)}</span>
    </button>`;
  }).join('')}</div>` : '<div class="empty">Никого не найдено для этого фильтра.</div>';

  const body = `${hero}
    <div class="section-title"><h3>Люди</h3><small>${filtered.length}</small></div>
    <div class="tabs">${[['all', 'Все'], ['pos', 'Мне должны'], ['neg', 'Я должен']].map(([id, lbl]) =>
      `<button class="chip ${f.filter === id ? 'active' : ''}" data-act="filter" data-value="${id}">${lbl}</button>`
    ).join('')}</div>${rows}`;

  return layout(body, {
    topBar,
    action: f.search ? '' : `<button class="btn" data-act="new-debt">${icon('plus', 18)}Новый долг</button>`,
    navigation: f.search ? '' : navBar('home')
  });
}

function viewPerson(f) {
  const p = people.find(x => x.id === f.personId) || people[0];
  const sum = balance(p);
  const cls = sum < 0 ? 'debit' : sum === 0 ? 'neutral' : '';
  const openLoans = p.loans.filter(l => remaining(l) > 0);
  const settledLoans = p.loans.filter(l => remaining(l) === 0);
  const shown = f.personSection === 'open' ? openLoans : settledLoans;

  const loansHtml = shown.length ? shown.map(l => {
    const left = remaining(l);
    const paid = Math.abs(l.principal) - left;
    const pct = Math.round(100 * paid / Math.abs(l.principal));
    const lent = l.principal > 0;
    const d = dueInfo(l);
    const tagCls = left === 0 ? 'badge-pos' : (d.cls === 'is-late' ? 'badge-neg' : d.cls === 'is-soon' ? 'badge-warn' : 'badge-pos');
    return `<article class="loan-card">
      <div class="loan-top">
        <div><h4>${lent ? 'Дал в долг' : 'Взял в долг'}</h4><small class="eyebrow">${esc(l.note || 'Без комментария')} · ${dateText(l.date)}</small></div>
        <span class="${tagCls}">${d.text}</span>
      </div>
      <div class="loan-remaining">
        <span>${lent ? 'Осталось получить' : 'Осталось вернуть'}</span>
        <strong>${amount(left, p.cur)}</strong>
      </div>
      <div class="track"><i style="width:${pct}%"></i></div>
      <div class="goal-sub"><span>Возвращено ${amount(paid, p.cur)}</span><span>из ${amount(Math.abs(l.principal), p.cur)}</span></div>
      ${left ? `<button class="btn sm" data-act="open-repay" data-value="${l.id}">${icon('check', 16)}Учесть возврат</button>` : ''}
    </article>`;
  }).join('') : `<div class="empty">${f.personSection === 'open' ? 'Нет открытых долгов.' : 'Погашенных долгов пока нет.'}</div>`;

  const allReturns = p.loans.flatMap(l => l.returns.map(r => ({ ...r, dir: Math.sign(l.principal) })));
  const historyHtml = allReturns.length ? `<div class="section-title"><h3>История</h3><small>${allReturns.length}</small></div><div class="card-group">${allReturns.map(r => `
    <div class="list-row">
      <span class="activity-icon">${icon('take', 16)}</span>
      <span class="row-text"><strong>${r.dir > 0 ? 'Получен возврат' : 'Вернул долг'}</strong><small>${dateText(r.date)}</small></span>
      <span class="money">${amount(-r.dir * r.amount, p.cur, true)}</span>
    </div>`).join('')}</div>` : '';

  const body = `
    <section class="person-balance ${cls}">
      <div class="eyebrow">${sum === 0 ? 'Баланс сведён' : sum > 0 ? 'Мне должны' : 'Я должен'} · ${p.cur}</div>
      <div class="big-money">${amount(Math.abs(sum), p.cur)}</div>
    </section>
    <div class="segment spaced">
      <button class="${f.personSection === 'open' ? 'active' : ''}" data-act="person-tab" data-value="open">Открытые (${openLoans.length})</button>
      <button class="${f.personSection === 'settled' ? 'active' : ''}" data-act="person-tab" data-value="settled">Погашенные (${settledLoans.length})</button>
    </div>
    ${loansHtml}${historyHtml}`;

  return layout(body, {
    topBar: backBar(p.name, `<div class="detail-actions"><button class="icon-button" data-act="share-person" aria-label="Поделиться">${icon('share', 17)}</button></div>`),
    action: `<button class="btn" data-act="new-debt">${icon('plus', 18)}Новый долг</button>`
  });
}

function viewNewDebt(f) {
  const d = f.draftDebt;
  const neg = d.dir < 0;
  const body = `
    <div class="segment ${neg ? 'debt-negative' : ''}">
      <button class="${d.dir > 0 ? 'active' : ''}" data-act="debt-dir" data-value="1">${icon('take', 16)}Мне должны</button>
      <button class="${d.dir < 0 ? 'active' : ''}" data-act="debt-dir" data-value="-1">${icon('give', 16)}Я должен</button>
    </div>
    <div class="amount-box ${neg ? 'neg' : ''}">
      <span class="eyebrow">Сумма</span>
      <div class="amount-line">
        <input inputmode="decimal" data-bind="draftDebt.sum" placeholder="0" value="${esc(d.sum)}">
        <span class="unit-picker light-picker">
          <select data-bind="draftDebt.cur">${currencyCodes.map(c => `<option value="${c}" ${c === d.cur ? 'selected' : ''}>${c}</option>`).join('')}</select>
          ${icon('down', 14)}
        </span>
      </div>
    </div>
    <div class="card-group">
      <div class="field"><span class="field-icon">${icon('user', 17)}</span><div class="field-body"><span class="field-label">Человек</span><input data-bind="draftDebt.name" placeholder="Имя или название" value="${esc(d.name)}"></div></div>
      <div class="field"><span class="field-icon">${icon('note', 17)}</span><div class="field-body"><span class="field-label">Комментарий</span><input data-bind="draftDebt.note" placeholder="На что одолжили" value="${esc(d.note)}"></div></div>
      <div class="field"><span class="field-icon">${icon('date', 17)}</span><div class="field-body"><span class="field-label">Срок возврата (необязательно)</span><input type="date" data-bind="draftDebt.due" value="${esc(d.due)}"></div></div>
    </div>
    ${f.error ? `<p class="error">${esc(f.error)}</p>` : ''}`;

  return layout(body, {
    topBar: backBar('Новый долг'),
    action: `<button class="btn ${neg ? 'solid-red' : ''}" data-act="save-debt">${icon('check', 18)}Сохранить долг</button>`
  });
}

function viewFinance(f) {
  const [start, end] = periodRange(f);
  const totals = new Map();
  for (const e of ledger.entries) {
    if (e.cur === f.financeCur && e.date >= start && e.date <= end) {
      totals.set(e.category, (totals.get(e.category) || 0) + e.cents);
    }
  }
  const cats = ledger.categories.filter(c => c.dir === f.financeDir && totals.has(c.id)).sort((a, b) => totals.get(b.id) - totals.get(a.id));
  const total = cats.reduce((s, c) => s + totals.get(c.id), 0);

  const catList = cats.length ? `<div class="card-group">${cats.map(c => {
    const val = totals.get(c.id);
    const pct = Math.max(4, Math.round(val / total * 100));
    return `<button class="list-row" data-act="open-category" data-value="${c.id}">
      <span class="cat-icon" style="background:${c.color}">${c.emoji}</span>
      <span class="row-text">
        <strong>${esc(c.name)}</strong>
        <small>${Math.round(val / total * 100)}% от суммы</small>
        <span class="share-bar ${f.financeDir === 'Доходы' ? 'income' : ''}"><i style="width:${pct}%"></i></span>
      </span>
      <span class="money">${amount(val, f.financeCur)}</span>
      ${icon('chevron', 15)}
    </button>`;
  }).join('')}</div>` : '<div class="empty">За этот период записей нет.</div>';

  const body = `
    <div class="segment">
      ${directions.map(dir => `<button class="${f.financeDir === dir ? 'active' : ''}" data-act="fin-dir" data-value="${dir}">${dir}</button>`).join('')}
    </div>
    <section class="converter-card">
      <div class="hero-top">
        <span class="eyebrow">${f.financeDir} · ${f.period}</span>
        <span class="unit-picker light-picker">
          <select data-bind="financeCur" aria-label="Валюта">${currencyCodes.map(c => `<option value="${c}" ${c === f.financeCur ? 'selected' : ''}>${c}</option>`).join('')}</select>
          ${icon('down', 14)}
        </span>
      </div>
      <div class="converter-money">${amount(total, f.financeCur)}</div>
      <div class="period-line">
        <button class="period-step" data-act="period-step" data-value="-1" aria-label="Назад">‹</button>
        <button class="period-current" data-act="period-pick">${icon('date', 15)}${periodLabel(f, start, end)}</button>
        <button class="period-step" data-act="period-step" data-value="1" aria-label="Вперёд">›</button>
      </div>
    </section>
    <div class="section-title"><h3>Категории</h3><small>${f.period}</small></div>
    ${catList}`;

  return layout(body, {
    topBar: '<div class="apphead"><h2>Финансы</h2></div>',
    action: `<button class="btn" data-act="new-finance">${icon('plus', 18)}${f.financeDir === 'Расходы' ? 'Добавить расход' : 'Добавить доход'}</button>`,
    navigation: navBar('finance')
  });
}

function viewCategoryHistory(f) {
  const cat = ledger.categories.find(c => c.id === f.categoryId) || ledger.categories[0];
  const entries = ledger.entries.filter(e => e.category === cat.id && e.cur === f.financeCur);
  const sum = entries.reduce((s, e) => s + e.cents, 0);

  const rows = entries.length ? `<div class="card-group">${entries.map(e => `
    <div class="list-row">
      <span class="field-icon">${icon('note', 16)}</span>
      <span class="row-text"><strong>${esc(e.note || cat.name)}</strong><small>${dateText(e.date)}</small></span>
      <span class="money">${amount(e.cents, e.cur)}</span>
    </div>`).join('')}</div>` : '<div class="empty">Операций пока нет.</div>';

  const body = `
    <section class="person-balance ${cat.dir === 'Расходы' ? 'neutral' : ''}">
      <div class="eyebrow">За всё время · ${cat.dir.toLowerCase()}</div>
      <div class="big-money">${amount(sum, f.financeCur)}</div>
    </section>
    <div class="section-title"><h3>Операции</h3><small>${entries.length}</small></div>
    ${rows}`;

  return layout(body, {
    topBar: backBar(`${cat.emoji} ${cat.name}`),
    action: `<button class="btn" data-act="new-finance">${icon('plus', 18)}Добавить операцию</button>`
  });
}

function viewNewFinance(f) {
  const d = f.draftFin;
  const cats = ledger.categories.filter(c => c.dir === d.dir);
  const body = `
    <div class="segment">
      ${directions.map(dir => `<button class="${d.dir === dir ? 'active' : ''}" data-act="fin-form-dir" data-value="${dir}">${dir}</button>`).join('')}
    </div>
    <div class="amount-box">
      <span class="eyebrow">Сумма</span>
      <div class="amount-line">
        <input inputmode="decimal" data-bind="draftFin.sum" placeholder="0" value="${esc(d.sum)}">
        <strong>${d.cur}</strong>
      </div>
    </div>
    <div class="card-group">
      <div class="field"><span class="field-icon">${icon('date', 17)}</span><div class="field-body"><span class="field-label">Дата</span><input type="date" data-bind="draftFin.date" value="${esc(d.date)}"></div></div>
      <div class="field"><span class="field-icon">${icon('note', 17)}</span><div class="field-body"><span class="field-label">Комментарий</span><input data-bind="draftFin.note" placeholder="Необязательно" value="${esc(d.note)}"></div></div>
    </div>
    <div class="section-title"><h3>Категория</h3></div>
    <div class="tabs">${cats.map(c => `<button class="chip ${c.id === d.category ? 'active' : ''}" data-act="fin-form-cat" data-value="${c.id}">${c.emoji} ${esc(c.name)}</button>`).join('')}</div>
    ${f.error ? `<p class="error">${esc(f.error)}</p>` : ''}`;

  return layout(body, {
    topBar: backBar(d.dir === 'Расходы' ? 'Новый расход' : 'Новый доход'),
    action: `<button class="btn" data-act="save-finance">${icon('check', 18)}Сохранить операцию</button>`
  });
}

function viewGoals() {
  const cards = savings.map(g => {
    const total = saved(g);
    const done = total >= g.target;
    const pct = Math.min(100, Math.round(total / g.target * 100));
    if (done) {
      return `<article class="completed-goal">
        <button class="completed-open" data-act="open-goal" data-value="${g.id}">
          <span class="check-circle">${icon('check', 17)}</span>
          <span class="row-text"><strong>${esc(g.name)}</strong><small>Накоплено ${amount(total, g.cur)}</small></span>
          ${icon('chevron', 16)}
        </button>
        <button class="goal-delete" data-act="delete-goal" data-value="${g.id}" aria-label="Удалить">${icon('trash', 18)}</button>
      </article>`;
    }
    return `<article class="goal-card">
      <button class="goal-open" data-act="open-goal" data-value="${g.id}">
        <div>
          <strong>${esc(g.name)}</strong>
          ${g.due ? `<div class="goal-due">К ${dateText(g.due)} ${g.due.slice(0, 4)}</div>` : ''}
        </div>
        ${icon('chevron', 18)}
      </button>
      <div class="goal-figure-row">
        <div class="goal-money">${amount(total, g.cur)}</div>
        <span class="badge-pos">${pct}%</span>
      </div>
      <div class="track"><i style="width:${pct}%"></i></div>
      <div class="goal-sub"><span>Цель ${amount(g.target, g.cur)}</span><span>Осталось ${amount(Math.max(0, g.target - total), g.cur)}</span></div>
      <div class="button-pair">
        <button class="btn sm tint-green" data-act="goal-deposit" data-value="${g.id}">${icon('plus', 16)}Пополнить</button>
        <button class="btn sm soft" data-act="open-goal" data-value="${g.id}">${icon('edit', 15)}Детали</button>
      </div>
    </article>`;
  }).join('');

  return layout(cards || '<div class="empty">Пока нет целей.</div>', {
    topBar: '<div class="apphead"><h2>Цели</h2></div>',
    action: `<button class="btn" data-act="new-goal">${icon('plus', 18)}Новая цель</button>`,
    navigation: navBar('goals')
  });
}

function viewGoalDetail(f) {
  const g = savings.find(x => x.id === f.goalId) || savings[0];
  const total = saved(g);
  const done = total >= g.target;
  const pct = Math.min(100, Math.round(total / g.target * 100));

  const body = `
    <article class="goal-card">
      ${g.due ? `<div class="eyebrow">К ${dateText(g.due)} ${g.due.slice(0, 4)}</div>` : ''}
      <div class="goal-figure-row">
        <div class="goal-money">${amount(total, g.cur)}</div>
        <span class="badge-pos">${pct}%</span>
      </div>
      <div class="track"><i style="width:${pct}%"></i></div>
      <div class="goal-sub"><span>из ${amount(g.target, g.cur)}</span><span>Осталось ${amount(Math.max(0, g.target - total), g.cur)}</span></div>
      ${done ? '' : `<div class="button-pair">
        <button class="btn sm" data-act="goal-deposit" data-value="${g.id}">${icon('plus', 16)}Пополнить</button>
        <button class="btn sm tint-red" data-act="goal-withdraw" data-value="${g.id}">${icon('give', 16)}Снять</button>
      </div>`}
    </article>
    <div class="section-title"><h3>История</h3><small>${g.deposits.length}</small></div>
    <div class="card-group">${[...g.deposits].reverse().map(d => `
      <div class="list-row">
        <span class="activity-icon ${d.cents < 0 ? 'out' : ''}">${icon(d.cents >= 0 ? 'take' : 'give', 16)}</span>
        <span class="row-text"><strong>${d.initial ? 'Уже накоплено' : d.cents > 0 ? 'Пополнение' : 'Снятие'}</strong><small>${dateText(d.date)}</small></span>
        <span class="money ${d.cents < 0 ? 'neg' : 'pos'}">${amount(d.cents, g.cur, true)}</span>
      </div>`).join('')}</div>`;

  return layout(body, {
    topBar: backBar(g.name)
  });
}

function viewNewGoal(f) {
  const d = f.draftGoal;
  const body = `
    <div class="card-group">
      <div class="field"><span class="field-icon">${icon('flag', 17)}</span><div class="field-body"><span class="field-label">Название</span><input data-bind="draftGoal.name" placeholder="На что копим?" value="${esc(d.name)}"></div></div>
      <div class="field"><span class="field-icon">${icon('sliders', 17)}</span><div class="field-body"><span class="field-label">Целевая сумма</span><input inputmode="decimal" data-bind="draftGoal.target" placeholder="0" value="${esc(d.target)}"></div></div>
      <div class="field"><span class="field-icon">${icon('take', 17)}</span><div class="field-body"><span class="field-label">Уже накоплено</span><input inputmode="decimal" data-bind="draftGoal.saved" placeholder="0" value="${esc(d.saved)}"></div></div>
      <div class="field"><span class="field-icon">${icon('date', 17)}</span><div class="field-body"><span class="field-label">Срок · необязательно</span><input type="date" data-bind="draftGoal.due" value="${esc(d.due)}"></div></div>
    </div>
    ${f.error ? `<p class="error">${esc(f.error)}</p>` : ''}`;

  return layout(body, {
    topBar: backBar('Новая цель'),
    action: `<button class="btn" data-act="save-goal">${icon('check', 18)}Сохранить цель</button>`
  });
}

function viewSettings() {
  const body = `
    <section class="pro-card">
      <span class="studio-pill">Aftersum Pro</span>
      <h4>Без рекламы и с автокопиями</h4>
      <p>Разовая покупка $4.99. Поддержите проект и уберите рекламные блоки навсегда.</p>
      <button class="btn sm" data-act="pro-demo">Убрать рекламу · $4.99</button>
    </section>
    <div class="section-title"><h3>Приложение</h3></div>
    <div class="card-group">
      <div class="setting"><span>Валюта по умолчанию</span><span>RUB ₽</span></div>
      <button class="setting" data-act="toggle-dark"><span>Тема оформления</span><span>${dark ? 'Тёмная' : 'Светлая'}</span></button>
    </div>
    <div class="section-title"><h3>Данные и защита</h3></div>
    <div class="card-group">
      <div class="setting"><span>Резервная копия</span><span>Файл / Google Drive</span></div>
      <div class="setting"><span>Защита входа (PIN)</span><span>Выключена</span></div>
    </div>`;

  return layout(body, {
    topBar: '<div class="apphead"><h2>Настройки</h2></div>',
    navigation: navBar('settings')
  });
}

function renderSheet(f) {
  if (!f.sheet) return '';
  const s = f.sheet;
  if (s.kind === 'repay') {
    const p = people.find(x => x.id === f.personId);
    const l = p.loans.find(x => x.id === s.loanId);
    const left = remaining(l);
    return `<div class="overlay"><section class="sheet" role="dialog" aria-modal="true">
      <div class="sheet-head"><h3>Учесть возврат</h3><button class="icon-button" data-act="close-sheet">${icon('close', 18)}</button></div>
      <p class="note">${esc(p.name)} · Остаток ${amount(left, p.cur)}</p>
      <div class="repay-box"><input inputmode="decimal" data-bind="sheet.sum" placeholder="0" value="${esc(s.sum)}"><strong>${p.cur}</strong></div>
      <button class="chip" data-act="repay-full">Весь остаток (${amount(left, p.cur)})</button>
      ${f.error ? `<p class="error">${esc(f.error)}</p>` : ''}
      <button class="btn" data-act="confirm-repay">${icon('check', 18)}Записать возврат</button>
    </section></div>`;
  }
  if (s.kind === 'goal-adjust') {
    const g = savings.find(x => x.id === s.goalId);
    const out = s.sign < 0;
    return `<div class="overlay"><section class="sheet" role="dialog" aria-modal="true">
      <div class="sheet-head"><h3>${out ? 'Снять с цели' : 'Пополнить цель'}</h3><button class="icon-button" data-act="close-sheet">${icon('close', 18)}</button></div>
      <p class="note">${esc(g.name)} · Накоплено ${amount(saved(g), g.cur)}</p>
      <div class="repay-box"><input inputmode="decimal" data-bind="sheet.sum" placeholder="0" value="${esc(s.sum)}"><strong>${g.cur}</strong></div>
      ${f.error ? `<p class="error">${esc(f.error)}</p>` : ''}
      <button class="btn ${out ? 'solid-red' : ''}" data-act="confirm-goal-adjust">${icon('check', 18)}${out ? 'Снять' : 'Пополнить'}</button>
    </section></div>`;
  }
  if (s.kind === 'period') {
    return `<div class="overlay"><section class="sheet" role="dialog" aria-modal="true">
      <div class="sheet-head"><h3>Период</h3><button class="icon-button" data-act="close-sheet">${icon('close', 18)}</button></div>
      <div class="tabs">${periods.map(p => `<button class="chip ${f.period === p ? 'active' : ''}" data-act="set-period" data-value="${p}">${p}</button>`).join('')}</div>
      <button class="btn soft" data-act="close-sheet">Готово</button>
    </section></div>`;
  }
  return '';
}

const routeTitles = {
  home: 'Долги', person: 'Карточка человека', newDebt: 'Новый долг',
  finance: 'Финансы', categoryHistory: 'История категории', newFinance: 'Новая операция',
  goals: 'Цели', goalDetail: 'Детали цели', newGoal: 'Новая цель', settings: 'Настройки'
};

const board = document.getElementById('board');
const mobileSwitch = document.querySelector('.mobile-switch');
const panels = [];

for (let i = 0; i < 3; i++) {
  const sec = document.createElement('section');
  sec.className = 'panel';
  sec.dataset.index = i;
  board.appendChild(sec);
  panels.push(sec);

  const btn = document.createElement('button');
  btn.textContent = ['Долги', 'Финансы', 'Цели'][i];
  btn.onclick = () => { currentPanel = i; syncMobile(); };
  mobileSwitch.appendChild(btn);
}

function syncMobile() {
  panels.forEach((p, i) => {
    p.classList.toggle('chosen', i === currentPanel);
    mobileSwitch.children[i].setAttribute('aria-pressed', String(i === currentPanel));
  });
}

function syncTools() {
  document.documentElement.dataset.dark = String(dark);
  const themeBtn = document.getElementById('theme');
  themeBtn.innerHTML = icon(dark ? 'sun' : 'moon', 17);
  themeBtn.setAttribute('aria-label', dark ? 'Светлая тема' : 'Тёмная тема');
  document.getElementById('reset').innerHTML = icon('reset', 17);
}

function renderPanel(i) {
  const f = frames[i];
  const views = {
    home: viewHome, person: viewPerson, newDebt: viewNewDebt,
    finance: viewFinance, categoryHistory: viewCategoryHistory, newFinance: viewNewFinance,
    goals: viewGoals, goalDetail: viewGoalDetail, newGoal: viewNewGoal, settings: viewSettings
  };
  const html = views[f.route](f);
  panels[i].innerHTML = `
    <div class="panel-heading">
      <span>${routeTitles[f.route]}</span>
      <span class="panel-route-tag">Wise DESIGN.md</span>
    </div>
    <div class="phone">
      ${html}
      ${renderSheet(f)}
      ${f.toast ? `<div class="toast">${esc(f.toast)}</div>` : ''}
    </div>`;

  const top = panels[i].querySelector('.screen-top');
  const dock = panels[i].querySelector('.screen-dock');
  const phone = panels[i].querySelector('.phone');
  if (top) phone.style.setProperty('--screen-top-inset', `${top.offsetHeight}px`);
  if (dock) phone.style.setProperty('--screen-bottom-inset', `${dock.offsetHeight}px`);
}

function renderAll() {
  for (let i = 0; i < 3; i++) renderPanel(i);
}

function toast(i, text) {
  frames[i].toast = text;
  renderPanel(i);
  setTimeout(() => {
    if (frames[i].toast === text) {
      frames[i].toast = '';
      renderPanel(i);
    }
  }, 2000);
}

function push(i, route) {
  frames[i].stack.push(frames[i].route);
  frames[i].route = route;
  frames[i].error = '';
  renderPanel(i);
}

function pop(i, msg = '') {
  frames[i].route = frames[i].stack.pop() || 'home';
  frames[i].sheet = null;
  frames[i].error = '';
  renderAll();
  if (msg) toast(i, msg);
}

board.addEventListener('click', e => {
  const btn = e.target.closest('[data-act]');
  if (!btn) return;
  const panel = e.target.closest('.panel');
  const i = Number(panel.dataset.index);
  const f = frames[i];
  const act = btn.dataset.act;
  const val = btn.dataset.value;

  if (act === 'nav') { f.stack = []; f.route = val; f.sheet = null; f.error = ''; renderPanel(i); }
  else if (act === 'back') pop(i);
  else if (act === 'search-open') { f.search = true; renderPanel(i); panels[i].querySelector('[data-bind="query"]')?.focus(); }
  else if (act === 'search-close') { f.search = false; f.query = ''; renderPanel(i); }
  else if (act === 'filter') { f.filter = val; renderPanel(i); }
  else if (act === 'open-person') { f.personId = Number(val); push(i, 'person'); }
  else if (act === 'person-tab') { f.personSection = val; renderPanel(i); }
  else if (act === 'share-person') toast(i, 'Выписка готова к отправке');
  else if (act === 'new-debt') { f.draftDebt = { dir: 1, sum: '', name: '', note: '', cur: f.cur, due: '' }; push(i, 'newDebt'); }
  else if (act === 'debt-dir') { f.draftDebt.dir = Number(val); renderPanel(i); }
  else if (act === 'save-debt') {
    const sum = parseAmount(f.draftDebt.sum);
    if (!sum || !f.draftDebt.name.trim()) { f.error = 'Введите сумму и имя человека.'; renderPanel(i); return; }
    let person = people.find(p => p.name.toLowerCase() === f.draftDebt.name.trim().toLowerCase() && p.cur === f.draftDebt.cur);
    const loan = { id: ++serial, principal: sum * f.draftDebt.dir, note: f.draftDebt.note.trim(), date: TODAY, due: f.draftDebt.due, returns: [] };
    if (person) person.loans.unshift(loan);
    else {
      person = { id: ++serial, name: f.draftDebt.name.trim(), cur: f.draftDebt.cur, art: serial % 4, loans: [loan] };
      people.unshift(person);
    }
    f.cur = person.cur;
    pop(i, 'Долг сохранён');
  }
  else if (act === 'open-repay') { f.sheet = { kind: 'repay', loanId: Number(val), sum: '' }; f.error = ''; renderPanel(i); }
  else if (act === 'close-sheet') { f.sheet = null; f.error = ''; renderPanel(i); }
  else if (act === 'repay-full') {
    const p = people.find(x => x.id === f.personId);
    const l = p.loans.find(x => x.id === f.sheet.loanId);
    f.sheet.sum = String(remaining(l) / 100);
    renderPanel(i);
  }
  else if (act === 'confirm-repay') {
    const p = people.find(x => x.id === f.personId);
    const l = p.loans.find(x => x.id === f.sheet.loanId);
    const n = parseAmount(f.sheet.sum);
    if (!n || n > remaining(l)) { f.error = 'Введите сумму не больше остатка.'; renderPanel(i); return; }
    l.returns.push({ id: ++serial, amount: n, date: TODAY, cancelled: false });
    f.sheet = null; f.error = '';
    renderAll();
    toast(i, 'Возврат учтён');
  }
  else if (act === 'fin-dir') { f.financeDir = val; renderPanel(i); }
  else if (act === 'period-step') { f.day = addDays(f.day, Number(val)); renderPanel(i); }
  else if (act === 'period-pick') { f.sheet = { kind: 'period' }; renderPanel(i); }
  else if (act === 'set-period') { f.period = val; f.sheet = null; renderPanel(i); }
  else if (act === 'open-category') { f.categoryId = Number(val); push(i, 'categoryHistory'); }
  else if (act === 'new-finance') {
    const firstCat = ledger.categories.find(c => c.dir === f.financeDir);
    f.draftFin = { dir: f.financeDir, sum: '', category: firstCat ? firstCat.id : 1, cur: f.financeCur, date: f.day, note: '' };
    push(i, 'newFinance');
  }
  else if (act === 'fin-form-dir') {
    f.draftFin.dir = val;
    const first = ledger.categories.find(c => c.dir === val);
    if (first) f.draftFin.category = first.id;
    renderPanel(i);
  }
  else if (act === 'fin-form-cat') { f.draftFin.category = Number(val); renderPanel(i); }
  else if (act === 'save-finance') {
    const n = parseAmount(f.draftFin.sum);
    if (!n) { f.error = 'Введите положительную сумму.'; renderPanel(i); return; }
    ledger.entries.unshift({ id: ++serial, category: f.draftFin.category, cents: n, note: f.draftFin.note.trim(), date: f.draftFin.date || TODAY, cur: f.draftFin.cur });
    f.financeDir = f.draftFin.dir;
    pop(i, 'Операция добавлена');
  }
  else if (act === 'open-goal') { f.goalId = Number(val); push(i, 'goalDetail'); }
  else if (act === 'goal-deposit') { f.sheet = { kind: 'goal-adjust', goalId: Number(val), sign: 1, sum: '' }; f.error = ''; renderPanel(i); }
  else if (act === 'goal-withdraw') { f.sheet = { kind: 'goal-adjust', goalId: Number(val), sign: -1, sum: '' }; f.error = ''; renderPanel(i); }
  else if (act === 'confirm-goal-adjust') {
    const g = savings.find(x => x.id === f.sheet.goalId);
    const n = parseAmount(f.sheet.sum);
    const out = f.sheet.sign < 0;
    if (!n || (out && n > saved(g))) { f.error = 'Проверьте сумму операции.'; renderPanel(i); return; }
    g.deposits.push({ id: ++serial, date: TODAY, cents: n * f.sheet.sign });
    f.sheet = null; f.error = '';
    renderAll();
    toast(i, out ? 'Снятие записано' : 'Пополнение записано');
  }
  else if (act === 'new-goal') { f.draftGoal = { name: '', target: '', saved: '', cur: f.cur, due: '' }; push(i, 'newGoal'); }
  else if (act === 'save-goal') {
    const target = parseAmount(f.draftGoal.target);
    const init = parseAmount(f.draftGoal.saved);
    if (!f.draftGoal.name.trim() || !target || init >= target) { f.error = 'Укажите название и цель больше накопленного.'; renderPanel(i); return; }
    savings.unshift({ id: ++serial, name: f.draftGoal.name.trim(), target, cur: f.draftGoal.cur, due: f.draftGoal.due, created: TODAY, deposits: init ? [{ id: ++serial, date: TODAY, cents: init, initial: true }] : [] });
    pop(i, 'Цель создана');
  }
  else if (act === 'delete-goal') { savings = savings.filter(g => g.id !== Number(val)); renderAll(); toast(i, 'Цель удалена'); }
  else if (act === 'toggle-dark') { dark = !dark; syncTools(); }
  else if (act === 'pro-demo') toast(i, 'Демо: экран оплаты Pro');
});

board.addEventListener('input', e => {
  const bind = e.target.dataset.bind;
  if (!bind) return;
  const i = Number(e.target.closest('.panel').dataset.index);
  const f = frames[i];
  const parts = bind.split('.');
  if (parts.length === 1) {
    f[parts[0]] = e.target.value;
    if (bind === 'query') renderPanel(i);
  } else {
    f[parts[0]][parts[1]] = e.target.value;
  }
});

board.addEventListener('change', e => {
  const bind = e.target.dataset.bind;
  if (!bind) return;
  const i = Number(e.target.closest('.panel').dataset.index);
  const f = frames[i];
  const parts = bind.split('.');
  if (parts.length === 1) f[parts[0]] = e.target.value;
  else f[parts[0]][parts[1]] = e.target.value;
  renderPanel(i);
});

document.getElementById('theme').onclick = () => { dark = !dark; syncTools(); };
document.getElementById('reset').onclick = () => { resetDemoData(); renderAll(); };

resetDemoData();
syncTools();
syncMobile();
renderAll();
