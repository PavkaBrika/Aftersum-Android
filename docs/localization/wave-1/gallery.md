# Съёмка для Google Play

В каждом каталоге ниже лежат title.txt, short.txt, full.txt, release.txt и captions.txt. Последний содержит пять подписей в порядке кадров. Серия повторяет [пять сюжетов проекта](../../../design/google-play/screenshots/README.md). Исходные и оформленные снимки генерируются только локально в build/wave-1. В репозиторий входят тексты и инструменты воспроизведения.

## Как получены файлы

Светлая тема, Android API 33 в Robolectric, нативная графика, 432 × 960 dp при 400 dpi. [SeriesTest](../../../scripts/localization/app/SeriesTest.kt) вызывает экраны приложения с вымышленными данными и тестовыми моделями состояния. Используются настоящие компоненты, ресурсы, разметка, вычисления диаграмм и форматирование сумм. Изображение снимается после анимации с корневого View, без панели Android и корпуса телефона. Для экспорта сохранены фоны, мотивы и типографика проекта. В режиме `--compose` экран показан целиком, без имитации системных элементов. Снимки подтверждают отображение этих состояний. Сохранение записей, переходы и системная клавиатура требуют отдельной приёмки.

Воспроизведение из корня проекта с JDK 17, Android SDK 36, Python 3.10+, Pillow с libraqm, Noto Sans Devanagari Bold и шрифтами шаблона. Запуск изолирован от обычной сборки. Первый прогон скачивает библиотеки и образы Robolectric. По умолчанию исходники попадают в build/wave-1. Следующий пример обновляет исходники и экспорт после просмотра.

```bash
bash scripts/localization/render.sh --max-workers=1
font=/usr/share/fonts/truetype/noto/NotoSansDevanagari-Bold.ttf
for raw in build/wave-1/*/raw; do
    code=$(basename "$(dirname "$raw")")
    python3 design/google-play/screenshots/export_wave_one.py "$code" --compose --devanagari "$font"
done
python3 scripts/check_localization.py --play --galleries
```

В файле [markets.txt](../../../scripts/localization/markets.txt) указаны код карточки, локаль Android, валюта, множитель, имя, цель и заметка. Записи за ноябрь 2025 года выбраны для повторяемости. Для второго и третьего примеров целей используются 🚲 и 💻, соответственно 70U из 100U и 60U из 300U. Цена в проверке тестового экрана оплаты не относится к материалам магазина.

## Дополнительная сверка на устройстве

Нужен отдельный тестовый Pixel 8 с Android 16 (API 36), светлая тема, системный шрифт 1,0×, жестовая навигация. Выберите системную локаль из таблицы, проверьте валюту в приложении. Для каждого варианта используйте отдельный чистый профиль или возвращайтесь к пустому снимку AVD. В профиле не должно быть реальных имён, аккаунтов и уведомлений. Отключите тестовую рекламу в меню разработчика. Из корня репозитория с JDK 17 и Android SDK 36 выполните

```bash
bash gradlew :app:installDebug
adb shell wm size 1080x2400
adb shell wm density 360
adb shell settings put system font_scale 1.0
adb shell am start -a android.settings.LOCALE_SETTINGS
code=es-419
raw="build/wave-1/$code/raw"
mkdir -p "$raw"
adb shell monkey -p com.breckneck.debtbook -c android.intent.category.LAUNCHER 1
```

В таблице U обозначает единицу для расчёта примеров. Все суммы в одной валюте, разделители вводите средствами приложения.

|Карточка|Устройство|Валюта|U|Имя|Цель|Покупка|
|---|---|---|---:|---|---|---|
|[es-419](es-419/)|es-MX|MXN|50|Sofía|Viaje a Oaxaca|Café|
|[es-ES](es-ES/)|es-ES|EUR|3|Lucía|Viaje a Cádiz|Café|
|[pt-BR](pt-BR/)|pt-BR|BRL|10|Lívia|Viagem a Recife|Café|
|[pt-PT](pt-PT/)|pt-PT|EUR|2|Leonor|Viagem ao Porto|Café|
|[tr-TR](tr-TR/)|tr-TR|TRY|60|İpek|İzmir tatili|Kahve|
|[kk](kk/)|kk-KZ|KZT|500|Әлия|Алматыға сапар|Кофе|
|[uk](uk/)|uk-UA|UAH|40|Софія|Подорож до Львова|Кава|
|[pl-PL](pl-PL/)|pl-PL|PLN|8|Łucja|Wyjazd do Gdańska|Kawa|
|[it-IT](it-IT/)|it-IT|EUR|2|Giulia|Viaggio a Roma|Caffè|
|[id](id/)|id-ID|IDR|12000|Rani|Liburan ke Bali|Kopi|
|[hi-IN](hi-IN/)|hi-IN|INR|75|रीमा|जयपुर की यात्रा|कॉफ़ी|
|[vi](vi/)|vi-VN|VND|15000|Lan|Đi Đà Nẵng|Cà phê|

## Сцены и сохранение

Выберите один месяц, например ноябрь 2025. Используйте только этот месяц для всех операций за год. Снимайте по одному кадру после окончания анимаций. В командах ниже меняется экран вручную перед каждым захватом.

1. Создайте три категории расходов с локальными названиями для продуктов, кафе и транспорта. Внесите 60U, 28U и 12U. В финансах выберите расходы за месяц. Проверьте итог 100U и доли 60, 28 и 12 процентов. Выполните `adb exec-out screencap -p > "$raw/01-month.png"`.
2. Откройте форму расхода с категорией кафе, суммой 2U и заметкой из последнего столбца. Скройте клавиатуру. Выполните `adb exec-out screencap -p > "$raw/02-expense.png"`. Выйдите без сохранения, чтобы не исказить итог.
3. Выполните `adb shell wm density 370`. Создайте цель поездки 200U с начальным остатком 80U. Откройте список целей с карточкой поездки вверху. Проверьте прогресс 40% и действие пополнения. Выполните `adb exec-out screencap -p > "$raw/03-goal.png"`.
4. Выполните `adb shell wm density 360`. Запишите выданный заём 100U на имя из таблицы. Выберите именно этот заём и внесите полученный возврат 30U. В истории проверьте, что автору осталось получить 70U. Выполните `adb exec-out screencap -p > "$raw/04-debt.png"`.
5. Запишите доходы за тот же месяц по четырём категориям на 180U, 40U, 20U и 10U. Откройте доходы за год. Проверьте итог 250U и четыре строки. Выполните `adb exec-out screencap -p > "$raw/05-year.png"`.

## Повторная съёмка с системными панелями и рамкой Pixel

Нужны Python 3.10+, Pillow и файлы Android SDK `$ANDROID_HOME/skins/pixel_8/{back,mask}.webp`. Для хинди используйте Pillow с libraqm и Noto Sans Devanagari Bold. Скрипт вызывает функции оформления из export_localized.py, не меняя утверждённые каталоги. Флаг `--titles-only` проверяет переносы без захватов. Для экранов с отступом 126 px вместо 63 добавьте, например, `--tall 04-debt 05-year`.

```bash
render=design/google-play/screenshots/export_wave_one.py
font=/usr/share/fonts/truetype/noto/NotoSansDevanagari-Bold.ttf
python3 "$render" "$code" --devanagari "$font" --titles-only
python3 "$render" "$code" --devanagari "$font"
```

Сверьте каждый из пяти PNG 1080 × 1920 в `build/wave-1/$code/screenshots/` с исходником, суммами и соответствующей строкой captions.txt. В частности, проверьте верхний отступ, диакритику, стык первых двух кадров, расположение увеличенных фрагментов покупки, цели, погашения и годового итога. Координаты заимствованы у предыдущей версии. Если интерфейс сместился, уточните прямоугольники в export_wave_one.py по захватам и повторите экспорт до передачи архива. Просмотрите gallery.jpg и проверьте ZIP. После работы восстановите снимок тестового AVD.
