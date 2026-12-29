# Aftersum в Google Play

[Скриншоты для телефонов и планшетов](screenshots/aftersum-7/README.md) · [Правила оформления](screenshots/store-screenshots.md) · [Шаблон баннера](screenshots/sources/aftersum-7/feature/)

## Картинка для описания

Выберите PNG по коду рынка. Для каждой из 26 карточек подготовлено одно [основное изображение Google Play](https://support.google.com/googleplay/android-developer/answer/9866151?hl=ru) размером 1024 × 500, RGB без прозрачности. Два варианта испанского и два варианта португальского используют разные валюты и данные.

| Язык и регион | Валюта | PNG | Заголовок |
| --- | --- | --- | --- |
| Русский | RUB | [ru-RU](feature-graphic-ru-RU.png) | Личные финансы |
| Английский · США | USD | [en-US](feature-graphic-en-US.png) | Personal finance |
| Немецкий | EUR | [de-DE](feature-graphic-de-DE.png) | Persönliche Finanzen |
| Французский | EUR | [fr-FR](feature-graphic-fr-FR.png) | Finances personnelles |
| Арабский | AED | [ar](feature-graphic-ar.png) | أموالك الشخصية |
| Вьетнамский | VND | [vi](feature-graphic-vi.png) | Tài chính cá nhân |
| Датский | DKK | [da-DK](feature-graphic-da-DK.png) | Personlig økonomi |
| Индонезийский | IDR | [id](feature-graphic-id.png) | Keuangan pribadi |
| Испанский · Испания | EUR | [es-ES](feature-graphic-es-ES.png) | Finanzas personales |
| Испанский · Латинская Америка | MXN | [es-419](feature-graphic-es-419.png) | Finanzas personales |
| Итальянский | EUR | [it-IT](feature-graphic-it-IT.png) | Finanze personali |
| Казахский | KZT | [kk](feature-graphic-kk.png) | Жеке қаржы |
| Китайский · традиционный | TWD | [zh-TW](feature-graphic-zh-TW.png) | 個人 理財 |
| Корейский | KRW | [ko-KR](feature-graphic-ko-KR.png) | 내 돈 한눈에 |
| Нидерландский | EUR | [nl-NL](feature-graphic-nl-NL.png) | Persoonlijke geldzaken |
| Норвежский · букмол | NOK | [no-NO](feature-graphic-no-NO.png) | Personlig økonomi |
| Польский | PLN | [pl-PL](feature-graphic-pl-PL.png) | Finanse osobiste |
| Португальский · Бразилия | BRL | [pt-BR](feature-graphic-pt-BR.png) | Finanças pessoais |
| Португальский · Португалия | EUR | [pt-PT](feature-graphic-pt-PT.png) | Finanças pessoais |
| Турецкий | TRY | [tr-TR](feature-graphic-tr-TR.png) | Kişisel finans |
| Украинский | UAH | [uk](feature-graphic-uk.png) | Особисті фінанси |
| Финский | EUR | [fi-FI](feature-graphic-fi-FI.png) | Oma talous |
| Хинди | INR | [hi-IN](feature-graphic-hi-IN.png) | पैसों का हिसाब |
| Чешский | CZK | [cs-CZ](feature-graphic-cs-CZ.png) | Osobní finance |
| Шведский | SEK | [sv-SE](feature-graphic-sv-SE.png) | Personlig ekonomi |
| Японский | JPY | [ja-JP](feature-graphic-ja-JP.png) | わたしの 家計簿 |

## Повторная сборка на Mac

Для всех рынков запустите из корня проекта с Node.js 24 и npm.

```sh
cd design/google-play/screenshots/sources/aftersum-7
npm ci
node feature/build.cjs
```

Для отдельных рынков можно указать коды через пробел, например `node feature/build.cjs en-US ar`. Результаты появятся в `result/feature/`. Сравните их в натуральную величину и в миниатюре, затем скопируйте проверенные PNG в `design/google-play/`. Проверьте начертания букв, переносы, валюты, стрелки и подписи к датам.

- [Заголовки и подзаголовки](screenshots/sources/aftersum-7/feature/copy.json) набираются отдельно. Для названия Aftersum используется Onest из приложения, для текста — системные шрифты macOS и Roboto из шаблона.
- [Фон](screenshots/sources/aftersum-7/feature/background.png) создан один раз встроенным ImageGen по [заданию](screenshots/sources/aftersum-7/feature/background-prompt.txt) с [прежним английским баннером](https://github.com/PavkaBrika/Aftersum-Android/blob/342a184d344517e3d41756aa6b766b9b79f08a3b/design/google-play/feature-graphic-en-US.png) в качестве образца.
- [Скрипт](screenshots/sources/aftersum-7/feature/build.cjs) берёт из [телефонных снимков каждого рынка](screenshots/sources/aftersum-7/raw/) баланс за период, активную цель «Наушники» и ближайший возврат долга. Цвета, суммы и даты находятся в самих снимках. Для арабского языка меняются местами блоки, направление текста и фон. Карточки уже сняты в режиме письма справа налево.
- При смене интерфейса или демонстрационных дат обновите снимки и границы карточек в `cardsFor`. В текущих данных показан декабрь 2026 года. Для русской серии обновлён экран финансов, остальные фрагменты сохранены с версии 5.2.0. Для новых снимков использована сборка на базе 7.0.0 (60) с [региональным форматом сумм](screenshots/aftersum-7/README.md#данные-и-локализация).
