'use strict';

const shopId = 60;
function sampleShop() {
  return {
    id: shopId, name: 'Магазин', cur: 'RUB', art: 2,
    entries: [
      {id: 61, date: '2026-11-09', cents: 1800000, note: 'Выручка за неделю', early: true},
      {id: 62, date: '2026-11-11', cents: -320000, note: 'Закупка упаковки', early: true},
      {id: 63, date: '2026-11-16', cents: 540000, note: 'Оплата заказа', early: true},
    ],
    loans: [{
      id: 64, principal: 300000, date: '2026-11-17', due: '2026-11-25',
      note: 'Аванс курьеру', reminder: '',
      returns: [{id: 65, amount: 100000, date: '2026-11-19', cancelled: false}],
    }],
  };
}

// Journal entries and debt movements share a timeline. Repayments keep their link to the loan.
function journalMovements(p, earlyOnly = false) {
  const rows = (p.entries || []).filter(e => !earlyOnly || e.early).map(e => ({
    ...e, title: e.note || 'Запись', detail: '', action: 'journal-entry', symbol: 'note',
  }));
  if (!earlyOnly) {
    for (const loan of p.loans) {
      const rest = remaining(loan);
      rows.push({
        ...loan, cents: loan.principal, title: loan.note || 'Долг',
        detail: rest ? 'Долг · остаток ' + amount(rest, p.cur) : 'Долг погашен',
        action: 'loan-actions', symbol: 'book',
      });
      for (const payment of loan.returns) {
        rows.push({
          ...payment, cents: -Math.sign(loan.principal) * payment.amount,
          title: payment.cancelled ? 'Возврат отменён' : 'Возврат долга',
          detail: loan.note, action: payment.cancelled ? 'restore-repayment' : 'undo', symbol: 'history',
        });
      }
    }
  }
  return rows.sort((a,b) => b.date.localeCompare(a.date) || b.id-a.id);
}

function journalRows(rows, currency) {
  return rows.map(row => {
    const subtitle = dateText(row.date) + (row.detail ? ' · ' + row.detail : '');
    const tone = row.cancelled ? 'cancelled' : row.cents < 0 ? 'minus' : 'plus';
    return `<button class="timeline-row journal-row ${tone}" data-act="${row.action}" data-value="${row.id}">
      <span class="event-icon">${icon(row.symbol, 17)}</span>
      <span class="event-text"><strong>${escapeHtml(row.title)}</strong><small>${escapeHtml(subtitle)}</small></span>
      <span class="money">${amount(row.cents, currency, true)}</span>
    </button>`;
  }).join('');
}

function earlyHistory(p) {
  return `<button class="journal-invitation" data-act="journal-mode" data-value="journal">
    <span class="journal-invite-icon">${icon('book', 23)}</span>
    <span><strong>Продолжить вести как журнал</strong><small>Старые и новые записи в одном списке</small></span>
    ${icon('chevron', 16)}
  </button>` + '<div class="group journal-rows">'+journalRows(journalMovements(p, true), p.cur)+'</div>';
}

function journalCard(p, topBar) {
  const rows = journalMovements(p);
  const summary = `<section class="hero journal-balance">
    <div class="eyebrow">${icon('book', 17)} Баланс журнала</div>
    <div class="hero-money">${motionAmount('journal-balance-'+p.id, balance(p), p.cur, true)}</div>
    <span aria-hidden="true" class="journal-rules"></span>
  </section>`;
  const body = rows.length ? journalRows(rows, p.cur) : empty('Здесь появится первая запись.');
  return layout(summary + listCard(titleRow('Все записи'),body), {
    topBar, action: primary('journal-entry', 'Добавить запись', 'plus'),
  });
}

flowActions['journal-mode'] = (i, value) => {
  const p = personAt(i);
  p.journal = value === 'journal';
  frames[i].personSection = 'open';
  frames[i].historyFilter = 'all';
  changed(i, p.journal ? 'Журнал открыт' : 'Открыты долги');
  sections[i].querySelector('.scroll').scrollTop = 0;
};

function journalForm(s, currency) {
  const signButtons = [[1,'+ Плюс'],[-1,'− Минус']].map(([sign,label]) =>
    `<button data-act="journal-sign" data-value="${sign}" aria-pressed="${s.sign===sign}" class="${s.sign===sign?'active':''}">${label}</button>`
  ).join('');
  const tone = s.sign < 0 ? ' debt-negative' : '';
  return `<div class="segment${tone}" aria-label="Знак записи" role="group">${signButtons}</div>
    <div class="debt-amount${tone}">${editAmount('sheet.sum',s.sum,currency)}</div>
    <div class="group">${field('note','Комментарий',entry('sheet.note',s.note,'text','maxlength="160" placeholder="Необязательно"'))}
    ${field('date','Дата записи',entry('sheet.date',s.date,'date'))}</div>`;
}

flowActions['journal-sign'] = (i, value) => {
  frames[i].sheet.sign = Number(value);
  render(i, true);
  sections[i].querySelector('.sheet [data-act="journal-sign"].active').focus({preventScroll:true});
};

flowActions['journal-entry'] = (i, value, trigger) => {
  const p = personAt(i);
  const original = (p.entries || []).find(e => e.id === Number(value));
  const initial = original
    ? {sign: original.cents < 0 ? -1 : 1, sum: moneyInput(Math.abs(original.cents)), date: original.date, note: original.note}
    : {sign: 1, sum: '', date: TODAY, note: ''};
  showDialog(i, original ? 'Изменить запись' : 'Новая запись', s => journalForm(s,p.cur), trigger, (_,s) => {
    const cents = readMoney(s.sum, p.cur, original?.cents === 0);
    if (cents === null) return fail(i,'Введите сумму больше нуля.');
    if (!/^\d{4}-\d\d-\d\d$/.test(s.date)) return fail(i,'Укажите дату записи.');
    const fields = {cents: s.sign*cents, date: s.date, note: s.note.trim()};
    if (original) Object.assign(original, fields);
    else (p.entries ||= []).push({id: newId(), ...fields});
    changed(i, original ? 'Запись изменена' : 'Запись добавлена');
    const id = original?.id ?? p.entries.at(-1).id;
    sections[i].querySelector('.journal-row[data-act="journal-entry"][data-value="'+id+'"]')?.scrollIntoView({block:'nearest'});
  }, original ? 'Сохранить изменения' : 'Сохранить запись', initial);
};
