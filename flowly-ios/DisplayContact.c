#include "DisplayContact.h"
#include "Pointer.h"
#include <CoreFoundation/CoreFoundation.h>
#include <mach/mach_time.h>
#include <notify.h>

// Optional arm64 iOS SPI. The OS must authorize event dispatch for Upload.
// No access to other processes, HID monitoring, service or network endpoint.
#define OPTIONAL __attribute__((weak_import))
extern CFTypeRef IOHIDEventSystemClientCreate(CFAllocatorRef) OPTIONAL;
extern void IOHIDEventSystemClientDispatchEvent(CFTypeRef,CFTypeRef) OPTIONAL;
extern CFTypeRef IOHIDEventCreateDigitizerEvent(CFAllocatorRef,uint64_t,uint32_t,uint32_t,uint32_t,
    uint32_t,uint32_t,double,double,double,double,double,boolean_t,boolean_t,uint32_t) OPTIONAL;
extern CFTypeRef IOHIDEventCreateDigitizerFingerEvent(CFAllocatorRef,uint64_t,uint32_t,uint32_t,
    uint32_t,double,double,double,double,double,boolean_t,boolean_t,uint32_t) OPTIONAL;
extern void IOHIDEventAppendEvent(CFTypeRef,CFTypeRef,uint32_t) OPTIONAL;
extern void IOHIDEventSetIntegerValue(CFTypeRef,uint32_t,CFIndex) OPTIONAL;
extern void IOHIDEventSetFloatValue(CFTypeRef,uint32_t,double) OPTIONAL;
extern CFTypeRef SecTaskCreateFromSelf(CFAllocatorRef) OPTIONAL;
extern CFTypeRef SecTaskCopyValueForEntitlement(CFTypeRef,CFStringRef,CFErrorRef *) OPTIONAL;
static int dispatchAllowed(void){
    if(!SecTaskCreateFromSelf||!SecTaskCopyValueForEntitlement)return 0;
    CFTypeRef task=SecTaskCreateFromSelf(NULL);
    if(!task)return 0;
    CFTypeRef allowed=SecTaskCopyValueForEntitlement(task,CFSTR("com.apple.private.hid.client.event-dispatch"),NULL);
    CFRelease(task);
    int ok=allowed&&CFEqual(allowed,kCFBooleanTrue);
    if(allowed)CFRelease(allowed);
    return ok;
}
enum { Hand=3, InRange=1, Contact=2, Location=4, Identity=32, Cancelled=128,
       RadiusMajor=(11<<16)+20,RadiusMinor=RadiusMajor+1,Integrated=RadiusMajor+5 };

int displayContactAvailable(const DisplayContact *p){
    uint64_t locked=1;
    return p->client&&notify_get_state(p->lockToken,&locked)==NOTIFY_STATUS_OK&&!locked;
}
static int sendContact(void *ctx,int kind,double x,double y){
    DisplayContact *p=ctx;
    if(!p->client||(kind!=TouchCancel&&!displayContactAvailable(p)))return 0;
    uint64_t time=mach_absolute_time();
    boolean_t down=kind==TouchDown||kind==TouchMove;
    uint32_t changes=kind==TouchMove?Location:InRange|Contact|Identity|Location;
    if(kind==TouchCancel)changes|=Cancelled;
    CFTypeRef hand=IOHIDEventCreateDigitizerEvent(NULL,time,Hand,0,0,changes,0,0,0,0,0,0,down,down,0);
    if(!hand)return 0;
    CFTypeRef finger=IOHIDEventCreateDigitizerFingerEvent(NULL,time,1,1,changes,x,y,0,0,0,down,down,0);
    if(!finger){CFRelease(hand);return 0;}
    IOHIDEventSetIntegerValue(hand,Integrated,1);
    IOHIDEventSetIntegerValue(finger,Integrated,1);
    IOHIDEventSetFloatValue(finger,RadiusMajor,.04);
    IOHIDEventSetFloatValue(finger,RadiusMinor,.04);
    IOHIDEventAppendEvent(hand,finger,0);
    IOHIDEventSystemClientDispatchEvent(p->client,hand);
    CFRelease(finger);CFRelease(hand);
    return 1;
}
void displayContactEnd(DisplayContact *p){
    localPointerClose(&p->pointer);
    if(p->client){
        notify_cancel(p->lockToken);
        CFRelease(p->client);
    }
    *p=(DisplayContact){0};
}
int displayContactBegin(DisplayContact *p,int turns){
    if(p->client||turns<0||turns>3||!IOHIDEventSystemClientCreate||!IOHIDEventSystemClientDispatchEvent||
       !IOHIDEventCreateDigitizerEvent||!IOHIDEventCreateDigitizerFingerEvent||
       !IOHIDEventSetIntegerValue||!IOHIDEventSetFloatValue||!IOHIDEventAppendEvent)return 0;
    if(!dispatchAllowed())return 0;
    if(notify_register_check("com.apple.springboard.lockstate",&p->lockToken)!=NOTIFY_STATUS_OK)return 0;
    p->client=IOHIDEventSystemClientCreate(NULL);
    if(!p->client){notify_cancel(p->lockToken);return 0;}
    if(!displayContactAvailable(p)){displayContactEnd(p);return 0;}
    p->pointer=(LocalPointer){.context=p,.send=sendContact,.turns=turns};
    return 1;
}
