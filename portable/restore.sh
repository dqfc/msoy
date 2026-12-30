#!/bin/bash
# Puts back what backup.sh saved. The current data is set aside, not deleted.
. "$(dirname "$0")/common.sh"
set -eu -o pipefail

[ $# = 1 ] || die "Which backup? Please run: $MSOY restore FILE"
[ -f "$1" ] || die "There's no file called $1"
file="$(realpath -- "$1")"
aside="$RUN/before-restore"
new="$RUN/restore"

umask 077
mkdir -p "$RUN" "$TMPDIR" "$LOGS"
say "Checking the backup"
rm -rf "${new:?}"
mkdir "$new"
trap 'rm -rf "${new:?}"' EXIT
trap 'exit 1' INT TERM
tar xzf "$file" -C "$new" --no-same-owner whirled.conf run/server-secret run/database-secret \
    run/database pages/media 2> "$TMPDIR/restore.log" ||
    die "I couldn't unpack this. Is it a backup made by Whirled, and is there enough space on this disk?" \
        "" "$(tail -n 3 "$TMPDIR/restore.log")"
# older backups don't have this
tar xzf "$file" -C "$new" --no-same-owner run/games 2>/dev/null || true
tar xzf "$file" -C "$new" --no-same-owner run/items 2>/dev/null || true
[ -f "$new/run/database/PG_VERSION" ] || die "There's no database in this backup."

if [ -d "$DB" ] || [ -f "$CONF" ]; then
    say "" "This replaces all accounts, rooms, messages and settings with those from the backup." \
        "What you have now moves to $aside"
    [ ! -e "$aside" ] || say "That replaces what was set aside by an earlier restore."
    if [ -t 0 ]; then
        read -r -p "Are you sure? [y/N] " answer
        case "$answer" in [Yy]*) ;; *) die "I left everything as it was." ;; esac
    fi
fi
was_running=false
if whirled_running; then was_running=true; fi
"$ROOT/portable/stop.sh"

# from here on, don't stop halfway
trap '' INT TERM
rm -rf "${aside:?}"
mkdir -p "$aside/run" "$ROOT/pages/media"
for item in whirled.conf run/server-secret run/database-secret run/database run/games run/items \
        run/first-admin.properties; do
    [ ! -e "$ROOT/$item" ] || mv "$ROOT/$item" "$aside/$item"
    [ ! -e "$new/$item" ] || mv "$new/$item" "$ROOT/$item"
done
chmod 644 "$CONF"
umask 022
# uploads are named after what's in them, so these can't get in the way of others
cp -R "$new/pages/media/." "$ROOT/pages/media/"
touch "$RUN/admin-chosen" "$RUN/database-ready"
rm -rf "${new:?}"
trap - EXIT INT TERM

load_settings
if [ "$(cat "$RUN/built" 2>/dev/null)" != "$(built_in_settings)" ]; then
    "$ROOT/portable/setup.sh" < /dev/null
fi
if $was_running; then
    "$ROOT/portable/start.sh"
    say "" "Everything from the backup is back."
else
    say "" "Everything from the backup is back. To start Whirled, run: $MSOY start"
fi
