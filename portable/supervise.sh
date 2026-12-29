#!/bin/bash
# Keeps the Whirled server running. Started by start.sh; not meant to be run by hand.
. "$(dirname "$0")/common.sh"
cd "$ROOT" || exit 1

# when stop.sh asks us to finish, let the server finish first
trap 'stopping=1; kill "$child" 2>/dev/null' TERM INT
failures=0
while [ -z "$stopping" ]; do
    started=$SECONDS
    "$JAVA" "${JAVA_OPTS[@]}" "$@" >> "$LOGS/console.log" 2>&1 &
    child=$!
    while kill -0 "$child" 2>/dev/null; do wait "$child"; done
    [ -n "$stopping" ] && break

    # it's fine for the server to restart now and then, but not to do nothing else
    if [ $((SECONDS - started)) -lt 60 ]; then failures=$((failures + 1)); else failures=0; fi
    if [ $failures -ge 5 ]; then
        echo "$(date): the server keeps stopping right after it starts, giving up" \
            >> "$LOGS/console.log"
        break
    fi
    sleep 5
done
rm -f "$RUN/whirled.pid"
