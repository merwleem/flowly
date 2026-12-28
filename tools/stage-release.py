"""Stage public Windows, iOS and Android assets. Reuse an existing signed APK when possible."""
import argparse
from pathlib import Path
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
android = root / "flowly-android"
manifest = ET.parse(android / "AndroidManifest.xml").getroot()
prefix = "{http://schemas.android.com/apk/res/android}"
version = manifest.attrib[prefix + "versionName"]
code = manifest.attrib[prefix + "versionCode"]
windows = re.search(r'OutFile "\.\.\\(flowly-([\d.]+)-Windows-x64-Setup.exe)"',
                    (root / "flowly-windows/setup.nsi").read_text())
if not windows:
    raise SystemExit("Missing Windows setup version")
exe = root / windows[1]
pc_version = windows[2]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("paths", nargs="+", type=Path, help="[keystore.zip password-file] destination")
parser.add_argument("--apk", type=Path, help="Reuse an already signed Stable APK")
parser.add_argument("--ios", action="store_true", help="Include both iOS DEBs at the Windows version")
args = parser.parse_args()
if len(args.paths) != (1 if args.apk else 3):
    parser.error("Provide --apk FILE destination or keystore.zip password-file destination")
tools = Path(os.environ["BUILD_TOOLS"])
destination = args.paths[-1].resolve()
dest = destination / ("flowly-" + version + "-stable.apk")
if not exe.is_file():
    raise SystemExit("Missing Windows setup")
destination.mkdir(exist_ok=True, parents=True)
expected = (android / "android.sha256").read_text().strip()
if args.apk:
    if args.apk.name != dest.name:
        raise SystemExit("Unexpected APK name")
    if args.apk.resolve() != dest:
        shutil.copyfile(args.apk, dest)
else:
    keyzip, password = (p.resolve() for p in args.paths[:2])
    with tempfile.TemporaryDirectory(dir="/dev/shm") as temp:
        key = Path(temp) / "flowly-stable.p12"
        with zipfile.ZipFile(keyzip) as z:
            if z.getinfo(key.name).file_size > 1024 * 1024:
                raise SystemExit("Unexpected keystore size")
            key.write_bytes(z.read(key.name))
        subprocess.run(["bash", android / "sign.sh", android / "out" / f"flowly-{version}-unsigned.apk", dest],
                       env=dict(os.environ, KEYSTORE=str(key), KS_PASS_FILE=str(password)), check=True)
cert = subprocess.check_output([tools / "apksigner", "verify", "--print-certs", dest], text=True)
if re.findall(r"certificate SHA-256 digest: ([0-9a-f]{64})", cert) != [expected]:
    raise SystemExit("Stable certificate mismatch")
pkg = subprocess.check_output([tools / "aapt2", "dump", "badging", dest], text=True).splitlines()[0]
if not pkg.startswith(f"package: name='ru.merwleem.flowly.stable' versionCode='{code}' versionName='{version}'"):
    raise SystemExit("Unexpected APK package or version")
print(pkg, "Stable SHA-256:", expected)
shutil.copyfile(exe, destination / exe.name)
if args.ios:
    for package, suffix, arch in [("flowly-ios", "iOS-arm64-rootful", "iphoneos-arm"),
                                  ("flowly-ios15-rootless", "iOS15-arm64-rootless", "iphoneos-arm64")]:
        archive = root / "flowly-ios/build" / (package + ".deb")
        for field, value in [("Version", pc_version + "-1"), ("Architecture", arch),
                             ("Package", "ru.merwleem.flowly")]:
            if subprocess.check_output(["dpkg-deb", "-f", archive, field], text=True).strip() != value:
                raise SystemExit(f"Unexpected {field} in {archive.name}")
        shutil.copyfile(archive, destination / f"flowly-{pc_version}-{suffix}.deb")
subprocess.run([sys.executable, root / "tools" / "update-index.py", destination / exe.name, dest],
               cwd=destination, check=True)
index = destination / "flowly-updates.json"
for release in json.loads(index.read_text()):
    for asset in release["assets"]:
        with (destination / asset["name"]).open("rb") as f:
            if asset["digest"] != "sha256:" + hashlib.file_digest(f, "sha256").hexdigest():
                raise SystemExit("Digest mismatch")
print(index.read_text())
