#import "AppleAPI.h"
#import <objc/runtime.h>

#if __has_include(<ScreenCaptureKit/ScreenCaptureKit.h>)
#define WITH_AUDIO if (@available(macOS 13.0,*))
#else
#define WITH_AUDIO if (class_getInstanceMethod([SCStreamConfiguration class],@selector(setCapturesAudio:)))
#endif

int flow_access(int mode){
    if(mode==2)return AXIsProcessTrusted()!=0;
    return CGPreflightScreenCaptureAccess()||(mode==1&&CGRequestScreenCaptureAccess());
}

int flow_key(unsigned char *out,int create){
    const char service[]="ru.merwleem.flowly.pairing",account[]="devices-v1";
    uint32_t len=0;void *data=NULL;
    int status=SecKeychainFindGenericPassword(NULL,sizeof service-1,service,sizeof account-1,account,&len,&data,NULL);
    if(status==0){
        if(len==32&&data)memcpy(out,data,32);
        else status=-1;
        if(data)SecKeychainItemFreeContent(NULL,data);
    }else if(status==errSecItemNotFound&&create){
        arc4random_buf(out,32);
        status=SecKeychainAddGenericPassword(NULL,sizeof service-1,service,sizeof account-1,account,32,out,NULL);
        if(status==errSecDuplicateItem)return flow_key(out,0);
    }
    return status;
}

uint32_t flow_primary(void){return CGMainDisplayID();}
int flow_displays(uint32_t *ids,int max){
    uint32_t n=0;
    return max>0&&CGGetActiveDisplayList(max,ids,&n)==0?(int)n:0;
}
int flow_bounds(uint32_t display,int *bounds,uint8_t *uuid){
    if(!display||!CGDisplayIsActive(display)||CGDisplayIsInMirrorSet(display))return 0;
    CGRect r=CGDisplayBounds(display);
    bounds[0]=r.origin.x;bounds[1]=r.origin.y;
    bounds[2]=r.size.width;bounds[3]=r.size.height;
    CFUUIDRef id=CGDisplayCreateUUIDFromDisplayID(display);
    if(!id)return 0;
    CFUUIDBytes bytes=CFUUIDGetUUIDBytes(id);
    CFRelease(id);memcpy(uuid,&bytes,16);return 1;
}

// Optional CoreGraphics SPI. A missing class, unsupported mode, mirror or
// primary display fails the extension request, without starting a capture.
@interface FLDescriptor : NSObject
@property(nonatomic) unsigned vendorID,productID,serialNum,serialNumber,maxPixelsWide,maxPixelsHigh;
@property(nonatomic) CGSize sizeInMillimeters;
@property(nonatomic) CGPoint whitePoint,redPrimary,greenPrimary,bluePrimary;
@property(nonatomic,strong) NSString *name;
@property(nonatomic,strong) id queue;
@end
@interface FLMode : NSObject
- (instancetype)initWithWidth:(unsigned)width height:(unsigned)height refreshRate:(double)hz;
@end
@interface FLSettings : NSObject
@property(nonatomic,strong) NSArray *modes;
@property(nonatomic) unsigned hiDPI;
@end
@interface FLVirtual : NSObject
- (instancetype)initWithDescriptor:(id)descriptor;
- (BOOL)applySettings:(id)settings;
@property(nonatomic,readonly) unsigned displayID;
@end

void *flow_create(int w,int h,int hz,uint32_t *did){
    @autoreleasepool {
        @try {
            FLDescriptor *d=[objc_lookUpClass("CGVirtualDisplayDescriptor") new];
            FLSettings *settings=[objc_lookUpClass("CGVirtualDisplaySettings") new];
            if(!d||!settings||w<320||h<240||w>2048||h>2048)return NULL;
            d.queue=dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_HIGH,0);
            d.name=@"flowly";d.vendorID=0x464c;d.productID=1;d.serialNum=1;
            if([d respondsToSelector:@selector(setSerialNumber:)])d.serialNumber=1;
            d.maxPixelsWide=w;d.maxPixelsHigh=h;
            d.sizeInMillimeters=(CGSize){w*.21,h*.21};
            d.whitePoint=(CGPoint){.3127,.3290};d.redPrimary=(CGPoint){.64,.33};
            d.greenPrimary=(CGPoint){.30,.60};d.bluePrimary=(CGPoint){.15,.06};
            FLVirtual *screen=[(FLVirtual *)[objc_lookUpClass("CGVirtualDisplay") alloc] initWithDescriptor:d];
            if(!screen)return NULL;
            for(int rate=hz;rate>=60;rate=rate>60?60:0){
                FLMode *mode=[(FLMode *)[objc_lookUpClass("CGVirtualDisplayMode") alloc] initWithWidth:w height:h refreshRate:rate];
                if(!mode)continue;
                settings.hiDPI=0;settings.modes=@[mode];
                if([screen applySettings:settings]&&screen.displayID){
                    *did=screen.displayID;return (__bridge_retained void *)screen;
                }
            }
        }@catch(id exception){return NULL;}
    }
    return NULL;
}
void flow_remove(void *display){
    @autoreleasepool {FLVirtual *owned=(__bridge_transfer FLVirtual *)display;(void)owned;}
}

int flow_pen(int type,int x,int y,int pressure,int eraser){
    if(type!=1&&type!=2&&type!=5&&type!=6)return 0;
    CGEventRef event=CGEventCreateMouseEvent(NULL,type,(CGPoint){x,y},kCGMouseButtonLeft);
    if(!event)return 0;
    double p=type==1||type==6?fmin(1,fmax(0,pressure/1024.)):0;
    CGEventSetIntegerValueField(event,kCGMouseEventSubtype,kCGEventMouseSubtypeTabletPoint);
    CGEventSetDoubleValueField(event,kCGMouseEventPressure,p);
    CGEventSetDoubleValueField(event,kCGTabletEventPointPressure,p);
    CGEventSetIntegerValueField(event,kCGTabletProximityEventPointerType,eraser?3:1);
    CGEventPost(kCGHIDEventTap,event);CFRelease(event);return 1;
}

// One retained frame and at most 100 ms of interleaved stereo PCM. Callbacks
// never wait for the encoder, TLS or Java. No microphone input is requested.
@interface FLStream : NSObject <SCStreamOutput,SCStreamDelegate> {
@public
    SCStream *source;
    CVPixelBufferRef frame;
    BOOL stopped,failed;
    int16_t samples[9600];
    unsigned begin,count;
}
@end

static int16_t pcm(float v){
    if(!isfinite(v))return 0;
    return (int16_t)lrintf(fmaxf(-1,fminf(1,v))*32767);
}
@implementation FLStream
- (void)stream:(SCStream *)s didStopWithError:(NSError *)error {
    @synchronized(self){failed=YES;}
}
- (void)audioSample:(CMSampleBufferRef)sample {
    const AudioStreamBasicDescription *format=CMAudioFormatDescriptionGetStreamBasicDescription(CMSampleBufferGetFormatDescription(sample));
    if(!format||format->mFormatID!=kAudioFormatLinearPCM||!(format->mFormatFlags&kAudioFormatFlagIsFloat)
        ||format->mBitsPerChannel!=32||format->mChannelsPerFrame!=2||format->mSampleRate!=48000)return;
    struct {uint32_t n;AudioBuffer buffers[2];} list={0};
    CMBlockBufferRef block=NULL;
    if(CMSampleBufferGetAudioBufferListWithRetainedBlockBuffer(sample,NULL,(AudioBufferList *)&list,
        sizeof list,NULL,NULL,0,&block)!=0)return;
    AudioBuffer *a=list.buffers,*b=list.n==2?a+1:a;
    if((list.n==2||list.n==1)&&a->mData&&b->mData){
        unsigned stride=list.n==2?1:2;
        unsigned length=(a->mDataByteSize<b->mDataByteSize?a->mDataByteSize:b->mDataByteSize)/(4*stride);
        float *l=a->mData,*r=(float *)b->mData+(stride==2);
        @synchronized(self){
            for(unsigned i=0;i<length&&!stopped;i++){
                if(count>=9600){begin=(begin+2)%9600;count-=2;}
                samples[(begin+count++)%9600]=pcm(l[i*stride]);
                samples[(begin+count++)%9600]=pcm(r[i*stride]);
            }
        }
    }
    if(block)CFRelease(block);
}
- (void)stream:(SCStream *)s didOutputSampleBuffer:(CMSampleBufferRef)sample ofType:(SCStreamOutputType)type {
    if(type!=SCStreamOutputTypeScreen){
        WITH_AUDIO {if(type==SCStreamOutputTypeAudio)[self audioSample:sample];}
        return;
    }
    CFArrayRef attachments=CMSampleBufferGetSampleAttachmentsArray(sample,0);
    int status=0;
    if(attachments&&CFArrayGetCount(attachments)){
        const void *value=CFDictionaryGetValue(CFArrayGetValueAtIndex(attachments,0),(__bridge const void *)SCStreamFrameInfoStatus);
        if(value)CFNumberGetValue(value,3,&status); // kCFNumberSInt32Type
    }
    CVPixelBufferRef image=CMSampleBufferGetImageBuffer(sample);
    @synchronized(self){
        if(stopped)return;
        if(status==2||status==3||status==5){failed=YES;return;} // blank, suspended, stopped
        if(status!=0||!image)return;
        if(frame)CFRelease(frame);
        frame=(CVPixelBufferRef)CFRetain(image);
    }
}
- (void)dealloc {if(frame)CFRelease(frame);}
@end

void *flow_start(uint32_t did,int w,int h,int fps,int sound){
    @autoreleasepool {
        if(!CGPreflightScreenCaptureAccess()||!CGDisplayIsActive(did)||fps<1||fps>120)return NULL;
        FLStream *sink=[FLStream new];
        [SCShareableContent getShareableContentExcludingDesktopWindows:NO onScreenWindowsOnly:YES
            completionHandler:^(SCShareableContent *content,NSError *error){
            @synchronized(sink){
                if(sink->stopped)return;
                SCDisplay *display=nil;
                for(NSUInteger i=0;i<content.displays.count;i++){
                    SCDisplay *d=content.displays[i];
                    if(d.displayID==did){display=d;break;}
                }
                if(!display||error){sink->failed=YES;return;}
                SCContentFilter *filter=[[SCContentFilter alloc] initWithDisplay:display excludingWindows:[NSArray new]];
                SCStreamConfiguration *cfg=[SCStreamConfiguration new];
                cfg.width=w;cfg.height=h;cfg.pixelFormat=kCVPixelFormatType_32BGRA;
                cfg.minimumFrameInterval=(CMTime){1,fps,1,0};cfg.queueDepth=3;cfg.showsCursor=YES;
                WITH_AUDIO {
                    if(sound){cfg.capturesAudio=YES;cfg.excludesCurrentProcessAudio=YES;cfg.sampleRate=48000;cfg.channelCount=2;}
                }
                SCStream *stream=[[SCStream alloc] initWithFilter:filter configuration:cfg delegate:sink];
                dispatch_queue_t q=dispatch_queue_create("ru.merwleem.flowly.stream",DISPATCH_QUEUE_SERIAL);
                if(![stream addStreamOutput:sink type:SCStreamOutputTypeScreen sampleHandlerQueue:q error:NULL]){
                    sink->failed=YES;return;
                }
                WITH_AUDIO {
                    if(sound&&![stream addStreamOutput:sink type:SCStreamOutputTypeAudio sampleHandlerQueue:q error:NULL]){
                        sink->failed=YES;return;
                    }
                }
                sink->source=stream;
                [stream startCaptureWithCompletionHandler:^(NSError *problem){
                    BOOL cancel;
                    @synchronized(sink){cancel=sink->stopped;if(problem)sink->failed=YES;}
                    if(cancel&&!problem)[stream stopCaptureWithCompletionHandler:nil];
                }];
            }
        }];
        return (__bridge_retained void *)sink;
    }
}
int flow_video(void *ptr,void *dst,int capacity){
    FLStream *sink=(__bridge FLStream *)ptr;
    CVPixelBufferRef image;
    @synchronized(sink){
        if(sink->failed||sink->stopped)return -1;
        image=sink->frame;sink->frame=NULL;
    }
    if(!image)return 0;
    size_t row=CVPixelBufferGetWidth(image)*4,lines=CVPixelBufferGetHeight(image);
    int ok=0;
    if(row&&lines&&row*lines==(size_t)capacity&&CVPixelBufferGetPixelFormatType(image)==kCVPixelFormatType_32BGRA
        &&CVPixelBufferLockBaseAddress(image,kCVPixelBufferLock_ReadOnly)==0){
        size_t pitch=CVPixelBufferGetBytesPerRow(image);
        uint8_t *base=CVPixelBufferGetBaseAddress(image);
        if(base&&pitch>=row){
            for(size_t i=0;i<lines;i++)memcpy((uint8_t *)dst+i*row,base+i*pitch,row);
            ok=1;
        }
        CVPixelBufferUnlockBaseAddress(image,kCVPixelBufferLock_ReadOnly);
    }
    CFRelease(image);return ok?1:-1;
}
int flow_audio(void *ptr,int16_t *dst,int capacity){
    FLStream *s=(__bridge FLStream *)ptr;
    @synchronized(s){
        unsigned n=(unsigned)(capacity/4)*2;
        if(n>s->count)n=s->count;
        for(unsigned i=0;i<n;i++)dst[i]=s->samples[(s->begin+i)%9600];
        s->begin=(s->begin+n)%9600;s->count-=n;return (int)n*2;
    }
}
void flow_close(void *ptr){
    @autoreleasepool {
        FLStream *sink=(__bridge_transfer FLStream *)ptr;
        SCStream *stream;
        @synchronized(sink){sink->stopped=YES;stream=sink->source;sink->source=nil;}
        [stream stopCaptureWithCompletionHandler:nil];
    }
}
