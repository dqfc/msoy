# Shared by setup.sh, start.sh, stop.sh and update.sh. Everything we create lives inside the Whirled folder:
# nothing is installed on the system, and /tmp and your home folder are left alone.

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd -P)"
CONF="$ROOT/whirled.conf"
RUN="$ROOT/run"             # everything that isn't source code
TOOLS="$RUN/tools"          # java, postgres and the flash compiler
LIBS="$RUN/libs"            # libraries
LOGS="$RUN/logs"
DB="$RUN/database"          # accounts, rooms, items: back this up, and pages/media too
DIST="$ROOT/dist"           # the compiled server

# programs that we run must keep their temporary files in here too
export TMPDIR="$RUN/tmp"
export LC_ALL=C
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS CLASSPATH
JAVA="$TOOLS/java/bin/java"
JAVA_OPTS=(-Djava.awt.headless=true "-Djava.io.tmpdir=$TMPDIR" "-Duser.home=$TMPDIR"
           "-Djava.util.prefs.userRoot=$TMPDIR" -XX:-UsePerfData)

say () { printf '%s\n' "$@"; }
die () { printf '\n' >&2; printf '%s\n' "$@" '' >&2; exit 1; }

# Postgres refuses to run as root, and a server on the internet shouldn't anyway. If root starts us
# but somebody else owns this folder, carry on as them.
drop_root () { # script arguments...
    [ "$(id -u)" = 0 ] || return 0
    local owner
    owner="$(stat -c %U "$ROOT")"
    if [ "$owner" = root ] || [ "$owner" = UNKNOWN ]; then
        die "Whirled can't run as root. Give this folder to a normal user, for example:" "" \
            "    sudo adduser --disabled-password --gecos '' whirled" \
            "    sudo chown -R whirled '$ROOT'" "" \
            "and then run the same command again."
    fi
    exec setpriv --reuid="$owner" --regid="$(id -g "$owner")" --init-groups \
        env HOME="$RUN" "$@"
}

# Sets the settings from whirled.conf, or their defaults.
load_settings () {
    ADDRESS=""
    HTTP_PORT=8080
    WORLD_PORT=47624
    WEB_SOCKET_PORT=47680
    DATABASE_PORT=47654
    MEMORY=512M
    OPEN_FLASH_UPLOADS=false
    CAPTCHA=true
    DISCORD_ID=""
    DISCORD_SECRET=""
    MAIL_SERVER=""
    MAIL_FROM=""
    # shellcheck disable=SC1090
    [ -f "$CONF" ] && . "$CONF"

    # the address may be a plain name, or a whole URL if there's a web server in front of us
    case "$ADDRESS" in
        http://*|https://*) SERVER_URL="${ADDRESS%/}/" ;;
        *) SERVER_URL="http://$ADDRESS:$HTTP_PORT/" ;;
    esac
    SERVER_HOST="${SERVER_URL#*://}"
    SERVER_HOST="${SERVER_HOST%%[:/]*}"
    [ -n "$MAIL_FROM" ] || MAIL_FROM="Whirled <whirled@$SERVER_HOST>"
}

# The settings that end up inside the web pages and the Flash client.
built_in_settings () {
    printf '%s\n' "$SERVER_URL" "$SERVER_HOST" "$WORLD_PORT" "$WEB_SOCKET_PORT"
}

# Prints a password that nobody has to remember.
random_secret () { head -c 24 /dev/urandom | od -An -tx1 | tr -d ' \n'; }

# Is the process whose id is in this file alive, and does it still look like ours?
is_running () { # pidfile text
    local pid
    pid="$(cat "$1" 2>/dev/null)" || return 1
    [ -n "$pid" ] && tr '\0' ' ' 2>/dev/null < "/proc/$pid/cmdline" | grep -qF -- "$2"
}
whirled_running () { is_running "$RUN/whirled.pid" "$ROOT/portable/supervise.sh"; }
database_running () { "$TOOLS/postgres/bin/pg_ctl" -D "$DB" status >/dev/null 2>&1; }

start_database () {
    database_running && return 0
    # it is only reachable from this machine, and doesn't put a socket in /tmp
    "$TOOLS/postgres/bin/pg_ctl" -D "$DB" -w -t 60 -l "$LOGS/database.log" start -o \
        "-p $DATABASE_PORT -c listen_addresses=127.0.0.1 -c unix_socket_directories= -c log_min_messages=warning" \
        > "$LOGS/database-start.log" 2>&1 ||
        die "The database didn't start. This is what it said:" "" \
            "$(tail -n 15 "$LOGS/database-start.log" "$LOGS/database.log" 2>&1)"
}
stop_database () {
    database_running || return 0
    "$TOOLS/postgres/bin/pg_ctl" -D "$DB" -w -t 60 -m fast stop > /dev/null
}
