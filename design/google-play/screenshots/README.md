# Галереи Aftersum для Google Play

## Текущие серии

[Выбрать язык и устройство](aftersum-7/README.md) · [Правила для других приложений](store-screenshots.md) · [Заголовки](aftersum-7/headlines.csv) · [Исходники и пересборка](sources/aftersum-7/README.md)

Для каждого из 26 рынков есть три серии по шесть PNG. В [таблице галерей](aftersum-7/README.md) откройте «Просмотр» для сравнения кадров или «PNG» для доступа к готовым файлам. Все три серии оформлены в одном стиле. Для каждой использованы снимки приложения на соответствующем устройстве.

| Устройство | Готовые PNG на русском | Исходные экраны всех рынков |
| --- | --- | --- |
| Телефон · 1080 × 1920 | [Открыть папку](aftersum-7/ru-RU/) | [Телефон](sources/aftersum-7/raw/) |
| Планшет 7″ · 1224 × 2176 | [Открыть папку](aftersum-7/tablet-7/ru-RU/) | [Планшет 7″](sources/aftersum-7/tablet-7/) |
| Планшет 10″ · 1440 × 2560 | [Открыть папку](aftersum-7/tablet-10/ru-RU/) | [Планшет 10″](sources/aftersum-7/tablet-10/) |

**Вариант для Google Play без дополнительного текста.** Для планшетов можно взять полноэкранные PNG из последнего столбца. Они сохраняют исходную вёрстку и соответствуют [рекомендации для больших экранов](https://support.google.com/googleplay/android-developer/answer/9866151?hl=ru) по оформлению без добавленных надписей.

Ниже сохранены прошлые варианты SimpleDebt. Старые скрипты рассчитаны на прежние имена файлов и не изменяют каталог `aftersum-7/`.

## Утверждённые серии для Google Play · 4.6.6 (45)

| Язык | Телефон · 1080 × 1920 | Планшет 7″ · 1224 × 2176 | Планшет 10″ · 1440 × 2560 |
|---|---|---|---|
| Русский · RUB | [Просмотр](approved/ru-RU/gallery.jpg) · [ZIP](approved/ru-RU/simpledebt-ru.zip) | [Просмотр](approved/tablet-7/ru-RU/gallery.jpg) · [ZIP](approved/tablet-7/ru-RU/simpledebt-tablet-7-ru-RU.zip) | [Просмотр](approved/tablet-10/ru-RU/gallery.jpg) · [ZIP](approved/tablet-10/ru-RU/simpledebt-tablet-10-ru-RU.zip) |
| English (US) · USD | [Просмотр](approved/en-US/gallery.jpg) · [ZIP](approved/en-US/simpledebt-en-US.zip) | [Просмотр](approved/tablet-7/en-US/gallery.jpg) · [ZIP](approved/tablet-7/en-US/simpledebt-tablet-7-en-US.zip) | [Просмотр](approved/tablet-10/en-US/gallery.jpg) · [ZIP](approved/tablet-10/en-US/simpledebt-tablet-10-en-US.zip) |
| Deutsch · EUR | [Просмотр](approved/de-DE/gallery.jpg) · [ZIP](approved/de-DE/simpledebt-de-DE.zip) | [Просмотр](approved/tablet-7/de-DE/gallery.jpg) · [ZIP](approved/tablet-7/de-DE/simpledebt-tablet-7-de-DE.zip) | [Просмотр](approved/tablet-10/de-DE/gallery.jpg) · [ZIP](approved/tablet-10/de-DE/simpledebt-tablet-10-de-DE.zip) |
| Français · EUR | [Просмотр](approved/fr-FR/gallery.jpg) · [ZIP](approved/fr-FR/simpledebt-fr-FR.zip) | [Просмотр](approved/tablet-7/fr-FR/gallery.jpg) · [ZIP](approved/tablet-7/fr-FR/simpledebt-tablet-7-fr-FR.zip) | [Просмотр](approved/tablet-10/fr-FR/gallery.jpg) · [ZIP](approved/tablet-10/fr-FR/simpledebt-tablet-10-fr-FR.zip) |

Каждый ZIP содержит пять PNG в порядке загрузки. Отдельные PNG лежат рядом с листом предпросмотра. Кадры 01–04 утверждённых телефонных серий RU и EN взяты из первой съёмки 4.6.6, а кадр 05 — из съёмки с четырьмя категориями дохода. [Первая серия](variants/develop-e2a9a3e1/) · [Расширенная серия](variants/develop-e2a9a3e1-expanded/)

Серии DE и FR сняты на Android 16 с локалями de-DE и fr-FR и суммами в EUR. Планшетные кадры сделаны из захватов Android 16 на профилях шириной 612 и 823 dp. В формате 9:16 использованы отдельные рамки планшетов, цветные фоны, локализованные заголовки и увеличенные фрагменты настоящего интерфейса. Исходные полноэкранные захваты сохранены в `raw/` рядом с каждой планшетной серией. [Требования Play Console](https://support.google.com/googleplay/android-developer/answer/9866151?hl=ru)

Для пересборки серий и архивов SimpleDebt 4.6.6 запустите `python3 design/google-play/screenshots/export_localized.py` с Pillow и установленной рамкой Android SDK `skins/pixel_8`.

## Вариант с расширенными финансами и целями для 4.6.6 (45)

| Язык | Все пять кадров | PNG 1080 × 1920 | Исходные экраны | Демоданные для повторной съёмки |
|---|---|---|---|---|
| Русский · RUB | [Посмотреть](variants/develop-e2a9a3e1-expanded/ru-RU/gallery.jpg) | [Скачать ZIP](variants/develop-e2a9a3e1-expanded/ru-RU/simpledebt-ru.zip) | [ru-RU](variants/develop-e2a9a3e1-expanded/ru-RU/raw) | [Резервная копия](variants/develop-e2a9a3e1-expanded/ru-RU/demo.json) |
| English (US) · USD | [Full gallery](variants/develop-e2a9a3e1-expanded/en-US/gallery.jpg) | [Download ZIP](variants/develop-e2a9a3e1-expanded/en-US/simpledebt-en-US.zip) | [en-US](variants/develop-e2a9a3e1-expanded/en-US/raw) | [Backup file](variants/develop-e2a9a3e1-expanded/en-US/demo.json) |

Приложение **4.6.6 (45)**, `develop_main` на ревизии `e2a9a3e1`. В расходах за ноябрь видны продукты, кафе, транспорт и дом. В доходах за год — зарплата, подработка, подарки и проценты. Между ноутбуком и велосипедом выделена поездка с прогрессом 40%. Покупка уже учтена в демоданных.

Захваты Pixel 8 с Android 16 имеют размер 1080 × 2400. Для финансовых обзоров использовано 360 dpi, для целей — 370 dpi. Форма покупки и история долга взяты из первой съёмки этой же сборки. Для экспорта обеих серий из корня репозитория запустите `python3 design/google-play/screenshots/variants/develop-e2a9a3e1-expanded/render_series.py` с Pillow и установленной рамкой Android SDK `skins/pixel_8`.

## Первый вариант для 4.6.6 (45)

| Язык | Все пять кадров | PNG 1080 × 1920 | Исходные экраны |
|---|---|---|---|
| Русский · RUB | [Посмотреть](variants/develop-e2a9a3e1/ru-RU/gallery.jpg) | [Скачать ZIP](variants/develop-e2a9a3e1/ru-RU/simpledebt-ru.zip) | [ru-RU](variants/develop-e2a9a3e1/ru-RU/raw) |
| English (US) · USD | [Full gallery](variants/develop-e2a9a3e1/en-US/gallery.jpg) | [Download ZIP](variants/develop-e2a9a3e1/en-US/simpledebt-en-US.zip) | [en-US](variants/develop-e2a9a3e1/en-US/raw) |

Серии для **4.6.6 (45)** используют интерфейс локального `develop_main` на ревизии `e2a9a3e1`. Кадры показывают месячные расходы, запись покупки, накопления на поездку, частичное погашение долга и годовой баланс. На третьем кадре видна кнопка пополнения внутри обновлённой карточки цели.

Для пересборки обеих серий из сохранённых захватов запустите `python3 design/google-play/screenshots/variants/develop-e2a9a3e1/export_galleries.py` из корня репозитория. Нужны Pillow и рамка `skins/pixel_8` из Android SDK.

## Предыдущие серии для 4.6.5 (44)

| Язык | Предпросмотр | Пять PNG 1080 × 1920 | Исходные захваты Pixel 8 |
|---|---|---|---|
| Русский | [Вся серия](variants/art-direction-06/titled/gallery.jpg) | [Скачать](variants/art-direction-06/titled/simpledebt-ru.zip) | [ru-RU, RUB](variants/art-direction-04/raw) |
| English (US) | [Full gallery](variants/art-direction-06/en-US/gallery.jpg) | [Download](variants/art-direction-06/en-US/simpledebt-en-US.zip) | [en-US, USD](variants/art-direction-06/en-US/raw) |

Обе серии используют экран Pixel 8, 1080 × 2400 при 420 dpi, Android 16 и интерфейс SimpleDebt 4.6.5 (44). Английские формы, категории, цель Weekend trip и долг Anna сняты с установленной локалью en-US и валютой USD. На развороте доли месячных расходов составляют 60%, 28% и 12%. Высоты годовых столбцов соответствуют доходу $7,150 и расходам $1,432.

Для пересборки русской серии запустите `python3 design/google-play/screenshots/variants/art-direction-06/export_ru.py`, для английской — `python3 design/google-play/screenshots/variants/art-direction-06/export_en.py`. Нужны Pillow и рамка `skins/pixel_8` из Android SDK.

## Макет без заголовков

[Серия без заголовков](variants/art-direction-06/gallery.jpg) · [Пять PNG](variants/art-direction-06/simpledebt-ru-review.zip) · [Восстановленный разворот](variants/art-direction-06/spread.jpg) · [Пример со старыми подписями](variants/art-direction-06/headline-placement.jpg) · [Новые варианты подписей](variants/art-direction-06/captions.md)

На развороте восстановлены обе плитки первой версии с рамкой Pixel 8. На фоне цели линия переходит во флаг, у возврата — в стрелку. Для пересборки запустите `python3 design/google-play/screenshots/variants/art-direction-06/render_revision.py` из корня репозитория.

## Русская серия с фронтальными телефонами

[Пять PNG для Google Play](variants/art-direction-04/simpledebt-ru-pixel8.zip) · [Вся серия](variants/art-direction-04/gallery.jpg) · [Широкий разворот](variants/art-direction-04/spread.jpg) · [Исходные захваты](variants/art-direction-04/raw)

Пять экранов версии 4.6.5 (44) сняты на профиле Pixel 8 с Android 16 при 420 dpi. Захваты имеют размер 1080 × 2400, PNG для магазина — 1080 × 1920. Для пересборки запустите `python3 design/google-play/screenshots/variants/art-direction-04/render.py` из корня репозитория. Нужны Pillow и рамка `skins/pixel_8` из Android SDK.

[План съёмки](../../../.cursor/plans/google_play_screenshots.plan.md) · [Разбор оформления 21 приложения](variants/art-direction-04/references.md) · [Исходная выборка конкурентов](../../../docs/simpledebt-competitive-research.md)

## Ранние варианты

| Серия | Материалы |
|---|---|
| Три порядка показа | [Сравнение](variants/simpledebt-play-variants.html) · [15 PNG](variants/simpledebt-play-ru.zip) |
| Панорама и увеличенные детали | [Панорама](variants/art-direction-02/panorama-all.jpg) · [Детали](variants/art-direction-02/details-all.jpg) · [10 PNG](variants/art-direction-02/simpledebt-ru-new.zip) |
| Один телефон на два кадра, Pixel 8 | [Предпросмотр](variants/art-direction-05/gallery.jpg) · [5 PNG](variants/art-direction-05/simpledebt-ru-no-headlines.zip) · [Первый набор подписей](variants/art-direction-05/captions.md) |
| Фронтальный разворот | [Предпросмотр](variants/art-direction-03/gallery.jpg) · [5 PNG](variants/art-direction-03/simpledebt-ru-frontal.zip) |

## Первая русская и английская галереи

[Русский лист предпросмотра](preview/ru-RU.png) · [English (US) contact sheet](preview/en-US.png)

| Порядок | ru-RU | en-US |
| --- | --- | --- |
| 01 · Расходы за месяц | [01-month.png](final/ru-RU/01-month.png) | [01-month.png](final/en-US/01-month.png) |
| 02 · Новая покупка | [02-expense.png](final/ru-RU/02-expense.png) | [02-expense.png](final/en-US/02-expense.png) |
| 03 · Цель накопления | [03-goal.png](final/ru-RU/03-goal.png) | [03-goal.png](final/en-US/03-goal.png) |
| 04 · Частичный возврат долга | [04-debt.png](final/ru-RU/04-debt.png) | [04-debt.png](final/en-US/04-debt.png) |
| 05 · Годовой итог | [05-year.png](final/ru-RU/05-year.png) | [05-year.png](final/en-US/05-year.png) |

## Источник

Съёмка 26 ноября 2026 г. · **SimpleDebt 4.6.5 (44)**, `develop_main` @ `972595be86c09c6602d4c69ecdacccfb1d9b2e5f`. Использован локальный APK варианта `release` с временной тестовой подписью, без изменений кода или интерфейса. Устройство было отключено от сети; магазинный сертификат и рабочий ключ аналитики не использовались. APK не распространялся и не предназначен для загрузки в магазин.

Устройство: временный телефонный AVD `PlayCapture_API36`, Android 16 (API 36), ARM64, установленный Google Play 16 KB system image, 1080 × 2040 px, светлая тема, жестовая навигация. Плотность: 380 dpi для месяца, 420 dpi для года (двухстрочная сводка с двумя суммами) и 400 dpi для остальных кадров. Для каждой локали запускали приложение с иконки на чистых данных, сначала ru-RU, затем en-US. Язык выставлен средствами Android. Категории, операции, цели и долг внесены через интерфейс приложения; использованы только вымышленные данные.

## Контроль кадров

| Кадр | Русский | English (US) |
| --- | --- | --- |
| 01 · Ноябрь 2026 | 14 800 ₽ расходов: продукты 9 250 ₽, кафе 3 700 ₽, транспорт 1 850 ₽. Доход 65 000 ₽. | $500 in expenses: Groceries $300, Cafés $140, Transport $60. Income $2,400. |
| 02 · Форма до сохранения | 850 ₽, выбраны «Продукты». | $18.50, Groceries selected. |
| 03 · Активная цель | «Поездка» · 32 000 из 80 000 ₽ (40%). | “Weekend trip” · $320 of $800 (40%). |
| 04 · Долг | Анна, «За билеты»: 12 400 ₽ − 2 400 ₽ = 10 000 ₽. | Anna, “For the tickets”: $124 − $24 = $100. |
| 05 · 2026 год | 43 750 ₽ расходов, 191 000 ₽ доходов, итог +147 250 ₽. | $1,432 in expenses, $7,150 in income, net +$5,718. |

Покупку в каждой серии сначала сняли в форме, затем сохранили один раз и сняли месячный обзор. Для годового обзора добавили операции за сентябрь и октябрь. На экране целей видны также завершённые «Наушники» / “Headphones” (18 000 ₽ / $180), чтобы отличить активную цель от достигнутой.

Особенности этой ревизии: в английском интерфейсе название месяца переведено, но дата в журнале остаётся в порядке «день · месяц · год» (`26 Nov 2026`). В русской диаграмме округление каждой доли по отдельности даёт 63% + 25% + 13%; суммы категорий при этом сходятся точно. Текст и проценты не правили на изображениях.

Проверены все 10 состояний по данным из интерфейса Android, обе серии в уменьшении и ключевые области каждого кадра в масштабе 100%. Повторная сборка дала побайтно такие же 10 PNG и два листа. Размеры финальных файлов — от 157 504 до 275 392 байт. Галереи подготовлены локально; загрузка в Google Play не выполнялась.

## Обновление галерей SimpleDebt 4.6.5

1. Снимите те же экраны на новой сборке и замените исходные захваты в [raw/ru-RU](raw/ru-RU) и [raw/en-US](raw/en-US). Сохраняйте имена из таблицы. Скрипт рассчитан на исходные PNG 1080 × 2040 px; для другого профиля устройства отрегулируйте размеры захвата и высоту системной строки в скрипте.
2. При необходимости измените переносы или тексты заголовков в [render_gallery.py](render_gallery.py). Шрифт [Roboto](https://github.com/googlefonts/roboto-classic) включён вместе с [лицензией SIL OFL](fonts/OFL.txt).
3. Запустите `python3 render_gallery.py` с установленной библиотекой Pillow. Скрипт пересоберёт обе серии и листы предпросмотра и проверит заголовки PNG, размеры, отсутствие альфа-канала и лимит 8 МБ на файл.

В готовых кадрах системная строка состояния срезана одинаково; оставшийся цельный захват масштабирован без изменений текста, сумм, диаграмм и кнопок. Источники в `raw/` сохранены без обрезки. Экспорт: 1080 × 1920, 24-битный RGB PNG, без прозрачности. [Требования Play Console к скриншотам](https://support.google.com/googleplay/android-developer/answer/9866151?hl=ru).
