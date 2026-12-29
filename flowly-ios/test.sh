#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
test -f build/group.h || bash group.sh
echo "64d6c5a6121fcd927152dd182cbed39afe0fda641a970d9bcc0c9cb1858b2731  $HOME/bc.jar" | sha256sum -c -
gcc -Wall -Werror tests/session.c link.c cable.c Remote.c -lssl -lcrypto -lm -o build/session
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
gcc -Wall -Wextra -Werror tests/input.c -lm -o "$tmp/input"
gcc -Wall -Wextra -Werror tests/remote.c Remote.c -lcrypto -lm -o "$tmp/remote"
"$tmp/input"
"$tmp/remote"
gcc -Wall -Wextra -Werror tests/discovery.c -lm -o "$tmp/discovery"
"$tmp/discovery"
gcc -Wall -Wextra -Werror tests/fault.c -o "$tmp/fault"
"$tmp/fault" "$tmp/crash-marker"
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
  modes=(send android mirror extend usb usbSend reverse reverseSend wrong)
  if [ "$platform" = windows ]; then modes+=(ipad reversePad arm64 reverse64); fi
  for mode in "${modes[@]}"; do
    timeout 20 java -cp "$cp" "$pkg.Peer" "$mode" "$tmp/test.p12" "$pass" "$platform"
  done
done
cp="$tmp/android:$HOME/bc.jar"
javac -cp "$cp" -d "$tmp/android" tests/Mobile.java
timeout 35 java -cp "$cp" ru.merwleem.flowly.Mobile "$tmp/test.p12" "$pass"
gcc -Wall -Werror tests/apple.c link.c Remote.c -lssl -lcrypto -lm -o "$tmp/apple"
timeout 20 "$tmp/apple"
