#!/bin/bash
# Sets up Whirled inside this folder. Run it again any time: after changing the address in
# whirled.conf, after updating the source code, or if it was interrupted.
#
#   msoy setup                                  asks a few questions
#   msoy setup ADDRESS EMAIL < password.txt     asks nothing
. "$(dirname "$0")/common.sh"
set -eu -o pipefail

[ "$(uname -s)-$(uname -m)" = Linux-x86_64 ] ||
    die "Sorry, for now Whirled only runs on Linux, on 64-bit Intel or AMD computers."
drop_root "$ROOT/portable/setup.sh" "$@"

missing=()
for tool in curl:curl tar:tar gzip:gzip perl:perl xz:xz-utils setsid:util-linux; do
    command -v "${tool%%:*}" > /dev/null || missing+=("${tool##*:}")
done
[ ${#missing[@]} = 0 ] ||
    die "A few standard programs are missing. Please install them and try again:" "" \
        "    sudo apt install ${missing[*]}"
[[ "$ROOT" =~ ^[A-Za-z0-9/._-]+$ ]] ||
    die "Please put Whirled in a folder without spaces or unusual characters in its path." \
        "It's now in: $ROOT"
if whirled_running; then die "Whirled is running. Please run this first: $MSOY stop"; fi

# external disks are often formatted for Windows, or set up so that programs can't run from them
mkdir -p "$RUN" "$TMPDIR" "$LOGS" 2>/dev/null ||
    die "I can't write in $ROOT as user $(id -un)."
chmod 700 "$RUN" 2>/dev/null || true
printf '#!/bin/sh\nexit 0\n' > "$TMPDIR/test"
chmod 700 "$TMPDIR/test" 2>/dev/null || true
if [ "$(stat -c %a "$TMPDIR/test")" != 700 ] || ! ln -sf test "$TMPDIR/link" 2>/dev/null; then
    die "This disk doesn't support Linux file permissions, which the database needs. That is" \
        "usual for disks formatted as exFAT, FAT or NTFS. Please use one formatted as ext4."
fi
"$TMPDIR/test" 2>/dev/null ||
    die "This disk is mounted with 'noexec', so programs can't run from it. To change that until" \
        "you restart:" "" \
        "    sudo mount -o remount,exec $(df --output=target "$ROOT" | tail -1)"
rm -f "${TMPDIR:?}/test" "${TMPDIR:?}/link"
if [ ! -f "$RUN/built" ] && [ "$(df -Pk "$ROOT" | awk 'NR==2 {print $4}')" -lt 2500000 ]; then
    die "Please free up some space on this disk first. Setup needs about 2.5 GB."
fi

# ask what we need to know, unless we already do
if [ ! -f "$CONF" ]; then
    address="${1:-}"
    if [ -z "$address" ]; then
        guess="$(hostname -I 2>/dev/null | awk '{print $1}')" || true
        say "What will people type to get here? This can be a name like whirled.example.com," \
            "or this computer's IP address."
        read -r -p "Address [${guess:-localhost}]: " address
        address="${address:-${guess:-localhost}}"
    fi
    [[ "$address" =~ ^(https?://)?[A-Za-z0-9.-]+(:[0-9]+)?/?$ ]] ||
        die "'$address' doesn't look like an address. Please run this again: $MSOY setup"
    [[ "$address" == http* || "$address" != *:* ]] ||
        die "Please leave out the port. You can change it in whirled.conf afterwards."
    sed "s|@ADDRESS@|$address|" "$ROOT/portable/whirled.conf.example" > "$CONF"
fi
load_settings
if [ ! -f "$RUN/admin-chosen" ]; then
    email="${2:-}"
    if [ -z "$email" ]; then
        say "" "Now your own account, which will be in charge of this server."
        read -r -p "Email address: " email
    fi
    [[ "$email" =~ ^[^@[:space:]]+@[^@[:space:]]+\.[^@[:space:]]+$ ]] ||
        die "'$email' doesn't look like an email address. Please run this again: $MSOY setup"
    if [ -t 0 ]; then
        read -r -s -p "Choose a password: " password; echo
        read -r -s -p "And once more: " again; echo
        [ "$password" = "$again" ] || die "Those weren't the same. Please run this again: $MSOY setup"
    else
        read -r password || [ -n "$password" ]
    fi
    [ ${#password} -ge 8 ] || die "Please use at least 8 characters. Then run this again: $MSOY setup"
    # the server creates this account when it first starts, and then deletes this file
    (umask 077; printf 'email = %s\npassword = %s\nname = Admin\n' \
        "${email//\\/\\\\}" "${password//\\/\\\\}" > "$RUN/first-admin.properties")
    unset password again
    touch "$RUN/admin-chosen"
fi

download () { # address file [checksum]
    [ ! -f "$2" ] || return 0
    mkdir -p "$(dirname "$2")"
    # Maven Central turns people away when they ask for many files in a row, so try its mirror too
    local central="https://repo1.maven.org/maven2/"
    local mirror="https://maven-central.storage-download.googleapis.com/maven2/"
    curl -fsSL --retry 2 --connect-timeout 20 -o "$2.part" "${1/#$central/$mirror}" 2>/dev/null ||
        curl -fsSL --retry 5 --retry-delay 10 --connect-timeout 20 -o "$2.part" "$1" ||
        die "I couldn't download $1" \
            "Is the internet connection OK? To carry on from here, run: $MSOY setup"
    if [ $# -gt 2 ] && ! echo "$3  $2.part" | sha256sum --check --status; then
        die "This download isn't what it should be, so I won't use it: $1"
    fi
    mv "$2.part" "$2"
}

unpack_tool () { # name file folder
    rm -rf "${TOOLS:?}/${1:?}"
    mkdir -p "$3"
    case "$1" in
        java) tar xzf "$2" -C "$3" --strip-components=1 ;;
        flex) (cd "$3" && "$TOOLS/java/bin/jar" -J-XX:-UsePerfData xf "$2") ;;
        ruffle)
            tar xzf "$2" -C "$3" --strip-components=1 --exclude='*.map'
            "$ROOT/portable/patch-ruffle.sh" "$3/ruffle.js" ;;
        thane) cp "$2" "$3/avmthane"; chmod 755 "$3/avmthane" ;;
        thanelib) cp "$2" "$3/thane.swc" ;;
        postgres)
            (cd "$3" && "$TOOLS/java/bin/jar" -J-XX:-UsePerfData xf "$2" && tar xJf postgres-linux-x86_64.txz &&
                rm postgres-linux-x86_64.txz) ;;
    esac
}

say "" "Downloading (about 400 MB the first time)"
while read -r sum name address; do
    case "$name" in
        tools/*)
            # tools are unpacked, and then we don't need the download any more
            tool="${name#tools/}"
            tool="${tool%%.*}"
            [ ! -f "$TOOLS/$tool/.$sum" ] || continue
            download "$address" "$RUN/downloads/$name" "$sum"
            unpack_tool "$tool" "$RUN/downloads/$name" "$TOOLS/$tool"
            touch "$TOOLS/$tool/.$sum"
            rm "$RUN/downloads/$name" ;;
        *)
            download "$address" "$LIBS/$name" "$sum" ;;
    esac
done < <(grep -E '^[0-9a-f]{64} ' "$ROOT/portable/downloads.txt")
[[ "$("$TOOLS/thane/avmthane" 2>&1 || true)" == *usage:* ]] ||
    die "The program that runs games doesn't start. Please install what it needs and try again:" "" \
        "    sudo apt install zlib1g libstdc++6"
# the server uses every library in there, so remove the ones that an update replaced
for library in "$LIBS"/*/*; do
    grep -qF " ${library#"$LIBS"/} " "$ROOT/portable/downloads.txt" || rm -f "$library"
done
while read -r name commit address; do
    download "$address/$commit" "$RUN/downloads/sources/$name-$commit.tar.gz"
done < <(grep -E '^[a-z-]+ [0-9a-f]{40} ' "$ROOT/portable/sources.txt")

say "Building (a few minutes)"
if ! "$ROOT/portable/build.sh" 2>&1 < /dev/null | tee "$LOGS/setup.log" |
        sed -u -n 's/^:: /    /p'; then
    die "That didn't work. The full story is in $LOGS/setup.log, which ends with:" "" \
        "$(tail -n 15 "$LOGS/setup.log")"
fi

if [ ! -f "$RUN/database-ready" ]; then
    say "Creating the database"
    [ -f "$RUN/server-secret" ] || (umask 077; random_secret > "$RUN/server-secret")
    if [ ! -f "$DB/PG_VERSION" ]; then
        (umask 077; random_secret > "$RUN/database-secret")
        "$TOOLS/postgres/bin/initdb" -D "$DB" -U whirled -E UTF8 --auth=scram-sha-256 \
            --pwfile="$RUN/database-secret" > "$LOGS/database-setup.log" 2>&1 ||
            die "The database couldn't be created:" "" "$(tail -n 10 "$LOGS/database-setup.log")"
    fi
    # Postgres comes without its usual command line client, but can do this by itself
    stop_database
    echo "CREATE DATABASE whirled;" | "$TOOLS/postgres/bin/postgres" --single -D "$DB" postgres \
        >> "$LOGS/database-setup.log" 2>&1
    touch "$RUN/database-ready"
fi

say "" "Whirled is ready. It uses $(du -sh "$ROOT" | cut -f1) of disk space." "" \
    "It will be at $SERVER_URL" "To start it, run: $MSOY start" ""
