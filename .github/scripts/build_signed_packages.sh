#!/usr/bin/env bash
set -euo pipefail

umask 077
export SIMPLEDEBT_KEYSTORE_FILE="$RUNNER_TEMP/upload.keystore"
trap 'rm -f "$SIMPLEDEBT_KEYSTORE_FILE"' EXIT
printf '%s' "$KEYSTORE_BASE64" | base64 --decode > "$SIMPLEDEBT_KEYSTORE_FILE"
unset KEYSTORE_BASE64
keytool -exportcert -keystore "$SIMPLEDEBT_KEYSTORE_FILE" -storepass:env SIMPLEDEBT_KEYSTORE_PASSWORD -alias "$SIMPLEDEBT_KEY_ALIAS" > "$RUNNER_TEMP/expected.der"
args=("-PsimpleDebtPaymentsUrl=$PAYMENTS_URL" "-PsimpleDebtDistribution=$DISTRIBUTION" --no-daemon)
tasks=(:app:bundleRelease)
if [[ "$DISTRIBUTION" == rustore ]]; then
  tasks+=(:app:assembleRelease)
fi
bash ./gradlew "${tasks[@]}" "${args[@]}"
shopt -s nullglob
bundles=(app/build/outputs/bundle/release/*.aab)
[[ ${#bundles[@]} == 1 ]]
aab=${bundles[0]}
jarsigner -J-Duser.language=en -verify "$aab" > "$RUNNER_TEMP/bundle-verify.txt"
grep -Fq 'jar verified.' "$RUNNER_TEMP/bundle-verify.txt"
keytool -printcert -rfc -jarfile "$aab" | openssl x509 -outform DER > "$RUNNER_TEMP/actual.der"
cmp "$RUNNER_TEMP/expected.der" "$RUNNER_TEMP/actual.der"
if [[ "$DISTRIBUTION" == rustore ]]; then
  apks=(app/build/outputs/apk/release/*.apk)
  [[ ${#apks[@]} == 1 ]]
  apksigner="$ANDROID_HOME/build-tools/36.0.0/apksigner"
  "$apksigner" verify --print-certs "${apks[0]}" > "$RUNNER_TEMP/verify.txt"
  openssl dgst -sha256 -r "$RUNNER_TEMP/expected.der" | cut -d ' ' -f1 > "$RUNNER_TEMP/expected.sha256"
  sed -n 's/^Signer #1 certificate SHA-256 digest: //p' "$RUNNER_TEMP/verify.txt" > "$RUNNER_TEMP/actual.sha256"
  cmp "$RUNNER_TEMP/expected.sha256" "$RUNNER_TEMP/actual.sha256"
fi
