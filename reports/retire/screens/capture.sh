#!/usr/bin/env bash
set -eo pipefail
# Usage on Linux: bash capture.sh /path/to/after /path/to/lib /path/to/src
# Requires JDK 21, xvfb-run, xauth, dbus-run-session, xfwm4 and a Korean font.
if [ "$#" -ne 3 ]; then echo 'usage: bash capture.sh AFTER_DIR LIB_DIR SRC_DIR' >&2; exit 2; fi
build=$(realpath "$1")
lib=$(realpath "$2")
src=$(realpath "$3")
if [ -n "$JAVA_HOME" ]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
cd "$(dirname "$0")"
export HOME="$PWD/runtime" XDG_RUNTIME_DIR="$PWD/runtime/run" XDG_CONFIG_HOME="$PWD/runtime/config" XDG_CACHE_HOME="$PWD/runtime/cache" TMPDIR="$PWD/runtime/tmp"
mkdir -p "$HOME" "$XDG_RUNTIME_DIR" "$XDG_CONFIG_HOME" "$XDG_CACHE_HOME" "$TMPDIR" classes
chmod 700 "$XDG_RUNTIME_DIR"
export CP="classes:$build/fixture:$build/production:$lib/*:$src"
javac -J-XX:TieredStopAtLevel=1 --release 21 --enable-preview -proc:none -sourcepath '' -encoding UTF-8 -cp "$CP" -d classes ManagerCapture.java
xvfb-run -a -s '-screen 0 1440x1000x24' dbus-run-session -- bash -c '
    xfwm4 --replace --sm-client-disable --compositor=off >runtime/wm.log 2>&1 &
    wm=$!
    trap "kill $wm 2>/dev/null || true" EXIT
    sleep 1
    java --enable-preview -Duser.home="$HOME" -Djava.io.tmpdir="$TMPDIR" -Djava.util.prefs.userRoot="$HOME/prefs" -Duser.language=ko -Duser.country=KR -Duser.timezone=Asia/Seoul -Dawt.useSystemAAFontSettings=on -Dswing.aatext=true -Xmx512m -XX:TieredStopAtLevel=1 -XX:ActiveProcessorCount=2 -cp "$CP" l1j.server.swing.ManagerCapture
'
