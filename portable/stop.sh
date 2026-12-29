#!/bin/bash
# Stops Whirled. Nothing is lost: starting it again picks up where you left off.
. "$(dirname "$0")/common.sh"
set -eu -o pipefail
[ -d "$RUN" ] || die "Whirled isn't set up yet, so it isn't running either."
drop_root "$ROOT/portable/stop.sh" "$@"

if whirled_running; then
    printf 'Stopping Whirled'
    kill "$(cat "$RUN/whirled.pid")"
    for _ in $(seq 60); do
        whirled_running || break
        printf .
        sleep 1
    done
    printf '\n'
    whirled_running && die "Whirled is taking very long to stop. Please try again in a minute."
fi
[ -x "$TOOLS/postgres/bin/pg_ctl" ] && stop_database
say "Whirled is stopped."
