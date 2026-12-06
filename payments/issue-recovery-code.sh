#!/bin/sh
set -eu

service_dir=/opt/aftersum-payments-live
exec systemd-run --quiet --collect --wait --pipe --uid=aftersum-paylive \
    --property=EnvironmentFile=/etc/aftersum-payments/live.env \
    --working-directory="$service_dir/payments" \
    "$service_dir/venv/bin/flask" --app 'service:create_app()' issue-recovery-code "$@"
