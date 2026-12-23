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

Раскрытие и сворачивание [меню с троеточием](plans/bubble-menu.md) внутри `BubbleActionsMenu` не создают новый показ экрана. Существующие события выбранных действий остаются в их обработчиках. `open_quick_menu` относится только к кнопке быстрого ввода с молнией.

**Результат** добавляй, когда нужно измерить завершение операции. Для успешного сохранения используй `<объект>_saved` после записи. В новое событие результата передавай `screen` и `action` исходного нажатия, даже если экран уже сменился. При отмене, ошибке и повторной доставке того же результата новых сохранений нет. Показ следующего экрана фиксируется на нём самом.

## Словарь

Имена событий, ключи и значения — английские в `lower_snake_case`. В новых событиях интерфейса все значения строковые, из закрытого списка. Для показа и нажатия используй имена из таблицы без вариантов `click`, `tap` и `press`. Экран и действие передавай параметрами одной записи.

- `screen` — где находится кнопка до перехода. Для самостоятельного листа используй его собственное имя. Сохраняй принятые обозначения экранов, например `debts`, `debt_person`, `finances`, `finance_history`, `goals`, `goal_details`, `settings`, `appearance`, `paywall`, `purchase_screen`. Для нового экрана задай точное имя, без `other` и аргументов маршрута.
- `action` — что хочет сделать пользователь, например `add_expense` или `save_and_add_another`. Одно и то же действие на разных экранах сохраняет имя. Перевод, смена подписи или иконки его не меняет.
- `placement` — место кнопки, например `toolbar` или `empty_state`. Если одно действие доступно в нескольких местах одного экрана, различай их этим параметром в `action_shown` и `action_pressed`. В событиях покупок сохрани [исходное значение поля](appmetrica-purchases.md).

В новых событиях интерфейса исключи пользовательский ввод, имена, суммы, валюты, даты, названия категорий, комментарии, идентификаторы, URL и тексты ошибок. Не отслеживай отдельные клавиши ввода, особенно PIN. При расширении сбора сверь [описание аналитики](privacy_policy.html) с фактическими данными и обнови его в том же PR, если изменились состав данных или цель.

В «Оформлении» [пример цели Velo](../app/src/main/java/com/breckneck/debtbook/settings/main/ThemePreview.kt) служит иллюстрацией. У карточки нет действия. Смена палитры и повторный выбор темы не создают отдельного показа экрана или события цели.

## Таблица разметки

Добавляй строку для каждого экрана и действия. Укажи допустимые значения, ссылку на код и отклонения от общих условий отправки. При удалении пометь последнюю версию с событием. При смене смысла опиши границу версий и обнови зависящие отчёты. Не отправляй старое и новое имена одновременно для одного нажатия.

| Статус / первая версия или PR | Что измеряем | `screen` / `action` / `placement` | Показ → нажатие → результат | Где отправляем |
| --- | --- | --- | --- | --- |
| [Поиск операций](plans/finance-comment-search.md) | Лупа на вкладке «Финансы» | `finances` / `open_search` / — | `action_shown` при видимости меню в шапке → `action_pressed` при переходе | [Кнопка](../app/src/main/java/com/breckneck/debtbook/finance/main/FinanceScreen.kt), [маршрут](../app/src/main/java/com/breckneck/debtbook/core/navigation/FinanceRoutes.kt) |
| [Поиск операций](plans/finance-comment-search.md) | Поиск по комментарию | `finance_search` / — / — | `screen_shown` при первом показе активного экрана | [Поиск](../app/src/main/java/com/breckneck/debtbook/finance/main/EntrySearchScreen.kt) |
| [Поиск операций](plans/finance-comment-search.md) | Крестик при пустом поле | `finance_search` / `close` / — | `action_shown` → `action_pressed` при закрытии кнопкой. Системный возврат исключён | [Поиск](../app/src/main/java/com/breckneck/debtbook/finance/main/EntrySearchScreen.kt) |
| [Поиск операций](plans/finance-comment-search.md) | Крестик при введённом тексте | `finance_search` / `clear_search` / — | `action_shown` → `action_pressed` при очистке кнопкой. Удаление текста клавиатурой исключено | [Поиск](../app/src/main/java/com/breckneck/debtbook/finance/main/EntrySearchScreen.kt) |
| [Поиск операций](plans/finance-comment-search.md) | Быстрое слово | `finance_search` / `select_search_word` / — | Первый видимый ряд слов → нажатие на любое слово, в том числе при пустой выдаче | [Поиск](../app/src/main/java/com/breckneck/debtbook/finance/main/EntrySearchScreen.kt) |
| [Поиск операций](plans/finance-comment-search.md) | Операция из последних | `finance_search` / `open_recent_entry` / — | Первая видимая строка последних операций → открытие операции | [Поиск](../app/src/main/java/com/breckneck/debtbook/finance/main/EntrySearchScreen.kt) |
| [Поиск операций](plans/finance-comment-search.md) | Найденная операция | `finance_search` / `open_search_result` / — | Первая видимая строка совпадения → открытие операции | [Поиск](../app/src/main/java/com/breckneck/debtbook/finance/main/EntrySearchScreen.kt) |
| [Реклама по этапам](plans/ad-progression.md) | Карточка «Отключить рекламу» без покупки | `settings` / `open_ad_removal` / — | `action_shown` при видимости половины карточки один раз за открытие вкладки → `action_pressed` → `paywall_shown` или `purchase_screen_shown`. Управление купленным доступом исключено | [Показ](../app/src/main/java/com/breckneck/debtbook/settings/main/SettingsScreen.kt), [переход](../app/src/main/java/com/breckneck/debtbook/core/navigation/SettingsRoutes.kt) |
| [Реклама по этапам](plans/ad-progression.md) | Переключатель «Максимальный этап рекламы», только debug | `dev_menu` / `toggle_max_ad_stage` / — | `action_shown` один раз на видимом экране → `action_pressed` при каждом переключении | [DevMenuScreen](../app/src/debug/java/com/breckneck/debtbook/settings/dev/DevMenuScreen.kt) |
| [#211](https://github.com/PavkaBrika/Aftersum-Android/pull/211) | Оферта в предложении отключить рекламу | `paywall` / `open_offer` / — | `action_shown` при первом видимом и доступном показе ссылки → `action_pressed` при каждом нажатии до вызова браузера | [PurchaseOfferLink](../app/src/main/java/com/breckneck/debtbook/settings/ads/PurchaseOffer.kt) |
| [#211](https://github.com/PavkaBrika/Aftersum-Android/pull/211) | Оферта на экране покупки или продолжения оплаты | `purchase_screen` / `open_offer` / — | `action_shown` один раз, когда ссылка видна и доступна без листа поверх неё → `action_pressed` при каждом нажатии. Событий оплаты нет | [PurchaseOfferLink](../app/src/main/java/com/breckneck/debtbook/settings/ads/PurchaseOffer.kt) |
| [#211](https://github.com/PavkaBrika/Aftersum-Android/pull/211) | Текстовая кнопка «Проблема с оплатой» при ошибке проверки в предложении | `paywall` / `open_payment_help` / — | `action_shown` один раз при первом доступном показе кнопки → `action_pressed` при открытии формы помощи | [PurchaseMessage](../app/src/main/java/com/breckneck/debtbook/settings/ads/PurchaseMessage.kt) |
| [#211](https://github.com/PavkaBrika/Aftersum-Android/pull/211) | Текстовая кнопка «Проблема с оплатой» на экране покупки | `purchase_screen` / `open_payment_help` / — | `action_shown` один раз за открытие без повторов при смене статуса и повторной проверке → `action_pressed` при каждом принятом нажатии | [PurchaseMessage](../app/src/main/java/com/breckneck/debtbook/settings/ads/PurchaseMessage.kt) |
| [#209](https://github.com/PavkaBrika/Aftersum-Android/pull/209) | Лист переноса, включая ожидание | `purchase_transfer` / — / — | `screen_shown` один раз при показе активного листа | [TransferContent](../app/src/main/java/com/breckneck/debtbook/settings/ads/TransferContent.kt) |
| [#209](https://github.com/PavkaBrika/Aftersum-Android/pull/209) | Закрытие крестиком | `purchase_transfer` / `close` / — | `screen_shown` → `action_pressed`. Без свайпа, «Назад» и автозакрытия | [TransferContent](../app/src/main/java/com/breckneck/debtbook/settings/ads/TransferContent.kt) |
| [#209](https://github.com/PavkaBrika/Aftersum-Android/pull/209) | Выбор заменяемого телефона | `purchase_transfer` / `select_device` / — | `action_shown` один раз при доступном выборе → `action_pressed` при каждой смене выбора. Для подарка выбора нет | [TransferContent](../app/src/main/java/com/breckneck/debtbook/settings/ads/TransferContent.kt) |
| [#209](https://github.com/PavkaBrika/Aftersum-Android/pull/209) | Подтверждение переноса | `purchase_transfer` / `transfer_access` / — | `action_shown` при первом доступном показе → `action_pressed` при принятой попытке → `purchase_transferred` после сохранения доступа. В период ожидания кнопки нет | [TransferContent](../app/src/main/java/com/breckneck/debtbook/settings/ads/TransferContent.kt), [RemoveAdsViewModel](../app/src/main/java/com/breckneck/debtbook/settings/ads/RemoveAdsViewModel.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Открытие вкладки финансов | `finances` / — / — | `screen_shown`. После завершения переключения вкладки | [FinanceScreen](../app/src/main/java/com/breckneck/debtbook/finance/main/FinanceScreen.kt) |
| [#6](https://github.com/PavkaBrika/Aftersum-Android/issues/6), [#91](https://github.com/PavkaBrika/Aftersum-Android/issues/91) | Входы под периодом | `finances` / `compare_expenses`, `open_limits` / — | `action_shown` при первой видимости каждой кнопки → `action_pressed` | [Финансы](../app/src/main/java/com/breckneck/debtbook/finance/main/FinanceScreen.kt) |
| [#6](https://github.com/PavkaBrika/Aftersum-Android/issues/6), [#158](https://github.com/PavkaBrika/Aftersum-Android/issues/158) | Сравнение расходов | `expense_comparison` / `back`, `retry`, `compare_week`, `compare_month`, `compare_year`, `previous_period`, `next_period`, `current_period`, `select_period`, `edit_ranges`, `view_category` / — | `screen_shown` → для условных действий `action_shown` → `action_pressed`. Кнопки недели, месяца, года, дат и возврата к текущему периоду, повтор загрузки и строки категорий учитываются при появлении. Календарь и «Даты» открывают один лист. | [Экран](../app/src/main/java/com/breckneck/debtbook/finance/comparison/ExpenseComparisonScreen.kt) |
| [#6](https://github.com/PavkaBrika/Aftersum-Android/issues/6), [#158](https://github.com/PavkaBrika/Aftersum-Android/issues/158) | Выбор двух периодов | `comparison_period` / `compare_ranges`, `compare_payday`, `first_start`, `first_end`, `second_start`, `second_end`, `pick_payday`, `select_length`, `apply_period`, `close` / — | `screen_shown` → для условных действий `action_shown` → `action_pressed`. Выбор режима, границ периодов, аванса и числа дней. Подтверждение учитывается только для корректных дат. При отмене остаётся прежний выбор. | [Экран](../app/src/main/java/com/breckneck/debtbook/finance/comparison/ComparisonPeriodSheet.kt) |
| [#6](https://github.com/PavkaBrika/Aftersum-Android/issues/6), [#158](https://github.com/PavkaBrika/Aftersum-Android/issues/158) | Расходы категории по периодам | `comparison_category` / `select_period`, `view_entry`, `close` / — | `screen_shown` → для условных действий `action_shown` → `action_pressed`. «Изменить даты» и операции в обеих группах. Один показ действия для всех операций, включая пересекающиеся диапазоны. | [Экран](../app/src/main/java/com/breckneck/debtbook/finance/comparison/ExpenseComparisonScreen.kt) |
| [#6](https://github.com/PavkaBrika/Aftersum-Android/issues/6), [#158](https://github.com/PavkaBrika/Aftersum-Android/issues/158) | Календарь сравнения | `comparison_date` / `apply_date`, `cancel` / — | `screen_shown` → для условных действий `action_shown` → `action_pressed`. Календарь общего выбора даты. Отмена возвращает в редактор. Даты и длительность в события не входят. | [Экран](../app/src/main/java/com/breckneck/debtbook/finance/comparison/ComparisonPeriodSheet.kt) |
| [#91](https://github.com/PavkaBrika/Aftersum-Android/issues/91) | Лимиты на месяц | `monthly_limits` / `select_currency`, `view_limit`, `new_limit`, `back`, `retry` / — | `screen_shown` → `action_shown` при первом появлении доступного действия, кроме возврата → `action_pressed`. Один показ для однотипных строк | [Список](../app/src/main/java/com/breckneck/debtbook/finance/limits/MonthlyLimitsScreen.kt) |
| [#91](https://github.com/PavkaBrika/Aftersum-Android/issues/91) | Лимит категории | `limit_details` / `edit_limit`, `remove_limit`, `add_expense`, `view_entry`, `back`, `retry` / — | `screen_shown` → `action_shown` для видимых действий, кроме возврата → `action_pressed`. В архивной категории нет добавления расхода | [Детали](../app/src/main/java/com/breckneck/debtbook/finance/limits/MonthlyLimitsScreen.kt) |
| [#91](https://github.com/PavkaBrika/Aftersum-Android/issues/91) | Создание и правка | `limit_editor` / `save_limit`, `close` / — | `screen_shown` → `action_shown` для доступного сохранения → `action_pressed` при сохранении или закрытии. Только после успешной записи — `limit_saved` с `action=save_limit` | [Редактор](../app/src/main/java/com/breckneck/debtbook/finance/limits/LimitEditor.kt), [Запись](../app/src/main/java/com/breckneck/debtbook/finance/limits/MonthlyLimitsViewModel.kt) |
| [#91](https://github.com/PavkaBrika/Aftersum-Android/issues/91) | Подтверждение удаления | `limit_delete` / `confirm_delete`, `cancel` / — | `screen_shown` → `action_pressed` при подтверждении или отмене. Закрытие после успеха не учитывается как отмена | [Подтверждение](../app/src/main/java/com/breckneck/debtbook/finance/limits/MonthlyLimitsScreen.kt) |
| [#189](https://github.com/PavkaBrika/Aftersum-Android/issues/189) | Ярлык «Расход» в меню «⋯» | `finances` / `pin_expense_menu` / — | `action_shown` при видимости пункта за открытие меню → `action_pressed` по нажатию → `expense_shortcut_pinned` с теми же полями только при подтверждении системы. На поддерживаемых устройствах доступен и после закрепления | [Меню финансов](../app/src/main/java/com/breckneck/debtbook/finance/main/FinanceScreen.kt) |
| [#189](https://github.com/PavkaBrika/Aftersum-Android/issues/189) | Ярлык «Расход» в меню молнии | `finances` / `pin_expense` / — | `action_shown` при видимости пункта на Android 8+ с поддержкой закрепления до первого успешного добавления из любого меню → `action_pressed` только при отдельном касании → `expense_shortcut_pinned` с теми же полями только по системному подтверждению. Жестом выбираются лишь категории | [Меню](../app/src/main/java/com/breckneck/debtbook/finance/main/FinanceDial.kt), [подтверждение](../app/src/main/java/com/breckneck/debtbook/finance/main/ExpenseShortcut.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Молния | `finances` / `open_quick_menu` / — | `action_shown` → `action_pressed`. Первое появление при наличии частых категорий или доступном предложении добавить ярлык → касание или удержание | [FinanceDial](../app/src/main/java/com/breckneck/debtbook/finance/main/FinanceDial.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Закрытие меню крестиком | `finances` / `close_quick_menu` / — | `action_shown` → `action_pressed`. За открытие меню → крестик. Фон и «Назад» исключены | [FinanceDial](../app/src/main/java/com/breckneck/debtbook/finance/main/FinanceDial.kt) |
| [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) | Выбор категории | `finances` / `select_quick_category` / — | `action_shown` → `action_pressed`. Один показ на меню при видимости хотя бы одной категории → выбор касанием или завершённым жестом | [FinanceDial](../app/src/main/java/com/breckneck/debtbook/finance/main/FinanceDial.kt) |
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

### Сохранить и добавить ещё

Один показ на открытие формы создания расхода или дохода, включая повтор операции. Кнопка должна быть видна и доступна на активной форме. Переход к следующему черновику, смена направления и возврат из выбора валюты не дают новый показ. При редактировании и в первом сценарии онбординга кнопки нет.

Для всех трёх шагов фильтруй `screen=finance_form` и `action=save_and_add_another`. При ошибке валидации или записи остаётся только нажатие. Повторная попытка после ошибки даёт ещё одно нажатие. Заблокированное нажатие во время записи не учитывается. Для общего числа созданных операций используй прежние `type` и `source` без фильтра по действию. В старых версиях способ сохранения неизвестен.

### Обзор

[PR #117](https://github.com/PavkaBrika/Aftersum-Android/pull/117). События отправляет [OverviewAnalytics](../app/src/main/java/com/breckneck/debtbook/overview/OverviewAnalytics.kt). Для каждого экрана ниже один `screen_shown`, для каждого условного действия один `action_shown` за открытие при первой видимости и `action_pressed` на принятое действие. В списках одинаковое действие учитывается один раз вне зависимости от числа строк. Закрытие выбором учитывается только как выбор. Сохранения, возвраты и взносы остаются в действующих событиях. [События рекламы](appmetrica-ads.md) различают новый экран по `screen=overview`.

| screen | action | placement и источник |
| --- | --- | --- |
| overview | open_overview | bottom_bar, только переход на вкладку. Повторное нажатие на уже открытую вкладку ничего не меняет и не учитывается. [Хост](../app/src/main/java/com/breckneck/debtbook/core/navigation/DebtBookHost.kt) |
| overview | open_finances, open_debts, open_goals | header, urgent_header (долги и цели), empty_header. [Карточки](../app/src/main/java/com/breckneck/debtbook/overview/OverviewScreen.kt) |
| overview | open_limits, view_limit | header открывает список лимитов, limit_card открывает выбранную категорию. [Лимиты](../app/src/main/java/com/breckneck/debtbook/overview/OverviewScreen.kt) |
| overview | compare_expenses | finance_card. [Сравнить расходы](../app/src/main/java/com/breckneck/debtbook/overview/Summaries.kt) |
| overview | add_expense, add_debt, add_goal | empty_state. Там же |
| overview | open_loan, open_goal | urgent_debts, urgent_goals, goal_card. [Сроки](../app/src/main/java/com/breckneck/debtbook/overview/Deadlines.kt) |
| overview | expand, collapse | urgent_debts, urgent_goals. Там же |
| overview | retry | Ошибка чтения книги |
| overview | finance_currencies, debt_currencies, choose_period, read_chart | [Сводки](../app/src/main/java/com/breckneck/debtbook/overview/Summaries.kt). Действие finance_currencies доступно только при двух и более валютах с ненулевыми расходами или доходами за выбранные даты. Одно чтение на принятый жест или шаг доступности. При смене периода или валюты предыдущий график недоступен для нажатий и не даёт повторного показа |
| overview_finances | select_currency | [Листы](../app/src/main/java/com/breckneck/debtbook/overview/OverviewSheets.kt) |
| overview_debts | receivable, payable | Там же. Нажатие суммы открывает вкладку «Долги» с фильтром направления и валюты. Заголовок раздела на «Обзоре» открывает её без фильтра. |
| overview_period | month, week, thirty_days, custom, start_date, end_date, apply | Выбор диапазона. start_date и end_date доступны после выбора custom, month скрыт первого числа. |
| overview_start, overview_end | apply, cancel | Подтверждение или отмена в календаре |
| Все три листа | close | cross (крестик, только нажатие), dismiss (системная отмена или жест, только нажатие) |

### Поиск операций

[Показы](../app/src/main/java/com/breckneck/debtbook/finance/FinanceTracking.kt) учитываются один раз за открытие. У [крестика](../app/src/main/java/com/breckneck/debtbook/finance/main/EntrySearchScreen.kt) два действия в зависимости от текста в поле. Для слов и строк считаем `action_shown` один раз на вид действия и `action_pressed` на каждое принятое нажатие. Очистка, смена запроса, поворот и возврат из карточки сохраняют уже учтённые показы.

Общий [компонент поиска](../app/src/main/java/com/breckneck/debtbook/core/ui/components/BubbleSearchField.kt) отвечает за анимацию и ввод. События `finance_search` отправляет экран операций. Поиск людей и валют не создаёт показов и нажатий в этой воронке.

В событиях поиска есть только `screen` и, для действий, `action`. Слова, текст, сумма, валюта, дата, категория и идентификаторы записей не передаются. [Проверка состава параметров и повторов](../app/src/androidTest/java/com/breckneck/debtbook/finance/FinanceFlowTest.kt).

### Быстрый ввод финансов

Отмена системного диалога не скрывает предложение в молнии и не создаёт событие закрепления. После первого подтверждения пункт остаётся только в «⋯». Обнаружение ранее установленного ярлыка при обновлении приложения не учитывается как новое закрепление.

После разблокировки вход с ярлыка передаёт `expense_shortcut_opened` с `screen=finances` и `mode=new` при открытии формы либо `mode=continue` при возврате к незавершённому вводу. Первая операция из новой формы получает `origin=expense_shortcut` в обычном `entry_saved`. Продолжение текущей формы не меняет её источник. [Вход](../app/src/main/java/com/breckneck/debtbook/core/navigation/ExpenseShortcutRoute.kt) · [Сохранение](../app/src/main/java/com/breckneck/debtbook/finance/create/CreateFinanceViewModel.kt).

В [#195](https://github.com/PavkaBrika/Aftersum-Android/pull/195) [показы](../app/src/main/java/com/breckneck/debtbook/finance/FinanceTracking.kt) зависят от активности маршрута, фокуса окна и видимой части элемента. Для меню одно открытие заканчивается при закрытии или выборе категории. Повторное раскрытие подробностей внутри одного листа не повторяет показы.

Если из истории записали операцию в другую категорию, подтверждение при возврате не отправляет повторный `entry_saved`. Событие по-прежнему относится к успешной записи в форме. Сумма, категория и комментарий в него не передаются.

Для воронки быстрого ввода отфильтруй `entry_saved` по `screen=finance_quick_entry` и `action=save`. Параметры `type` и `source` сохранены. У обычной формы и старых версий новых параметров нет. Не считай их отсутствие отменой. [Проверка кнопок](../app/src/androidTest/java/com/breckneck/debtbook/finance/FinanceFlowTest.kt) и [проверка сохранения](../app/src/test/java/com/breckneck/debtbook/finance/create/CreateFinanceViewModelTest.kt).

## Действующие события

Эти имена уже есть в коде. Не переименовывай их ради нового стандарта. Например, на кнопке оплаты оставь только `purchase_clicked`, а при выборе первого действия — только `onboarding_action_selected`. Если существующему событию не хватает контекста, расширяй его совместимо с текущим контрактом.

| События | Что уже учтено | Источник и условия |
| --- | --- | --- |
| `onboarding_shown` | Первый интерактивный показ приветствия за открытие, без параметров. Доступность панели выбора этим событием не измеряется. | [OnboardingScreen](../app/src/main/java/com/breckneck/debtbook/core/onboarding/OnboardingScreen.kt) |
| `onboarding_action_selected` | Выбор на панели первого действия, включая пропуск. `action` принимает `expense`, `income`, `debt`, `goal`, `skip`. | [OnboardingRoutes](../app/src/main/java/com/breckneck/debtbook/core/navigation/OnboardingRoutes.kt) |
| `entry_saved` | Успешное создание в форме. `type` принимает `expense`, `income`, `debt`, `goal`. `source` различает `onboarding` и `main`, точный экран по нему не определить. С PR #194 «Сохранить и добавить ещё» передаёт `screen=finance_form` и `action=save_and_add_another`. С PR #195 быстрый ввод передаёт `screen=finance_quick_entry` и `action=save`. | [EntryAnalytics](../app/src/main/java/com/breckneck/debtbook/app/EntryAnalytics.kt) |
| `first_debt_saved`, `debt_action_on_later_day` | Первый долг и повторное действие в другой день. Это этапы использования, их не прибавляют к числу сохранённых записей. | [Воронка долгов](appmetrica-debt-usage.md) |
| `goal_movement_saved`, `debt_repayment_saved` | Пополнение или снятие, новое погашение. При достижении цели один взнос даёт одно событие `goal_movement_saved` с `kind=deposit`. Сворачивание обложки и возврат в список событие не повторяют. | [Сохранённые операции](appmetrica-debt-usage.md#сохранённые-операции) |
| `paywall_shown`, `paywall_dismissed`, `purchase_screen_shown`, `purchase_clicked`, `checkout_opened`, `checkout_error`, `purchase_transferred` | Предложение, оплата, переход к ней и перенос. Через 10 минут при повторном входе из настроек снова возможен `paywall_shown`. Само истечение срока не отправляет событие. Переход с пейвола с причиной `status_check` происходит автоматически при подтверждении покупки. Ручная проверка доступна на экране покупки. Выручку подтверждает сервер. | [Покупки](appmetrica-purchases.md) |
| `reminder_*`, включая `reminder_configure` | Предложение, настройка, доставка и действия с напоминанием, включая переходы в сводку и запись расхода (`entry`, `expense_available`). При восстановлении копии и его отмене сброс расписаний пополнений не считается ручным отключением и не вызывает `reminder_disable`. | [Напоминания](appmetrica-reminders.md) |
| `ad_*`, включая `ad_impression` | Рекламные загрузки, показы, пропуски и замены. Для `ad_format=banner` поле `placement` разделяет ленту (`inline`) и нижнее место (`bottom`). На одном экране допустимы два отдельных подтверждения SDK. Появление карточки и её индикатора, прокрутка к уже учтённому объявлению и смена вкладки сами по себе не создают нового показа. У кнопки добавления сохраняются прежние подпись и действие. Аналитика финансов имеет отдельное значение `screen=finance_analytics`, карточки человека и цели используют `debt_person` и `goal_details`. Факт показа сообщает только SDK | [Реклама](appmetrica-ads.md) |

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
