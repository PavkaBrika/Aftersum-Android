# Эволюция экрана Aftersum Plus

[PR #157](https://github.com/PavkaBrika/Aftersum-Android/pull/157) · [План и проверка](../../docs/plans/subscription-features.md)

## 01. Тарифы и отдельная кнопка раскрытия

[Исходная вёрстка на 8f97f47f](https://github.com/PavkaBrika/Aftersum-Android/tree/8f97f47f4892a7712657a8bc347b0ffd49d6c188/app/src/main/java/com/breckneck/debtbook/settings/plus) · [Все снимки](variants/01-original/) · [Месяц](variants/01-original/plus.png) · [Год](variants/01-original/plus-year.png) · [Тёмная тема](variants/01-original/plus-dark.png)

Владелец отклонил вариант 18 декабря. Действия под оплатой заняли место, где хочется сразу видеть возможности. Кнопка уходила при прокрутке, заголовок исчезал вместе с иллюстрацией. Оставляем фирменные цвета, рисунки по точке входа и явный выбор продления. Сохраняем восемь точек входа в обеих темах, выбор года и локальное демо.

## Прототипы

Ориентиры — [экран Telegram Premium на Android](https://github.com/TelegramMessenger/Telegram-Android/blob/master/TMessagesProj/src/main/java/org/telegram/ui/PremiumPreviewFragment.java), его [демонстрации](https://github.com/TelegramMessenger/Telegram-Android/blob/master/TMessagesProj/src/main/java/org/telegram/ui/Components/Premium/PremiumFeatureBottomSheet.java) и [собственный экран отключения рекламы](../../app/src/main/java/com/breckneck/debtbook/settings/ads/AdRemovalPromotion.kt). От Telegram берём порядок чтения и поведение при прокрутке. Сохраняем компоненты Bubble, рисунки Aftersum и примеры на условных данных.

Откройте нужный `index.html` из клона репозитория. Макеты читают шрифты из ресурсов приложения, а №07 также использует снимки из [плана](../../docs/plans/subscription-features/) и [архива](variants/07/media/). Для сравнения тёмных вариантов переключите тему в системе. В макетах нет платёжного перехода.

| Вариант | Что пригодилось | Решение владельца |
| --- | --- | --- |
| [02. Закреплённая оплата](variants/02/index.html) · [экран](variants/02/preview.png) | Стрелка слева, иллюстрация по свободной высоте, тарифы и тумблер. Сквозь нижний край видны следующие пункты. | Сохранить тарифы, сделать верхнюю панель прозрачной и ограничить движение подложки. |
| [03. Список](variants/03/index.html) · [начало](variants/03/preview.png) · [прокрутка](variants/03/scroll.png) · [пример](variants/03/example.png) | Закруглённый блок с разделителями. Подложка останавливается у заголовка. У примера нет ручки. | Сохранить структуру, заменить стрелки свайпами и касанием края. Упростить демонстрацию. |
| [04. Перелистывание](variants/04/index.html) · [пример](variants/04/example.png) | Точки, переходы по краям, подпись к изменению. | Вернуть кнопку подписки и повторять короткую сцену, чтобы её можно было досмотреть после чтения. |
| [05. Повтор](variants/05/index.html) · [до](variants/05/before.png) · [после](variants/05/after.png) | Кольцо отсчитывает один цикл. Внизу всегда доступна покупка выбранного тарифа. | Сохранить кольцо, убрать паузу и подсказку про жесты. |
| [06. Анимация](variants/06/index.html) · [пример](variants/06/preview.png) | Акцент на изменившемся значении, плавный переход к результату. | Сохранить движение. Заменить условные карточки настоящими экранами и объяснить каждый результат. |
| [07. Экраны Aftersum](variants/07/index.html) · [сравнение](variants/07/preview.png) · [сверка](variants/07/checks.png) · [две цели](variants/07/split-dark.png) | Каждый пример показывает действие и его результат на конкретных суммах. Содержание примера совпадает с описанием функции в списке. | Утверждён для переноса в приложение 18 декабря 2026 года. |

## Перенос №07 в Android

[Экран покупки](../../app/src/main/java/com/breckneck/debtbook/settings/plus/PlusPanel.kt) · [Демонстрации](../../app/src/main/java/com/breckneck/debtbook/settings/plus/PlusExamples.kt) · [Карточки](../../app/src/main/java/com/breckneck/debtbook/settings/plus/PlusStoryCards.kt) · [Данные примеров](../../app/src/main/java/com/breckneck/debtbook/settings/plus/PlusStoryData.kt)

В Android карточки рисует Compose на учебных данных. Они используют компоненты экранов долгов, финансов, заказов, целей и обзора, подхватывают язык и тему. Анимация повторяется на текущей странице. При отключённых системных анимациях сразу виден результат. В карточках нельзя изменить записи, отправить сообщение, перенести доступ или вызвать переход в другую часть приложения.

[Месяц](../../docs/plans/subscription-features/plus.png) · [Год](../../docs/plans/subscription-features/plus-year.png) · [Тёмная тема](../../docs/plans/subscription-features/plus-dark.png) · [Сверка](../../docs/plans/subscription-features/plus-example-checks.png) · [Сравнение](../../docs/plans/subscription-features/plus-example-comparison.png) · [Две цели](../../docs/plans/subscription-features/plus-example-split.png) · [Прокрутка до условий](../../docs/plans/subscription-features/plus-end.png)
