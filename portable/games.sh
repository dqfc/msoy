#!/bin/bash
# Lists the games that Three Rings made for Whirled, or downloads, builds and adds them.
# Usage: games.sh [add NAME...|add all]. The games are described in portable/games.
. "$(dirname "$0")/common.sh"
set -eu -o pipefail

GAMES="$ROOT/portable/games"
WORK="$RUN/games-build"
READY="$RUN/new-games"      # the server adds what's in here when it starts
FLEX="$TOOLS/flex"
LOG="$LOGS/games.log"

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

fetch () { # name: from sources.txt, into $WORK
    local commit address
    read -r _ commit address < <(cat "$GAMES/sources.txt" "$ROOT/portable/sources.txt" | grep "^$1 ")
    local file="$RUN/downloads/sources/$1-$commit.tar.gz"
    if [ ! -f "$file" ]; then
        mkdir -p "$(dirname "$file")"
        curl -fsSL --retry 5 --retry-delay 5 --connect-timeout 20 -o "$file.part" "$address/$commit"
        mv "$file.part" "$file"
    fi
    mkdir "$WORK/$1"
    tar xzf "$file" -C "$WORK/$1" --strip-components=1
}

fetch_games () { # game...
    # everything together is more than a gigabyte, so only get what we need
    local commit address game
    read -r _ commit address < <(grep '^whirled-projects ' "$GAMES/sources.txt")
    git init -q "$WORK/projects"
    cd "$WORK/projects"
    git remote add origin "$address"
    git config core.sparseCheckout true
    # older versions of git, such as Ubuntu 20.04's, need to be told that files may be missing at first
    git config core.repositoryFormatVersion 1
    git config extensions.partialClone origin
    for game in "$@"; do echo "/games/$(field "$game" folder)/"; done > .git/info/sparse-checkout
    git fetch -q --depth 1 --filter=blob:none origin "$commit"
    git checkout -q FETCH_HEAD
    cd "$ROOT"
    find "$WORK/projects/games" -name '*.as' -exec sed -i -f "$GAMES/fixes.sed" {} +
    # this file's name differs from what's in it, which only matters on Linux
    local tangled="$WORK/projects/games/tangleword"
    if [ -f "$tangled/TanglewordError.as" ]; then mv "$tangled/TanglewordError.as" "$tangled/TangleWordError.as"; fi
}

compile () { # output main compiler-options...
    local output="$1" main="$2"
    shift 2
    "$JAVA" "${JAVA_OPTS[@]}" -Xmx1g -jar "$FLEX/lib/mxmlc.jar" "+flexlib=$FLEX/frameworks" "$@" \
        -output "$output" "$main"
}

build () { # game
    local folder path source out="$WORK/ready/$1" client server icon pack
    folder="$WORK/projects/games/$(field "$1" folder)"
    source="$folder/$(field "$1" source)"
    client="$(field "$1" client)"
    server="$(field "$1" server)"
    icon="$(field "$1" icon)"
    mkdir -p "$out"
    path="$source,$WORK/whirled-sdk/libraries/whirled/src/main/as,$WORK/whirled-sdk/contrib/src/as"
    path="$path,$WORK/flashbang/src/main/as,$WORK/aspirin/src/main/as,$WORK/narya/src/main/as"
    compile "$out/client.swf" "$folder/$client" -static-link-runtime-shared-libraries=true \
        "-compiler.source-path=$path" \
        "-compiler.library-path+=$WORK/whirled-sdk/lib/corelib.swc,$WORK/whirled-sdk/lib/fl-components.swc,$ROOT/lib/tweener.swc"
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
    [ -f "$RUN/built" ] || die "Please set up Whirled first: $MSOY setup"
    [ $# -gt 0 ] || die "Which games? To see them, run: $MSOY games"
    command -v git > /dev/null || die "Please install git first:" "" "    sudo apt install git"
    local game games=("$@") failed=()
    if [ "$*" = all ]; then mapfile -t games < <(all_games); fi
    for game in "${games[@]}"; do
        [[ "$game" =~ ^[a-z-]+$ ]] && [ -f "$GAMES/$game.properties" ] ||
            die "I don't know a game called '$game'. To see them, run: $MSOY games"
    done
    mkdir -p "$TMPDIR" "$LOGS" "$RUN/downloads/sources"
    rm -rf "${WORK:?}"
    mkdir "$WORK"
    trap 'rm -rf "${WORK:?}"' EXIT
    trap 'exit 1' INT TERM

    say "Downloading the source code of the games"
    # not with || or if, as bash would then carry on after a mistake
    set +e
    (set -e; for name in flashbang aspirin narya whirled-sdk; do fetch "$name"; done
        fetch_games "${games[@]}"
        sed "s|@flex_sdk_dir@|$FLEX|" "$ROOT/etc/thane-config.xml.in" > "$WORK/thane-config.xml") > "$LOG" 2>&1
    local result=$?
    set -e
    [ $result = 0 ] || die "That didn't work. Is the internet connection OK?" "" "$(tail -n 5 "$LOG")"
    for game in "${games[@]}"; do
        say "Building $(field "$game" name)"
        set +e
        (set -e; build "$game") >> "$LOG" 2>&1
        result=$?
        set -e
        if [ $result = 0 ]; then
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
