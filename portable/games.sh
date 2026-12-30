#!/bin/bash
# Lists the games that Three Rings made for Whirled, or downloads, builds and adds them.
# Usage: games.sh [add NAME...|add all]. The games are described in portable/games.
. "$(dirname "$0")/common.sh"
set -eu -o pipefail

GAMES="$ROOT/portable/games"
WORK="$RUN/games-build"
READY="$RUN/new-games"      # the server adds what's in here when it starts
LOG="$LOGS/games.log"
. "$ROOT/portable/archive.sh"

field () { sed -n "s/^$2 = //p" "$GAMES/$1.properties"; } # game name-of-field
all_games () { for file in "$GAMES"/*.properties; do basename "$file" .properties; done; }

list () {
    say "These games by Three Rings can be added to your server:" ""
    local game note
    for game in $(all_games); do
        note=""
        if [ -f "$RUN/games/$game" ]; then note="  (you have this one)"; fi
        printf '  %-18s %s player%s%s\n' "$game" "$(field "$game" players)" \
            "$([ "$(field "$game" players)" = 1 ] || echo s)" "$note"
        printf '  %-18s %s\n' "" "$(field "$game" description)"
    done
    say "" "To add some: $MSOY games add corpse-craft reversi" "To add them all: $MSOY games add all"
}

fetch_games () { # game...
    local game folders=()
    fetch_libraries
    for game in "$@"; do folders+=("games/$(field "$game" folder)/"); done
    fetch_archive "${folders[@]}"
    # this file's name differs from what's in it, which only matters on Linux
    local tangled="$WORK/projects/games/tangleword"
    if [ -f "$tangled/TanglewordError.as" ]; then mv "$tangled/TanglewordError.as" "$tangled/TangleWordError.as"; fi
    sed "s|@flex_sdk_dir@|$FLEX|" "$ROOT/etc/thane-config.xml.in" > "$WORK/thane-config.xml"
}

build () { # game
    local folder path source out="$WORK/ready/$1" client server icon pack
    folder="$WORK/projects/games/$(field "$1" folder)"
    source="$folder/$(field "$1" source)"
    client="$(field "$1" client)"
    server="$(field "$1" server)"
    icon="$(field "$1" icon)"
    mkdir -p "$out"
    path="$source,$LIBRARIES"
    compile_client "$out/client.swf" "$folder/$client" "$path"
    if [ -n "$server" ]; then
        compile "$WORK/$1-server.swf" "$folder/$server" "-load-config=$WORK/thane-config.xml" \
            "-compiler.source-path=$ROOT/src/thane,$path" \
            "-compiler.external-library-path=$TOOLS/thanelib/thane.swc"
        "$JAVA" "${JAVA_OPTS[@]}" -cp "$ROOT/lib/swfutils-ooo.jar:$ROOT/lib/asc.jar:$ROOT/lib/flexTasks.jar" \
            flash.swf.tools.SwfxPrinter -dump "$out/server.abc" "$WORK/$1-server.swf" > /dev/null
        [ -s "$out/server.abc" ]
    fi
    if [ -n "$icon" ]; then cp "$folder/$icon" "$out/icon.png"; fi
    for pack in $(field "$1" packs); do cp "$folder/${pack#*=}" "$out/${pack%%=*}.${pack##*.}"; done
    cp "$GAMES/$1.properties" "$out/game.properties"
}

add () { # game...
    [ $# -gt 0 ] || die "Which games? To see them, run: $MSOY games"
    local game games=("$@") failed=()
    if [ "$*" = all ]; then mapfile -t games < <(all_games); fi
    for game in "${games[@]}"; do
        [[ "$game" =~ ^[a-z-]+$ ]] && [ -f "$GAMES/$game.properties" ] ||
            die "I don't know a game called '$game'. To see them, run: $MSOY games"
    done
    prepare
    : > "$LOG"

    say "Downloading the source code of the games"
    quietly fetch_games "${games[@]}"
    [ $RESULT = 0 ] || die "That didn't work. Is the internet connection OK?" "" "$(tail -n 5 "$LOG")"
    for game in "${games[@]}"; do
        say "Building $(field "$game" name)"
        quietly build "$game"
        if [ $RESULT = 0 ]; then
            mkdir -p "$READY"
            rm -rf "${READY:?}/$game"
            mv "$WORK/ready/$game" "$READY/$game"
        else
            failed+=("$game")
        fi
    done
    [ ${#failed[@]} = 0 ] || say "" "These couldn't be built: ${failed[*]}" "The full story is in $LOG"
    [ ${#failed[@]} -lt ${#games[@]} ]
}

case "${1:-}" in
    "") list ;;
    add) shift; add "$@" ;;
    *) die "I don't know 'games $1'. To see what there is, run: $MSOY games" ;;
esac
