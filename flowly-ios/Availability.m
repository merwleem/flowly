#import <Foundation/Foundation.h>
#ifdef FLOWLY_LEGACY
#import <UIKit/UIKit.h>
#endif
// The Linux Theos toolchain does not ship compiler-rt's Darwin availability helper.
__attribute__((visibility("hidden")))
int __isOSVersionAtLeast(int major,int minor,int patch){
#ifdef FLOWLY_LEGACY
    NSString *minimum=[NSString stringWithFormat:@"%d.%d.%d",major,minor,patch];
    NSArray *v=[UIDevice.currentDevice.systemVersion componentsSeparatedByString:@"."];
    NSString *current=[NSString stringWithFormat:@"%d.%d.%d",[v[0] intValue],
                       v.count>1?[v[1] intValue]:0,v.count>2?[v[2] intValue]:0];
    return [current compare:minimum options:NSNumericSearch]!=NSOrderedAscending;
#else
    return [NSProcessInfo.processInfo isOperatingSystemAtLeastVersion:
            (NSOperatingSystemVersion){major,minor,patch}];
#endif
}
