#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
t=$HOME/.local/share/meow/tools/theos
b=$t/toolchain/linux/iphone/bin
export PATH="$b:$HOME/.local/bin:$PATH"
ssl=$HOME/flowbuild/openssl-3.5.10
test -f "$ssl/libcrypto.a" || bash openssl.sh
test -f build/group.h || bash group.sh
app=build/Flowly.app
rm -rf "$app"
python3 bundle.py
flags=(-target arm64-apple-ios10.0 -isysroot "$t/sdks/iPhoneOS14.5.sdk" -I"$ssl/include" -Os -fobjc-arc -Wall -Werror=unguarded-availability)
frameworks=(-framework Foundation -framework UIKit -framework CoreGraphics -framework ReplayKit -framework AVFoundation -framework CoreMedia -framework CoreVideo -framework VideoToolbox -framework ImageIO -framework QuartzCore)
clang "${flags[@]}" -c link.c -o build/ios-link.o
clang "${flags[@]}" -c cable.c -o build/ios-cable.o
for target in Setup Upload Flowly; do
    files=("$target.m" Diagnostics.m)
    output="$app/PlugIns/$target.appex/$target"
    extra=(-DFLOWLY_EXTENSION -fapplication-extension -Wl,-e,_NSExtensionMain -lextension)
    if [ "$target" = Flowly ]; then
        files=(App.m Diagnostics.m Theme.m Art.m Settings.m Broadcast.m Viewer.m Near.m Overlay.m)
        output="$app/Flowly"
        extra=()
    elif [ "$target" = Upload ]; then
        files+=(SessionControl.m Remote.c DisplayContact.c)
        extra+=(-weak_framework IOKit -framework Security)
    elif [ "$target" = Setup ]; then
        files+=(Theme.m Art.m)
    fi
    if [ "$target" != Setup ]; then
        files+=(build/ios-link.o build/ios-cable.o "$ssl/libssl.a" "$ssl/libcrypto.a")
    fi
    clang "${flags[@]}" "${extra[@]}" Availability.m "${files[@]}" "${frameworks[@]}" -Wl,-dead_strip -o "$output"
    ldid -S"build/$target.xml" "$output"
    chmod 755 "$output"
done
sed 's/fill="#040961"/fill="none"/' ../flowly-windows/mark.svg |
    rsvg-convert -w 156 -o "$app/FollyFace.png"
for spec in Folly:156 Icon60@2x:120 Icon60@3x:180 Icon76:76 Icon76@2x:152 Icon83.5@2x:167; do
    rsvg-convert -w "${spec#*:}" ../flowly-windows/mark.svg -o "$app/${spec%:*}.png"
done
convert LegacyIcon.png -resize 144x144 -strip PNG24:"$app/Icon72@2x.png"
convert LegacyIcon.png -resize 72x72 -strip PNG24:"$app/Icon72.png"
cp "$ssl/LICENSE.txt" "$app/OpenSSL.txt"
cp ../flowly-windows/BouncyCastle-LICENSE.txt "$app/"
if command -v meow >/dev/null; then meow build package rootless; else bash package.sh; fi
dpkg-deb -I build/flowly-ios.deb
python3 verify.py
sha256sum build/flowly-*.deb
