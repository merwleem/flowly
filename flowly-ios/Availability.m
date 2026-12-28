#import <Foundation/Foundation.h>
// The Linux Theos toolchain does not ship compiler-rt's Darwin availability helper.
__attribute__((visibility("hidden")))
int __isOSVersionAtLeast(int major,int minor,int patch){
    return [NSProcessInfo.processInfo isOperatingSystemAtLeastVersion:
            (NSOperatingSystemVersion){major,minor,patch}];
}
