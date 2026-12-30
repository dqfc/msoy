# What games.sh and items.sh share: getting things from Three Rings' archive, and building them.
# Both set WORK, a folder for things that are only needed for now, and LOG.
SOURCES="$ROOT/portable/games/sources.txt"
FLEX="$TOOLS/flex"
# where fetch_libraries puts what the source code in the archive needs
LIBRARIES="$WORK/whirled-sdk/libraries/whirled/src/main/as,$WORK/whirled-sdk/contrib/src/as"
LIBRARIES="$LIBRARIES,$WORK/flashbang/src/main/as,$WORK/aspirin/src/main/as,$WORK/narya/src/main/as"

fetch () { # name: from one of the sources.txt files, into $WORK
    local commit address
    read -r _ commit address < <(cat "$SOURCES" "$ROOT/portable/sources.txt" | grep "^$1 ")
    local file="$RUN/downloads/sources/$1-$commit.tar.gz"
    if [ ! -f "$file" ]; then
        mkdir -p "$(dirname "$file")"
        curl -fsSL --retry 5 --retry-delay 5 --connect-timeout 20 -o "$file.part" "$address/$commit"
        mv "$file.part" "$file"
    fi
    mkdir "$WORK/$1"
    tar xzf "$file" -C "$WORK/$1" --strip-components=1
}

fetch_libraries () {
    local name
    for name in flashbang aspirin narya whirled-sdk; do fetch "$name"; done
}

fetch_archive () { # path..., into $WORK/projects; a path that ends in / is a folder
    # everything together is more than a gigabyte, so only get what we need
    local commit address
    read -r _ commit address < <(grep '^whirled-projects ' "$SOURCES")
    git init -q "$WORK/projects"
    cd "$WORK/projects"
    git remote add origin "$address"
    git config core.sparseCheckout true
    # older versions of git, such as Ubuntu 20.04's, need to be told that files may be missing at first
    git config core.repositoryFormatVersion 1
    git config extensions.partialClone origin
    printf '/%s\n' "$@" > .git/info/sparse-checkout
    git fetch -q --depth 1 --filter=blob:none origin "$commit"
    git checkout -q FETCH_HEAD
    cd "$ROOT"
    find "$WORK/projects" -name '*.as' -exec sed -i -f "$ROOT/portable/games/fixes.sed" {} +
}

compile () { # output main compiler-options...
    local output="$1" main="$2"
    shift 2
    "$JAVA" "${JAVA_OPTS[@]}" -Xmx1g -jar "$FLEX/lib/mxmlc.jar" "+flexlib=$FLEX/frameworks" "$@" \
        -output "$output" "$main"
}

compile_client () { # output main source-path
    compile "$1" "$2" -static-link-runtime-shared-libraries=true "-compiler.source-path=$3" \
        "-compiler.library-path+=$WORK/whirled-sdk/lib/corelib.swc,$WORK/whirled-sdk/lib/fl-components.swc,$ROOT/lib/tweener.swc"
}

prepare () { # makes $WORK, and has it removed when we're done
    [ -f "$RUN/built" ] || die "Please set up Whirled first: $MSOY setup"
    command -v git > /dev/null || die "Please install git first:" "" "    sudo apt install git"
    mkdir -p "$TMPDIR" "$LOGS" "$RUN/downloads/sources"
    rm -rf "${WORK:?}"
    mkdir "$WORK"
    trap 'rm -rf "${WORK:?}"' EXIT
    trap 'exit 1' INT TERM
}

quietly () { # function arguments...: what it says goes to $LOG, and RESULT is 0 if it worked
    # not with || or if, as bash would then carry on after a mistake
    set +e
    (set -e; "$@") >> "$LOG" 2>&1
    RESULT=$?
    set -e
}
