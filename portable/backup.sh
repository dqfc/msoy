#!/bin/bash
# Saves everything that isn't part of the program in one file: accounts, rooms, uploads, settings.
. "$(dirname "$0")/common.sh"
set -eu -o pipefail

[ -f "$RUN/built" ] || die "Whirled isn't set up yet, so there's nothing to back up."
name="whirled-$(date +%F-%H%M).tar.gz"
file="${1:-$ROOT/backups/$name}"
if [ $# = 0 ]; then mkdir -p "$ROOT/backups"; fi
if [ -d "$file" ]; then file="${file%/}/$name"; fi
file="$(realpath -m -- "$file")"
[ ! -e "$file" ] || die "There's already a file called $file"
umask 077 # it has everyone's data in it
{ : > "$file.part"; } 2>/dev/null || die "I can't write to $(dirname "$file")"

was_running=false
finish () {
    rm -f "$file.part"
    if $was_running; then was_running=false; "$ROOT/portable/start.sh"; fi
}
trap finish EXIT
trap 'exit 1' INT TERM
# a copy of a database that's in use may not work
if whirled_running; then was_running=true; fi
"$ROOT/portable/stop.sh"

say "Making the backup"
cd "$ROOT"
added=() # which ones were added with msoy games and msoy items
for folder in run/games run/items; do if [ -d $folder ]; then added+=($folder); fi; done
# some media comes with Whirled itself, and shouldn't replace that of a newer version
{ git ls-files pages/media 2>/dev/null || true; echo pages/media/MediaStub.swf; } > "$TMPDIR/not-ours"
tar czf "$file.part" --anchored --no-wildcards --exclude-from="$TMPDIR/not-ours" \
    whirled.conf ${added[@]+"${added[@]}"} run/server-secret run/database-secret run/database pages/media ||
    die "The backup didn't work. Is there enough space on that disk?"
mv "$file.part" "$file"
say "" "The backup is in $file ($(du -h "$file" | cut -f1))." \
    "It has everyone's data in it, so keep it to yourself."
case "$file" in "$ROOT"/*) say "Please copy it to another disk, in case something happens to this one." ;; esac
say ""
