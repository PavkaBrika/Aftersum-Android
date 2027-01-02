#!/bin/bash
# Test emulator only. Use distinct IDs for distinct payments, reuse one for updates.
set -eu
serial=${1:?Specify dedicated emulator serial}
[[ "$serial" == emulator-[0-9]* ]] || { echo "Emulator only" >&2; exit 1; }
sdk=${ANDROID_HOME:-$HOME/Library/Android/sdk}
bt=$sdk/build-tools/36.0.0
jar=$sdk/platforms/android-36/android.jar
source_dir=$(cd "$(dirname "$0")/fixtures/bank" && pwd)
device=("$sdk/platform-tools/adb" -s "$serial")
if [[ ${2:-install} == install ]]; then
    temp=$(mktemp -d)
    trap 'rm -r "$temp"' EXIT
    cd "$temp"
    "$bt/aapt2" link -I "$jar" --manifest "$source_dir/AndroidManifest.xml" -o sender.apk
    javac -source 8 -target 8 -bootclasspath "$jar" -encoding UTF-8 -d . "$source_dir/Example.java" "$source_dir/Statement.java"
    "$bt/d8" --lib "$jar" --min-api 23 com/breckneck/bankfixture/*.class
    zip -q sender.apk classes.dex
    "$bt/zipalign" -f 4 sender.apk aligned.apk
    "$bt/apksigner" sign --ks "$HOME/.android/debug.keystore" --ks-key-alias androiddebugkey --ks-pass pass:android aligned.apk
    "${device[@]}" install -r -g aligned.apk
elif [[ "$2" == share ]]; then
    "${device[@]}" shell am start -n com.breckneck.bankfixture/.Example --ez share true
else
    [[ "$2" =~ ^[0-9]{1,8}$ && "${3:-1}" =~ ^[0-9]{1,8}$ ]] || exit 1
    "${device[@]}" shell am start -n com.breckneck.bankfixture/.Example --ei amount "$2" --ei id "${3:-1}"
fi
