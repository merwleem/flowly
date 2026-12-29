"""Verify the actual meow archives, including extensions and minimum OS."""
from pathlib import Path
import plistlib, subprocess, tempfile

bin_dir=Path.home()/".local/share/meow/tools/theos/toolchain/linux/iphone/bin"
def run(*cmd):
    return subprocess.check_output(cmd,text=True)

for filename,prefix in [("flowly-ios.deb",""),("flowly-ios15-rootless.deb","var/jb")]:
    archive=Path("build")/filename
    with tempfile.TemporaryDirectory() as tmp:
        run("dpkg-deb","-x",archive,tmp)
        root=Path(tmp)/prefix/"Applications/Flowly.app"
        for name in ["Flowly","Upload","Setup"]:
            folder=root if name=="Flowly" else root/"PlugIns"/(name+".appex")
            info=plistlib.loads((folder/"Info.plist").read_bytes())
            if name=="Upload":
                assert info["NSExtension"]["RPBroadcastProcessMode"]=="RPBroadcastProcessModeSampleBuffer"
            exe=folder/info["CFBundleExecutable"]
            assert exe.stat().st_mode & 0o111
            assert exe.read_bytes()[:8]==bytes.fromhex("cffaedfe0c000001")
            if name=="Flowly":
                symbols=run(bin_dir/"nm",exe)
                for selector in ("beginTrackingWithTouch:withEvent:","continueTrackingWithTouch:withEvent:",
                                 "endTrackingWithTouch:withEvent:","cancelTrackingWithEvent:"):
                    assert f"-[FlowSwitch {selector}]" in symbols,selector
            loads=run(bin_dir/"otool","-l",exe)
            assert "LC_VERSION_MIN_IPHONEOS" in loads and "version 10.0\n" in loads
            assert "LC_CODE_SIGNATURE" in loads
            ent=plistlib.loads(run(bin_dir/"ldid","-e",exe).encode())
            assert ent["application-identifier"]==info["CFBundleIdentifier"]
            assert bool(ent.get("com.apple.private.hid.client.event-dispatch"))==(name=="Upload")
            assert info["CFBundleShortVersionString"]=="2.19.10"
            if name=="Upload":
                symbols=run(bin_dir/"nm",exe)
                assert "_IOHIDEventSystemClientDispatchEvent" in symbols and "_localPointerOpen" not in symbols
            print(filename,name,"arm64, minimum iOS 10.0, entitlements OK")
