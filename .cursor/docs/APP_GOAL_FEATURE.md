# Goal Feature (app module)

## Назначение

Функция целей накопления. Пользователь создаёт цель с целевой суммой, может вносить депозиты, отслеживать прогресс. Поддерживает дедлайны и фото цели.

---

## Структура файлов

```
app/src/main/java/com/breckneck/debtbook/goal/
├── main/
│   ├── screen/
│   │   ├── GoalsScreen.kt             # Compose корневой экран списка целей
│   │   ├── GoalItem.kt                # Compose элемент цели
│   │   └── AddGoalSumBottomSheet.kt   # Compose bottom sheet быстрого добавления суммы
│   ├── GoalsAction.kt                 # sealed interface Orbit-интентов
│   ├── GoalsState.kt                  # State + GoalsSideEffect (Orbit MVI)
│   ├── GoalsFragment.kt               # Фрагмент-хост списка целей
│   └── GoalsViewModel.kt              # VM списка (Orbit MVI)
├── create/
│   ├── mapper/
│   │   └── CreateGoalMapper.kt        # Маппинг Goal <-> CreateGoalUi
│   ├── model/
│   │   ├── CreateGoalUi.kt            # UI/form-модель создания и редактирования
│   │   └── CreateGoalsError.kt        # enum ошибок валидации (Name/Sum/SavedSum)
│   ├── screen/
│   │   └── CreateGoalsScreen.kt       # Compose экран создания/редактирования
│   ├── CreateGoalsFormValidation.kt   # Чистая валидация полей формы (name / sum / savedSum)
│   ├── CreateGoalsFragment.kt         # Fragment-хост (ComposeView + sideEffectFlow)
│   ├── CreateGoalsViewModel.kt        # VM создания (Orbit MVI)
│   ├── CreateGoalsState.kt            # State (Orbit MVI)
│   ├── CreateGoalsAction.kt           # sealed interface действий
│   └── CreateGoalsSideEffect.kt       # sealed interface side-эффектов
└── details/
    ├── GoalDepositAdapter.kt          # Адаптер списка транзакций/депозитов
    ├── GoalDetailsFragment.kt         # Детали цели + депозиты
    └── GoalDetailsViewModel.kt        # VM деталей
```

### Layouts
- `fragment_goal.xml` — список целей (XML, не мигрирован)
- `fragment_goal_details.xml` — детали цели с историей (XML, не мигрирован)
- `item_goal.xml` / `item_goal_shimmer.xml` — элемент цели
- `item_goal_transaction.xml` / `item_goal_transaction_shimmer.xml` — элемент депозита
- `dialog_add_goal_sum.xml` — диалог добавления суммы

---

## GoalsViewModel

VM списка целей. Реализует `ContainerHost<GoalsState, GoalsSideEffect>` (Orbit MVI).

### Зависимости
- `GetAllGoals` — загрузка целей
- `UpdateGoal` — обновление (при добавлении суммы)
- `DeleteGoal` — удаление цели
- `SetGoalDeposit` — создание депозита
- `DeleteGoalDepositsByGoalId` — удаление депозитов при удалении цели

### State (`GoalsState`)
| Поле | Тип | Описание |
|------|-----|---------|
| `goalList` | `List<Goal>` | Список целей |
| `listState` | `ListState` | LOADING / EMPTY / SUCCESS |

### Side effects (`GoalsSideEffect`)
| Эффект | Когда |
|--------|-------|
| `NavigateToAddGoal` | Навигация на создание новой цели |
| `NavigateToGoalDetails(goal)` | Навигация на детали цели |

### `GoalsAction` (sealed interface)
| Действие | Что делает |
|----------|-----------|
| `AddGoalClick` | Post side effect навигации на создание цели |
| `GoalClick(goal)` | Post side effect навигации на детали |
| `AddGoalDeposit(goal, sum)` | Создать депозит и обновить savedSum цели |
| `DeleteGoal(goal)` | Удалить цель + депозиты, перезагрузить список |
| `RefreshAfterNavigation(wasModified)` | Перезагрузить список если данные изменились |

### Ключевая логика
- При удалении цели — каскадное удаление депозитов
- Кнопка «Пополнить» внизу активной карточки открывает лист пополнения прямо из списка. Нажатие на сводку открывает детали цели.
- Форму редактирования активной цели открывает меню «⋯» в правом верхнем углу деталей.

---

## CreateGoalsViewModel

### Зависимости
- `SetGoal` — создание цели
- `UpdateGoal` — обновление при редактировании
- `GetDefaultCurrency` — валюта по умолчанию
- `CreateGoalsFormValidation` — правила валидации имени и сумм (unit-тестируемый object)

### State (`CreateGoalsState`)
| Поле | Тип | Описание |
|------|-----|---------|
| `goal` | `CreateGoalUi` | UI/form-данные цели: name, sum/savedSum как текст, currency, date, image |
| `nameError` | `NameError?` | Ошибка валидации имени |
| `sumError` | `SumError?` | Ошибка валидации суммы |
| `savedSumError` | `SavedSumError?` | Ошибка валидации savedSum |
| `currencyNames` | `List<String>` | Список валют для bottom sheet |
| `selectedCurrencyIndex` | `Int` | Индекс в списке валют |
| `isCurrencySheetVisible` | `Boolean` | Открыт ли bottom sheet выбора валюты |
| `isDatePickerVisible` | `Boolean` | Открыт ли date picker |
| `isEditMode` | `Boolean` | Режим редактирования |

### UI/form model (`CreateGoalUi`)
| Поле | Тип | Описание |
|------|-----|---------|
| `name` | `String` | Название цели в форме |
| `sum` | `String` | Целевая сумма как текст поля ввода |
| `savedSum` | `String` | Начальные накопления при создании цели |
| `currency` | `String` | Символ валюты для domain-модели |
| `currencyDisplayName` | `String` | Отображаемое название валюты |
| `goalDate` | `Date?` | Дата дедлайна |
| `imageUri` | `Uri?` | URI выбранного из галереи фото |
| `imagePath` | `String?` | Путь сохранённого фото |
| `hasImage` | `Boolean` | Derived property: есть ли `imageUri` или `imagePath` |

### Ошибки валидации (`model/CreateGoalsError.kt`)
| Тип | Значения |
|-----|----------|
| `NameError` | `EMPTY` |
| `SumError` | `INVALID`, `ZERO`, `NEGATIVE` |
| `SavedSumError` | `INVALID`, `GREATER_THAN_SUM` |

### Side effects (`CreateGoalsSideEffect`)
| Эффект | Когда |
|--------|-------|
| `NavigateBack` | После сохранения или нажатия «Назад» |
| `LaunchImagePicker` | Открыть галерею для выбора фото |
| `ShowDatePicker` | Открыть диалог выбора даты |

### `CreateGoalsAction` (sealed interface)
| Действие | Что делает |
|----------|-----------|
| `NameChanged(value)` | Обновить название |
| `SumChanged(value)` | Обновить целевую сумму |
| `SavedSumChanged(value)` | Изменить начальную сумму в черновике новой цели |
| `CurrencyClick` | Показать bottom sheet валют |
| `CurrencySelected(index)` | Выбрать валюту по индексу |
| `DismissCurrencySheet` | Закрыть bottom sheet валют |
| `DateClick` | Показать выбор даты |
| `DateSelected(date)` | Установить дату дедлайна |
| `ImagePicked(uri)` | Установить URI выбранного фото |
| `DeleteImage` | Удалить фото |
| `PhotoCardClick` | Запустить выбор фото из галереи |
| `SaveClick` | Валидировать и сохранить цель |
| `BackClick` | Навигация назад |

После выбора фото или отмены в системном окне Android текущая форма цели открывается без повторного PIN, пока действует окно выбора. При отмене фото и введённые данные остаются в форме.

### Ключевая логика
- При создании можно задать начальные накопления вместе с названием, целевой суммой, валютой, сроком и фото.
- Для изменения накоплений существующей цели используйте «Пополнить» и «Снять». При изменении полей цели Room сохраняет накопления и начальную поправку из текущей записи в той же транзакции.
- Аргументы (`isEditGoal`, `goal`) читаются через `SavedStateHandle`
- `Goal` маппится в `CreateGoalUi` при открытии edit mode, а `CreateGoalUi` маппится обратно в `Goal` после валидации на Save
- Фото сохраняется во внутреннее хранилище через `@ApplicationContext` (не Glide — Coil)
- `isDatePickerVisible` управляется через State (state-driven, не side-effect)

---

## GoalDetailsViewModel

### Зависимости
- `SetGoalDeposit` — добавление депозита
- `GetGoalDepositsByGoalId` — история депозитов
- `DeleteGoalDepositsByGoalId` — очистка депозитов
- `DeleteGoal` — удаление цели

### Ключевая логика
- Отображение прогресса: `savedSum / sum * 100%`
- История показывает точные суммы и сохранённые даты пополнений, снятий и записей начальных накоплений. Для старых целей ненулевая начальная поправка выводится последней отдельной строкой без даты. В старой базе дата корректировки отсутствует.
- «Пополнить» находится внутри карточки прогресса активной цели, «Снять» располагается под ней.
- Удаление цели

---

## Adapters

### GoalDepositAdapter
- RecyclerView для транзакций цели
- Отображает: сумму, дату
- Shimmer layout

---

## Доменные модели

Определены в `DOMAIN_MODULE.md` → раздел «Модели»: `Goal`, `GoalDeposit`.

---

## Особенности

- Фото цели загружается через **Glide** по `photoPath`
- `photoPath` задаётся через `FileProvider` (определён в `provider_paths.xml`)
- При удалении цели каскадно удаляются все депозиты через `DeleteGoalDepositsByGoalId`

## R1a — денежный ввод и сохранение

`CreateGoalsState` добавляет `isSaving`/`saveFailed`; сохранение блокирует дубли, показывает ошибку/повтор и навигирует после DB write. `CreateGoalsFormValidation`, mapper и ввод депозитов используют `DecimalInput`, редактируемые суммы не содержат группировки. Баланс цели и запись депозита пока остаются раздельными операциями (R1b).

### R1b

R1b: точные суммы BigDecimal; пополнение атомарно записывает GoalDeposit и пересчитывает savedSum в DAO. Отдельная запись агрегата с UI удалена. GoalDetails блокирует повторный запрос и показывает ошибку; Goals popup закрывается только после успешного сохранения.

R1b, схема 16: goalDay — календарный срок; presentationGoalDate служит отображению/редактированию. Material DatePicker принимает и возвращает UTC-день через LedgerDate; срок не сдвигается при смене зоны. Новая цель считается просроченной после окончания выбранного дня.
