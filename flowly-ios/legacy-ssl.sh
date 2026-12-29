set -eu
export TMPDIR="${TMPDIR:-/tmp}"
D="${LEGACY_DEPS:?}"
export PATH="$D/linux/iphone/bin:$PATH"
arch=$1
if [ "$arch" = armv7 ];then target=ios-xcrun;os=6.0;extra=-DBROKEN_CLANG_ATOMICS;else target=ios64-xcrun;os=7.0;fi
export CC="clang -target $arch-apple-ios$os -isysroot $D/sdks-master/iPhoneOS10.3.sdk" AR=llvm-ar RANLIB=llvm-ranlib
mkdir -p "$D/$arch"
cd "$D/$arch"
perl ../openssl-3.5.10/Configure "$target" -Os no-asm no-shared no-dso no-engine no-module no-tests no-ui-console no-autoload-config no-apps no-legacy no-ssl3 no-tls1 no-tls1_1 no-quic no-async
make -j4 CPPFLAGS="${extra:-}" build_libs
