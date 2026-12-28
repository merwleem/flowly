#!/bin/bash
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
app=$(cd "$1" && pwd)
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cd "$app/Contents/Resources"
javac --release 21 -encoding UTF-8 -cp '*' -d "$tmp" \
    "$root/flowly-macos/tests/MacCheck.java" "$root/flowly-windows/tests/"{IosCheck,ReleaseCheck}.java
if [[ $(uname -s) == Darwin ]]; then
    codesign --verify --strict "$app"
    "$app/Contents/MacOS/flowly" --self-test
    jvm=$PWD/runtime/bin/java
else
    jvm=$(command -v java)
    test -x "${FFMPEG:?Set FFMPEG to the Linux test binary}"
    ln -s "$FFMPEG" "$tmp/ffmpeg"
    cp mark.png "$tmp/"
    cd "$tmp"
fi
for check in MacCheck ReleaseCheck IosCheck; do
    "$jvm" -Djava.net.preferIPv4Stack=true -Djava.util.prefs.userRoot="$tmp/prefs" \
        -cp "$tmp:$app/Contents/Resources/*" "ru.pereliv.flow.$check"
done
