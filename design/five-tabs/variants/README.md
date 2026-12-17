# Варианты пяти вкладок Aftersum

В [галерее](../index.html#first) выбери «Первый», затем «Рядом с итогом». Файл открывается из локальной копии репозитория. Здесь на GitHub каждый снимок можно открыть крупнее.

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

Все 30 PNG в этом каталоге — копии снимков 400 × 864, которые открывал ревьюер. [План и результаты проверок](../../../docs/plans/five-tabs-prototype.md).
