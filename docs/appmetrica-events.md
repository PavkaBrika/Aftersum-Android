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
| [#211](https://github.com/PavkaBrika/Aftersum-Android/pull/211) | Оферта в предложении отключить рекламу | `paywall` / `open_offer` / — | `action_shown` при первом видимом и доступном показе ссылки → `action_pressed` при каждом нажатии до вызова браузера | [PurchaseOfferLink](../app/src/main/java/com/breckneck/debtbook/settings/ads/PurchaseOffer.kt) |
| [#211](https://github.com/PavkaBrika/Aftersum-Android/pull/211) | Оферта на экране покупки или продолжения оплаты | `purchase_screen` / `open_offer` / — | `action_shown` один раз, когда ссылка видна и доступна без листа поверх неё → `action_pressed` при каждом нажатии. Событий оплаты нет | [PurchaseOfferLink](../app/src/main/java/com/breckneck/debtbook/settings/ads/PurchaseOffer.kt) |
| [#211](https://github.com/PavkaBrika/Aftersum-Android/pull/211) | Текстовая кнопка «Проблема с оплатой» при ошибке проверки в предложении | `paywall` / `open_payment_help` / — | `action_shown` один раз при первом доступном показе кнопки → `action_pressed` при открытии формы помощи | [PurchaseMessage](../app/src/main/java/com/breckneck/debtbook/settings/ads/PurchaseMessage.kt) |
| [#211](https://github.com/PavkaBrika/Aftersum-Android/pull/211) | Текстовая кнопка «Проблема с оплатой» на экране покупки | `purchase_screen` / `open_payment_help` / — | `action_shown` один раз за открытие без повторов при смене статуса и повторной проверке → `action_pressed` при каждом принятом нажатии | [PurchaseMessage](../app/src/main/java/com/breckneck/debtbook/settings/ads/PurchaseMessage.kt) |
| [#209](https://github.com/PavkaBrika/Aftersum-Android/pull/209) | Лист переноса, включая ожидание | `purchase_transfer` / — / — | `screen_shown` один раз при показе активного листа | [TransferContent](../app/src/main/java/com/breckneck/debtbook/settings/ads/TransferContent.kt) |
| [#209](https://github.com/PavkaBrika/Aftersum-Android/pull/209) | Закрытие крестиком | `purchase_transfer` / `close` / — | `screen_shown` → `action_pressed`. Без свайпа, «Назад» и автозакрытия | [TransferContent](../app/src/main/java/com/breckneck/debtbook/settings/ads/TransferContent.kt) |
| [#209](https://github.com/PavkaBrika/Aftersum-Android/pull/209) | Выбор заменяемого телефона | `purchase_transfer` / `select_device` / — | `action_shown` один раз при доступном выборе → `action_pressed` при каждой смене выбора. Для подарка выбора нет | [TransferContent](../app/src/main/java/com/breckneck/debtbook/settings/ads/TransferContent.kt) |
| [#209](https://github.com/PavkaBrika/Aftersum-Android/pull/209) | Подтверждение переноса | `purchase_transfer` / `transfer_access` / — | `action_shown` при первом доступном показе → `action_pressed` при принятой попытке → `purchase_transferred` после сохранения доступа. В период ожидания кнопки нет | [TransferContent](../app/src/main/java/com/breckneck/debtbook/settings/ads/TransferContent.kt), [RemoveAdsViewModel](../app/src/main/java/com/breckneck/debtbook/settings/ads/RemoveAdsViewModel.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Открытие вкладки финансов | `finances` / — / — | `screen_shown`. После завершения переключения вкладки | [FinanceScreen](../app/src/main/java/com/breckneck/debtbook/finance/main/FinanceScreen.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Молния | `finances` / `open_quick_menu` / — | `action_shown` → `action_pressed`. Первое появление при наличии категорий → касание или удержание | [FinanceDial](../app/src/main/java/com/breckneck/debtbook/finance/main/FinanceDial.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Закрытие меню крестиком | `finances` / `close_quick_menu` / — | `action_shown` → `action_pressed`. За открытие меню → крестик. Фон и «Назад» исключены | [FinanceDial](../app/src/main/java/com/breckneck/debtbook/finance/main/FinanceDial.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Выбор категории | `finances` / `select_quick_category` / — | `action_shown` → `action_pressed`. Один показ на меню → выбор касанием или завершённым жестом | [FinanceDial](../app/src/main/java/com/breckneck/debtbook/finance/main/FinanceDial.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Лист быстрого ввода | `finance_quick_entry` / — / — | `screen_shown`. После появления листа, заново при следующем открытии | [QuickFinanceSheet](../app/src/main/java/com/breckneck/debtbook/finance/create/QuickFinanceSheet.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Закрытие листа крестиком | `finance_quick_entry` / `close` / — | `screen_shown` → `action_pressed`. Крестик в шапке. Свайп, фон, «Назад» и автозакрытие исключены | [QuickFinanceSheet](../app/src/main/java/com/breckneck/debtbook/finance/create/QuickFinanceSheet.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Готовая сумма | `finance_quick_entry` / `select_suggested_amount` / — | `action_shown` → `action_pressed`. Один показ на видимый ряд подсказок → выбор любой подсказки. Горизонтальная прокрутка не повторяет показ | [QuickFinanceSheet](../app/src/main/java/com/breckneck/debtbook/finance/create/QuickFinanceSheet.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Подробнее | `finance_quick_entry` / `show_details` / — | `screen_shown` → `action_pressed`. Раскрытие даты и комментария в том же листе без смены фокуса | [QuickFinanceSheet](../app/src/main/java/com/breckneck/debtbook/finance/create/QuickFinanceSheet.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Свернуть | `finance_quick_entry` / `hide_details` / — | `action_shown` → `action_pressed`. Первое раскрытие → сворачивание | [QuickFinanceSheet](../app/src/main/java/com/breckneck/debtbook/finance/create/QuickFinanceSheet.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Открытие календаря | `finance_quick_entry` / `pick_date` / — | `action_shown` → `action_pressed`. Первый показ поля даты → открытие существующего календаря | [CreateFinanceScreen](../app/src/main/java/com/breckneck/debtbook/finance/create/CreateFinanceScreen.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Предыдущий день | `finance_quick_entry` / `previous_day` / — | `action_shown` → `action_pressed`. Первый показ доступной стрелки → шаг назад | [CreateFinanceScreen](../app/src/main/java/com/breckneck/debtbook/finance/create/CreateFinanceScreen.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Следующий день | `finance_quick_entry` / `next_day` / — | `action_shown` → `action_pressed`. Первый показ доступной стрелки → шаг вперёд | [CreateFinanceScreen](../app/src/main/java/com/breckneck/debtbook/finance/create/CreateFinanceScreen.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Запись расхода или дохода | `finance_quick_entry` / `save` / — | `action_shown` → `action_pressed`. Доступная кнопка при корректной сумме и категории → принятая попытка → `entry_saved` после записи | [CreateFinanceViewModel](../app/src/main/java/com/breckneck/debtbook/finance/create/CreateFinanceViewModel.kt) |
| [PR #194](https://github.com/PavkaBrika/Aftersum-Android/pull/194) | Доля выбравших «Сохранить и добавить ещё» среди получивших доступ к кнопке | `finance_form` / `save_and_add_another` / — | `action_shown` при первой доступности → `action_pressed` за каждую принятую попытку → `entry_saved` после записи | [Форма и обработчик](../app/src/main/java/com/breckneck/debtbook/finance/create/CreateFinanceScreen.kt) → [маршрут](../app/src/main/java/com/breckneck/debtbook/core/navigation/FinanceRoutes.kt) → [результат](../app/src/main/java/com/breckneck/debtbook/finance/create/CreateFinanceViewModel.kt) → [EntryAnalytics](../app/src/main/java/com/breckneck/debtbook/app/EntryAnalytics.kt) |

### Планирование и возможности Aftersum

[PR #157](https://github.com/PavkaBrika/Aftersum-Android/pull/157) · [Маршруты](../app/src/main/java/com/breckneck/debtbook/core/navigation/Destination.kt) · [Типы экранов, действий и результатов](../app/src/main/java/com/breckneck/debtbook/core/planning/PlanEvents.kt).

В обычных сборках и отдельном APK «Aftersum Demo» все инструменты доступны сразу. `settings/open_tools` открывает `aftersum_features`. Экран открывается на вкладке сравнения. На вкладке примеров нажатие на строку раскрывает или сворачивает пояснение. Отдельная кнопка в пояснении ведёт к рабочим данным. Кнопка воспроизведения открывает `feature_example` на вымышленных данных. Внутри примера `feature` принимает значения `checks`, `comparison`, `purchase`, `limits`, `orders`, `split`, `weekly`. Переход из примера использует то же действие открытия, что и кнопка в пояснении, с другим `screen`. Вложенные иллюстрации событий не отправляют.

Каждая строка задаёт значения `screen` и `action`. Открытие даёт `screen_shown`. Нажатие даёт `action_pressed`. Для условных действий перед нажатием ожидаем `action_shown` при первом видимом и доступном элементе. Для кнопок навигации и постоянных кнопок подтверждения достаточно показа экрана. Одинаковые действия в повторяющихся строках учитываются один раз за открытие. Вкладка `finances` сохраняет отправителя из #195. События `overview` остаются у [OverviewAnalytics](../app/src/main/java/com/breckneck/debtbook/overview/OverviewAnalytics.kt).

| Экран | Действия | Условия и результат |
| --- | --- | --- |
| [settings](../app/src/main/java/com/breckneck/debtbook/settings/main/SettingsScreen.kt) | open_tools | Открыть «Возможности Aftersum» |
| [aftersum_features](../app/src/main/java/com/breckneck/debtbook/settings/features/AftersumFeaturesScreen.kt) | back, currency, open_checks, open_comparison, open_purchase, open_limits, open_orders, open_split, open_week | Выход, выбор валюты или переход в инструмент. Для валюты и каждой кнопки перехода фиксируем первый видимый показ |
| aftersum_features | show_examples, show_comparison, pick_app, show_sources, hide_sources | Переключение вкладки, открытие выбора приложения, раскрытие и скрытие условий. Первоначальная вкладка не даёт нажатия |
| aftersum_features | toggle_checks, toggle_comparison, toggle_purchase, toggle_limits, toggle_orders, toggle_split, toggle_weekly | Нажатие на строку. Автоматическое закрытие другой строки не даёт нажатия |
| aftersum_features | source_coinkeeper, source_money_planner, source_spendee, source_baki_fast, source_affordly, source_wally | Открытие внешнего источника. Видимость учитывается при раскрытых условиях |
| [feature_app_picker](../app/src/main/java/com/breckneck/debtbook/settings/features/ComparisonTable.kt) | compare_all, compare_coinkeeper, compare_money_planner, compare_spendee, compare_baki_fast, compare_affordly, compare_wally, dismiss | Открытие меню даёт отдельный показ. Выбор сводки или приложения даёт одно нажатие. Только закрытие без выбора даёт `dismiss` |
| aftersum_features | preview_checks, preview_comparison, preview_purchase, preview_limits, preview_orders, preview_split, preview_weekly | Кнопка примера учитывается отдельно от строки. Нажатие не открывает инструмент |
| [feature_example](../app/src/main/java/com/breckneck/debtbook/settings/features/FeatureExampleSheet.kt) | previous_example, next_example, close, open_checks, open_comparison, open_purchase, open_limits, open_orders, open_split, open_week | Смена страницы стрелкой или свайпом даёт одно нажатие у исходного примера и отдельный показ нового. При переходе в инструмент `close` не дублирует нажатие |
| [subscription_tools](../app/src/main/java/com/breckneck/debtbook/settings/main/SubscriptionToolsScreen.kt) | back, currency, open_plus, open_limits, open_comparison, open_purchase, open_split, open_checks, open_orders | Только архивная сборка Plus. Инструмент или предложение в зависимости от доступа |
| [debts](../app/src/main/java/com/breckneck/debtbook/debt/main/DebtListScreen.kt) | open_checks | Переход к сверкам |
| [finances](../app/src/main/java/com/breckneck/debtbook/finance/main/FinanceScreen.kt) | open_comparison, open_week, open_limits, open_purchase, open_orders, pin_expense | Точка входа на вкладке. Для недели нужны предыдущие данные |
| [goals](../app/src/main/java/com/breckneck/debtbook/goal/main/screen/GoalsScreen.kt) | open_split, show_archive, hide_archive, open_goal | Распределение и архив. open_goal только из раскрытого архива |
| [goal_details](../app/src/main/java/com/breckneck/debtbook/goal/details/GoalDetailsScreen.kt) | archive, restore_goal | После изменения состояния `goal_archive_saved` |
| [expense_comparison, weekly_comparison](../app/src/main/java/com/breckneck/debtbook/finance/comparison/ExpenseComparisonScreen.kt) | back, retry, open_plus, view_category | Итоги и переход к покупкам по категориям доступны без подписки |
| comparison_details | close | Лист покупок, `placement=comparison` или `weekly` |
| [monthly_limits](../app/src/main/java/com/breckneck/debtbook/finance/tools/MonthlyLimitsScreen.kt) | back, retry, currency, new_limit, view_limit, select_limit, open_plus | Все лимиты активны. `select_limit` и `limit_choice_saved` относятся к выбору одного лимита в архивной сборке |
| limit_details | back, retry, open_purchase, edit_limit, remove_limit, open_entry | Действия по доступному лимиту |
| limit_editor | close, select_category, save_limit | После записи `expense_limit_saved` |
| delete_limit | confirm_delete | Подтверждение удаления |
| [purchase_check](../app/src/main/java/com/breckneck/debtbook/finance/tools/PurchaseCheckScreen.kt) | back, retry, currency, choose_date, choose_limit, open_plus | Планируемая покупка до дохода |
| [purchase_limits](../app/src/main/java/com/breckneck/debtbook/finance/tools/PurchaseLimit.kt) | close, select_limit, remove_selection | Выбор необязательной категории |
| [work_orders](../app/src/main/java/com/breckneck/debtbook/finance/orders/WorkOrdersScreen.kt) | back, retry, currency, new_order, open_order, open_plus | Можно создавать и менять несколько заказов |
| order_details | back, retry, open_actions, rename_order, remove_order, attach, unlink, open_entry, open_plus | Управление заказом и его записями |
| order_editor | close, save_order | Создание и переименование дают `work_order_saved` после записи |
| order_links | close, link | После привязки `order_link_saved` |
| delete_order | confirm_delete | Удаляются заказ и его связи |
| [book_entry](../app/src/main/java/com/breckneck/debtbook/finance/tools/BookEntries.kt) | close, repeat_entry, edit_entry, delete_entry, confirm_delete, dismiss | Лист исходной операции из лимита или заказа. `placement=limits` или `orders` |
| [goal_split](../app/src/main/java/com/breckneck/debtbook/goal/split/GoalSplitScreen.kt) | back, retry, choose_first, choose_second, distribute, open_goal, open_plus | Одна успешная транзакция с двумя взносами даёт один `goal_split_saved` |
| goal_choices | close, select_goal | Выбор цели |
| [debt_person](../app/src/main/java/com/breckneck/debtbook/debt/details/DebtDetailsScreen.kt) | open_allocation | Доступно от двух видимых выданных займов с остатком |
| [repayment_allocation](../app/src/main/java/com/breckneck/debtbook/debt/allocation/AllocationScreen.kt) | back, retry, select_loan, deselect_loan, full_payment, save_allocation | Один `repayment_allocation_saved` после записи, `kind=single` или `multiple`. Для каждой части сохраняется обычное событие возврата. Повтор того же запроса результат не дублирует |
| [loan_checks](../app/src/main/java/com/breckneck/debtbook/debt/checks/LoanChecksScreen.kt) | back, retry, currency, open_loan, postpone, return_today, record_payment, draft, open_plus | После возврата сверки на сегодня `loan_check_saved` |
| check_message | close, copy_draft | Копирование текста. Содержание сообщения не отправляется |
| check_payment | close, full_payment, save_payment | Результат фиксирует действующий `debt_repayment_saved` |
| calendar | confirm_date | `placement=purchase` для расчёта или `checks` для сверки. Только в сверке после записи `loan_check_saved` |
| [plus](../app/src/main/java/com/breckneck/debtbook/settings/plus/PlusScreen.kt) | close, month, year, auto_renew_on, auto_renew_off, terms, help | Выбор периода и согласия, просмотр условий и обращение за помощью |
| plus | buy, continue, renew, refresh, copy_code, restore, abandon, stop_renewal | Состояние покупки определяет доступные действия. Воронка описана ниже |
| [backup](../app/src/main/java/com/breckneck/debtbook/settings/synchronization/DriveComparison.kt) | compare_backup | Сверка с последней копией в выбранном аккаунте. После успешного сравнения приходит `backup_compared`, без результата, дат, имён и чисел. Отмена и ошибки не дают события успеха |
| [plus_restore](../app/src/main/java/com/breckneck/debtbook/settings/plus/PlusHelp.kt) | close, confirm_restore, help | Подтверждённое восстановление без переноса даёт `plus_management_completed` |
| [plus_transfer](../app/src/main/java/com/breckneck/debtbook/settings/ads/TransferContent.kt) | close, select_device, transfer_access | После подтверждённого переноса `purchase_transferred`. Для отдельной покупки сохранён `purchase_transfer` |
| plus_cancel | confirm_stop, dismiss | Подтверждение остановки продления или закрытия заказа даёт `plus_management_completed` после ответа сервера |
| [dev_menu](../app/src/debug/java/com/breckneck/debtbook/settings/dev/DevMenuScreen.kt) | test_subscription, preview_plus | Только debug |
| [plus в отдельной демосборке](../app/src/debug/java/com/breckneck/debtbook/core/navigation/PlusPreview.kt) | demo_reminder, demo_expire | Только для действующего демопериода. Напоминание доступно при включённом продлении за пределами 72 часов. Используются те же локальные обработчики показа и нажатия. В этой сборке нет ключа AppMetrica, события и тестовые покупки не уходят в аналитику. |
| [plus_preview](../app/src/debug/java/com/breckneck/debtbook/core/navigation/PlusPreview.kt) | next_offer, close, month, year, auto_renew_on, auto_renew_off | Только debug. Переключение точки входа открывает новое предложение без оплаты |
| [plus и plus_preview](../app/src/main/java/com/breckneck/debtbook/settings/plus/PlusBenefits.kt) | preview_checks, preview_comparison, preview_purchase, preview_limits, preview_orders, preview_split, preview_weekly, preview_ads, preview_devices, preview_offline | Открытие примера из строки преимущества. Строки, скрытые за шапкой или оплатой, не дают показ |
| [plus_example и plus_preview_example](../app/src/main/java/com/breckneck/debtbook/settings/plus/PlusExamples.kt) | previous_example, next_example, close | У каждого примера свой `screen_shown`. Свайп и нажатие на край учитываются один раз после смены страницы у исходного примера. Возврат на страницу даёт новый показ. Повтор анимации не даёт событий |
| [plus_example](../app/src/main/java/com/breckneck/debtbook/settings/plus/PlusPayment.kt) | buy, continue | Та же выбранная цена и период. Кнопка в примере не повторяет `plus_offer_shown`. В `plus_preview_example` оплата отключена |

События успешной записи содержат `screen` и `action` исходной кнопки. Для `calendar` и экранов предложения также передаётся `placement`. Значения и содержание полей, названия, суммы, даты, настройки телефона и коды в события интерфейса не попадают.

#### Воронка Plus

**Скрыта с 18 декабря.** Действия `open_plus`, экраны `subscription_tools` и `plus*`, тестовый переключатель и предложения доступны только в изолированном debug с `-PaftersumPlusPreview=true`. В обычной сборке подборка и примеры не отправляют `paywall_shown`, `plus_offer_shown` или `plus_checkout_*`. Экран бессрочного отключения рекламы сохраняет свои события. Описание ниже относится к прежней версии и изолированным тестам.

[Открытие и действия](../app/src/main/java/com/breckneck/debtbook/settings/plus/PlusScreen.kt) · [Запрос и управление](../app/src/main/java/com/breckneck/debtbook/settings/plus/PlusViewModel.kt) · [Серверная выручка](../payments/appmetrica.py).

`screen=plus` включает управление подпиской и возврат из браузера. `placement` указывает источник из списка `settings`, `limits`, `purchase`, `comparison`, `weekly`, `orders`, `checks`, `split`. Для предложения из сверок, открытых через «Обзор», и перехода к управлению предстоящим платежом используется `overview`. Вход в инструмент измеряйте отдельно по кнопке `overview/open_loan_checks`. Тот же источник используется в `plus_restore` и `plus_cancel`. Перенос имеет собственный экран без `placement`.

Окно примера сохраняет `placement` и добавляет `feature` со значением после `preview_` в имени действия. Например, переход из лимитов к сравнению передаёт `placement=limits` и `feature=comparison`. Для `plus_checkout_requested`, `plus_checkout_opened` и `plus_checkout_error` учитывайте оба источника `screen=plus` и `screen=plus_example`. Просмотр в меню разработчика (`plus_preview`, `plus_preview_example`) в воронку не входит. Демо-APK собирается без ключа AppMetrica.

| Событие | Условие | Дополнительные параметры |
| --- | --- | --- |
| `plus_offer_shown` | Впервые видна доступная кнопка оплаты на этом открытии. Не считать простой просмотр статуса | `action=buy` или `continue` |
| `plus_checkout_requested` | Принят запрос покупки или продолжения | `plan=month/year`, `renewal=manual/automatic` |
| `plus_checkout_opened` | Android передал проверенную ссылку обработчику | Тариф, способ продления, `order_id` для связи с чеком |
| `plus_checkout_error` | Запрос или передача не завершились | Тариф, продление, `category=request/unavailable/offer_changed/browser`. При известном счёте также `order_id` |
| `plus_management_completed` | Сервер подтвердил отмену или восстановление | `action=confirm_stop/confirm_restore` |
| `purchase_transferred` | Сервер подключил это устройство взамен выбранного | `screen=plus_transfer`, `action=transfer_access` |

Переход в браузер не подтверждает оплату. Для конверсии нужны записи [In-App Revenue](appmetrica-purchases.md) с `product_id=plus_month` или `plus_year`, типами `subscription_started` и `subscription_renewed`. Повторный `ResultURL` не добавляет выручку. У автоматического продления собственный заказ без открытия браузера. Черновики, код восстановления, ссылки, модели устройств и банковские данные в воронку не входят.

### Сохранить и добавить ещё

Один показ на открытие формы создания расхода или дохода, включая повтор операции. Кнопка должна быть видна и доступна на активной форме. Переход к следующему черновику, смена направления и возврат из выбора валюты не дают новый показ. При редактировании и в первом сценарии онбординга кнопки нет.

Для всех трёх шагов фильтруй `screen=finance_form` и `action=save_and_add_another`. При ошибке валидации или записи остаётся только нажатие. Повторная попытка после ошибки даёт ещё одно нажатие. Заблокированное нажатие во время записи не учитывается. Для общего числа созданных операций используй прежние `type` и `source` без фильтра по действию. В старых версиях способ сохранения неизвестен.

### Обзор

[PR #117](https://github.com/PavkaBrika/Aftersum-Android/pull/117). События отправляет [OverviewAnalytics](../app/src/main/java/com/breckneck/debtbook/overview/OverviewAnalytics.kt). Для каждого экрана ниже один `screen_shown`, для каждого условного действия один `action_shown` за открытие при первой видимости и `action_pressed` на принятое действие. В списках одинаковое действие учитывается один раз вне зависимости от числа строк. Закрытие выбором учитывается только как выбор. Сохранения, возвраты и взносы остаются в действующих событиях. [События рекламы](appmetrica-ads.md) различают новый экран по `screen=overview`.

| screen | action | placement и источник |
| --- | --- | --- |
| overview | open_overview | bottom_bar, только переход на вкладку. Повторное нажатие на уже открытую вкладку ничего не меняет и не учитывается. [Хост](../app/src/main/java/com/breckneck/debtbook/core/navigation/DebtBookHost.kt) |
| overview | open_finances, open_debts, open_goals | header, urgent_header (долги и цели), empty_header. [Карточки](../app/src/main/java/com/breckneck/debtbook/overview/OverviewScreen.kt) |
| overview | add_expense, add_debt, add_goal | empty_state. Там же |
| overview | open_loan, open_goal | urgent_debts, urgent_goals, goal_card. [Сроки](../app/src/main/java/com/breckneck/debtbook/overview/Deadlines.kt) |
| overview | expand, collapse | urgent_debts, urgent_goals. Там же |
| overview | manage_plus | [Сумма и дата ближайшего автопродления](../app/src/main/java/com/breckneck/debtbook/overview/PlanningCard.kt) за 72 часа до платежа. Нажатие открывает управление подпиской |
| overview | open_loan_checks, open_limit, choose_limit | [Сверки и лимит месяца](../app/src/main/java/com/breckneck/debtbook/overview/PlanningCard.kt) в зависимости от доступных данных |
| overview | retry | Ошибка чтения книги |
| overview | finance_currencies, debt_currencies, choose_period, read_chart | [Сводки](../app/src/main/java/com/breckneck/debtbook/overview/Summaries.kt). Действие finance_currencies доступно только при двух и более валютах с ненулевыми расходами или доходами за выбранные даты. Одно чтение на принятый жест или шаг доступности. При смене периода или валюты предыдущий график недоступен для нажатий и не даёт повторного показа |
| overview_finances | select_currency | [Листы](../app/src/main/java/com/breckneck/debtbook/overview/OverviewSheets.kt) |
| overview_debts | receivable, payable | Там же. Нажатие суммы открывает вкладку «Долги» с фильтром направления и валюты. Заголовок раздела на «Обзоре» открывает её без фильтра. |
| overview_period | month, week, thirty_days, custom, start_date, end_date, apply | Выбор диапазона. start_date и end_date доступны после выбора custom, month скрыт первого числа. |
| overview_start, overview_end | apply, cancel | Подтверждение или отмена в календаре |
| Все три листа | close | cross (крестик, только нажатие), dismiss (системная отмена или жест, только нажатие) |

### Быстрый ввод финансов

В [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) [показы](../app/src/main/java/com/breckneck/debtbook/finance/QuickEntryTracking.kt) зависят от активности маршрута, фокуса окна и видимой части элемента. Для меню одно открытие заканчивается при закрытии или выборе категории. Повторное раскрытие подробностей внутри одного листа не повторяет показы.

Если из истории записали операцию в другую категорию, подтверждение при возврате не отправляет повторный `entry_saved`. Событие по-прежнему относится к успешной записи в форме. Сумма, категория и комментарий в него не передаются.

Для [ярлыка расхода](../app/src/main/java/com/breckneck/debtbook/finance/main/ExpenseShortcut.kt) учитываем показ и нажатие `finances/pin_expense` только при поддержке рабочего стола. Системное подтверждение даёт `expense_shortcut_pinned`. После разблокировки `expense_shortcut_opened` с `mode=new` означает запуск формы, `mode=continue` — сохранение текущего ввода. Первый созданный из ярлыка расход или доход получает `origin=expense_shortcut` в обычном `entry_saved`. Отмена и возврат к старому черновику не создают запись.

Для воронки быстрого ввода отфильтруй `entry_saved` по `screen=finance_quick_entry` и `action=save`. Параметры `type` и `source` сохранены. У обычной формы и старых версий новых параметров нет. Не считай их отсутствие отменой. [Проверка кнопок](../app/src/androidTest/java/com/breckneck/debtbook/finance/FinanceFlowTest.kt) и [проверка сохранения](../app/src/test/java/com/breckneck/debtbook/finance/create/CreateFinanceViewModelTest.kt).

## Действующие события

Эти имена уже есть в коде. Не переименовывай их ради нового стандарта. Например, на кнопке оплаты оставь только `purchase_clicked`, а при выборе первого действия — только `onboarding_action_selected`. Если существующему событию не хватает контекста, расширяй его совместимо с текущим контрактом.

| События | Что уже учтено | Источник и условия |
| --- | --- | --- |
| `onboarding_shown` | Первый интерактивный показ приветствия за открытие, без параметров. Доступность панели выбора этим событием не измеряется. | [OnboardingScreen](../app/src/main/java/com/breckneck/debtbook/core/onboarding/OnboardingScreen.kt) |
| `onboarding_action_selected` | Выбор на панели первого действия, включая пропуск. `action` принимает `expense`, `income`, `debt`, `goal`, `skip`. | [OnboardingRoutes](../app/src/main/java/com/breckneck/debtbook/core/navigation/OnboardingRoutes.kt) |
| `entry_saved` | Успешное создание в форме. `type` принимает `expense`, `income`, `debt`, `goal`. `source` различает `onboarding` и `main`, точный экран по нему не определить. С PR #194 «Сохранить и добавить ещё» передаёт `screen=finance_form` и `action=save_and_add_another`. С PR #195 быстрый ввод передаёт `screen=finance_quick_entry` и `action=save`. | [EntryAnalytics](../app/src/main/java/com/breckneck/debtbook/app/EntryAnalytics.kt) |
| `first_debt_saved`, `debt_action_on_later_day` | Первый долг и повторное действие в другой день. Это этапы использования, их не прибавляют к числу сохранённых записей. | [Воронка долгов](appmetrica-debt-usage.md) |
| `goal_movement_saved`, `debt_repayment_saved` | Пополнение или снятие, новое погашение. | [Сохранённые операции](appmetrica-debt-usage.md#сохранённые-операции) |
| `paywall_shown`, `paywall_dismissed`, `purchase_screen_shown`, `purchase_clicked`, `checkout_opened`, `checkout_error`, `purchase_transferred` | Предложение, оплата, переход к ней и перенос. Через 10 минут при повторном входе из настроек снова возможен `paywall_shown`. Само истечение срока не отправляет событие. Переход с пейвола с причиной `status_check` происходит автоматически при подтверждении покупки. Ручная проверка доступна на экране покупки. Выручку подтверждает сервер. | [Покупки](appmetrica-purchases.md) |
| `reminder_*`, включая `reminder_configure` | Предложение, настройка, доставка и действия с напоминанием, включая переходы в сводку и запись расхода (`entry`, `expense_available`). При восстановлении копии и его отмене сброс расписаний пополнений не считается ручным отключением и не вызывает `reminder_disable`. | [Напоминания](appmetrica-reminders.md) |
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
4. Для проверки доставки запусти [debug с тестовым ключом](release-build.md#appmetrica-в-release-и-debug) и сравни ожидаемые события с [выгрузкой Logs API](#проверка-через-logs-api). Локальный вызов SDK не подтверждает доставку.

## Проверка через Logs API

Для чтения данных AppMetrica используй [Logs API](https://appmetrica.yandex.ru/docs/ru/mobile-api/logs/about). Инструкции по работе в кабинете в других документах предназначены для ручной проверки. Не запускай браузер или Computer Use без прямой просьбы владельца, в том числе при ошибке API.

Запускай [скрипт проверки событий](../scripts/appmetrica_events.py) из корня проекта. Он работает только с тестовым приложением `6394279`. Эта команда считает нажатия и открытия оплаты для новых заказов с панели предложения за последние 15 минут.

```sh
python3 scripts/appmetrica_events.py purchase_clicked checkout_opened \
  --param screen=paywall --param action=new
```

- На Mac команда читает OAuth-токен из Связки ключей по сервису `appmetrica-oauth-read` и учётной записи `6394279`. При наличии `APPMETRICA_OAUTH_TOKEN` в окружении он имеет приоритет. Нужен [доступ на чтение](https://appmetrica.yandex.ru/docs/ru/mobile-api/intro/authorization). SDK-ключ и Post API key не подходят. Не выводи токен, не передавай его в аргументах, чате или файлах репозитория.
- Зафиксируй интервал прогона. Для точной сверки передай `--since 'ГГГГ-ММ-ДД ЧЧ:ММ:СС'` и `--until 'ГГГГ-ММ-ДД ЧЧ:ММ:СС'` по времени тестового проекта (`Asia/Bangkok`, UTC+7). Команда использует [время события на устройстве](https://appmetrica.yandex.ru/docs/ru/mobile-api/logs/ref/events). Запрос ограничен сутками.
- В `counts` указано число событий каждого имени. Все фильтры `--param` должны совпасть в одной записи. Для шагов с разными параметрами выполни отдельные команды. Если `installations` больше одного, сузь интервал или повтори изолированно. Не выдавай сумму нескольких прогонов за дубли одной кнопки.
- При [HTTP 202](https://appmetrica.yandex.ru/docs/ru/mobile-api/logs/request-procedure) команда сама ждёт готовности выгрузки. После тайм-аута повтори тот же запрос. При задержке доставки повтори позже с теми же границами и `--refresh`, чтобы обновить кеш. Не складывай результаты повторных выгрузок.
- При недоступном токене, HTTP 401/403, неполной выгрузке или задержке укажи причину в PR. Разделяй результаты локального теста и подтверждение доставки. Нулевая выборка сразу после теста ещё не доказывает отсутствие события.

При составлении разметки использованы [рекомендации AppMetrica по событиям](https://appmetrica.yandex.ru/docs/ru/data-collection/custom-events) и [устранению дублей](https://appmetrica.yandex.ru/docs/ru/data-collection/save-on-events), [правила именования Amplitude](https://amplitude.com/docs/data/data-planning-playbook). Имена и словарь выше выбраны для Aftersum.
