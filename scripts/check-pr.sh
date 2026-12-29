#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

if [[ "$(uname)" == Darwin ]]; then
  JAVA_HOME=$(/usr/libexec/java_home -F -v 17)
  export JAVA_HOME
fi

venv=build/pr-venv
python3.13 -m venv "$venv"
python="$venv/bin/python"
"$python" -m pip install --disable-pip-version-check -r payments/requirements.txt
"$python" -m unittest discover -s payments -v
"$python" -m unittest discover -s scripts -p 'test_paywall_report.py' -v

bash ./gradlew :app:assembleDebug :domain:test :data:test :app:testDebugUnitTest :app:lintDebug --continue
