#import "Diagnostics.h"
#include "LegacyProfile.h"
#ifdef FLOWLY_LEGACY
#define FLOWLY_VIDEO_IMPL
// Weak media APIs are only reached when the iOS 8 display layer exists.
#pragma clang diagnostic ignored "-Wunguarded-availability"
#endif
#import "Viewer.h"
#import "Pointer.h"
#import <ImageIO/ImageIO.h>
#include <fcntl.h>

static uint32_t integer(SSL *s){
    uint32_t n;
    return receive_all(s,&n,4)?ntohl(n):UINT32_MAX;
}
static NSData *block(SSL *s,uint32_t n,uint32_t max){
    if(n>max)return nil;
    NSMutableData *data=[NSMutableData dataWithLength:n];
    return receive_all(s,data.mutableBytes,n)?data:nil;
}
// MediaCodec emits Annex B. CoreMedia expects individual parameter sets
// and four-byte, big-endian lengths on the access unit's NALs.
static int delimiter(const uint8_t *p,size_t n){
    if(n<3||p[0]||p[1])return 0;
    return p[2]==1?3:(n>=4&&!p[2]&&p[3]==1?4:0);
}
static NSArray *units(NSData *data){
    const uint8_t *p=data.bytes;
    size_t n=data.length;
    NSMutableArray *out=[NSMutableArray array];
    if(n&&!delimiter(p,n))return @[data];
    while(n){
        int skip=delimiter(p,n);
        if(!skip||out.count>=256)return nil;
        p+=skip;n-=skip;
        size_t k=0;
        while(k<n&&!delimiter(p+k,n-k))k++;
        if(k)[out addObject:[NSData dataWithBytes:p length:k]];
        p+=k;n-=k;
    }
    return out;
}
static CMVideoFormatDescriptionRef formatFor(NSData *a,NSData *b){
    if(!a||!b)return NULL;
    NSData *sps=nil,*pps=nil;
    for(NSData *data in @[a,b])for(NSData *part in units(data)){
        int kind=(*(const uint8_t*)part.bytes)&31;
        if(kind==7)sps=part;
        if(kind==8)pps=part;
    }
    if(!sps||!pps)return NULL;
    const uint8_t *params[]={sps.bytes,pps.bytes};
    size_t sizes[]={sps.length,pps.length};
    CMVideoFormatDescriptionRef fmt=NULL;
    CMVideoFormatDescriptionCreateFromH264ParameterSets(NULL,2,params,sizes,4,&fmt);
    if(fmt){
        CMVideoDimensions dim=CMVideoFormatDescriptionGetDimensions(fmt);
        if(dim.width<32||dim.height<32||dim.width>2048||dim.height>2048||dim.width*dim.height>2304000){
            CFRelease(fmt);return NULL;
        }
    }
    return fmt;
}
static CMSampleBufferRef sampleFor(NSData *frame,CMVideoFormatDescriptionRef fmt){
    if(!fmt||!frame.length)return NULL;
    NSData *data=frame;
    if(delimiter(frame.bytes,frame.length)){
        NSMutableData *converted=[NSMutableData dataWithCapacity:frame.length+64];
        const uint8_t *p=frame.bytes;
        size_t remaining=frame.length;
        int count=0;
        while(remaining){
            int skip=delimiter(p,remaining);
            if(!skip||++count>256)return NULL;
            p+=skip;remaining-=skip;
            size_t k=0;
            while(k<remaining&&!delimiter(p+k,remaining-k))k++;
            if(k){
                uint32_t len=htonl(k);
                [converted appendBytes:&len length:4];[converted appendBytes:p length:k];
            }
            p+=k;remaining-=k;
        }
        data=converted;
    }
    CMBlockBufferRef bb=NULL;
    CMSampleBufferRef sample=NULL;
    size_t size=data.length;
    if(!size||CMBlockBufferCreateWithMemoryBlock(NULL,NULL,size,NULL,NULL,0,size,0,&bb))return NULL;
    if(!CMBlockBufferReplaceDataBytes(data.bytes,bb,0,size))
        CMSampleBufferCreateReady(NULL,bb,fmt,1,0,NULL,1,&size,&sample);
    CFRelease(bb);
    if(sample){
        CFArrayRef attachments=CMSampleBufferGetSampleAttachmentsArray(sample,true);
        CFDictionarySetValue((CFMutableDictionaryRef)CFArrayGetValueAtIndex(attachments,0),
                             kCMSampleAttachmentKey_DisplayImmediately,kCFBooleanTrue);
    }
    return sample;
}
@implementation Viewer {
    int _fd;
    BOOL _closed;
    CMVideoFormatDescriptionRef _fmt;
    NSMutableArray<NSData *> *_events;
    uint64_t _grant;
    BOOL _desktop,_extended,_decoding,_jpegDisplayed;
    NSData *_nextJPEG;
    unsigned _generation;
}
-(instancetype)init{
    if((self=[super init])){
        _fd=-1;
        _events=[NSMutableArray array];
        _canvas=[UIImageView new];_canvas.backgroundColor=UIColor.blackColor;
        _canvas.contentMode=UIViewContentModeScaleAspectFit;
        if(CMSampleBufferCreateReady!=NULL)_video=[NSClassFromString(@"AVSampleBufferDisplayLayer") layer];_video.videoGravity=AVLayerVideoGravityResizeAspect;
        if(_video)[_canvas.layer addSublayer:_video];
    }
    return self;
}
-(void)stop{
    flowPhase(HomeFlow);
    @synchronized(self){
        _closed=YES;_grant=0;_nextJPEG=nil;_generation++;
        [_events removeAllObjects];if(_fd>=0)shutdown(_fd,SHUT_RDWR);
    }
    [_video flushAndRemoveImage];
}
-(void)setGrant:(uint64_t)grant{
    @synchronized(self){
        if(_closed||grant==_grant)return;
        [_events removeAllObjects];_grant=grant;
    }
    dispatch_async(dispatch_get_main_queue(),^{if(self.permission)self.permission(grant!=0);});
}
-(void)event:(uint8_t)kind points:(CGPoint *)points count:(int)count{
    [self queue:kind points:points count:count steps:0];
}
-(void)mouse:(uint8_t)kind at:(CGPoint)point steps:(int)steps{
    if(self.trackpad)[self queue:kind points:&point count:1 steps:steps];
}
-(void)queue:(uint8_t)kind points:(CGPoint *)points count:(int)count steps:(int)steps{
    if(count<0||count>2||(count&&!points))return;
    @synchronized(self){
        if(!_grant||_closed)return;
        uint8_t data[21];double xy[4]={0};
        for(int i=0;i<count;i++){xy[2*i]=points[i].x;xy[2*i+1]=points[i].y;}
        int length=pointerFrame(data,_grant,kind,xy,count,steps);
        if(!length)return;
        NSData *tail=_events.lastObject;
        if((kind==TouchMove||kind==MoveDrag||kind==Hover)&&tail.length>9&&((const uint8_t*)tail.bytes)[9]==kind)
            [_events removeLastObject];
        if(_events.count>=48){
            [_events removeAllObjects];length=pointerFrame(data,_grant,TouchCancel,NULL,0,0);
        }
        [_events addObject:[NSData dataWithBytes:data length:length]];
    }
}
-(void)identify{
    @synchronized(self){if(_extended&&_events.count<48)[_events addObject:[NSData dataWithBytes:"\024" length:1]];}
}
-(BOOL)flush:(SSL *)s{
    NSArray *pending=nil;
    @synchronized(self){
        if(!_events.count)return YES;
        pending=[_events copy];[_events removeAllObjects];
    }
    NSMutableData *batch=[NSMutableData data];
    for(NSData *data in pending)[batch appendData:data];
    return send_all(s,batch.bytes,(int)batch.length);
}
// Only the latest complete JPEG waits for the decoder. A slow main thread
// must not block reading input feedback or retain a queue of decoded bitmaps.
-(void)jpeg:(NSData *)bytes{
    @synchronized(self){
        if(_closed)return;
        _nextJPEG=bytes;
        if(_decoding)return;
        _decoding=YES;
    }
    dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_HIGH,0),^{
        for(;;)@autoreleasepool{
            NSData *frame;unsigned gen;
            @synchronized(self){
                frame=self->_nextJPEG;self->_nextJPEG=nil;gen=self->_generation;
                if(!frame||self->_closed){self->_decoding=NO;break;}
            }
            CGImageSourceRef src=CGImageSourceCreateWithData((__bridge CFDataRef)frame,NULL);
            if(!src)continue;
            NSDictionary *opts=@{(__bridge NSString*)kCGImageSourceCreateThumbnailFromImageAlways:@YES,
#ifndef FLOWLY_LEGACY
                                 (__bridge NSString*)kCGImageSourceShouldCacheImmediately:@YES,
#endif
                                 (__bridge NSString*)kCGImageSourceThumbnailMaxPixelSize:@2048};
            CGImageRef img=CGImageSourceCreateThumbnailAtIndex(src,0,(__bridge CFDictionaryRef)opts);
            CFRelease(src);
            if(!img)continue;
            dispatch_sync(dispatch_get_main_queue(),^{
                @synchronized(self){
                    if(gen==self->_generation&&!self->_closed){
                        self.canvas.image=[UIImage imageWithCGImage:img];self->_jpegDisplayed=YES;
                    }
                }
            });
            CGImageRelease(img);
        }
    });
}
-(NSString *)receive:(SSL *)s{
    double ping=0,last=CACurrentMediaTime(),report=last,painted=0,sent=0;
    int frames=0,rtt=-1;
    BOOL live=NO,configured=NO,jpeg=NO,fallback=NO,recover=NO;
    while(1)@autoreleasepool{
        double now=CACurrentMediaTime();
        if(now-last>22)break;
        if(now-ping>1.5){if(!send_all(s,"\001",1))break;ping=now;if(!sent||now-sent>10)sent=now;}
        if(![self flush:s])break;
        int rc=ready(s,(_desktop||_grant)?5:100);
        if(!rc)continue;
        uint8_t type;
        if(rc<0||!receive_all(s,&type,1))break;
        last=CACurrentMediaTime();
        if(type==1){if(sent)rtt=(int)lround((last-sent)*1000);sent=0;continue;}
        if(type==5)return @"Запрос отклонён";
        if(type==6)return @"Показ завершён";
        if(type==15)return @"ПК не создал второй экран. В flowly на Windows откройте «Второй монитор» и проверьте драйвер VDD.";
        if(type==21)return @"Windows не удалось захватить экран.";
        if(type==8){
            uint64_t grant;
            if(!receive_all(s,&grant,8))break;
            [self setGrant:grant];continue;
        }
        if(type==10){
            uint16_t len;
            if(!receive_all(s,&len,2)||!block(s,ntohs(len),3840))break;
            continue;
        }
        if(type==3||type==16){
            uint32_t w=integer(s),h=integer(s);
            if(w<32||h<32||w>2048||h>2048||w*h>2304000)break;
            configured=YES;
            CGSize next=CGSizeMake(w,h);
            if(!CGSizeEqualToSize(next,self.dimensions)){
                self.dimensions=next;
                dispatch_async(dispatch_get_main_queue(),^{if(self.resized)self.resized();});
            }
            if(type==16&&!_desktop){
                @synchronized(self){_generation++;_nextJPEG=nil;}
                [self setGrant:0];
            }
            if(type==3){
                recover=NO;fallback=NO;jpeg=NO;
                @synchronized(self){_generation++;_nextJPEG=nil;_jpegDisplayed=NO;}
                [self setGrant:0];
                NSData *a=block(s,integer(s),65536);
                NSData *b=block(s,integer(s),65536);
                if(_fmt)CFRelease(_fmt);
                _fmt=_video?formatFor(a,b):NULL;
                if(!_fmt){
                    if(!_desktop||!send_all(s,"\022",1))return @"Не удалось открыть H.264.";
                    fallback=YES;
                }
                dispatch_sync(dispatch_get_main_queue(),^{[self.video flushAndRemoveImage];self.video.hidden=NO;self.canvas.image=nil;});
            }
            continue;
        }
        if(!configured||(type!=19&&type!=4))break;
        uint32_t size=integer(s);
        uint32_t flags=0;
        if(type==4){
            uint64_t time;
            if(!receive_all(s,&time,8)||!receive_all(s,&flags,4))break;
            flags=ntohl(flags);
        }
        NSData *bytes=block(s,size,6*1024*1024);
        if(!bytes.length)break;
        if((self.usb||self.trackpad)&&!send_all(s,"\026",1))break;
        if(![self flush:s])break;
        if(type==19){
            if(!jpeg){jpeg=YES;dispatch_sync(dispatch_get_main_queue(),^{[self.video flushAndRemoveImage];self.video.hidden=YES;});}
            [self jpeg:bytes];
        }else{
            if(fallback||!_video||!_fmt)continue;
            if(recover&&!(flags&1))continue;
            if(live&&!recover&&!_video.readyForMoreMediaData){
                [_video flush];
                recover=YES;
                if(!(flags&1)){
                    if(!send_all(s,"\014",1))break;
                    continue;
                }
            }
            recover=NO;
            CMSampleBufferRef sample=sampleFor(bytes,_fmt);
            if(sample){
                [_video enqueueSampleBuffer:sample];
                CFRelease(sample);
            }
            if(!sample||_video.status==AVQueuedSampleBufferRenderingStatusFailed){
                if(!_desktop||!send_all(s,"\022",1))return @"Ошибка декодера H.264.";
                fallback=YES;continue;
            }
        }
        BOOL displayed;
        @synchronized(self){displayed=_jpegDisplayed;}
        if(_desktop&&now-painted>.4&&(jpeg?displayed:_video.status==AVQueuedSampleBufferRenderingStatusRendering)){
            if(!send_all(s,"\021",1))break;
            painted=now;
        }
        frames++;
        if(now-report>1){
            NSString *label=[NSString stringWithFormat:@"%@ · %.0f×%.0f · %.0f к/с%@",
                jpeg?@"JPEG":@"H.264",self.dimensions.width,self.dimensions.height,frames/(now-report),
                rtt<0?@"":[NSString stringWithFormat:@" · RTT %d мс",rtt]];
            dispatch_async(dispatch_get_main_queue(),^{if(self.stats)self.stats(label);});
            frames=0;report=now;
        }
        if(!live){live=YES;dispatch_async(dispatch_get_main_queue(),^{self.status(nil,NO);});}
    }
    return @"Связь прервалась или формат кадра не поддерживается.";
}
-(int)usbSocket{
    int listener=cable_listen(self.pcCode),fd=-1;
    if(listener<0)return -1;
    double deadline=CACurrentMediaTime()+120;
    struct pollfd p={listener,POLLIN,0};
    while(CACurrentMediaTime()<deadline){
        @synchronized(self){if(_closed)break;}
        int rc=poll(&p,1,150);
        if(rc<0&&errno==EINTR)continue;
        if(rc<0)break;
        if(!rc)continue;
        fd=cable_accept(listener,0);
        break;
    }
    close(listener);return fd;
}
-(void)start:(NSString *)ip code:(NSString *)code extend:(BOOL)extend{
#ifdef FLOWLY_LEGACY
    CGSize size=UIScreen.mainScreen.bounds.size;
    size.width*=UIScreen.mainScreen.scale;size.height*=UIScreen.mainScreen.scale;
#else
    CGSize size=UIScreen.mainScreen.nativeBounds.size;
#endif
    _extended=extend;
    flowPhase(extend?(self.usb?UsbMonitor:WirelessMonitor):(self.usb?UsbView:WirelessView));
    NSUserDefaults *settings=NSUserDefaults.standardUserDefaults;
    int limit=(int)[settings integerForKey:@"resolution"];
    if(!limit)limit=self.usb?1280:([settings boolForKey:@"lightWifi"]?640:960);
    BOOL jpeg=!_video||[settings boolForKey:@"jpeg"];
#ifdef FLOWLY_LEGACY
    LegacyProfile profile=legacyProfile(extend,sizeof(void*)==4,limit,MAX(size.width,size.height),MIN(size.width,size.height),jpeg);
    int width=profile.width,height=profile.height;
    jpeg=profile.jpeg;
#else
    int width=MIN(limit,MAX(size.width,size.height)),height=round(width*MIN(size.width,size.height)/MAX(size.width,size.height));
#endif
    BOOL tablet=UI_USER_INTERFACE_IDIOM()==UIUserInterfaceIdiomPad;
    dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_HIGH,0),^{
        struct sockaddr_in addr={.sin_family=AF_INET,.sin_port=htons(42781)};
        NSString *result=@"Введите локальный IPv4-адрес.";
        if(self.usb||(inet_pton(AF_INET,ip.UTF8String,&addr.sin_addr)==1&&localIP(addr.sin_addr))){
            int fd=self.usb?[self usbSocket]:socket(AF_INET,SOCK_STREAM,0);
            @synchronized(self){
                if(self->_closed){if(fd>=0)close(fd);return;}
                self->_fd=fd;
            }
            if(fd>=0)tune(fd);
            if(fd>=0&&!self.usb)fcntl(fd,F_SETFL,O_NONBLOCK);
            int rc=self.usb||fd<0?0:connect(fd,(void*)&addr,sizeof addr),err=0;
            struct pollfd p={fd,POLLOUT,0};
            socklen_t len=sizeof err;
            result=@"Нет связи. Проверьте IP и откройте код на отправителе.";
            if(self.usb)result=@"Нет соединения USB. Проверьте драйвер Apple и повторите.";
            if(fd>=0&&(!rc||(errno==EINPROGRESS&&poll(&p,1,6000)>0&&!getsockopt(fd,SOL_SOCKET,SO_ERROR,&err,&len)&&!err))){
                fcntl(fd,F_SETFL,0);
                SSL *s=pair_socket(fd,code.UTF8String,0);
                result=@"Проверьте код, версию flowly и режим экрана.";
                int fast=0;
                int peer=s?begin_screen(s,0,extend,width,height,tablet,jpeg,self.usb,&fast):0;
                if(peer){
                    self->_trackpad=fast==PCFeedback;self->_singlePointer=fast==ApplePointer;
                    self->_desktop=peer==2;self->_mobile=peer==1;
                    dispatch_async(dispatch_get_main_queue(),^{self.status(extend?@"Второй монитор · подтвердите на ПК и дождитесь включения экрана.":@"Разрешите показ на отправителе.",NO);});
                    result=[self receive:s];
                }
                SSL_free(s);
            }
            @synchronized(self){if(fd>=0)close(fd);self->_fd=-1;}
        }
        if(self->_fmt){CFRelease(self->_fmt);self->_fmt=NULL;}
        dispatch_async(dispatch_get_main_queue(),^{self.status(result,YES);});
    });
}
@end
