"""Build the in-process Java launcher and the macOS capture library."""
from pathlib import Path
import os
import platform
import subprocess
import sys

source = Path(__file__).resolve().parent

# Exports used by Bridge.m, grouped by the macOS framework that defines them.
# This small linker interface lets Zig/LLVM build on Linux without bundling an SDK.
bindings = {
    'objc': '''OBJC_CLASS_$_NSObject OBJC_METACLASS_$_NSObject OBJC_EHTYPE_id __objc_personality_v0
        _objc_empty_cache class_getInstanceMethod objc_alloc objc_autoreleasePoolPop objc_autoreleasePoolPush
        objc_begin_catch objc_end_catch objc_lookUpClass objc_msgSend objc_msgSendSuper2 objc_release
        objc_retain objc_retainAutoreleasedReturnValue objc_storeStrong objc_sync_enter objc_sync_exit''',
    'Foundation': 'OBJC_CLASS_$_NSProcessInfo',
    'ApplicationServices': 'AXIsProcessTrusted',
    'ColorSync': 'CGDisplayCreateUUIDFromDisplayID',
    'CoreFoundation': '''OBJC_CLASS_$_NSArray CFArrayGetCount CFArrayGetValueAtIndex CFDictionaryGetValue CFNumberGetValue
        CFRelease CFRetain CFUUIDGetUUIDBytes __CFConstantStringClassReference''',
    'CoreGraphics': '''CGDisplayBounds CGDisplayIsActive CGDisplayIsInMirrorSet CGEventCreateMouseEvent
        CGEventPost CGEventSetDoubleValueField CGEventSetIntegerValueField CGGetActiveDisplayList
        CGMainDisplayID CGPreflightScreenCaptureAccess CGRequestScreenCaptureAccess''',
    'CoreMedia': '''CMAudioFormatDescriptionGetStreamBasicDescription CMSampleBufferGetAudioBufferListWithRetainedBlockBuffer
        CMSampleBufferGetFormatDescription CMSampleBufferGetImageBuffer CMSampleBufferGetSampleAttachmentsArray''',
    'CoreVideo': '''CVPixelBufferGetBaseAddress CVPixelBufferGetBytesPerRow CVPixelBufferGetHeight
        CVPixelBufferGetPixelFormatType CVPixelBufferGetWidth CVPixelBufferLockBaseAddress CVPixelBufferUnlockBaseAddress''',
    'ScreenCaptureKit': '''OBJC_CLASS_$_SCContentFilter OBJC_CLASS_$_SCShareableContent OBJC_CLASS_$_SCStream
        OBJC_CLASS_$_SCStreamConfiguration SCStreamFrameInfoStatus''',
    'Security': 'SecKeychainAddGenericPassword SecKeychainFindGenericPassword SecKeychainItemFreeContent',
}

def cross_libraries(work):
    libs = []
    for lib, symbols in bindings.items():
        version = 'C' if lib == 'Foundation' else 'A'
        path = f'/System/Library/Frameworks/{lib}.framework/Versions/{version}/{lib}'
        if lib == 'objc':
            path = '/usr/lib/libobjc.A.dylib'
        file = work / f'lib{lib}.tbd'
        exports = ', '.join('_'+name for name in symbols.split())
        file.write_text(f"""--- !tapi-tbd
tbd-version: 4
targets: [ x86_64-macos, arm64-macos ]
install-name: '{path}'
exports:
  - targets: [ x86_64-macos, arm64-macos ]
    symbols: [ {exports} ]
...
""")
        libs.append('-l'+lib)
    return ['-L'+str(work), *libs]

def build(arch, work):
    if arch not in {'arm64', 'x86_64'}:
        raise ValueError(arch)
    work.mkdir(parents=True, exist_ok=True)
    if platform.system() == 'Darwin':
        cc = ['xcrun', 'clang', '-arch', arch, '-mmacosx-version-min=12.3']
        libs = ['-lobjc']
        for name in bindings:
            if name != 'objc':
                libs.extend(['-framework', name])
    else:
        cpu = 'aarch64' if arch == 'arm64' else arch
        cc = [os.getenv('ZIG', 'zig'), 'cc', '-target', cpu+'-macos.12.3']
        libs = cross_libraries(work)
    padding = '-Wl,-headerpad,0x1000'  # Leave room for LC_CODE_SIGNATURE on Intel.
    subprocess.run([*cc, '-O2', '-g0', '-Wall', padding, source/'launcher.c', '-o', work/'flowly'], check=True)
    subprocess.run([*cc, '-O2', '-g0', '-Wall', '-fobjc-arc', '-fblocks', '-c', source/'Bridge.m', '-o', work/'Bridge.o'], check=True)
    subprocess.run([*cc, '-dynamiclib', work/'Bridge.o', *libs, padding, '-Wl,-install_name,@rpath/libflowly.dylib',
                    '-o', work/'libflowly.dylib'], check=True)

if __name__ == '__main__':
    build(sys.argv[1], Path(sys.argv[2]).resolve())
