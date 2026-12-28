#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
test -f build/group.h || bash group.sh
echo "64d6c5a6121fcd927152dd182cbed39afe0fda641a970d9bcc0c9cb1858b2731  $HOME/bc.jar" | sha256sum -c -
gcc -Wall -Werror tests/session.c link.c cable.c -lssl -lcrypto -lm -o build/session
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
gcc -Wall -Wextra -Werror tests/input.c -lm -o "$tmp/input"
gcc -Wall -Wextra -Werror tests/remote.c Remote.c -lcrypto -lm -o "$tmp/remote"
"$tmp/input"
"$tmp/remote"
pass=$(openssl rand -hex 16)
keytool -genkeypair -alias test -dname CN=test -keyalg EC -keystore "$tmp/test.p12" -storepass "$pass"
platforms=(windows android)
if [ -n "${LEGACY_JAR:-}" ]; then platforms+=(legacy); fi
for platform in "${platforms[@]}"; do
  pkg=ru.pereliv.flow
  if [ "$platform" = android ]; then pkg=ru.merwleem.flowly; fi
  sed "s/ru.pereliv.flow/$pkg/" tests/Peer.java > "$tmp/Peer.java"
  mkdir "$tmp/$platform"
  cp="$tmp/$platform:$HOME/bc.jar"
  if [ "$platform" = legacy ]; then
    cp="$cp:$LEGACY_JAR"
    javac -cp "$cp" -d "$tmp/$platform" "$tmp/Peer.java"
  else
    javac -cp "$cp" -d "$tmp/$platform" ../flowly-$platform/src/flowly/{Touch,Link}.java "$tmp/Peer.java"
  fi
  for mode in send android mirror extend usb usbSend reverse reverseSend wrong; do
    timeout 20 java -cp "$cp" "$pkg.Peer" "$mode" "$tmp/test.p12" "$pass" "$platform"
  done
done
