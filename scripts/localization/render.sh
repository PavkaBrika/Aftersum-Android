#!/usr/bin/env bash
# Run only the selected Android tests in a temporary Robolectric source set.
set -eu
cd "$(dirname "$0")/../.."
temp=$(mktemp -d)
trap 'rm -rf "$temp"' EXIT
mkdir -p "$temp/app" "$temp/data"
tests=()
for test in PersonDebtStatementTest DeviceCurrencyTest FinanceCategoryRoomTest PartialRepaymentRoomTest FinanceCsvTransactionTest BackupRoomTest PurchaseOfferTest; do
    src=$(find app/src/androidTest data/src/androidTest -name "$test.kt")
    sdk='33'
    mode=''
    case "$test" in
        DeviceCurrencyTest|PersonDebtStatementTest) sdk='23, 33' ;;
        *RoomTest|FinanceCsvTransactionTest) mode='@org.robolectric.annotation.LooperMode(org.robolectric.annotation.LooperMode.Mode.INSTRUMENTATION_TEST)' ;;
    esac
    # Robolectric's API 23 ShadowNativePluralRules ignores the locale. Leave
    # the real device tests intact and run the plural assertions on API 33 here.
    awk -v sdk="$sdk" -v mode="$mode" '
        # The exporter runs before the importer. Only the file survives the
        # sandbox reset. The second test uses a different resource locale.
        /^class BackupRoomTest/ {
            print "@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)"
        }
        /r1b-portable-backup.json/ {
            print "            File(System.getProperty(\"waveBackup\")).writeText(portable)"
        }
        /@Test fun portableFixtureCanBeRead/ {
            print "    @org.robolectric.annotation.Config(qualifiers = \"pl-rPL\")"
            print
            print "        val file = File(System.getProperty(\"waveBackup\"))"
            print "        assertTrue(file.isFile)"

            next
        }
        /val fixtureUri = InstrumentationRegistry/ {
            print "        val fixtureUri = Uri.fromFile(file).toString()"
            next
        }
        /^class .*Test \{/ {
            print "@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)"
            print "@org.robolectric.annotation.Config(sdk = [" sdk "], application = android.app.Application::class)"
            if (mode) print mode
        }
        /@Test fun daysAndOperations/ {print "    @org.robolectric.annotation.Config(sdk = [33])"}
        # The headless window has no system focus. Model a foreground screen.
        /CompositionLocalProvider\(LocalContext provides context\)/ {
            print "            val window = androidx.compose.ui.platform.LocalWindowInfo.current"
            print "            val focused = object : androidx.compose.ui.platform.WindowInfo by window {"
            print "                override val isWindowFocused = true"
            print "            }"
            sub(/LocalContext provides context/, "LocalContext provides context, androidx.compose.ui.platform.LocalWindowInfo provides focused")
        }
        /compose.waitUntil.*events.isNotEmpty/ {
            print "        compose.mainClock.advanceTimeBy(2000)"
            print "        compose.waitForIdle()"
        }
        {print}
    ' "$src" > "$temp/${src%%/*}/$test.kt"
    if [[ "$src" == app/* ]]; then tests+=(--tests "*.$test"); fi
done
bash gradlew -I scripts/localization/render.gradle -PwaveTests="$temp" \
    :app:testDebugUnitTest "${tests[@]}" --tests '*.CardTest' --tests '*.SeriesTest' \
    :data:testDebugUnitTest --tests '*.DeviceCurrencyTest' --continue "$@"
