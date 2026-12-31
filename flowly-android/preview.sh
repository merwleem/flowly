#!/bin/bash
# Separate application ID and ephemeral certificate. Do not replace the stable app.
set -euo pipefail
cd "$(dirname "$0")"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cp -r build.sh src res assets proguard.pro "$tmp/"
sed -e 's/ru.merwleem.flowly.stable/ru.merwleem.flowly.preview/g' -e 's/flowly Stable/flowly Preview/g' AndroidManifest.xml > "$tmp/AndroidManifest.xml"
if [ -d out/libs ]; then mkdir "$tmp/out"; cp -r out/libs "$tmp/out/"; fi
unset KEYSTORE
bash "$tmp/build.sh"
mkdir -p out
openssl rand -hex 18 > "$tmp/pass"
keytool -genkeypair -alias preview -keystore "$tmp/preview.p12" -storepass:file "$tmp/pass" -keyalg RSA -keysize 2048 -validity 365 -dname CN=flowly-preview
signer="${BUILD_TOOLS:-$ANDROID_HOME/build-tools/35.0.0}/apksigner"
"$signer" sign --ks "$tmp/preview.p12" --ks-pass "file:$tmp/pass" --v4-signing-enabled false --out out/flowly-2.19.16-preview.apk "$tmp/out/flowly-2.19.16-unsigned.apk"
"$signer" verify --verbose out/flowly-2.19.16-preview.apk
