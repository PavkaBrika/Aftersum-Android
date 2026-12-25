# Сборка и подпись SimpleDebt

Пакет — `com.breckneck.debtbook`. Для Google Play и RuStore выпускаются отдельные пакеты. AppMetrica подключена с `4.6.5 (44)`, события использования долгов добавлены в `4.6.6 (45)`. [Воронка использования долгов](appmetrica-debt-usage.md). [Подготовка обновления с магазинной версии](r2.2-play-internal-2026-11-20.md).

## Локальная проверка и CI

Нужны JDK 17, Android SDK Platform 36 и Build Tools 36.0.0. Gradle 9.4.1 поставляется через wrapper; версии AGP/Kotlin/Hilt закреплены в корневом `build.gradle`. [AGP 9.1 требует JDK 17 и Build Tools 36.0.0](https://developer.android.com/build/releases/agp-9-1-0-release-notes).

Перед слиянием рабочего PR запусти из корня проекта полную проверку. Нужен также `python3.13`. Скрипт создаёт окружение в `build/pr-venv`, запускает тесты платежей и отчёта по аналитике, затем собирает debug, выполняет модульные тесты и lint. На macOS скрипт сам выбирает JDK 17.

```sh
./scripts/check-pr.sh
```

HTML-отчеты — `<module>/build/reports/tests/`, XML — `<module>/build/test-results/`. APK находится в `app/build/outputs/apk/debug/`. Debug использует стандартную отладочную подпись и предназначен для проверки на тестовых устройствах. Установка поверх магазинного приложения требует совпадения сертификата; не удалять пользовательскую установленную версию ради debug APK.

CI выполняет ту же сборку, unit tests и lint на JDK 17. На runner Ubuntu 24.04 проверяются установленные Android Platform 36 и Build Tools 36.0.0. Открытие и обновление PR не запускают Build and Unit Tests. Автоматическая проверка выполняется после push в `main`, `master`, `develop` и `develop_main`. Доступен ручной запуск в GitHub Actions. CI не подписывает и не публикует release. [Правила GitHub Actions](https://docs.github.com/en/actions/reference/workflows-and-actions/workflow-syntax).

## Dev меню в debug

Откройте **Настройки → Dev меню** на тестовой установке.

- **Тестовая реклама.** По умолчанию в debug выключена. Для APK с включёнными тестовыми блоками используйте `-PdemoAds=true`. Переключатель в Dev меню сохраняет выбор между запусками и имеет приоритет над параметром сборки. В debug используются только блоки Яндекса `demo-banner-yandex` и `demo-interstitial-yandex`.
- **Максимальный этап рекламы.** На новой установке первый день проходит без рекламы. Чтобы проверить показы сразу, включите оба переключателя. Принудительный этап сохраняется отдельно от реального прогресса и не отменяет покупку или лимит показов. Для длинных списков выберите «Другое» → «Добавить данные для отчёта» на тестовом устройстве. Сравните [главные вкладки, вложенные экраны и короткие списки](appmetrica-ads.md#когда-показывается-реклама).
- **Загрузить тестовые данные.** После подтверждения локальная база заменяется целиком. В разделе «Долги» появятся тестовый магазин с тремя ранними записями и частично погашенным долгом, а также поставщик в другой валюте.
- **Повторить подсказки обновления.** После загрузки данных нажмите этот пункт. Откроются «Долги» с уведомлением об обновлении. Закройте его, чтобы увидеть подсказку о валютах. Откройте карточку магазина, чтобы увидеть подсказку «Журнал».

## Баннеры РСЯ

В release нижний баннер использует `R-M-1753297-1`, межстраничная реклама — `R-M-1753297-2`. Для [сравнения форматов в ленте](appmetrica-ads.md#эксперимент-inline_format_v1) зарезервированы баннер `R-M-1753297-3` и нативный блок `R-M-1753297-4`. Оба магазина используют одну схему. До выпуска сверьте ID и форматы в РСЯ, одинаковую стратегию CPM и отсутствие посторонних показов на этих блоках. Для нативного блока выберите одно объявление без слайдера, разрешите медийные баннеры и видео.

Существующее переопределение баннера имеет приоритет в порядке `-PsimpleDebtInlineBannerId`, `SIMPLEDEBT_INLINE_BANNER_ID` и `simpleDebtInlineBannerId` в `local.properties`. Оба workflow получают переменную репозитория. Оставьте её пустой на время теста. Сборка отклонит повторное использование блоков 1, 2 или 4.

В debug баннеры используют `demo-banner-yandex`, нативный блок — `demo-native-content-yandex`. Для проверки включите тестовые объявления и максимальный этап в Dev меню. На выделенном эмуляторе можно задать значение `banner` или `native` для ключа `inline_format_v1` в настройках `inline_ad_experiment` до запуска процесса. Проверяйте события в тестовом проекте.

## AppMetrica в release и debug

Каждый вариант берёт свой **API key (для использования в SDK)**. Переменная среды имеет приоритет над значением в локальном `local.properties`.

| Вариант | Поле в `local.properties` | Переменная среды | Проект AppMetrica |
| --- | --- | --- | --- |
| `release` | `appMetricaApiKey` | `SIMPLEDEBT_APPMETRICA_API_KEY` | [Debt Book](https://appmetrica.yandex.ru/application/edit?type=edit&appId=6392758) |
| `debug` | `appMetricaTestApiKey` | `SIMPLEDEBT_APPMETRICA_TEST_API_KEY` | [Debt Book — тест аналитики](https://appmetrica.yandex.ru/application/edit?type=edit&appId=6394279) |

Для `release` требуется ключ. Для `debug` пустое значение отключает AppMetrica. Gradle проверяет формат заданных ключей и отклоняет `debug`, если его ключ совпадает с ключом `release`. События первого долга в `debug` проверяйте на чистой установке с тестовым ключом. [Тестовая воронка](appmetrica-debt-usage.md).

## Подпись выпуска

Для Google Play подпишите AAB существующим ключом загрузки. Распространяемый APK SimpleDebt подписывает Google Play своим ключом приложения. Для другого магазина необходимо сохранить ранее применявшийся сертификат. См. [официальное руководство по подписи](https://developer.android.com/studio/publish/app-signing).

В Android Studio выберите **Build → Generate Signed Bundle / APK → Android App Bundle**, модуль `app`, затем **Choose existing** и существующий keystore, его пароль, alias и пароль ключа. На следующем экране выберите `release` и каталог назначения. Мастер передаёт ключ в Android Gradle Plugin, а проверка релизной подписи использует те же параметры. Обязательные для командной строки переменные и `keystore.properties` при этом можно оставить незаданными.

Для сборки из командной строки задайте четыре значения через защищенную среду сборки.

| Переменная окружения | Поле в `keystore.properties` |
| --- | --- |
| `SIMPLEDEBT_KEYSTORE_FILE` | `storeFile` |
| `SIMPLEDEBT_KEYSTORE_PASSWORD` | `storePassword` |
| `SIMPLEDEBT_KEY_ALIAS` | `keyAlias` |
| `SIMPLEDEBT_KEY_PASSWORD` | `keyPassword` |

Альтернатива — локальный `keystore.properties` в корне репозитория, не отслеживаемый Git. `storeFile` — абсолютный путь либо путь относительно корня проекта. Переменные окружения имеют приоритет перед файлом. Файлы `*.jks`, `*.keystore`, `keystore.properties` исключены из Git. Пароли не передавать в командной строке и не добавлять в журнал проверки.

```sh
bash ./gradlew :app:verifyReleaseSigning
bash ./gradlew :app:bundleRelease
```

`bundleRelease` создаёт `app/build/outputs/bundle/release/SimpleDebtBook-v4.6.6(45)-release.aab`, а `assembleRelease` создаёт одноимённый APK в `app/build/outputs/apk/release/`. Версия и код в имени берутся из `app/build.gradle`. Мастер Android Studio использует те же имена в выбранном каталоге.

`verifyReleaseSigning` проверяет наличие полного набора параметров и файла и блокирует `androiddebugkey`. Доступность ключа и корректность пароля проверяет Android Gradle Plugin при подписи. В каталоге с AAB проверьте подпись командой `jarsigner -verify 'SimpleDebtBook-v4.6.6(45)-release.aab'`, затем сравните SHA-256 из `keytool -printcert -jarfile 'SimpleDebtBook-v4.6.6(45)-release.aab'` с сертификатом **ключа загрузки** в Play Console. При отсутствии конфигурации сборка release останавливается до упаковки.

## Сборки с оплатой

Сборка по умолчанию предназначена для Google Play. Добавьте `-PsimpleDebtPaymentsUrl=https://pay.example.com` к обычной подписанной сборке для обоих магазинов. Для RuStore добавьте `-PsimpleDebtDistribution=rustore`. Имя RuStore APK и AAB получает суффикс `-rustore`. Один рабочий адрес позволяет восстановить покупку Robokassa по коду в обеих сборках. Обычный debug сразу использует песочницу. Параметр `simpleDebtTestPaymentsUrl` переопределяет её адрес. Параметры `simpleDebtRuStorePaymentsUrl` и `simpleDebtRuStoreTestPaymentsUrl` также действуют для RuStore.

Robokassa принимает оплату в сборке RuStore и в сборке Play для страны аккаунта RU. В других странах и при неизвестной стране в сборке Play доступно восстановление по коду. Настройка сервиса, приёмка и декларация платёжной системы описаны в [инструкции платежей](../payments/README.md).

При включённом `payments` GitHub Actions использует боевой API Robokassa на `https://82.115.222.216`. При выключенном флаге пакеты собираются с пустым платёжным URL.

После первого попадания файла workflow в `master` в GitHub Actions появится **Verify Aftersum**. Он собирает подписанные пакеты выбранной ветки с её текущей версией. В поле `distribution` выберите `play`, `rustore` или `both`. Флаг `payments` по умолчанию выключен. Чтобы скачать пакет для закрытой проверки, передайте в `candidate_certificate` открытый RSA-сертификат получателя в формате DER, закодированный в Base64. Google Play AAB и RuStore APK сохраняются в зашифрованном виде (`.cms`) на три дня. Закрытый ключ остаётся у получателя. При пустом поле workflow проверяет подписи без выгрузки артефактов.

Для выпуска после согласования влейте рабочий PR в `develop_main`. Файл `Aftersum-AAB` предназначен для Google Play, а `Aftersum-RuStore-AAB` для RuStore. `Aftersum-RuStore-APK` доступен для прямой установки на устройства с совместимой подписью.

## Оптимизация DEX в release

R8 применяется к релизному варианту. После сборки проверьте готовый AAB командой `android analyze --analysis=optimization '<путь к AAB>'`. Отчёт показывает размер несжатого DEX и показатели обфускации, оптимизации и удаления неиспользуемого кода. Для приложений с DEX больше 10 МБ порог Google Play составляет 25% по каждому показателю. [Документация Android](https://developer.android.com/google/play/vitals/code-optimization). [Требования Play Console](https://support.google.com/googleplay/android-developer/answer/17492799).

Сохраняйте `app/build/outputs/mapping/release/mapping.txt` вместе с соответствующим AAB для расшифровки стеков ошибок. На релизном APK проверяйте обновление с данными, восстановление старого файла резервной копии, сохранение новой копии, Google Drive и экспорт XLS. Резервные копии используют стабильные имена полей JSON, которые защищены правилами в `app/proguard-rules.pro`.

## Релиз через GitHub Actions

В **Actions → Release Aftersum → Run workflow** выберите ветку `develop_main`, тип повышения `patch`, `minor` или `major` и магазины. По умолчанию выбраны оба магазина и боевой API Robokassa. Запуск с `develop_main` использует новую версию workflow до её попадания в `master`.

Workflow повышает версию коммитом в `develop_main`, открывает релизный PR в `master` и добавляет связанные задачи. Он проверяет сборку, модульные тесты и lint на результате слияния, затем мержит PR и сохраняет в **Artifacts** подписанные AAB обоих магазинов, RuStore APK и R8 mapping для каждой сборки. Выбор магазинов управляет отправкой готовых пакетов. Публикация выполняется вручную.

При конфликте с `master` шаг `Prepare version on develop_main` выведет конфликтующие файлы до отправки коммита версии. Разрешите конфликты в `develop_main`, затем запустите релиз снова.

Если запуск завершился ошибкой, перезапустите тот же запуск. Он использует сохранённый релизный коммит, если версия уже была повышена. Если `develop_main` ушла вперёд после повышения версии, проверьте состояние ветки и релизного PR перед новым запуском.

## Условия перед выпуском

1. В Google Play Console и RuStore Консоли проверить максимальный загруженный versionCode и использовать свободный больший номер.
2. Найти существующий допустимый ключ и сверить SHA-256 сертификата с Console → App integrity (upload certificate для AAB) или сертификатом прежнего APK соответствующего магазина. Не заменять его новым ключом без отдельного процесса магазина.
3. Собрать подписанный AAB и проверить метаданные/сертификат. Сопоставить исходники с опубликованным артефактом либо явно записать, что сравнение отсутствует.
4. Завершить матрицу R1a из плана, включая обновление со старой базы, API 35/36, PIN, процесс, backup и UI. Локальные unit tests не заменяют ее.
5. Проверить актуальные ограничения Console и декларации, затем использовать тестовый трек в рамках поручения владельца.

История предыдущих этапов находится в [журнале плана](../.cursor/plans/simpledebt_recovery_and_growth.plan.md).

## Google Play и модерация RuStore из GitHub Actions

| Значение `stores` | Действие после сборки |
| --- | --- |
| Никуда | Сохранить пакеты в GitHub Actions без обращения к магазинам. |
| Только RuStore | Отправить версию на модерацию. Для получения APK с прежней подписью сохранить технический черновик во внутреннем треке Google Play без публикации. |
| Только Google Play | Сохранить черновик в Google Play Production. |
| Google Play и RuStore | Сохранить черновик в Google Play Production и отправить версию RuStore на модерацию. |

```sh
gh workflow run manual-release.yml --ref develop_main -f bump=patch -f stores="Google Play и RuStore" -f payments=true
```

Если выбран Google Play, черновик Production создаётся из `Aftersum-AAB`. После проверки черновика отправьте его на модерацию из Play Console. Универсальный APK с подписью Google сохраняется в `Aftersum-Play-APK`. RuStore получает свой `Aftersum-RuStore-AAB` для новых установок и дополнительный APK с подписью Google для обновлений с 5.x. Workflow проверяет подпись, пакет и код версии APK перед загрузкой, а после отправки на модерацию выводит ID и статус версии в **Summary**. [Google Generated APKs](https://developers.google.com/android-publisher/download-apks) · [Загрузка файлов RuStore](https://www.rustore.ru/help/developers/publishing-and-verifying-apps/app-publication)

К пяти существующим секретам подписи и AppMetrica добавьте **repository secrets** для выбранных магазинов в Settings → Secrets and variables → Actions:

| Имя | Значение и доступ |
| --- | --- |
| `PLAY_SERVICE_ACCOUNT_JSON` | Содержимое JSON-ключа сервисного аккаунта Google Cloud. Включите Google Play Android Developer API в его проекте. В Play Console → Пользователи и разрешения дайте адресу `client_email` доступ к Aftersum, просмотр информации приложения и право **Release to production, exclude devices, and use Play App Signing** для Production. Для варианта **Только RuStore** также нужно **Release apps to testing tracks**. |
| `RUSTORE_KEY_ID` | ID приватного ключа Public API из RuStore Консоли с доступом к Aftersum, чтению версий, созданию черновиков, загрузке файлов и отправке черновика на модерацию. |
| `RUSTORE_PRIVATE_KEY` | Приватная часть этого API-ключа в исходном Base64 из RuStore Консоли. Ключ подписи Android хранится отдельно. |

Перед запуском завершите работу с другими черновиками в выбранных магазинах. Для варианта **Только RuStore** освободите внутренний трек Google Play от ручного черновика. Технический черновик от предыдущего запуска workflow заменит сам. При ошибке после сборки используйте **Re-run failed jobs** того же запуска. Успешно завершённые джобы сохранят исходный AAB, версию, ID черновика и выполненные загрузки. Если таймаут произошёл во время отправки файла, сначала уточните состояние пакета в RuStore: файлы из API не видны в форме черновика до модерации. Если RuStore успел создать черновик, но ответ потерялся, проверьте его в консоли: новый запрос создания может удалить предыдущий черновик. [RuStore Public API](https://www.rustore.ru/help/work-with-rustore-api/api-upload-publication-app/create-draft-version)
