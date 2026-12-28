#pragma once
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <math.h>

#if __has_include(<ScreenCaptureKit/ScreenCaptureKit.h>)
#import <Foundation/Foundation.h>
#import <ApplicationServices/ApplicationServices.h>
#import <ColorSync/ColorSync.h>
#import <CoreMedia/CoreMedia.h>
#import <CoreVideo/CoreVideo.h>
#import <ScreenCaptureKit/ScreenCaptureKit.h>
#import <Security/Security.h>
#else
// Standalone declarations for cross-compiling the two 64-bit Darwin targets.
// On a Mac the same source is compiled against the system SDK above.
#import <objc/objc.h>
#import <objc/runtime.h>
typedef long NSInteger;
typedef unsigned long NSUInteger;
typedef struct { double x,y; } CGPoint;
typedef struct { double width,height; } CGSize;
typedef struct { CGPoint origin; CGSize size; } CGRect;
typedef struct { int64_t value; int32_t timescale; uint32_t flags; int64_t epoch; } CMTime;
typedef struct { uint8_t bytes[16]; } CFUUIDBytes;
typedef const void *CFUUIDRef,*CFTypeRef,*CFArrayRef;
typedef void *CGEventRef,*CMSampleBufferRef,*CVPixelBufferRef,*CMBlockBufferRef;
typedef NSInteger SCStreamOutputType;
typedef struct {
    double mSampleRate;
    uint32_t mFormatID,mFormatFlags,mBytesPerPacket,mFramesPerPacket,mBytesPerFrame,
             mChannelsPerFrame,mBitsPerChannel,mReserved;
} AudioStreamBasicDescription;
typedef struct {uint32_t mNumberChannels,mDataByteSize;void *mData;} AudioBuffer;
typedef struct {uint32_t mNumberBuffers;AudioBuffer mBuffers[1];} AudioBufferList;
enum {kCVPixelBufferLock_ReadOnly=1,kCVPixelFormatType_32BGRA=0x42475241,
      kAudioFormatLinearPCM=0x6c70636d,kAudioFormatFlagIsFloat=1,
      SCStreamOutputTypeScreen=0,SCStreamOutputTypeAudio=1,
      kCGMouseEventPressure=2,kCGMouseEventSubtype=7,kCGEventMouseSubtypeTabletPoint=1,
      kCGTabletEventPointPressure=19,kCGTabletProximityEventPointerType=37,
      kCGHIDEventTap=0,kCGMouseButtonLeft=0,errSecItemNotFound=-25300,errSecDuplicateItem=-25299};
#import <objc/NSObject.h>
@class NSString,NSError,SCStream;
@interface NSArray : NSObject
+ (instancetype)arrayWithObjects:(const id [])objects count:(NSUInteger)count;
@property(readonly) NSUInteger count;
- (id)objectAtIndexedSubscript:(NSUInteger)i;
@end
#import <dispatch/dispatch.h>
@protocol SCStreamOutput <NSObject>
- (void)stream:(SCStream *)s didOutputSampleBuffer:(CMSampleBufferRef)b ofType:(SCStreamOutputType)t;
@end
@protocol SCStreamDelegate <NSObject>
- (void)stream:(SCStream *)s didStopWithError:(NSError *)error;
@end
@interface SCDisplay : NSObject
@property(readonly) uint32_t displayID;
@end
@interface SCShareableContent : NSObject
@property(readonly) NSArray *displays;
+ (void)getShareableContentExcludingDesktopWindows:(BOOL)exclude onScreenWindowsOnly:(BOOL)onScreen
    completionHandler:(void (^)(SCShareableContent *,NSError *))callback;
@end
@interface SCContentFilter : NSObject
- (instancetype)initWithDisplay:(SCDisplay *)display excludingWindows:(NSArray *)windows;
@end
@interface SCStreamConfiguration : NSObject
@property NSUInteger width,height;
@property uint32_t pixelFormat;
@property CMTime minimumFrameInterval;
@property NSInteger queueDepth,sampleRate,channelCount;
@property BOOL showsCursor,capturesAudio,excludesCurrentProcessAudio;
@end
@interface SCStream : NSObject
- (instancetype)initWithFilter:(SCContentFilter *)filter configuration:(SCStreamConfiguration *)config delegate:(id)delegate;
- (BOOL)addStreamOutput:(id)output type:(SCStreamOutputType)t sampleHandlerQueue:(dispatch_queue_t)q error:(NSError **)error;
- (void)startCaptureWithCompletionHandler:(void (^)(NSError *))handler;
- (void)stopCaptureWithCompletionHandler:(void (^)(NSError *))handler;
@end
extern bool CGPreflightScreenCaptureAccess(void),CGRequestScreenCaptureAccess(void);
extern unsigned char AXIsProcessTrusted(void);
extern uint32_t CGMainDisplayID(void),CGDisplayIsActive(uint32_t),CGDisplayIsInMirrorSet(uint32_t);
extern int CGGetActiveDisplayList(uint32_t,uint32_t *,uint32_t *);
extern CGRect CGDisplayBounds(uint32_t);
extern CFUUIDRef CGDisplayCreateUUIDFromDisplayID(uint32_t);
extern CFUUIDBytes CFUUIDGetUUIDBytes(CFUUIDRef);
extern CFTypeRef CFRetain(CFTypeRef);
extern void CFRelease(CFTypeRef);
extern CGEventRef CGEventCreateMouseEvent(void *,uint32_t,CGPoint,uint32_t);
extern void CGEventSetIntegerValueField(CGEventRef,uint32_t,int64_t);
extern void CGEventSetDoubleValueField(CGEventRef,uint32_t,double);
extern void CGEventPost(uint32_t,CGEventRef);
extern int SecKeychainFindGenericPassword(void *,uint32_t,const char *,uint32_t,const char *,uint32_t *,void **,void *);
extern int SecKeychainItemFreeContent(void *,void *);
extern int SecKeychainAddGenericPassword(void *,uint32_t,const char *,uint32_t,const char *,uint32_t,const void *,void *);
extern CVPixelBufferRef CMSampleBufferGetImageBuffer(CMSampleBufferRef);
extern void *CMSampleBufferGetFormatDescription(CMSampleBufferRef);
extern const AudioStreamBasicDescription *CMAudioFormatDescriptionGetStreamBasicDescription(void *);
extern int CMSampleBufferGetAudioBufferListWithRetainedBlockBuffer(CMSampleBufferRef,size_t *,AudioBufferList *,size_t,
                                                                 void *,void *,uint32_t,CMBlockBufferRef *);
extern CFArrayRef CMSampleBufferGetSampleAttachmentsArray(CMSampleBufferRef,unsigned char);
extern long CFArrayGetCount(CFArrayRef);
extern const void *CFArrayGetValueAtIndex(CFArrayRef,long);
extern const void *CFDictionaryGetValue(const void *,const void *);
extern unsigned char CFNumberGetValue(const void *,long,void *);
extern NSString *const SCStreamFrameInfoStatus;
extern size_t CVPixelBufferGetWidth(CVPixelBufferRef),CVPixelBufferGetHeight(CVPixelBufferRef);
extern size_t CVPixelBufferGetBytesPerRow(CVPixelBufferRef);
extern uint32_t CVPixelBufferGetPixelFormatType(CVPixelBufferRef);
extern void *CVPixelBufferGetBaseAddress(CVPixelBufferRef);
extern int CVPixelBufferLockBaseAddress(CVPixelBufferRef,uint64_t),CVPixelBufferUnlockBaseAddress(CVPixelBufferRef,uint64_t);
#endif
