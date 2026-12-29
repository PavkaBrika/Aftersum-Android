# Aftersum — Personal Finance

<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/app_icon.png" alt="Aftersum app icon" width="128" height="128" />
</p>

Aftersum is an Android app for tracking everyday spending and income, money you lend or borrow, and savings goals. It stores your records on your device, and you can use all three sections without an account.

<p align="center">
  <a href="https://play.google.com/store/apps/details?id=com.breckneck.debtbook">
    <img src="assets/google-play-badge.png" alt="Get it on Google Play" height="60" />
  </a>
</p>

## What the app does

### Finances

A fresh install opens **Finances → Expenses** for today. On later launches, Aftersum remembers the last tab you used among Finances, Debts and Goals.

- Record a purchase or income with its date, currency, category and an optional note. Create your own categories with a name, color and emoji.
- Review totals for a day, week, month, year or custom date range. The chart shows each category’s share of spending or income in the selected currency. Open a category to see the transactions behind its total.

### Debts

- Record who lent money to whom. Enter a person’s name or pick a contact, then search by name across currencies to find their balance and history.
- Apply a partial or full repayment to a specific loan and see how much remains. Fully repaid loans appear under **Settled debts**. You can cancel a repayment recorded by mistake.
- Set a due date and an optional reminder. Aftersum shows a notification on your device that opens the relevant debt.
- To share a statement, open the person’s history and choose **Share debt history → Text**. Preview the statement, optionally include settled debts or early entries, then tap **Send**. Pick WhatsApp if it appears in the Android share sheet, or choose another app.
- Choose **Excel file** from the same menu to export the person’s history as an `.xls` workbook. Amounts that fit Excel’s numeric precision can be used in formulas. Higher-precision amounts are preserved as exact text.

### Savings goals

- Set a target and currency, enter any money already saved, and optionally add a deadline or photo.
- Record deposits and withdrawals. Open a goal to see how much you have saved, how much remains, and how the opening balance and later transactions add up.

### Reminders, settings and data

- After you manually add two expenses or income entries, even on the same day, **Finances** offers to remind you to log transactions. Pick the weekdays and time there or under **Settings → Reminders**. It opens today’s finances and keeps your selected currency. Turn on reminders for all debt due dates or goal deadlines independently. You can change the time or opt out for individual debts.
- Set weekly or monthly top-up reminders from a goal. A deposit skips that period’s top-up reminder. Deadlines still apply. Goals due in the same minute share a notification. Choose **Remind me in an hour** to postpone a notification without changing the schedule.
- After an unusually long break, Android may show a reminder and one follow-up three days later. Returning to the app ends the sequence. You can mute these in the Android notification channel settings.

- Choose a default currency and a light, dark or system theme. The interface is available in English, Russian, German, French, Spanish, Portuguese (Brazil and Portugal), Turkish, Kazakh, Ukrainian, Polish, Italian, Indonesian, Hindi and Vietnamese.
- Protect access with a PIN and optionally enable biometric unlock.
- Back up your records and available goal photos to a JSON file or connect Google Drive for manual backups. You can preview a backup before it replaces your local records and undo the last restore.

The release build includes Yandex Mobile Ads and AppMetrica. [Privacy policy](docs/privacy_policy.html)

## Project structure

| Module | Responsibility |
| --- | --- |
| [app](app) | Jetpack Compose and Material 3 screens, typed Navigation Compose routes, ViewModels, Hilt dependency injection, notifications and Google Drive integration. |
| [domain](domain) | Kotlin/JVM models, repository interfaces and use cases, including repayment calculations and Excel export. |
| [data](data) | Room database and migrations, repository implementations and preferences. |

## Build and run

The `develop_main` build is configured as **4.6.6 (45)**. It supports Android 6.0 (API 23) and later, targets API 36 and uses the application ID `com.breckneck.debtbook`. [App build configuration](app/build.gradle)

Install JDK 17, Android SDK Platform 36 and Build Tools 36.0.0. Point `ANDROID_HOME` to the SDK, or set `sdk.dir` in the project's `local.properties` after cloning.

```bash
git clone --branch develop_main https://github.com/PavkaBrika/debtbookapp.git
cd debtbookapp
bash ./gradlew :app:assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/`. Run the `app` configuration from Android Studio or use `bash ./gradlew :app:installDebug` with a connected device. On Windows, use `gradlew.bat`.

In debug builds, open **Settings → Dev menu → Test notifications**. Allow notifications in Android, then tap a message to post it immediately or turn on the 15-second delay first. Test repeats also take 15 seconds. These timers stop if the process exits. To test grouped navigation, keep two unfinished goals in the ledger. **Clear test notifications and timers** leaves regular reminders alone.

Release builds require the existing release or upload signing key and an AppMetrica SDK key. [Release build and signing](docs/release-build.md)

## Tests and documentation

Before merging a PR, run the payment and analytics tests, debug build, unit tests and lint locally from the repository root. This requires Python 3.13 and the [Android build tools](docs/release-build.md).

```bash
./scripts/check-pr.sh
```

- [GitHub Actions workflow](.github/workflows/tests.yml)
- [Publish an in-app emergency notice](docs/emergency-notices.md)
- [Repayments and balance calculations](docs/r2-partial-repayments.md)
- [Due dates and reminder delivery](docs/r2-due-dates-reminders.md)
- [Local reminders implementation and verification](docs/plans/local-reminders-v2.md)
- [Google Play descriptions](docs/google-play-descriptions.md) and [screenshot galleries](design/google-play/screenshots/README.md)
