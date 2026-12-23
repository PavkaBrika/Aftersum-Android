#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/../.."
mkdir -p build/wave-2-tests/{app,data}
tests=()
# Reuse device assertions without putting JVM runner annotations in androidTest.
for test in PersonDebtStatementTest DeviceCurrencyTest FinanceCategoryRoomTest PartialRepaymentRoomTest FinanceCsvTransactionTest; do
    src=$(find app/src/androidTest data/src/androidTest -name "$test.kt")
    [[ -f "$src" ]]
    awk '
        /^class .*Test \{/ {
            print "@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)"
            if (/DeviceCurrencyTest|PersonDebtStatementTest/) {
                print "@org.robolectric.annotation.Config(sdk = [23, 33], application = android.app.Application::class)"
            } else {
                print "@org.robolectric.annotation.Config(sdk = [33], application = android.app.Application::class)"
                print "@org.robolectric.annotation.LooperMode(org.robolectric.annotation.LooperMode.Mode.INSTRUMENTATION_TEST)"
            }
        }
        # API 23 ShadowNativePluralRules ignores the active locale.
        /@Test fun daysAndOperations/ {print "    @org.robolectric.annotation.Config(sdk = [33])"}
        {print}
    ' "$src" > "build/wave-2-tests/${src%%/*}/$test.kt"
    if [[ "$src" == app/* ]]; then tests+=(--tests "*.$test"); fi
done
bash gradlew -I scripts/localization/check-wave-2.gradle \
    :app:testDebugUnitTest "${tests[@]}" --tests '*.WaveTwo*Test' \
    :data:testDebugUnitTest --tests '*.DeviceCurrencyTest' --continue "$@"
