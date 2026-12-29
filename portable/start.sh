#!/bin/bash
# Starts Whirled.
. "$(dirname "$0")/common.sh"
set -eu -o pipefail

[ -f "$RUN/built" ] || die "Whirled isn't set up yet. Please run: $MSOY setup"
drop_root "$ROOT/portable/start.sh" "$@"
load_settings
[ "$(cat "$RUN/built")" = "$(built_in_settings)" ] ||
    die "The address or ports in whirled.conf have changed. To use that, run: $MSOY restart"
if whirled_running; then
    say "Whirled is already running at $SERVER_URL"
    exit 0
fi

mkdir -p "$TMPDIR" "$LOGS"
rm -rf "${TMPDIR:?}"/* # nothing that uses this is running
start_database

# the server reads its settings from this file, which we make afresh from whirled.conf
umask 077
cat > "$DIST/msoy-server.properties" <<END
# Made by start.sh. Your changes will be lost; use msoy config instead.
dev_deployment = false
server_url = $SERVER_URL
server_host = $SERVER_HOST
server_ports = $WORLD_PORT
server_bind_host = 127.0.0.1
http_port = $HTTP_PORT
web_socket_port = $WEB_SOCKET_PORT
server_secret = $(cat "$RUN/server-secret")
server_root = $ROOT
media_dir = $ROOT/pages/media
media_url = ${SERVER_URL}media/
static_media_url = ${SERVER_URL}media/static/
toybox.resource_dir = $ROOT/pages/media
open_flash_uploads = $OPEN_FLASH_UPLOADS
captcha = $CAPTCHA
discord_id = $DISCORD_ID
discord_secret = $DISCORD_SECRET
send_mail = $([ -n "$MAIL_SERVER" ] && echo true || echo false)
from_address = $MAIL_FROM
agents_address = $MAIL_FROM
cashout_address = $MAIL_FROM
local_bureaus = true
bureau_secret = $(cat "$RUN/server-secret")
window_secret = $(echo "window $(cat "$RUN/server-secret")" | sha256sum | cut -d' ' -f1)
db.default.server = 127.0.0.1
db.default.port = $DATABASE_PORT
db.default.database = whirled
db.default.username = whirled
db.default.password = $(cat "$RUN/database-secret")
db.readonly.maxconns = 5
db.readwrite.maxconns = 5
END
umask 022

for log in console.log database.log; do # don't let these grow forever
    [ "$(stat -c %s "$LOGS/$log" 2>/dev/null || echo 0)" -gt 10000000 ] && mv "$LOGS/$log" "$LOGS/$log.old"
done
[ ! -f "$LOGS/whirled.log" ] || mv "$LOGS/whirled.log" "$LOGS/whirled.log.previous"

CLASSPATH_="$DIST:$DIST/classes:$LIBS/server/*:$ROOT/lib/*:$ROOT/lib/aperture/*"
cd "$ROOT"
setsid nohup "$ROOT/portable/supervise.sh" "-Xmx$MEMORY" -cp "$CLASSPATH_" \
    "-Dhostname=127.0.0.1" -Dnode=msoy1 -Dis_node=true "-Dmail.smtp.host=${MAIL_SERVER:-localhost}" \
    "-Dwhirled.logs=$LOGS" -Dlog4j.configuration=log4j.properties \
    -Dorg.apache.commons.logging.Log=org.apache.commons.logging.impl.Log4JLogger \
    -Dcom.samskivert.depot.verifyschema=true -Dcom.samskivert.depot.pg83=true \
    -Dno_unpack_resources=true "-Dresource_dir=$ROOT/rsrc" \
    com.threerings.msoy.server.MsoyServer < /dev/null > /dev/null 2>&1 &
echo $! > "$RUN/whirled.pid"

printf 'Starting Whirled'
for _ in $(seq 90); do
    sleep 1
    printf .
    if grep -q "Server listening on" "$LOGS/whirled.log" 2>/dev/null; then
        printf '\n\n'
        rm -rf "$RUN/update" # the new version works, so update.sh won't need to go back
        say "Whirled is running at $SERVER_URL" "" "To stop it, run: $MSOY stop"
        exit 0
    fi
    whirled_running || break
done
printf '\n'
die "Whirled didn't start. The end of $LOGS/whirled.log and console.log may say why:" "" \
    "$(tail -n 8 "$LOGS/whirled.log" "$LOGS/console.log" 2>&1 | cut -c1-300)"
