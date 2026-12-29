#include <errno.h>
#import "Diagnostics.h"
#include "CrashSignal.h"
#include <mach-o/dyld.h>
#include <sys/utsname.h>
static NSString *folder,*component;
static NSUncaughtExceptionHandler *previous;
static NSString *pathFor(NSString *part,NSString *kind){
    return [folder stringByAppendingPathComponent:[NSString stringWithFormat:@"flowly-%@.%@",part,kind]];
}
static NSString *label(unsigned stage){
    NSArray *all=@[@"start",@"home",@"Wi-Fi mirror",@"USB mirror",@"Wi-Fi extend",@"USB extend",@"video",@"broadcast",@"setup"];
    return stage<all.count?all[stage]:@"unknown";
}
static NSString *details(void){
    struct utsname u={0};uname(&u);
    return [NSString stringWithFormat:@"flowly %@ / iOS %@ / %s / %@\n",
            [NSBundle.mainBundle objectForInfoDictionaryKey:@"CFBundleShortVersionString"],
            UIDevice.currentDevice.systemVersion,u.machine,component];
}
static void flowException(NSException *exception){
    @try{
        // Never serialize reason, userInfo or the contents of a session.
        NSString *name=exception.name;
        if(![@[NSRangeException,NSInvalidArgumentException,NSInternalInconsistencyException,
               NSMallocException,NSGenericException] containsObject:name])name=@"NSException";
        NSMutableString *s=[NSMutableString stringWithFormat:@"%@%@ / %@ / %@\n",details(),[NSDate date],label(flowStage),name];
        uintptr_t base=(uintptr_t)_dyld_get_image_header(0);
        unsigned count=0;
        for(NSNumber *address in exception.callStackReturnAddresses){
            if(++count>40)break;
            uintptr_t pc=(uintptr_t)address.unsignedLongLongValue;
            if(pc>=base&&pc-base<16*1024*1024)[s appendFormat:@"  app + 0x%lx\n",(unsigned long)(pc-base)];
        }
        [s writeToFile:pathFor(component,@"exception") atomically:YES encoding:NSUTF8StringEncoding error:nil];
    }@catch(NSException *ignored){}
    if(previous)previous(exception);
}
void flowPhase(FlowStage stage){flowStage=stage;}
void flowInstall(NSString *part){
    static dispatch_once_t once;
    dispatch_once(&once,^{
        component=[part copy];
        NSFileManager *fm=NSFileManager.defaultManager;
#ifndef FLOWLY_LEGACY
        folder=[fm containerURLForSecurityApplicationGroupIdentifier:@"group.ru.merwleem.flowly"].path;
#endif
        if(!folder)folder=NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory,NSUserDomainMask,YES)[0];
        folder=[folder stringByAppendingPathComponent:@"flowly-diagnostics"];
        [fm createDirectoryAtPath:folder withIntermediateDirectories:YES attributes:nil error:nil];
        [[NSURL fileURLWithPath:folder] setResourceValue:@YES forKey:NSURLIsExcludedFromBackupKey error:nil];
        flowWatch(pathFor(component,@"fault").fileSystemRepresentation);
        previous=NSGetUncaughtExceptionHandler();
        NSSetUncaughtExceptionHandler(flowException);
    });
}
#ifndef FLOWLY_EXTENSION
static NSArray *parts(void){return @[@"app",@"setup",@"upload"];}
static NSString *report(void){
    NSMutableString *s=[NSMutableString stringWithFormat:@"%@%@\n",details(),[NSDate date]];
    BOOL found=NO;
    for(NSString *part in parts()){
        NSString *trace=[NSString stringWithContentsOfFile:pathFor(part,@"exception") encoding:NSUTF8StringEncoding error:nil];
        if(trace.length){[s appendFormat:@"\n%@",trace];found=YES;}
        NSData *bytes=[NSData dataWithContentsOfFile:pathFor(part,@"fault")];
        if(bytes.length!=sizeof(FlowFault))continue;
        FlowFault record;[bytes getBytes:&record length:sizeof record];
        [s appendFormat:@"\n%@ / build %u / %@ / signal %u / %@\n",part,record.version,
            [NSDate dateWithTimeIntervalSince1970:record.stamp],record.number,label(record.stage)];
        found=YES;
    }
    if(!found)[s appendString:@"Сохранённых отчётов о сбоях нет.\n"];
    return s;
}
static NSString *exportPath(void){return [NSTemporaryDirectory() stringByAppendingPathComponent:@"flowly-ios.txt"];}
BOOL flowClear(void){
    BOOL ok=YES;
    for(NSString *part in parts()){
        NSString *path=pathFor(part,@"fault");
        // Preserve the inode: the signal handler keeps its descriptor open.
        if(truncate(path.fileSystemRepresentation,0)&&errno!=ENOENT)ok=NO;
        if(unlink(pathFor(part,@"exception").fileSystemRepresentation)&&errno!=ENOENT)ok=NO;
    }
    if(unlink(exportPath().fileSystemRepresentation)&&errno!=ENOENT)ok=NO;
    return ok;
}
void flowExport(UIViewController *owner,UIView *anchor){
    NSString *path=exportPath();
    if(![report() writeToFile:path atomically:YES encoding:NSUTF8StringEncoding error:nil]){
        [[[UIAlertView alloc]initWithTitle:@"Не удалось создать отчёт" message:@"Проверьте свободное место." delegate:nil cancelButtonTitle:@"Закрыть" otherButtonTitles:nil] show];
        return;
    }
    UIActivityViewController *vc=[[UIActivityViewController alloc]initWithActivityItems:@[[NSURL fileURLWithPath:path]] applicationActivities:nil];
#ifdef FLOWLY_LEGACY
    if([vc respondsToSelector:@selector(popoverPresentationController)]){
#pragma clang diagnostic push
#pragma clang diagnostic ignored "-Wunguarded-availability"
#pragma clang diagnostic ignored "-Wunguarded-availability-new"
        vc.popoverPresentationController.sourceView=anchor;
        vc.popoverPresentationController.sourceRect=anchor.bounds;
#pragma clang diagnostic pop
    }else if(UI_USER_INTERFACE_IDIOM()==UIUserInterfaceIdiomPad){
        static UIPopoverController *popover;
        popover=[[UIPopoverController alloc]initWithContentViewController:vc];
        [popover presentPopoverFromRect:anchor.bounds inView:anchor permittedArrowDirections:UIPopoverArrowDirectionAny animated:YES];
        return;
    }
#else
    vc.popoverPresentationController.sourceView=anchor;
    vc.popoverPresentationController.sourceRect=anchor.bounds;
#endif
    [owner presentViewController:vc animated:YES completion:nil];
}
#endif
