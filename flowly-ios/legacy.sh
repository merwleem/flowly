#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
D="${LEGACY_DEPS:?Set LEGACY_DEPS to absolute toolchain directory}"
export PATH="$D/linux/iphone/bin:$D/ldid-2.1.5-procursus8:$PATH"
test -f build/group.h || bash group.sh
for arch in armv7 arm64; do
    os=6.0; if [[ $arch == arm64 ]]; then os=7.0; fi
    flags=(-target "$arch-apple-ios$os" -isysroot "$D/sdks-master/iPhoneOS10.3.sdk" -I"$D/$arch/include" -I"$D/openssl-3.5.10/include" -Os -DFLOWLY_LEGACY -Werror=unguarded-availability)
    for f in Availability.m Legacy.m Diagnostics.m Viewer.m Near.m link.c cable.c; do
        clang "${flags[@]}" -fobjc-arc -fblocks -c "$f" -o "build/legacy-$f.o"
    done
    clang -target "$arch-apple-ios$os" -isysroot "${LEGACY_LINK_SDK:-$D/sdks-master/iPhoneOS11.4.sdk}" build/legacy-*.o -lobjc \
        "$D/$arch/libssl.a" "$D/$arch/libcrypto.a" -framework Foundation -framework UIKit -framework CoreGraphics -framework QuartzCore -framework AVFoundation -framework CoreMedia -framework ImageIO -framework Security -Wl,-dead_strip -o "build/legacy-$arch"
done
pkg=build/legacy-package
app=$pkg/Applications/FlowlyLegacy.app
mkdir -p "$pkg/DEBIAN" "$app"
cat > "$pkg/DEBIAN/control" <<'CONTROL'
Package: ru.merwleem.flowly.legacy
Name: flowly 2.19.16 · Legacy · iOS 6–10
Version: 2.19.16-1
Architecture: iphoneos-arm
Maintainer: merwleem
Author: merwleem
Section: Multimedia
Depends: firmware (>= 6.0), firmware (<< 11.0)
Icon: https://merwleem.github.io/merwrepo/flowly-legacy-2.19.7.png
Homepage: https://github.com/merwleem/flowly
Description: Приём экрана по Wi-Fi с Android. Если порт 42781 занят, Legacy автоматически находит резервный порт.
 Rootful · armv7 и arm64
 .
 Для резервного подключения установите flowly 2.19.16 или новее на Android и на iPad. Выберите телефон или введите его IP, затем код из шести цифр.
 Для режима второго монитора в Windows нужен Virtual Display Driver.
CONTROL
for script in postinst postrm; do install -m755 refresh "$pkg/DEBIAN/$script"; done
cp "$D/openssl-3.5.10/LICENSE.txt" "$app/OpenSSL.txt"
for spec in Icon:57 Icon@2x:114 Icon72:72 Icon72@2x:144 Icon60@2x:120 Icon60@3x:180 Icon76:76 Icon76@2x:152 Icon83@2x:167; do
    convert LegacyIcon.png -resize "${spec#*:}x${spec#*:}" -strip PNG24:"$app/${spec%:*}.png"
done
python3 - "$app" <<'PY'
import plistlib,sys
data=dict(CFBundleIdentifier='ru.merwleem.flowly.legacy',CFBundleExecutable='FlowlyLegacy',
 CFBundleDisplayName='flowly Legacy',CFBundleName='FlowlyLegacy',CFBundleVersion='21916',
 CFBundleShortVersionString='2.19.16',CFBundlePackageType='APPL',CFBundleInfoDictionaryVersion='6.0',
 CFBundleIconFiles=['Icon.png','Icon@2x.png','Icon72.png','Icon72@2x.png','Icon60@2x.png','Icon60@3x.png','Icon76.png','Icon76@2x.png','Icon83@2x.png'],UIPrerenderedIcon=True,CFBundleIconFile='Icon.png',UIDeviceFamily=[1,2],LSRequiresIPhoneOS=True,
 CFBundleSupportedPlatforms=['iPhoneOS'],MinimumOSVersion='6.0',UIRequiredDeviceCapabilities=['armv7'],
 UISupportedInterfaceOrientations=['UIInterfaceOrientation'+i for i in ('Portrait','LandscapeLeft','LandscapeRight','PortraitUpsideDown')])
for key,names in [('CFBundleIcons',['Icon','Icon60']),('CFBundleIcons~ipad',['Icon72','Icon76','Icon83','Icon'])]:
    data[key]=dict(CFBundlePrimaryIcon=dict(CFBundleIconFiles=names,UIPrerenderedIcon=True))
with open(sys.argv[1]+'/Info.plist','wb') as f:plistlib.dump(data,f)
PY
lipo -create build/legacy-armv7 build/legacy-arm64 -output "$app/FlowlyLegacy"
chmod 755 "$app/FlowlyLegacy"
ldid -S -Hsha1 -Hsha256 "$app/FlowlyLegacy"
echo "Installed-Size: $(du -sk "$pkg/Applications" | cut -f1)" >> "$pkg/DEBIAN/control"
dpkg-deb --root-owner-group -Zgzip --uniform-compression --build "$pkg" build/flowly-2.19.16-iOS6-10-Legacy.deb
