#!/bin/bash
# Compiles everything. Called by setup.sh, which shows the lines that start with "::".
. "$(dirname "$0")/common.sh"
set -eu -o pipefail
load_settings
cd "$ROOT"

BUILD="$RUN/build"
SOURCES="$BUILD/sources"
FLEX="$TOOLS/flex"
# browsers hold on to old files, so each build gets its own folder in pages/gwt and pages/clients
VERSION="$(date +%Y%m%d%H%M%S)"
rm -rf "${RUN:?}/build"
mkdir -p "$SOURCES" "$BUILD/generated" "$DIST"

step () { echo ":: $*"; }

# fills in the @placeholders@ of a template
fill () { # template output
    mkdir -p "$(dirname "$2")"
    sed -e "s|@build_time@|$(date '+%Y-%m-%d %H:%M:%S')|" -e "s|@build_version@|$VERSION|" \
        -e "s|@server_url@|$SERVER_URL|" -e "s|@server_host@|$SERVER_HOST|" \
        -e "s|@media_url@|${SERVER_URL}media/|" \
        -e "s|@static_media_url@|${SERVER_URL}media/static/|" \
        -e "s|@dev_deployment@|false|" -e "s|@server_ports@|$WORLD_PORT|" \
        -e "s|@socket_policy_port@|47623|" -e "s|@announce_group_id@|0|" \
        -e "s|@xdom_url@|${SERVER_URL}crossdomain.xml|" \
        -e "s|@stub_url@|${SERVER_URL}media/MediaStub.swf|" \
        -e "s|@flex_sdk_dir@|$FLEX|" -e "s|@log_levels_config@|:warning|" \
        -e "s|@SERVER_URL@|$SERVER_URL|" -e "s|@SERVER_URL_HOST@|$SERVER_HOST|" \
        -e "s|@MEDIA_URL_HOST@|$SERVER_HOST|" -e "s|@HTTP_PORT@|$HTTP_PORT|" \
        -e "s|@SERVER_HOST@|$SERVER_HOST|" -e "s|@SERVER_PORT@|$WORLD_PORT|" \
        -e "s|@WEB_SOCKET_PORT@|$WEB_SOCKET_PORT|" -e 's|@[a-z_]*@||g' "$1" > "$2"
}

compile_java () { # output classpath sourcedir...
    local output="$1" classpath="$2"
    shift 2
    mkdir -p "$output"
    find "$@" -name '*.java' > "$BUILD/files.txt"
    "$TOOLS/java/bin/javac" "${JAVA_OPTS[@]/#/-J}" -J-Xmx1g -nowarn -proc:none -g \
        -encoding UTF-8 -d "$output" -cp "$classpath" "@$BUILD/files.txt"
}

step "Preparing source code"
while read -r name commit _; do
    case "$name" in ''|'#'*) continue ;; esac
    mkdir "$SOURCES/$name"
    tar xzf "$RUN/downloads/sources/$name-$commit.tar.gz" -C "$SOURCES/$name" --strip-components=1
done < portable/sources.txt
portable/patch-sources.sh "$SOURCES"
ORTH="$SOURCES/orth/src/main"
SDK="$SOURCES/whirled-sdk/libraries/whirled/src/main"
fill src/java/com/threerings/msoy/data/all/DeploymentConfig.java.tmpl \
    "$BUILD/generated/java/com/threerings/msoy/data/all/DeploymentConfig.java"
fill src/as/com/threerings/msoy/client/DeploymentConfig.as.tmpl \
    "$BUILD/generated/as/com/threerings/msoy/client/DeploymentConfig.as"
fill etc/msoy-config.xml.in "$BUILD/flex-config.xml"
fill etc/thane-config.xml.in "$BUILD/thane-config.xml"

step "Building the server"
CLASSES="$BUILD/classes"
JARS="$LIBS/server/*:$ROOT/lib/*:$ROOT/lib/aperture/*"
compile_java "$CLASSES" "$JARS" "$SOURCES/ooo-messaging/src/main/java"
compile_java "$CLASSES" "$CLASSES:$JARS" "$ORTH/java" "$SDK/java"
compile_java "$CLASSES" "$CLASSES:$JARS" src/java "$BUILD/generated/java"
# things that are looked up by name while the server runs
mkdir -p "$CLASSES/rsrc/i18n/feed"
cp -r rsrc/. "$CLASSES/rsrc/"
mkdir -p "$CLASSES/data"
cp -r data/dictionary "$CLASSES/data/" # the words for word games
find src/gwt \( -name PersonMessages.properties -o -name DynamicMessages.properties \) \
    -exec cp {} "$CLASSES/rsrc/i18n/feed/" \;
echo "resource_dir = $ROOT/pages/media" > "$CLASSES/toybox.properties"

step "Building the Flash client"
flash () { # main output extra-options...
    local main="$1" output="$2" sources="$BUILD/generated/as,$ROOT/src/as"
    shift 2
    for library in narya vilya nenya; do
        sources="$sources,$SOURCES/$library/src/main/as"
    done
    "$JAVA" "${JAVA_OPTS[@]}" -Xmx1g -jar "$FLEX/lib/mxmlc.jar" "+flexlib=$FLEX/frameworks" \
        "-load-config=$BUILD/flex-config.xml" -compiler.optimize -default-size 600 488 \
        "-compiler.source-path+=$sources,$ORTH/as,$SDK/as,$ROOT/rsrc/{locale}/i18n" \
        "-compiler.library-path+=$LIBS/flash,$ROOT/lib/tweener.swc,$ROOT/lib/KongregateAPI.swc" \
        -static-link-runtime-shared-libraries=true -output "$output" "$@" "$main"
}
CLIENTS="$BUILD/clients"
mkdir -p "$CLIENTS"
A=src/as/com/threerings/msoy/applets
flash src/as/com/threerings/msoy/client/world.mxml "$CLIENTS/world-client.swf"
flash $A/remixer.mxml "$CLIENTS/remixer.swf"
flash $A/imageeditor.mxml "$CLIENTS/imageeditor.swf"
flash $A/CameraButtonApp.as "$CLIENTS/camerabutton.swf"
flash $A/UploaderApp.as "$CLIENTS/uploader.swf"
flash $A/VideoPlayerApp.as "$CLIENTS/videoplayer.swf"
flash $A/AudioPlayerApp.as "$CLIENTS/audioplayer.swf"
flash projects/whirledmap/src/as/map.mxml "$CLIENTS/whirledmap.swf" \
    "-compiler.source-path+=projects/whirledmap/src/as,projects/whirledmap/rsrc/{locale}/i18n"
flash $A/MediaStub.as "$BUILD/MediaStub.swf"

step "Building the part that runs games"
thane () { # compiler options...
    local compiler="$1"
    shift
    "$JAVA" "${JAVA_OPTS[@]}" -Xmx1g -jar "$FLEX/lib/$compiler.jar" "+flexlib=$FLEX/frameworks" \
        "-load-config=$BUILD/thane-config.xml" "$@"
}
bytecode () { # movie-or-library output
    "$JAVA" "${JAVA_OPTS[@]}" -cp "$ROOT/lib/swfutils-ooo.jar:$ROOT/lib/asc.jar:$ROOT/lib/flexTasks.jar" \
        flash.swf.tools.SwfxPrinter -dump "$2" "$1" > /dev/null
    [ -s "$2" ] || { echo "$2 wasn't built"; exit 1; }
}
GAMES="$BUILD/games"
mkdir -p "$GAMES"
sources="$BUILD/generated/as,$ROOT/src/thane,$SDK/thane,$ROOT/src/as"
for library in narya vilya nenya; do
    sources="$sources,$SOURCES/$library/src/main/as"
done
thane compc "-compiler.external-library-path=$TOOLS/thanelib/thane.swc" \
    "-compiler.library-path=$LIBS/flash" "-compiler.source-path=$sources,$ORTH/as,$SDK/as" \
    -include-sources=src/thane/Reference.as -output "$BUILD/msoylib.swc"
thane mxmlc "-compiler.external-library-path=$TOOLS/thanelib/thane.swc,$BUILD/msoylib.swc" \
    -compiler.source-path=src/thane -output "$BUILD/MsoyThaneClient.swf" src/thane/MsoyThaneClient.as
bytecode "$BUILD/msoylib.swc" "$GAMES/msoylib.abc"
bytecode "$BUILD/MsoyThaneClient.swf" "$GAMES/MsoyThaneClient.abc"
echo "THANE_INTERPRETER=$TOOLS/thane/avmthane" > "$GAMES/msoy-server.conf"

step "Building the web pages (this is the longest step)"
WEB="$BUILD/web"
mkdir -p "$WEB"
cp -r src/gwt/. "$WEB/"
pages=()
for module in "$WEB"/*.gwt.xml.in; do
    mv "$module" "${module%.in}"
    pages+=("$(basename "$module" .gwt.xml.in)")
done
GWT="$WEB:$BUILD/generated/java:$ROOT/src/java:$SOURCES/narya/src/main/java"
GWT="$GWT:$ORTH/resources:$ORTH/java"
for jar in "$LIBS"/web/*.jar \
    "$LIBS"/server/{gwt-utils,samskivert,jsr305,validation-api,ooo-app,narya,depot}-*.jar; do
    GWT="$GWT:$jar"
done
GWT="$GWT:$CLASSES"
(cd "$WEB" && find client -name '*Messages.properties') |
    sed -e 's/\.properties$//' -e 's|/|.|g' > "$BUILD/messages.txt"
while read -r messages; do
    "$JAVA" "${JAVA_OPTS[@]}" -cp "$GWT" com.google.gwt.i18n.tools.I18NSync \
        -out "$WEB" -createMessages "$messages" < /dev/null
done < "$BUILD/messages.txt"
# each worker needs a processor and about a gigabyte of memory
workers=$(awk -v cpus="$(nproc)" '/^MemAvailable/ {
    n = int($2 / 1300000); if (n > cpus) n = cpus; if (n > 4) n = 4; print (n < 1) ? 1 : n
}' /proc/meminfo)
printf '%s\n' "${pages[@]}" | xargs -P "$workers" -n $(( (${#pages[@]} + workers - 1) / workers )) \
    "$JAVA" "${JAVA_OPTS[@]}" -Xmx1g -Xss4m -cp "$GWT" com.google.gwt.dev.Compiler \
    -workDir "$BUILD/gwt-work" -localWorkers 1 -style OBF -logLevel INFO -war "$BUILD/pages"
for page in "${pages[@]}"; do
    [ -f "$BUILD/pages/$page/$page.nocache.js" ] || { echo "Page $page wasn't built"; exit 1; }
done

step "Putting everything in place"
rm -f "$RUN/built" # until this is done, there's nothing that works
rm -rf "${ROOT:?}/pages/gwt" "${ROOT:?}/pages/clients" "${ROOT:?}/pages/js/ruffle"
mkdir -p pages/gwt pages/clients
rm -rf "${BUILD:?}/pages/WEB-INF"
mv "$BUILD/pages" "pages/gwt/$VERSION"
mv "pages/gwt/$VERSION/frame" pages/gwt/frame # index.html always finds the latest one here
mv "$CLIENTS" "pages/clients/$VERSION"
mv "$BUILD/MediaStub.swf" pages/media/
cp -r "$TOOLS/ruffle" pages/js/ruffle
fill pages/index.html.in pages/index.html
fill pages/crossdomain.xml.in pages/crossdomain.xml
fill pages/js/flash.js.in pages/js/flash.js
rm -rf "${DIST:?}/classes"
mv "$CLASSES" "$DIST/classes"
mv "$GAMES"/* "$DIST/"
cp portable/log4j.properties etc/test/ehcache.xml etc/antisamy-config.xml "$DIST/"

rm -rf "${RUN:?}/build"
built_in_settings > "$RUN/built"
