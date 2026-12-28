#!/bin/bash
set -eu
base=$HOME/flowbuild
mkdir -p "$base"
cd "$base"
ver=3.5.10
test -f new.tgz || curl -fLsS "https://github.com/openssl/openssl/releases/download/openssl-$ver/openssl-$ver.tar.gz" -o new.tgz
echo '809c73022dfbda5dc7c6c6908cb838d59cbbace61c02f4e6b5cbf0b3c456ca03  new.tgz' | sha256sum -c -
tar xzf new.tgz
cd openssl-$ver
t=$HOME/.local/share/meow/tools/theos
b=$t/toolchain/linux/iphone/bin
export CC="$b/clang -target arm64-apple-ios10.0 -isysroot $t/sdks/iPhoneOS14.5.sdk"
export AR=$b/llvm-ar RANLIB=$b/llvm-ranlib
perl Configure darwin64-arm64-cc -Os no-asm no-shared no-dso no-engine no-module no-tests no-ui-console no-autoload-config no-apps no-legacy no-ssl3 no-tls1 no-tls1_1 no-quic no-async
make -j8 build_libs > "$base/ssl.log"
