#!/bin/bash
# Lists the items for the shop that Three Rings made, or downloads, builds and adds them.
# Usage: items.sh [add NAME...|add KIND...|add all]. They're described in portable/items.
. "$(dirname "$0")/common.sh"
set -eu -o pipefail

ITEMS="$ROOT/portable/items"
WORK="$RUN/items-build"
READY="$RUN/new-items"      # the server adds what's in here when it starts
LOG="$LOGS/items.log"
. "$ROOT/portable/archive.sh"

all_items () { grep -v '^#' "$ITEMS/items.txt" | cut -d '|' -f 1; }
all_rooms () { for file in "$ITEMS"/*.room; do basename "$file" .room; done; }
of_kind () { grep -v '^#' "$ITEMS/items.txt" | awk -F '|' -v kind="$1" '$2 == kind {print $1}'; }
has_item () { [[ "$1" =~ ^[a-z0-9-]+$ ]] && grep -q "^$1|" "$ITEMS/items.txt"; }
has_room () { [[ "$1" =~ ^[a-z0-9-]+$ ]] && [ -f "$ITEMS/$1.room" ]; }
room_items () { sed -n 's/^\(backdrop\|furni[0-9]*\) = [A-Z]*\/\([^ ]*\).*/\2/p' "$ITEMS/$1.room" | sort -u; }

show () { # title names...
    local title="$1" name line=""
    shift
    for name in "$@"; do
        if [ -f "$RUN/items/$name" ]; then name="$name*"; fi
        line="$line $name"
    done
    say "$title:"
    # shellcheck disable=SC2086 # we want the words
    printf '%s\n' $line | paste -s -d ' ' | fold -s -w 76 | sed 's/^/  /; s/ *$//'
    say ""
}

list () {
    say "These items by Three Rings can be added to the shop on your server:" ""
    # shellcheck disable=SC2046 # none of the names have spaces
    {
        show avatars $(of_kind AVATAR)
        show pets $(of_kind PET)
        show toys $(of_kind TOY)
        show furniture $(of_kind FURNITURE)
        show backdrops $(of_kind DECOR)
        show "lobby, the room where guests arrive, with everything in it" $(all_rooms)
    }
    if [ -d "$RUN/items" ]; then say "You have the ones with a * already." ""; fi
    say "To add some: $MSOY items add goth-girl pug" "To add one kind: $MSOY items add furniture" \
        "To add them all: $MSOY items add all"
}

fetch_items () { # item...
    local item file picture folders paths=() build=false
    for item in "$@"; do
        IFS='|' read -r _ _ _ _ file picture _ folders < <(grep "^$item|" "$ITEMS/items.txt")
        if [ -n "$picture" ]; then paths+=("$picture"); fi
        case "$file" in
            *.as)
                build=true
                paths+=("$(dirname "$file")/")
                for folder in $folders; do paths+=("$folder/"); done ;;
            *) paths+=("$file") ;;
        esac
    done
    if [ $build = true ]; then fetch_libraries; fi
    fetch_archive "${paths[@]}"
    # HashMap could have numbers as keys when this was made, and this is the one that still can
    if [ -d "$WORK/projects/toys/graffiti" ]; then
        find "$WORK/projects/toys/graffiti" -name '*.as' -exec sed -i 's/HashMap/DictionaryMap/g' {} +
    fi
}

build () { # item
    local kind coins name file picture description folders source media projects="$WORK/projects"
    local out="$WORK/ready/$1"
    IFS='|' read -r _ kind coins name file picture description folders < <(grep "^$1|" "$ITEMS/items.txt")
    mkdir -p "$out"
    case "$file" in
        *.as)
            media=media.swf
            source="${folders%% *}"
            compile_client "$out/$media" "$projects/$file" "$projects/${source:-$(dirname "$file")},$LIBRARIES" ;;
        *)
            media="media.${file##*.}"
            cp "$projects/$file" "$out/$media" ;;
    esac
    {
        printf '%s = %s\n' kind "$kind" coins "$coins" name "$name" description "$description" media "$media"
        if [ -n "$picture" ]; then printf 'picture = %s\n' "picture.${picture##*.}"; fi
        if [ -f "$ITEMS/$1.properties" ]; then cat "$ITEMS/$1.properties"; fi
    } > "$out/item.properties"
    if [ -n "$picture" ]; then cp "$projects/$picture" "$out/picture.${picture##*.}"; fi
}

hand_over () { # name: to the server
    mkdir -p "$READY"
    rm -rf "${READY:?}/$1"
    mv "$WORK/ready/$1" "$READY/$1"
}

add () { # name or kind...
    [ $# -gt 0 ] || die "Which items? To see them, run: $MSOY items"
    local word item items=() rooms=() failed=()
    for word in "$@"; do
        case "$word" in
            all) mapfile -t items < <(all_items); mapfile -t rooms < <(all_rooms) ;;
            avatars) mapfile -t -O ${#items[@]} items < <(of_kind AVATAR) ;;
            pets) mapfile -t -O ${#items[@]} items < <(of_kind PET) ;;
            toys) mapfile -t -O ${#items[@]} items < <(of_kind TOY) ;;
            furniture) mapfile -t -O ${#items[@]} items < <(of_kind FURNITURE) ;;
            backdrops) mapfile -t -O ${#items[@]} items < <(of_kind DECOR) ;;
            lobby) mapfile -t -O ${#rooms[@]} rooms < <(all_rooms) ;;
            *)
                if has_item "$word"; then
                    items+=("$word")
                elif has_room "$word"; then
                    rooms+=("$word")
                else
                    die "I don't know an item called '$word'. To see them, run: $MSOY items"
                fi ;;
        esac
    done
    # a room needs what's in it
    for word in ${rooms[@]+"${rooms[@]}"}; do mapfile -t -O ${#items[@]} items < <(room_items "$word"); done
    mapfile -t items < <(printf '%s\n' "${items[@]}" | awk '!seen[$0]++')
    prepare
    : > "$LOG"

    say "Downloading ${#items[@]} item$([ ${#items[@]} = 1 ] || echo s)"
    quietly fetch_items "${items[@]}"
    [ $RESULT = 0 ] || die "That didn't work. Is the internet connection OK?" "" "$(tail -n 5 "$LOG")"
    say "Getting them ready"
    for item in "${items[@]}"; do
        quietly build "$item"
        if [ $RESULT = 0 ]; then hand_over "$item"; else failed+=("$item"); fi
    done
    for word in ${rooms[@]+"${rooms[@]}"}; do
        mkdir -p "$WORK/ready/$word"
        { echo "kind = ROOM"; cat "$ITEMS/$word.room"; } > "$WORK/ready/$word/item.properties"
        hand_over "$word"
    done
    [ ${#failed[@]} = 0 ] || say "" "These couldn't be built: ${failed[*]}" "The full story is in $LOG"
    [ ${#failed[@]} -lt ${#items[@]} ]
}

case "${1:-}" in
    "") list ;;
    add) shift; add "$@" ;;
    *) die "I don't know 'items $1'. To see what there is, run: $MSOY items" ;;
esac
