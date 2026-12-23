# Варианты пяти вкладок Aftersum

**[11 · Нейтральная панель периода](11-neutral-period-android17/)** — начало ленты и прокрутка поверх операций в обеих темах.

**[10 · Аватары и выбор периода](10-badges-period-android17/)** — актуальные аватары и предыдущая версия панели периода.

**[09 · Зелёные акценты, заголовки Onest и эмодзи категорий](09-green-android17/)** — версия после проверки на Galaxy S10.

**[06–08 · Реализация на Android 17, сравнение до и после](07-teal-android17/)**

**Первым был выбран [05 «Бирюза»](05-teal-android17/).** [План переноса и токены](../../../docs/plans/aftersum-teal.md) описывают обе темы и отдельный этап обновления иллюстраций. Кнопка «Итог» в серии «Варианты» относится к первому этапу ревью пяти вкладок. В серии «Палитра» выбери «Бирюза».

В [галерее](../index.html#first) выбери «Первый», затем «Рядом». Для сравнения цветов открой [«Палитру»](../index.html#colors). HTML открывается из локальной копии репозитория. Здесь на GitHub каждый снимок можно открыть крупнее.

## 01. Первый вариант, Android 6

Ревьюер попросил доработать нижнюю навигацию, приглушить фон значков категорий и усилить выбранный фильтр. Он предложил сохранить структуру, шкалы и оформление «Настроек». На первом снимке «Настроек» предложение отключить рекламу не показано. Набор видимых блоков зависит от состояния приложения.

**Светлая тема**

<table>
<thead><tr><th width="20%">Обзор</th><th width="20%">Финансы</th><th width="20%">Долги</th><th width="20%">Цели</th><th width="20%">Настройки</th></tr></thead>
<tbody><tr>
<td width="20%"><a href="01-first-android6/light-overview.png"><img src="01-first-android6/light-overview.png" alt="Обзор · первый вариант, светлая тема" width="100%"></a></td>
<td width="20%"><a href="01-first-android6/light-finance.png"><img src="01-first-android6/light-finance.png" alt="Финансы · первый вариант, светлая тема" width="100%"></a></td>
<td width="20%"><a href="01-first-android6/light-debts.png"><img src="01-first-android6/light-debts.png" alt="Долги · первый вариант, светлая тема" width="100%"></a></td>
<td width="20%"><a href="01-first-android6/light-goals.png"><img src="01-first-android6/light-goals.png" alt="Цели · первый вариант, светлая тема" width="100%"></a></td>
<td width="20%"><a href="01-first-android6/light-settings.png"><img src="01-first-android6/light-settings.png" alt="Настройки · первый вариант, светлая тема" width="100%"></a></td>
</tr></tbody>
</table>

**Тёмная тема**

<table>
<thead><tr><th width="20%">Обзор</th><th width="20%">Финансы</th><th width="20%">Долги</th><th width="20%">Цели</th><th width="20%">Настройки</th></tr></thead>
<tbody><tr>
<td width="20%"><a href="01-first-android6/dark-overview.png"><img src="01-first-android6/dark-overview.png" alt="Обзор · первый вариант, тёмная тема" width="100%"></a></td>
<td width="20%"><a href="01-first-android6/dark-finance.png"><img src="01-first-android6/dark-finance.png" alt="Финансы · первый вариант, тёмная тема" width="100%"></a></td>
<td width="20%"><a href="01-first-android6/dark-debts.png"><img src="01-first-android6/dark-debts.png" alt="Долги · первый вариант, тёмная тема" width="100%"></a></td>
<td width="20%"><a href="01-first-android6/dark-goals.png"><img src="01-first-android6/dark-goals.png" alt="Цели · первый вариант, тёмная тема" width="100%"></a></td>
<td width="20%"><a href="01-first-android6/dark-settings.png"><img src="01-first-android6/dark-settings.png" alt="Настройки · первый вариант, тёмная тема" width="100%"></a></td>
</tr></tbody>
</table>

### Какие детали можно использовать отдельно

- **Узорные аватары.** Рисунки уже были в [PersonMotif](../../../app/src/main/java/com/breckneck/debtbook/debt/PersonMotif.kt). [PersonAvatar](../../../app/src/main/java/com/breckneck/debtbook/debt/PersonAvatar.kt) показывает их, если не передать имя. Фотография по-прежнему имеет приоритет. Замену узоров инициалами выбрали при доработке, ревьюер её не требовал.
- **Круглые значки с эмодзи.** В [CategoryBadge](../../../app/src/main/java/com/breckneck/debtbook/finance/FinanceComponents.kt) этот вид остался у изменённых категорий. Цвет подложки и сам значок можно оценивать по отдельности.
- **Светлый фильтр «Все».** В первой версии выделение было мягче. В [ленте операций](../../../app/src/main/java/com/breckneck/debtbook/finance/main/FinanceScreen.kt) цвет выбранного сегмента и подписи задаются отдельно от анимации [BubbleDirectionTabs](../../../app/src/main/java/com/breckneck/debtbook/core/ui/components/BubbleDirectionTabs.kt).

## 02. Второй вариант, Android 17

Ревьюер одобрил обновлённые значки и фильтр. На тёмном фоне нижняя панель стала заметнее. Скос на шкалах и компактные даты сохранились.

<details>
<summary>Показать второй вариант в обеих темах</summary>

**Светлая тема**

<table>
<thead><tr><th width="20%">Обзор</th><th width="20%">Финансы</th><th width="20%">Долги</th><th width="20%">Цели</th><th width="20%">Настройки</th></tr></thead>
<tbody><tr>
<td width="20%"><a href="02-review-android17/light-overview.png"><img src="02-review-android17/light-overview.png" alt="Обзор · второй вариант, светлая тема" width="100%"></a></td>
<td width="20%"><a href="02-review-android17/light-finance.png"><img src="02-review-android17/light-finance.png" alt="Финансы · второй вариант, светлая тема" width="100%"></a></td>
<td width="20%"><a href="02-review-android17/light-debts.png"><img src="02-review-android17/light-debts.png" alt="Долги · второй вариант, светлая тема" width="100%"></a></td>
<td width="20%"><a href="02-review-android17/light-goals.png"><img src="02-review-android17/light-goals.png" alt="Цели · второй вариант, светлая тема" width="100%"></a></td>
<td width="20%"><a href="02-review-android17/light-settings.png"><img src="02-review-android17/light-settings.png" alt="Настройки · второй вариант, светлая тема" width="100%"></a></td>
</tr></tbody>
</table>

**Тёмная тема**

<table>
<thead><tr><th width="20%">Обзор</th><th width="20%">Финансы</th><th width="20%">Долги</th><th width="20%">Цели</th><th width="20%">Настройки</th></tr></thead>
<tbody><tr>
<td width="20%"><a href="02-review-android17/dark-overview.png"><img src="02-review-android17/dark-overview.png" alt="Обзор · второй вариант, тёмная тема" width="100%"></a></td>
<td width="20%"><a href="02-review-android17/dark-finance.png"><img src="02-review-android17/dark-finance.png" alt="Финансы · второй вариант, тёмная тема" width="100%"></a></td>
<td width="20%"><a href="02-review-android17/dark-debts.png"><img src="02-review-android17/dark-debts.png" alt="Долги · второй вариант, тёмная тема" width="100%"></a></td>
<td width="20%"><a href="02-review-android17/dark-goals.png"><img src="02-review-android17/dark-goals.png" alt="Цели · второй вариант, тёмная тема" width="100%"></a></td>
<td width="20%"><a href="02-review-android17/dark-settings.png"><img src="02-review-android17/dark-settings.png" alt="Настройки · второй вариант, тёмная тема" width="100%"></a></td>
</tr></tbody>
</table>

</details>

## 03. Итог после проверки

Ревьюер подтвердил результат на обеих версиях Android. Для сравнения с первым вариантом в галерее используются снимки Android 6, со вторым и с исходным приложением — [снимки Android 17](../screens/). На Android 6 внизу видна системная панель с тремя кнопками. Она не входит в навигацию Aftersum.

<details>
<summary>Показать итог на Android 6 в обеих темах</summary>

**Светлая тема**

<table>
<thead><tr><th width="20%">Обзор</th><th width="20%">Финансы</th><th width="20%">Долги</th><th width="20%">Цели</th><th width="20%">Настройки</th></tr></thead>
<tbody><tr>
<td width="20%"><a href="03-final-android6/light-overview.png"><img src="03-final-android6/light-overview.png" alt="Обзор · итог, светлая тема" width="100%"></a></td>
<td width="20%"><a href="03-final-android6/light-finance.png"><img src="03-final-android6/light-finance.png" alt="Финансы · итог, светлая тема" width="100%"></a></td>
<td width="20%"><a href="03-final-android6/light-debts.png"><img src="03-final-android6/light-debts.png" alt="Долги · итог, светлая тема" width="100%"></a></td>
<td width="20%"><a href="03-final-android6/light-goals.png"><img src="03-final-android6/light-goals.png" alt="Цели · итог, светлая тема" width="100%"></a></td>
<td width="20%"><a href="03-final-android6/light-settings.png"><img src="03-final-android6/light-settings.png" alt="Настройки · итог, светлая тема" width="100%"></a></td>
</tr></tbody>
</table>

**Тёмная тема**

<table>
<thead><tr><th width="20%">Обзор</th><th width="20%">Финансы</th><th width="20%">Долги</th><th width="20%">Цели</th><th width="20%">Настройки</th></tr></thead>
<tbody><tr>
<td width="20%"><a href="03-final-android6/dark-overview.png"><img src="03-final-android6/dark-overview.png" alt="Обзор · итог, тёмная тема" width="100%"></a></td>
<td width="20%"><a href="03-final-android6/dark-finance.png"><img src="03-final-android6/dark-finance.png" alt="Финансы · итог, тёмная тема" width="100%"></a></td>
<td width="20%"><a href="03-final-android6/dark-debts.png"><img src="03-final-android6/dark-debts.png" alt="Долги · итог, тёмная тема" width="100%"></a></td>
<td width="20%"><a href="03-final-android6/dark-goals.png"><img src="03-final-android6/dark-goals.png" alt="Цели · итог, тёмная тема" width="100%"></a></td>
<td width="20%"><a href="03-final-android6/dark-settings.png"><img src="03-final-android6/dark-settings.png" alt="Настройки · итог, тёмная тема" width="100%"></a></td>
</tr></tbody>
</table>

</details>

Все 30 PNG в версиях 01–03 — копии снимков 400 × 864, которые открывал ревьюер. В первых двух сериях «Обзор» сняли только сверху. Графика в них нет.

## 04 и 05. График расходов и цвет, Android 17

В «Обзоре» прокрути экран от сроков до «Финансов». В галерее это два положения одного экрана, «Сроки» и «График расходов». На графике в разделе «Палитра» нажми отметку 9 декабря. За день потрачено 890 ₽, с начала месяца к этой дате — 31 120 ₽. Без выделения показаны все расходы за выбранный период, 44 967 ₽. Это снимки одного набора примеров. В APK даты зависят от дня первого запуска.

| Исходная палитра прототипа | 04. Графит | 05. Бирюза |
| --- | --- | --- |
| ![Исходный график](../screens/after-light-graph.webp) | ![Графит, график](04-accent-android17/light-graph.webp) | ![Бирюза, график](05-teal-android17/light-graph.webp) |
| ![Исходный график за 9 декабря](../screens/after-dark-selected.webp) | ![Графит, 9 декабря](04-accent-android17/dark-selected.webp) | ![Бирюза, 9 декабря](05-teal-android17/dark-selected.webp) |

В исходной палитре лайм использовался для поступлений на шкале и для расходов на графике. В обеих пробах один цвет связывает линию графика, точку и сумму за день. Для тёмного фона взяли мятный `#92E4CA` и персиковый `#FFB393`. На белом фоне те же направления обозначены тёмно-зелёным `#006455` и терракотовым `#A54622`. В обеих темах направление также видно по подписи, знаку или стрелке.

- **[04. Графит](04-accent-android17/)**. Ревьюер одобрил вариант. Фон сводки в светлой теме `#1B2832`, в тёмной `#202E38`. В тёмной теме он близок к цвету остальных карточек. [Изменения для этой пробы](04-accent-android17/changes.patch).
- **[05. Бирюза](05-teal-android17/)**. Ревьюер одобрил и предпочёл этот вариант. Сводка выделяется и в светлой теме с фоном `#103842`, и в тёмной с `#123842`. Баннер настроек сочетается с зелёными иллюстрациями. [Изменения для этой пробы](05-teal-android17/changes.patch).

Цветовые пробы сохранены отдельно. В каждой по 14 кадров WebP без потерь, включая все пять вкладок в обеих темах. Из любой пробы можно отдельно взять цвета шкал из `BalanceBreakdown.kt` и линию из `ExpenseChart.kt`. Фон сводки задаётся в `BubbleColors.kt`. [Как собрать пробу и что проверено](../../../docs/plans/five-tabs-prototype.md).
