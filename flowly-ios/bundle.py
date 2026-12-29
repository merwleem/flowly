import plistlib
import subprocess
from pathlib import Path

root=Path("build/Flowly.app")
identifier="ru.merwleem.flowly"
common=dict(CFBundleDisplayName="flowly",CFBundleDevelopmentRegion="ru",CFBundleInfoDictionaryVersion="6.0",
            CFBundleShortVersionString="2.19.10",CFBundleVersion="21910",MinimumOSVersion="10.0",
            CFBundleSupportedPlatforms=["iPhoneOS"],UIDeviceFamily=[1,2],LSRequiresIPhoneOS=True,
            NSLocalNetworkUsageDescription="flowly подключается к устройству по IP для показа экрана.")
def save(path,data):
    path.write_bytes(plistlib.dumps(data))

for name in ["Flowly","Upload","Setup"]:
    app=name=="Flowly"
    folder=root if app else root/"PlugIns"/(name+".appex")
    folder.mkdir(exist_ok=True,parents=True)
    bid=identifier if app else identifier+"."+name.lower()
    props=dict(common,CFBundleExecutable=name,CFBundleName=name,CFBundleIdentifier=bid,
               CFBundlePackageType="APPL" if app else "XPC!")
    if app:
        launches=[]
        for w,h,scale in [(320,480,2),(320,568,2),(375,667,2),(414,736,3),(375,812,3),(414,896,2),(414,896,3)]:
            launch=f"Launch-{w}-{h}"
            launches.append(dict(UILaunchImageName=launch,UILaunchImageSize=f"{{{w}, {h}}}",
                                 UILaunchImageOrientation="Portrait",
                                 UILaunchImageMinimumOSVersion="11.0" if h>=812 else "10.0"))
            subprocess.run(["rsvg-convert","-b","#040961","-w",str(92*scale),
                            "--page-width",str(w*scale),"--page-height",str(h*scale),
                            "--left",str((w-92)*scale//2),"--top",str((h-92)*scale//2),
                            "../flowly-windows/mark.svg","-o",str(folder/f"{launch}@{scale}x.png")],check=True)
        props.update(UIStatusBarStyle="UIStatusBarStyleLightContent",UIViewControllerBasedStatusBarAppearance=True,
                     UIRequiresFullScreen=True,UIRequiredDeviceCapabilities=["arm64"],
                     UILaunchImages=launches[:-1],
                     CFBundleIconFiles=["Icon60","Icon76","Icon83.5"],
                     UISupportedInterfaceOrientations=["UIInterfaceOrientation"+s for s in
                         ["Portrait","LandscapeLeft","LandscapeRight","PortraitUpsideDown"]])
    else:
        upload=name=="Upload"
        ext=dict(NSExtensionPrincipalClass=name,
                 NSExtensionPointIdentifier="com.apple.broadcast-services-"+("upload" if upload else "setupui"))
        if upload:
            ext["RPBroadcastProcessMode"]="RPBroadcastProcessModeSampleBuffer"
        else:
            ext["NSExtensionAttributes"]={"NSExtensionActivationRule":{"NSExtensionActivationSupportsReplayKitStreaming":True}}
        props["NSExtension"]=ext
    save(folder/"Info.plist",props)
    ent={"application-identifier":bid,"com.apple.security.application-groups":["group."+identifier]}
    if name=="Upload": ent["com.apple.private.hid.client.event-dispatch"]=True
    if app: ent["com.apple.developer.networking.multicast"]=True
    save(Path("build")/(name+".xml"),ent)
