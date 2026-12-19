# Тестовый доступ к подписке

Первоначальный [PR №155](https://github.com/PavkaBrika/Aftersum-Android/pull/155) закрыт после переноса коммитов в [общий PR №157](https://github.com/PavkaBrika/Aftersum-Android/pull/157) в `develop_main`. Дальнейшие проверки и состояние оплаты описаны в [общем плане](subscription-features.md).

- [x] Дать будущим функциям общий источник доступа. ViewModel получает [SubscriptionAccess](../../app/src/main/java/com/breckneck/debtbook/core/subscription/SubscriptionAccess.kt) через Hilt и наблюдает за `isActive`. Для проверки действия доступно текущее значение `isActive.value`.
- [x] В debug добавить «Настройки → Dev меню → Покупки → Тестовая подписка». По умолчанию доступ выключен. Переключатель сохраняет выбор, не меняя рекламу и её разовую покупку.
- [x] В release оставить доступ закрытым до подключения проверки реальной подписки. Платные функции и оплата в этот этап не входят.
- [ ] Отметить этап влитым после слияния №157.

## Проверки

- На JDK 17 прошли `assembleDebug`, `assembleDebugAndroidTest`, 321 модульный тест, `lintDebug` и `git diff --check`. Для release проверены компиляция и граф Hilt без проверки ключей и подписания. В классах и ресурсах release нет тестового переключателя и его настроек.
- На API 23 с отключёнными анимациями и API 37 со штатными анимациями прошёл `DevMenuJourneyTest.subscriptionSwitchPersistsIndependentlyOfAds`. Проверены оба положения, пересоздание Activity, выход и возврат в меню. На API 37 после остановки процесса и смены языка на русский доступ остался включён.
- На API 37 при 360 × 720 dp отдельный `SettingsAdRemovalTest` падает на нажатии у края строки оценки. Сбой воспроизведён на исходном `458ddf4d`. На 390 × 844 dp и на API 23 проверка проходит.
