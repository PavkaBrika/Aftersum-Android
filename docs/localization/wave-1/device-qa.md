# Приёмка на Android

Эта инструкция описывает оставшиеся проверки. Используйте одноразовые профили без личных записей и платёжных данных. Не подключайте личный телефон к массовым инструментальным тестам. Снимки экрана делайте только с вымышленными данными.

## Запуск

На машине с JDK 17, Android SDK 36 и ускорением эмулятора подготовьте два AVD. API 23 — минимальная версия, API 33 — первый системный выбор языка приложения. На ARM подставьте доступный образ с подходящим ABI. Выполняйте команды из корня проекта.

```bash
for api in 23 33; do
  image="system-images;android-$api;google_apis;x86_64"
  sdkmanager "$image"
  echo no | avdmanager create avd -n "aftersum-qa-$api" -k "$image"
done
emulator -avd aftersum-qa-23 -no-snapshot &
adb wait-for-device
adb shell getprop sys.boot_completed
```

Дождитесь значения 1. Запускайте по одному эмулятору. Для следующего API выключите тестовый AVD командой `adb emu kill` и повторите с `emulator -avd aftersum-qa-33 -no-snapshot`. Выполните отдельно для Play и с добавлением `-PsimpleDebtDistribution=rustore` для RuStore.

```bash
bash gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.breckneck.debtbook.debt.PersonDebtStatementTest
bash gradlew :data:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=util.DeviceCurrencyTest
bash gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.breckneck.debtbook.finance.FinanceCsvTransactionTest,com.breckneck.debtbook.data.FinanceCategoryRoomTest
bash gradlew :app:installDebug
adb shell am start -a android.settings.LOCALE_SETTINGS
# Только API 33+
adb shell am start -a android.settings.APP_LOCALE_SETTINGS -d package:com.breckneck.debtbook
```

Сначала пройдите es-MX и pl-PL. Затем es-ES, pt-BR, pt-PT, id-ID на обоих API. На API 23 задайте именно язык системы. На API 33+ проверьте также индивидуальный язык приложения при другой системной локали. В id-ID ожидается «Utang», в pt-BR «Salvar», в pt-PT «Guardar», в обоих испанских вариантах «Deudas». Валюта новой установки берётся из региона устройства. Проверьте tr-TR, kk-KZ, uk-UA, it-IT, hi-IN, vi-VN. Для en, ru, de, fr повторите запуск, добавление записи, список долгов, настройки и покупку. В системе только с ja-JP ожидается английский текст приложения. Системный выбор файла и панель отправки могут следовать системному языку.

## Контрольный маршрут

1. На чистом профиле проверьте приветствие, первую запись и повторный запуск. Запишите доход 500 и расход 125 одной валюты. Разница 375. Закройте и снова откройте запись. Проверьте точку и запятую, пробелы в полных группах, неправильный ввод, дату, выбранную валюту и поиск. Для tr-TR проверьте I, İ, ı, i. Для hi-IN вставьте 12,34,567.50 и 12 34 567.50, для vi-VN введите 1200000,25 VND.
2. Откройте карточку Anna. Пройдите [обе строки своего языка](examples.md) по отдельности и затем два встречных займа одновременно. Сверьте остатки, погасите 70 по одному из займов, отмените последнее погашение и проверьте повторное открытие этого займа с остатком 70. Откройте предпросмотр текста и системную панель отправки. Не отправляйте сообщение.
3. Создайте цель 1 000 с начальным взносом 200. Внесите 100 и снимите 40. Ожидается 260 из 1 000 и остаток 740. Включите напоминание для долга и цели, проверьте разрешение Android, время, текст уведомления и переход к записи. В TalkBack прослушайте навигацию, действия, остаток и направление. В pl и uk проверьте 1, 2, 5, 12 и 22 дня и операции.
4. Для pl, tr, hi, vi и kk повторите с увеличенным шрифтом и клавиатурой. Проверьте высоту составных символов, нижнюю панель, длинные суммы, подписи и диалоги. Снимите до и после правки одно и то же состояние. При изменении плотности перезапустите приложение.

```bash
adb shell wm size 720x1600
adb shell wm density 360
adb shell settings put system font_scale 1.3
adb exec-out screencap -p > qa-before.png
# После исправления и повторения сценария
adb exec-out screencap -p > qa-after.png
adb shell wm density 320
# Повторить на ширине 360 dp и восстановить снимок AVD.
```

## Обновление и платёжные состояния

Соберите исходную версию и рабочую ветку одним debug-ключом. Пример для Play в отдельной рабочей копии

```bash
base=$(mktemp -d)
git archive f6339f87e65d18afdda654f040770a88fcc34a7b | tar -x -C "$base"
(cd "$base" && bash gradlew :app:installDebug)
# Внести записи и сохранить резервную копию до обновления.
bash gradlew :app:assembleDebug
adb install -r "app/build/outputs/apk/debug/SimpleDebtBook-v5.2.0(58).apk"
adb shell am force-stop com.breckneck.debtbook
adb shell monkey -p com.breckneck.debtbook -c android.intent.category.LAUNCHER 1
```

Добавьте штатную Shopping и пользовательскую категорию с Unicode, валюты EUR и VND, запись с заметкой, встречные займы и цель. Сохраните файл, обновите поверх, переключите язык, повторите последний перезапуск. Сверьте количество и привязки операций, отсутствие повторной инициализации, валюту и фото. Экспортируйте историю в .xls и откройте в табличном редакторе. Проверьте заголовки, дату, расчёт SUM по числовым ячейкам и точную текстовую запись сумм длиннее 15 значащих цифр. Восстановите старый файл и отмените восстановление. Сверьте суммы на каждом шаге.

При тестовой конфигурации оплаты откройте настройки и предложение, проверьте недоступность, ожидание, ошибку, восстановление по тестовому коду и разовый характер покупки без реальной оплаты. В Play debug действует принудительное разрешение. Для проверки страны используйте RobokassaRegionTest и стенд с имитацией ответа Google Play, включая RU с иностранным языком, MX с русским и отсутствие ответа. В RuStore страна аккаунта Play не участвует. Убедитесь, что показ рекламы и уведомление о покупке не подменяют подтверждение заказа.
