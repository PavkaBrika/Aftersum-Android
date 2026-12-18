# Эволюция экрана Aftersum Plus

[PR #157](https://github.com/PavkaBrika/Aftersum-Android/pull/157) · [План и проверка](../../docs/plans/subscription-features.md)

## 01. Тарифы и отдельная кнопка раскрытия

[Исходная вёрстка на 8f97f47f](https://github.com/PavkaBrika/Aftersum-Android/tree/8f97f47f4892a7712657a8bc347b0ffd49d6c188/app/src/main/java/com/breckneck/debtbook/settings/plus) · [Все снимки](variants/01-original/) · [Месяц](variants/01-original/plus.png) · [Год](variants/01-original/plus-year.png) · [Тёмная тема](variants/01-original/plus-dark.png)

Владелец отклонил вариант 18 декабря. Действия под оплатой заняли место, где хочется сразу видеть возможности. Кнопка уходила при прокрутке, заголовок исчезал вместе с иллюстрацией. Оставляем фирменные цвета, рисунки по точке входа и явный выбор продления. Сохраняем восемь точек входа в обеих темах, выбор года и локальное демо.

## 02. Список возможностей и закреплённая оплата

Ориентиры — [экран Telegram Premium на Android](https://github.com/TelegramMessenger/Telegram-Android/blob/master/TMessagesProj/src/main/java/org/telegram/ui/PremiumPreviewFragment.java), его [демонстрации](https://github.com/TelegramMessenger/Telegram-Android/blob/master/TMessagesProj/src/main/java/org/telegram/ui/Components/Premium/PremiumFeatureBottomSheet.java) и [собственный экран отключения рекламы](../../app/src/main/java/com/breckneck/debtbook/settings/ads/AdRemovalPromotion.kt). От Telegram берём порядок чтения и поведение при прокрутке. Сохраняем компоненты Bubble, рисунки Aftersum и примеры на условных данных.

[Вёрстка](../../app/src/main/java/com/breckneck/debtbook/settings/plus/) · [Месяц](../../docs/plans/subscription-features/plus.png) · [Год](../../docs/plans/subscription-features/plus-year.png) · [Тёмная тема](../../docs/plans/subscription-features/plus-dark.png) · [Все снимки](../../docs/plans/subscription-features/)

Стрелка и название остаются на экране. Подложка закрывает рисунок при прокрутке. Тарифы и тумблер продления видны до покупки. После них идут примеры функций, в конце находятся восстановление, поддержка и условия. Проверка владельцем впереди.
