# Core, DI & Auth (app module)

## Назначение

Корневые компоненты приложения: Application class, MainActivity, DI-конфигурация (Hilt), Compose-тема, кастомные View, навигация, авторизация (PIN + биометрия).

---

## Структура файлов

```
app/src/main/java/com/breckneck/debtbook/
├── app/
│   └── App.kt                        # Application subclass
├── auth/
│   ├── screen/
│   │   └── AuthorizationScreen.kt    # Compose UI: PIN/biometric
│   ├── util/
│   │   ├── BiometricPromptManager.kt # AndroidX BiometricPrompt wrapper
│   │   └── CryptoManager.kt          # AES + Keystore шифрование PIN
│   ├── AuthSession.kt                # Только в памяти: доступ после проверки PIN/биометрии; policy action extras
│   ├── ActivityAuthGate.kt            # Блокировка Main при запуске/возврате с сохранением back stack
│   ├── AuthorizationActivity.kt      # Запуск приложения и проверка входа
│   ├── PinManagementFragment.kt      # Установка, смена и отключение PIN внутри Main
│   └── AuthorizationViewModel.kt     # VM авторизации
├── common/
│   ├── Compose.kt                    # @PreviewDark — аннотация для dark-mode превью
│   ├── Coroutines.kt                 # repeatOnStart / repeatOnCreate — extensions для Fragment
│   └── Kotlin.kt                     # String.empty, Date.toDMYFormat, Double.format
├── core/
│   ├── adapter/
│   │   └── SettingsAdapter.kt        # RadioButton-адаптер для диалогов выбора настроек
│   ├── customview/
│   │   └── CustomSwitchView.kt       # Кастомный переключатель (расходы/доходы)
│   ├── ui/
│   │   ├── components/               # Переиспользуемые Compose-компоненты
│   │   └── theme/                    # Compose Material3 тема
│   │       ├── Color.kt
│   │       ├── Shape.kt
│   │       ├── Type.kt
│   │       ├── Theme.kt              # DebtBookTheme + LocalDebtBookDarkTheme
│   │       ├── Spacing.kt            # Система отступов (space4…space48)
│   │       └── Elevation.kt          # Токены elevation (card, borderHairline) + LocalElevation
│   ├── MainActivity.kt               # Основная Activity с NavHostFragment
│   └── MainViewModel.kt              # Общий VM для MainActivity
└── di/
    ├── DataModule.kt                  # Hilt: Storage + Repository bindings
    └── DomainModule.kt                # Hilt: Use Cases
```

---

## App.kt

`Application` subclass. Инициализация при старте:

1. **Yandex Mobile Ads SDK**: `MobileAds.initialize()`
2. **Hilt DI**: аннотирован `@HiltAndroidApp` — Hilt автоматически инициализирует граф зависимостей.

---

## MainActivity

При запуске с иконки Android открывает `AuthorizationActivity`. На Android 6–11 тема стартового окна рисует значок приложения, с Android 12 его показывает системная заставка. Если доступ уже разрешён, `AuthorizationActivity` передаёт управление в `MainActivity` до своего первого кадра. При заблокированной сессии пользователь сначала видит ввод PIN. Основной экран сразу использует системные отступы, высота рекламного баннера учитывается по мере его измерения.

Основная Activity приложения (не launcher — launcher это `AuthorizationActivity`). `exported=false`; `ActivityAuthGate` скрывает содержимое до проверки PIN, сохраняет текущую навигацию и повторно блокирует доступ после ухода в фон с учётом `GetPinLockDelay`: сразу (по умолчанию), 30 секунд, 1 минута или 5 минут. `AuthSession` хранит начало фона только в памяти и использует монотонное время `SystemClock.elapsedRealtime()`; launcher проверяет тот же интервал. Смена конфигурации не сбрасывает сессию; новый процесс всегда заблокирован независимо от настройки. В `MainActivity` флаг `FLAG_SECURE` действует во время ввода PIN для установки, смены или отключения. Обычные экраны доступны для съёмки при любом состоянии PIN.

### Характеристики
- Хостит Compose-навигацию с корнем «Финансы». Порядок панели — «Финансы», «Долги», «Цели», «Настройки». Подсветка следует за текущим маршрутом, состояние вкладок сохраняется при переключении. Системное «Назад» с другой основной вкладки возвращает на «Финансы».
- При новом запуске с иконки открывается вкладка по сохранённому ключу `last_tab`. Посещение «Настроек» сохраняет предыдущий выбор. При чистой установке или неизвестном ключе открываются «Финансы». При обновлении со старой версии без ключа открываются «Долги», если в локальной книге есть карточки людей. Вкладка выбирается до показа первого экрана. Открытая задача текущей версии восстанавливает свой стек.
- Напоминание после проверки PIN открывает карточку человека через список «Долги». Возврат из карточки ведёт к списку, затем на «Финансы».
- Хост запускает анимацию после первого замера и компоновки входящего Compose-экрана. Карточка человека также ждёт готовности истории, состояния загрузки или ошибки. Хост использует прогресс предиктивного жеста и учитывает системную длительность анимаций.
- `hardwareAccelerated="true"`, `windowSoftInputMode="adjustPan"`
- Использует `MainActivityViewModel` для общего состояния

### Основные обязанности
- Управление видимостью bottom navigation bar
- Координация обновлений данных между фрагментами
- Показ диалогов оценки приложения (`dialog_rate_app.xml`, `dialog_low_app_rate.xml`)
- `InterstitialPolicy`: показ только при явном переходе между основными вкладками, минимум 60 секунд после запуска/попытки, максимум 2 попытки за процесс; события ввода/истории/сохранения не показывают interstitial.
- Передача callback'ов от фрагментов

---

## MainViewModel

Общий ViewModel, живущий на уровне Activity.

### Зависимости
- `GetDebtQuantity` — кол-во долгов (для логики показа диалога оценки)
- `Get/SetDebtQuantityForAppRateDialogShow` — порог показа
- `GetClicksUseCase` / `SaveClicksUseCase` — счётчик кликов по рекламе
- `GetAppTheme` — тема приложения
- `Get/SetPINCodeEnabled` — управление PIN
- `GetPinLockDelay` — интервал повторной блокировки Main после ухода в фон
- `SetIsFingerprintAuthEnabled` — управление биометрией

### State
| Поле | Тип | Описание |
|------|-----|---------|
| `debtQuantity` | `LiveData<Int>` | Общее кол-во долгов |
| `debtQuantityForAppRateDialogShow` | `LiveData<Int>` | Порог для диалога оценки |
| `adClicksCounter` | `LiveData<Int>` | Счётчик кликов для рекламы |
| `appTheme` | `LiveData<String>` | Текущая тема |
| `isBottomNavViewVisible` | `LiveData<Boolean>` | Видимость bottom nav |
| `isPINCodeEnabled` | `LiveData<Boolean>` | PIN активен |
| `isNeedDebtDataUpdate` | `LiveData<Boolean>` | Флаг обновления данных |
| `isNeedUpdateDebtSums` | `LiveData<Boolean>` | Флаг обновления сумм |
| `isAppRateDialogShow` | `LiveData<Boolean>` | Показ диалога оценки |
| `appRate` / `appReviewText` | `LiveData` | Данные оценки |

### Ключевая логика
- **Реклама**: legacy-счётчик сохраняется для совместимости. Показы ограничивает `InterstitialPolicy` в `MainActivity`. В сборках с оплатой `RemoveAdsPurchase` учитывает подтверждённое право Robokassa для обоих рекламных форматов. При получении права `MainActivity` удаляет баннер и отменяет загрузку межстраничной рекламы. После полного возврата оба формата снова загружаются.
- **Оценка**: при достижении порога кол-ва долгов показ диалога оценки, при отказе — увеличение порога на `DEBT_QUANTITY_FOR_NEXT_SHOW_APP_RATE_DIALOG = 10`
- При `onCleared()` сохраняет счётчик кликов

---

## DI — Hilt Modules

DI мигрирован с **Koin 4.x** на **Hilt 2.55** (Фаза 2.1). Все ViewModels аннотированы `@HiltViewModel @Inject constructor`, Activities и Fragments — `@AndroidEntryPoint`.

### ViewModels (14 штук)
Провайдятся автоматически через `@HiltViewModel`. Полный список: `DebtViewModel`, `MainViewModel`, `DebtDetailsViewModel`, `SettingsViewModel`, `CreateDebtViewModel`, `SynchronizationViewModel`, `FinanceViewModel`, `CreateFinanceViewModel`, `CreateFinanceCategoryViewModel`, `FinanceDetailsViewModel`, `GoalsViewModel`, `CreateGoalsViewModel`, `GoalDetailsViewModel`, `AuthorizationViewModel`.

### DataModule (`di/DataModule.kt`)
`@Module @InstallIn(SingletonComponent::class)`. Binding Storage → Implementation, Repository → Implementation через `@Provides`:

| Binding | Scope | Реализация |
|---------|-------|-----------|
| `HumanStorage` | **`@Singleton`** | `DataBaseHumanStorageImpl` |
| `HumanRepository` | **`@Singleton`** | `HumanRepositoryImpl` |
| `DebtStorage` | **`@Singleton`** | `DataBaseDebtStorageImpl` |
| `DebtRepository` | **`@Singleton`** | `DebtRepositoryImpl` |
| `SettingsStorage` | **`@Singleton`** | `SharedPrefsSettingsStorageImpl` |
| `SettingsRepository` | **`@Singleton`** | `SettingsRepositoryImpl` |
| `FinanceStorage` / `FinanceRepository` | **`@Singleton`** | DB impl |
| `FinanceCategoryStorage` / `FinanceCategoryRepository` | **`@Singleton`** | DB impl |
| `AdStorage` / `AdRepository` | **`@Singleton`** | SharedPrefs impl |
| `GoalStorage` / `GoalRepository` | **`@Singleton`** | DB impl |
| `GoalDepositStorage` / `GoalDepositRepository` | **`@Singleton`** | DB impl |

**Важно**: все Storage и Repository — **`@Singleton`**, т.к. каждый `DataBase*StorageImpl` создаёт `RoomDatabase` внутри.

### DomainModule (`di/DomainModule.kt`)
`@Module @InstallIn(SingletonComponent::class)`. Регистрирует use cases через `@Provides`:
- Human (9 use cases): transient
- Debt (12 use cases): transient
- Settings (22 use cases): все **`@Singleton`** — Get/Set пары для каждой настройки
- Finance (7 use cases): **`@Singleton`**
- FinanceCategory (6 use cases): **`@Singleton`**
- Ad (2 use cases): transient
- Goal (5 use cases): transient
- GoalDeposit (5 use cases): transient

**Важно**: Settings и Finance use cases — **`@Singleton`**, остальные — transient.

---

## Compose Theme (`core/ui/theme/`)

Используется в `AuthorizationScreen` и всех Compose-экранах. `DebtBookTheme` — `@Composable` функция: `Color.kt` (цвета), `Shape.kt` (формы), `Type.kt` (типографика), `Theme.kt` (объединение + dark/light + провайдинг `LocalSpacing`, `LocalElevation`, `LocalDebtBookDarkTheme`).

**`LocalDebtBookDarkTheme`**: тот же флаг, что и аргумент `darkTheme` у `DebtBookTheme`. Для карточек/поверхностей использовать его вместо `isSystemInDarkTheme()`, чтобы при смене темы из настроек (будущее) не было рассинхрона с `MaterialTheme.colorScheme`.

### Spacing (`Spacing.kt`)

Система отступов, доступная через `MaterialTheme.spacing` из любого `@Composable`. Провайдится в `DebtBookTheme` вместе с `LocalElevation` и `LocalDebtBookDarkTheme` через `CompositionLocalProvider`.

| Токен | Значение |
|-------|---------|
| `space4` | 4.dp |
| `space8` | 8.dp |
| `space12` | 12.dp |
| `space16` | 16.dp |
| `space24` | 24.dp |
| `space32` | 32.dp |
| `space48` | 48.dp |

Использование: `MaterialTheme.spacing.space16`

### Elevation (`Elevation.kt`)

Токены высоты тени и тонких обводок: `card` (4.dp), `borderHairline` (1.dp). Доступ: `MaterialTheme.elevation` (после `DebtBookTheme`).

---

## Shared Compose Components (`core/ui/components/`)

Переиспользуемые Compose-компоненты для экранов фазы 2.2:

| Файл | Описание | Используется в |
|------|----------|----------------|
| `DebtBookTopBar.kt` | `TopAppBar` с опциональной back-кнопкой, заголовком и слотом для action-иконок | Все экраны |
| `BubbleBottomSheet.kt` | Панель с прокручиваемым содержимым и общим заголовком `BubbleSheetHeader` | Финансы (период, набор значков категории, действия с операцией), долги и настройки |
| `ConfirmationBottomSheet.kt` | `ModalBottomSheet` с заголовком, сообщением и кнопками Да/Нет | DebtDetails, CreateFinance, Synchronization |
| `ExtraFunctionsBottomSheet.kt` | `ModalBottomSheet` с кнопками Удалить / Изменить / Отмена | DebtDetails, FinanceDetails, GoalDetails |
| `SortFilterBottomSheet.kt` | `ModalBottomSheet` с двумя секциями RadioGroup (сортировка + фильтр) и чекбоксом "Запомнить выбор" | MainFragment, DebtDetails |
| `EmptyListPlaceholder.kt` | Empty state (иконка + текст); `ShimmerListPlaceholder` (скелетон-анимация при загрузке) | Все экраны со списками |
| `AdBannerComposable.kt` | `AndroidView`-обёртка для Yandex `BannerAdView` | Экраны с баннерной рекламой |

---

## Common utilities (`common/`)

Пакет кросс-фичевых утилит:

| Файл | Содержимое |
|------|-----------|
| `Compose.kt` | `@PreviewDark` — составная аннотация `@Preview(uiMode = UI_MODE_NIGHT_YES)` |
| `Coroutines.kt` | `Fragment.repeatOnStart { }` / `Fragment.repeatOnCreate { }` — collectAsState в нужном lifecycle-состоянии |
| `Kotlin.kt` | `String.empty`, `Date.toDMYFormat(pattern)`, `Double.format(pattern)` |

---

## SettingsAdapter (`core/adapter/`)

RecyclerView адаптер для отображения вариантов настроек в диалоге:
- Radio-style выбор (одно значение из списка)
- Используется в: настройках (валюты, тема), создании долга (валюта), финансах (валюта, интервал)

---

## CustomSwitchView

Кастомный `View` — анимированный переключатель EXPENSE/INCOME в финансовом экране. Атрибуты: `custom_view_attrs.xml`. Используется в `fragment_finance.xml`.

---

## Auth — Авторизация (PIN + Биометрия)

### Поток запуска
```
App Launch → AuthorizationActivity (launcher)
  ├── [PIN disabled] → MainActivity (instant redirect)
  └── [PIN enabled]
        ├── [Biometric enabled] → BiometricPrompt
        │     ├── [success] → MainActivity
        │     └── [fail/cancel] → PIN input
        └── [PIN input]
              ├── [correct] → MainActivity
              └── [wrong] → error + retry
```

### AuthorizationActivity
Launcher activity, хостит Jetpack Compose. Внешние `PINCodeState` всегда преобразуются в CHECK; ENABLE допускается только при выключенном PIN и внутреннем caller, CHANGE/DISABLE — при включённом PIN и внутреннем caller. При возврате из фона `ActivityAuthGate` открывает экран проверки через Activity Result API. Успех PIN или биометрии открывает `AuthSession` и возвращает результат в существующее окно. Gate проверяет сессию при получении результата.

### AuthorizationScreen
`AuthorizationScreen` подключает биометрию и восстановление. `PinEntryScreen` обрабатывает ввод для проверки, установки, смены и отключения PIN. `PinEntryLayout` задаёт общую вёрстку для ввода и восстановления PIN. Заголовок и индикатор находятся около верхней трети окна, цифровые клавиши — у нижнего края безопасной области. «Выйти» на экране входа и «Отмена» в форме восстановления расположены вверху. На низком экране форма прокручивается.

### AuthorizationViewModel
Класс находится в `auth/` (не `auth/viewmodel/`). **Зависимости**: `GetPINCodeEnabled`, `SetPINCodeEnabled`, `GetPINCode`, `SetPINCode`, `GetIsFingerprintAuthEnabled`, `SetIsFingerprintAuthEnabled`. Отключение PIN также отключает биометрию; чтение повреждённого PIN не выключает защиту.

| State | Тип | Описание |
|-------|-----|---------|
| `enteredPINCode` | `StateFlow<String>` | Текущий вводимый PIN |
| `currentPINCode` | `State<String>` | Сохранённый PIN (дешифрованный) |
| `pinCodeAction` | `State<PINCodeAction>` | ENABLE / DISABLE / CHANGE / CHECK |
| `pinCodeEnterState` | `StateFlow<PINCodeEnterState>` | FIRST / CONFIRMATION / INCORRECT |
| `isFingerprintAuthEnabled` | `State<Boolean>` | Биометрия включена? |

**Логика**: CHECK — сравнение ввода с сохранённым PIN. ENABLE — двойной ввод (FIRST → CONFIRMATION). DISABLE — ввод текущего PIN. CHANGE — проверка + новый ввод.

### CryptoManager
AES шифрование через Android Keystore (minSdk 23). Alias: `"PIN"`, файл: `crypto.txt`. Каждая запись использует новый cipher/IV и `AtomicFile`; чтение проверяет длины и весь файл, ошибка оставляет защиту включённой. Поддерживается ранее сохранённый legacy PIN при отсутствии encrypted-файла. Чтение и атомарная запись PIN находятся в `auth/PinCodeStore.kt`. «Забыли PIN?» запускает внутреннюю `PinRecoveryActivity` с системным подтверждением владельца и двойным вводом нового PIN. Подтверждение открывается кнопкой «Продолжить» в нижнем листе Bubble с крестиком закрытия. Индикатор общей формы ввода увеличивает заполненную точку с 12 до 16 dp и сохраняет расстояние между центрами.

### Восстановление PIN
- `auth/PinRecoveryActivity.kt`: не экспортируется; API30+ использует BiometricPrompt (BIOMETRIC_STRONG | DEVICE_CREDENTIAL), API23–29 — системное подтверждение пароля/рисунка/PIN телефона через KeyguardManager.
- `auth/PinRecoveryViewModel.kt`: VERIFY_OWNER → VERIFYING → NEW_PIN → CONFIRM_PIN → FINISHED. Подтверждение хранится только в памяти ViewModel, теряется при уходе из формы в фон и после завершения процесса; поворот сохраняет текущий шаг. Отмена, несовпадение и ошибка записи не дают доступ.
- `auth/PinCodeStore.kt`: изменяет только зашифрованный PIN; таблицы долгов/финансов/целей не затрагивает. AuthSession открывается лишь после успешной записи нового PIN.

### BiometricPromptManager
Обёртка над `androidx.biometric.BiometricPrompt`. Буферизованный канал не теряет ранние callback; повторный открытый prompt не создаётся. Только CHECK с ранее включённой биометрией принимает success, навигация выполняется однократно в эффекте.

### Связь с Settings
Экран защиты открывает `PinManagementFragment` в навигации Main. При завершении операции Main перечитывает состояние защиты. Возврат из формы происходит в текущей сессии. Уход приложения в фон запускает блокировку через `ActivityAuthGate`. `SettingsViewModel.setIsFingerprintAuthEnabled()` сохраняет биометрию, а `SettingsViewModel.setPinLockDelay()` сохраняет задержку для Main и launcher через `Get/SetPinLockDelay`.

---

## Навигация (nav_graph.xml)

Единый граф навигации. Start destination: `mainFragment`.

### Destinations (12 фрагментов)
| ID | Fragment | Описание |
|----|---------|---------|
| `mainFragment` | `DebtFragment` | Список людей/долгов |
| `newDebtFragment` | `CreateDebtFragment` | Создание долга |
| `debtDetailsFragment` | `DebtDetailsFragment` | Детали долгов |
| `settingsFragment` | `SettingsFragment` | Настройки |
| `synchronizationFragment` | `SynchronizationFragment` | Синхронизация |
| `financeFragment` | `FinanceFragment` | Финансы |
| `createFinanceFragment` | `CreateFinanceFragment` | Создание записи |
| `createFinanceCategoryFragment` | `CreateFinanceCategoryFragment` | Создание категории |
| `financeDetailsFragment` | `FinanceDetailsFragment` | Детали категории |
| `goalsFragment` | `GoalsFragment` | Цели |
| `createGoalsFragment` | `CreateGoalsFragment` | Создание цели |
| `goalDetailsFragment` | `GoalDetailsFragment` | Детали цели |

### Анимации
- `slide_up.xml` / `slide_down.xml` — для create-экранов
- `slide_in.xml` / `slide_out.xml` — для detail-экранов
- `fade_in.xml` / `fade_out.xml` — для фоновых переходов

---

## Unit-тесты ViewModel

**Инструменты**: JUnit 4, Mockito 5, `core-testing:2.2.0` (InstantTaskExecutorRule), `kotlinx-coroutines-test:1.9.0`  
**Итог**: прогон — `:app:testDebugUnitTest` (JUnit 4, Mockito, `orbit-test`, `kotlinx-coroutines-test`)

| Файл | ViewModel / модуль | Покрытие |
|------|-----------|---------|
| `AuthSessionTest.kt` | `AuthSession`, action policy | новый процесс/фон, недоверенные actions, запрет перезаписи PIN через ENABLE |
| `DebtViewModelTest.kt` | `DebtViewModel` | getHumanOrder, saveHumanOrder, setIsSearching, sort dialog open/close |
| `SettingsViewModelTest.kt` | `SettingsViewModel` | init загрузка данных, set/get валют, тема, share text, fingerprint, getUserData, диалог настроек |
| `CreateGoalsFormValidationTest.kt` | `CreateGoalsFormValidation` | validateName / validateSum / validateSavedSum, граничные случаи |
| `CreateGoalsViewModelTest.kt` | `CreateGoalsViewModel` | SaveClick: ошибки формы, успешное сохранение → NavigateBack, ошибка SetGoal без навигации |

---

## Ресурсы

### Локализация
Поддержка: `ru`, `en-US`, `de`, `fr`, `ru-BY`, `ru-KG`, `ru-KZ`, `ru-MD`, `ru-UA`

### Permissions (AndroidManifest)
- `READ_CONTACTS` (API 23–36) — запрашивается перед выбором контакта, чтобы получить его фото. Выбор имени доступен без этого разрешения.
- `VIBRATE` — вибрация при ошибке ввода PIN

### Другие XML-ресурсы
- `activity_main.xml` размещает общую панель вкладок над баннером. `animator/tab_enter.xml` и `animator/tab_exit.xml` задают переход между разделами.
- `arrays.xml` — массивы валют и прочее
- `data_extraction_rules.xml` — правила бэкапа
- `provider_paths.xml` — пути для FileProvider (фото целей)

### Android auth regression tests

`AuthAccessTest`: non-exported Main, long-press logo, correct PIN, external ENABLE, missing/corrupt PIN, guarded Main and return from background. Instrumented execution results are recorded in the release plan; test presence alone is not acceptance.

### R1a: отступы и общие компоненты

`MainActivity` включает edge-to-edge и применяет systemBars/cutout/IME к rootLayout один раз; дочерние XML/Compose получают consumed insets. Manifest использует adjustResize, opt-out API35 удален, глобальное ограничение fontScale 1.2 снято. BottomNav не скрывается отложенным callback после уже выполненного возврата. `CustomSwitchView` не вызывает новый layout из onDraw. `DataModule` предоставляет singleton `DataTransaction → RoomDataTransaction`.

Проверка R1a (14.11.2026): MainActivity применяет system bar/IME insets к корню, затем после layout прокручивает XML-форму к активному EditText. Это сохраняет видимость ввода при крупном шрифте; кнопки сохранения debt/finance не скрываются при сворачивании AppBar. CI также запускает lintDebug. Матрица и ограничения: `docs/r1a-verification-2026-11-14.md`.

### R2.2 — уведомление и защищённый вход

`App.onCreate` запускает `debt/reminders/DebtReminders`: Room invalidation сверяет единственное неточное RTC-напоминание на долг. `DebtReminderReceiver` обрабатывает доставку, BOOT_COMPLETED, TIMEZONE_CHANGED, TIME_SET и MY_PACKAGE_REPLACED. `ReminderEntryActivity` (не exported) проходит `ActivityAuthGate` до перехода CLEAR_TOP в Main; это сохраняет PIN и при уже открытом экране авторизации. Main повторно проверяет AuthSession, загружает актуальную запись/человека и передаёт `openDebtId` в историю. Extras не считаются подтверждением входа.
