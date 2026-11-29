#!/bin/bash
set -euo pipefail
umask 077

if [[ "$(id -un)" != vipi || "$(hostname)" != fallsoft-production-20261106 ]]; then
    exit 2
fi
case_dir=/var/lib/vipi-group-physical-20261129
source_dir=/srv/fallsoft/staging/vipi-group-physical-20261129
[[ "$(find /sys/class/net -mindepth 1 -maxdepth 1 -printf '%f\n')" == lo ]]
[[ -O "$case_dir" && ! -L "$case_dir" && ! -e "$case_dir/intent" ]]
printf 'Original disposable group benchmark\n' > "$case_dir/intent"
mkdir -m 700 "$case_dir/socket"

pg=/usr/lib/postgresql/16/bin
"$pg/initdb" -D "$case_dir/pg" --auth=trust --no-locale > "$case_dir/init.log"
"$pg/pg_ctl" -D "$case_dir/pg" -l "$case_dir/postgres.log" \
    -o "-h '' -k $case_dir/socket -p 45532 -c max_connections=160" -w start
trap '"$pg/pg_ctl" -D "$case_dir/pg" -m fast -w stop' EXIT
export GROUP_TEST_DB="postgresql+asyncpg://vipi@/vipi_group_load?host=$case_dir/socket&port=45532"
export PYTHONPATH="$source_dir/source:/opt/vipi-canonical-business-20261128-r01/runtime/deps"
export PYTHONDONTWRITEBYTECODE=1
"$pg/createdb" -h "$case_dir/socket" -p 45532 vipi_group_load
/usr/bin/python3 "$source_dir/group_fanout.py" \
    --groups 192 --members 16 --rate 8 --seconds 60 --legacy-every 5 --gateway-workers 2
"$pg/dropdb" -h "$case_dir/socket" -p 45532 vipi_group_load
"$pg/createdb" -h "$case_dir/socket" -p 45532 vipi_group_load
/usr/bin/python3 "$source_dir/group_fanout.py" \
    --groups 192 --members 16 --rate 12 --seconds 60 --gateway-workers 2
printf 'Complete\n' > "$case_dir/complete"
