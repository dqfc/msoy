#!/bin/bash
# Gets the latest version of Whirled and switches to it. If that doesn't work out, it goes back to
# the version you had. Whirled is away for a few minutes while this happens.
. "$(dirname "$0")/common.sh"
set -eu -o pipefail

UPDATE="$RUN/update" # only exists during an update; start.sh removes it when the new version runs

go_back () { # what went wrong
    trap - INT TERM
    local old rebuild=false
    old="$(cat "$UPDATE/from")"
    if [ -f "$UPDATE/built" ] || [ ! -f "$RUN/built" ] ||
            ! git diff --quiet "$old" HEAD -- portable/downloads.txt; then
        rebuild=true # it replaced something that the old version needs
    fi
    say "" "$1 Going back to the version you had."
    for log in setup whirled console; do
        cp "$LOGS/$log.log" "$LOGS/update-failed-$log.log" 2>/dev/null || true
    done
    portable/stop.sh > /dev/null || true
    git reset -q --keep "$old" ||
        die "I couldn't go back by myself. Your data is safe. To do it by hand, run:" "" \
            "    cd $ROOT" "    git reset --keep $old" "    $MSOY setup"
    if $rebuild; then
        # the new version may have changed the database in ways that the old one can't read
        if [ -d "$UPDATE/database" ]; then
            rm -rf "${DB:?}"
            mv "$UPDATE/database" "$DB"
        fi
        rm -f "$UPDATE/built"
        portable/setup.sh < /dev/null || die "I couldn't set up the old version again."
    fi
    if [ -f "$UPDATE/was-running" ]; then
        portable/start.sh || die "I couldn't start the old version again."
    fi
    rm -rf "${UPDATE:?}"
    die "The update didn't work, so you still have the version from before, with all your data." \
        "The details are in $LOGS/update-failed-*.log"
}

# this is a function so that bash reads all of it before git replaces this file
main () {
    [ -f "$RUN/built" ] || [ -f "$UPDATE/from" ] || die "Whirled isn't set up yet. Please run: $MSOY setup"
    cd "$ROOT"
    command -v git > /dev/null || die "Please install git first:" "" "    sudo apt install git"
    [ -e .git ] || die "This folder wasn't made with 'git clone', so I can't get updates for it."
    export GIT_TERMINAL_PROMPT=0

    if [ -f "$UPDATE/from" ]; then
        say "The last update was interrupted, so I'll finish that."
    else
        local new old needed
        new="$(git rev-parse --abbrev-ref '@{upstream}' 2>/dev/null)" ||
            die "I don't know where to get updates for this branch. To follow the main one, run:" \
                "" "    git checkout master"
        old="$(git rev-parse HEAD)"
        say "Looking for updates"
        git fetch -q || die "I couldn't look for updates. Is the internet connection OK?"
        if git merge-base --is-ancestor '@{upstream}' HEAD; then
            say "You already have the latest version."
            exit 0
        fi
        git merge-base --is-ancestor HEAD '@{upstream}' ||
            die "You have commits of your own, so I can't update by myself. To combine them, run:" \
                "" "    cd $ROOT" "    git merge $new" "    $MSOY setup"
        # for a copy of the database, and the build
        needed=$((1000000 + $(du -sk "$DB" | cut -f1)))
        [ "$(df -Pk "$ROOT" | awk 'NR==2 {print $4}')" -gt "$needed" ] ||
            die "Please free up some space on this disk first. The update needs $((needed / 1000)) MB."

        say "" "What's new:"
        git log --format='    %s' "HEAD..@{upstream}" | head -n 20
        say ""
        rm -rf "${UPDATE:?}"
        mkdir "$UPDATE"
        if whirled_running; then touch "$UPDATE/was-running"; fi
        echo "$old" > "$UPDATE/from"
        if ! git merge -q --ff-only '@{upstream}'; then
            rm -rf "${UPDATE:?}"
            die "You changed files that are also in the update, so I left everything as it was." \
                "To see your changes, run: git diff"
        fi
    fi
    trap 'printf "\n" >&2; die "The update was interrupted. To finish it, run: $MSOY update"' INT TERM

    portable/stop.sh
    if [ ! -d "$UPDATE/database" ]; then
        rm -rf "$UPDATE/database.part"
        cp -a "$DB" "$UPDATE/database.part"
        mv "$UPDATE/database.part" "$UPDATE/database"
    fi
    portable/setup.sh < /dev/null || go_back "The new version couldn't be set up."
    touch "$UPDATE/built"
    if [ -f "$UPDATE/was-running" ]; then
        portable/start.sh || go_back "The new version doesn't start."
    else
        rm -rf "${UPDATE:?}"
    fi
    say "" "Whirled is up to date."
    exit 0
}

[ ! -d "$RUN" ] || drop_root "$ROOT/portable/update.sh" "$@"
main "$@"
