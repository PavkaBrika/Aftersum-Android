# Aftersum · Реестр событий AppMetrica

Перед изменением интерфейса найди действие в [действующих событиях](#действующие-события) и [таблице разметки](#таблица-разметки). Проверь путь от обработчика до отправителя. Если показ или нажатие уже учтены, используй существующие события. Новую разметку и код добавляй в одном PR.

## События новых экранов и кнопок

| Событие | Параметры | Когда отправлять |
| --- | --- | --- |
| `screen_shown` | `screen` | Один раз, когда открытый экран или лист стал видимым и активным. Запрос перехода ещё не означает показ. |
| `action_shown` | `screen`, `action`, при необходимости `placement` | Только если показ экрана не гарантирует доступ к кнопке. Один раз за открытие, когда она впервые видна и активна. |
| `action_pressed` | `screen`, `action`, при необходимости `placement` | Один раз, когда обработчик принял нажатие. Заблокированный повтор не учитывай. Ошибка валидации или записи не отменяет нажатия. |

Для постоянно доступной кнопки достаточно показа экрана и нажатия. Для условной кнопки первым шагом воронки служит `action_shown`. Не отправляй показ из обработчика клика. Для повторяющихся строк считай доступность действия один раз за открытие списка, без события на каждую запись.

**Открытие** начинается при новом входе на экран, выборе другой вкладки или повторном открытии листа. Рекомпозиция, поворот, возврат из фона, возврат по «Назад» к той же записи стека и отменённый жест не создают новый показ. Сохраняй признак отправки на время открытия. В [эффекте Compose](https://developer.android.com/develop/ui/compose/side-effects) учитывай активность [маршрута](../app/src/main/java/com/breckneck/debtbook/core/navigation/Destination.kt) и видимость элемента, включая прокрутку.

**Результат** добавляй, когда нужно измерить завершение операции. Для успешного сохранения используй `<объект>_saved` после записи. В новое событие результата передавай `screen` и `action` исходного нажатия, даже если экран уже сменился. При отмене, ошибке и повторной доставке того же результата новых сохранений нет. Показ следующего экрана фиксируется на нём самом.

## Словарь

Имена событий, ключи и значения — английские в `lower_snake_case`. В новых событиях интерфейса все значения строковые, из закрытого списка. Для показа и нажатия используй имена из таблицы без вариантов `click`, `tap` и `press`. Экран и действие передавай параметрами одной записи.

- `screen` — где находится кнопка до перехода. Для самостоятельного листа используй его собственное имя. Сохраняй принятые обозначения экранов, например `debts`, `debt_person`, `finances`, `finance_history`, `goals`, `goal_details`, `settings`, `appearance`, `paywall`, `purchase_screen`. Для нового экрана задай точное имя, без `other` и аргументов маршрута.
- `action` — что хочет сделать пользователь, например `add_expense` или `save_and_add_another`. Одно и то же действие на разных экранах сохраняет имя. Перевод, смена подписи или иконки его не меняет.
- `placement` — место кнопки, например `toolbar` или `empty_state`. Если одно действие доступно в нескольких местах одного экрана, различай их этим параметром в `action_shown` и `action_pressed`. В событиях покупок сохрани [исходное значение поля](appmetrica-purchases.md).

В новых событиях интерфейса исключи пользовательский ввод, имена, суммы, валюты, даты, названия категорий, комментарии, идентификаторы, URL и тексты ошибок. Не отслеживай отдельные клавиши ввода, особенно PIN. При расширении сбора сверь [описание аналитики](privacy_policy.html) с фактическими данными и обнови его в том же PR, если изменились состав данных или цель.

## Таблица разметки

Добавляй строку для каждого экрана и действия. Укажи допустимые значения, ссылку на код и отклонения от общих условий отправки. При удалении пометь последнюю версию с событием. При смене смысла опиши границу версий и обнови зависящие отчёты. Не отправляй старое и новое имена одновременно для одного нажатия.

| Статус / первая версия или PR | Что измеряем | `screen` / `action` / `placement` | Показ → нажатие → результат | Где отправляем |
| --- | --- | --- | --- | --- |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Открытие вкладки финансов | `finances` / — / — | `screen_shown`. После завершения переключения вкладки | [FinanceScreen](../app/src/main/java/com/breckneck/debtbook/finance/main/FinanceScreen.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Молния | `finances` / `open_quick_menu` / — | `action_shown` → `action_pressed`. Первое появление при наличии категорий → касание или удержание | [FinanceDial](../app/src/main/java/com/breckneck/debtbook/finance/main/FinanceDial.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Закрытие меню крестиком | `finances` / `close_quick_menu` / — | `action_shown` → `action_pressed`. За открытие меню → крестик. Фон и «Назад» исключены | [FinanceDial](../app/src/main/java/com/breckneck/debtbook/finance/main/FinanceDial.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Выбор категории | `finances` / `select_quick_category` / — | `action_shown` → `action_pressed`. Один показ на меню → выбор касанием или завершённым жестом | [FinanceDial](../app/src/main/java/com/breckneck/debtbook/finance/main/FinanceDial.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Лист быстрого ввода | `finance_quick_entry` / — / — | `screen_shown`. После появления листа, заново при следующем открытии | [QuickFinanceSheet](../app/src/main/java/com/breckneck/debtbook/finance/create/QuickFinanceSheet.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Закрытие листа крестиком | `finance_quick_entry` / `close` / — | `screen_shown` → `action_pressed`. Крестик в шапке. Свайп, фон, «Назад» и автозакрытие исключены | [QuickFinanceSheet](../app/src/main/java/com/breckneck/debtbook/finance/create/QuickFinanceSheet.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Готовая сумма | `finance_quick_entry` / `select_suggested_amount` / — | `action_shown` → `action_pressed`. Один показ на видимый ряд подсказок → выбор любой подсказки | [QuickFinanceSheet](../app/src/main/java/com/breckneck/debtbook/finance/create/QuickFinanceSheet.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Подробнее | `finance_quick_entry` / `show_details` / — | `screen_shown` → `action_pressed`. Раскрытие полей | [QuickFinanceSheet](../app/src/main/java/com/breckneck/debtbook/finance/create/QuickFinanceSheet.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Свернуть | `finance_quick_entry` / `hide_details` / — | `action_shown` → `action_pressed`. Первое раскрытие → сворачивание | [QuickFinanceSheet](../app/src/main/java/com/breckneck/debtbook/finance/create/QuickFinanceSheet.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Открытие календаря | `finance_quick_entry` / `pick_date` / — | `action_shown` → `action_pressed`. Первый показ поля даты → открытие существующего календаря | [CreateFinanceScreen](../app/src/main/java/com/breckneck/debtbook/finance/create/CreateFinanceScreen.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Предыдущий день | `finance_quick_entry` / `previous_day` / — | `action_shown` → `action_pressed`. Первый показ доступной стрелки → шаг назад | [CreateFinanceScreen](../app/src/main/java/com/breckneck/debtbook/finance/create/CreateFinanceScreen.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Следующий день | `finance_quick_entry` / `next_day` / — | `action_shown` → `action_pressed`. Первый показ доступной стрелки → шаг вперёд | [CreateFinanceScreen](../app/src/main/java/com/breckneck/debtbook/finance/create/CreateFinanceScreen.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Запись расхода или дохода | `finance_quick_entry` / `save` / — | `action_shown` → `action_pressed`. Доступная кнопка при корректной сумме и категории → принятая попытка → `entry_saved` после записи | [CreateFinanceViewModel](../app/src/main/java/com/breckneck/debtbook/finance/create/CreateFinanceViewModel.kt) |
| Пример, сбор не подключён | Доля выбравших «Сохранить и добавить ещё» среди получивших доступ к кнопке | `finance_form` / `save_and_add_another` / — | `action_shown` при первой доступности → `action_pressed` → существующее `entry_saved` при успешной записи | Форма операции → обработчик кнопки → [CreateFinanceViewModel](../app/src/main/java/com/breckneck/debtbook/finance/create/CreateFinanceViewModel.kt) |

В примере нажатие даст одно событие `action_pressed` с параметрами `{"screen":"finance_form","action":"save_and_add_another"}`. Если сохранение завершится ошибкой, событие `entry_saved` не придёт.

### Быстрый ввод финансов

В [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) [показы](../app/src/main/java/com/breckneck/debtbook/finance/QuickEntryTracking.kt) зависят от активности маршрута, фокуса окна и видимой части элемента. Для меню одно открытие заканчивается при закрытии или выборе категории. Повторное раскрытие подробностей внутри одного листа не повторяет показы.

Для воронки быстрого ввода отфильтруй `entry_saved` по `screen=finance_quick_entry` и `action=save`. Параметры `type` и `source` сохранены. У обычной формы и старых версий новых параметров нет. Не считай их отсутствие отменой. [Проверка кнопок](../app/src/androidTest/java/com/breckneck/debtbook/finance/FinanceFlowTest.kt) и [проверка сохранения](../app/src/test/java/com/breckneck/debtbook/finance/create/CreateFinanceViewModelTest.kt).

## Действующие события

Эти имена уже есть в коде. Не переименовывай их ради нового стандарта. Например, на кнопке оплаты оставь только `purchase_clicked`, а при выборе первого действия — только `onboarding_action_selected`. Если существующему событию не хватает контекста, расширяй его совместимо с текущим контрактом.

| События | Что уже учтено | Источник и условия |
| --- | --- | --- |
| `onboarding_shown` | Первый интерактивный показ приветствия за открытие, без параметров. Доступность панели выбора этим событием не измеряется. | [OnboardingScreen](../app/src/main/java/com/breckneck/debtbook/core/onboarding/OnboardingScreen.kt) |
| `onboarding_action_selected` | Выбор на панели первого действия, включая пропуск. `action` принимает `expense`, `income`, `debt`, `goal`, `skip`. | [OnboardingRoutes](../app/src/main/java/com/breckneck/debtbook/core/navigation/OnboardingRoutes.kt) |
| `entry_saved` | Успешное создание в форме. `type` принимает `expense`, `income`, `debt`, `goal`. `source` различает `onboarding` и `main`, точный экран по нему не определить. Только для быстрого ввода с #195 дополнительно передаются `screen=finance_quick_entry` и `action=save`. | [EntryAnalytics](../app/src/main/java/com/breckneck/debtbook/app/EntryAnalytics.kt) |
| `first_debt_saved`, `debt_action_on_later_day` | Первый долг и повторное действие в другой день. Это этапы использования, их не прибавляют к числу сохранённых записей. | [Воронка долгов](appmetrica-debt-usage.md) |
| `goal_movement_saved`, `debt_repayment_saved` | Пополнение или снятие, новое погашение. | [Сохранённые операции](appmetrica-debt-usage.md#сохранённые-операции) |
| `paywall_shown`, `paywall_dismissed`, `purchase_screen_shown`, `purchase_clicked`, `checkout_opened`, `checkout_error` | Предложение, оплата и переход к ней. Выручку подтверждает сервер. | [Покупки](appmetrica-purchases.md) |
| `reminder_*`, включая `reminder_configure` | Предложение, настройка, доставка и действия с напоминанием. | [Напоминания](appmetrica-reminders.md) |
| `ad_*`, включая `ad_impression` | Рекламные загрузки, показы, пропуски и замены. | [Реклама](appmetrica-ads.md) |

## Как считать использование

В [воронке AppMetrica](https://appmetrica.yandex.ru/docs/ru/mobile-reports/funnels-report) выбери устройства, период и версии с обоими шагами. Разреши промежуточные события. Для оценки за период разреши разные сессии. На каждом шаге фильтруй параметры одного события по нужному экрану и, где применимо, действию и размещению.

1. **A** — уникальные устройства с подходящим показом.
2. **B** — устройства из A, на которых после показа нажали хотя бы раз.
3. **Доля нажавших** — B / A. Если на 100 устройствах кнопка была доступна, а на 12 нажали 40 раз, результат — 12 из 100 (12 %). При A = 0 данных для оценки нет.

Это оценка по устройствам за период. Она не устанавливает число людей или конверсию за одно открытие. Для оценки завершения добавь подтверждённый результат, только если его можно связать с нужным действием.

## Проверка

1. Вынеси отправку в типизированный метод по образцу [EntryAnalytics](../app/src/main/java/com/breckneck/debtbook/app/EntryAnalytics.kt). В тесте подмени отправитель и сравни весь список имён и параметров, как в [OnboardingChoiceTest](../app/src/androidTest/java/com/breckneck/debtbook/core/onboarding/OnboardingChoiceTest.kt). Проверь работу без ключа и при исключении SDK.
2. Открой экран штатным путём. До появления доступной условной кнопки ожидай ноль её показов, затем один. После прокрутки туда и обратно, поворота и возврата из фона проверь отсутствие дублей. Закрой и открой заново — ожидай новый показ.
3. Проверь одно нажатие, заблокированный повтор и отдельную попытку после ошибки. При ошибке и успешном повторе ожидай два нажатия и один успех. Если действие доступно с двух экранов, проверь оба значения `screen`. Активация с клавиатуры или через TalkBack также считается один раз.
4. С [тестовым ключом debug](release-build.md#appmetrica-в-release-и-debug) сверь имена, значения и количество в отчёте «События» тестового проекта. Локальный вызов SDK не подтверждает доставку. Если проверить получение не удалось, укажи это в PR.

При составлении разметки использованы [рекомендации AppMetrica по событиям](https://appmetrica.yandex.ru/docs/ru/data-collection/custom-events) и [устранению дублей](https://appmetrica.yandex.ru/docs/ru/data-collection/save-on-events), [правила именования Amplitude](https://amplitude.com/docs/data/data-planning-playbook). Имена и словарь выше выбраны для Aftersum.
