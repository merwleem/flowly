#import "Diagnostics.h"
#import "SessionControl.h"
#import "Pacing.h"
#import <ReplayKit/ReplayKit.h>
#import <VideoToolbox/VideoToolbox.h>

static void put32(NSMutableData *data,uint32_t n){
    n=htonl(n);[data appendBytes:&n length:4];
}
static NSData *packet(CMSampleBufferRef sample,BOOL config,int turns){
    CMFormatDescriptionRef fmt=CMSampleBufferGetFormatDescription(sample);
    CMVideoDimensions dim=CMVideoFormatDescriptionGetDimensions(fmt);
    NSMutableData *out=[NSMutableData data];
    if(config){
        [out appendBytes:"\003" length:1];put32(out,dim.width);put32(out,dim.height);
        for(int i=0;i<2;i++){
            const uint8_t *p=NULL;size_t n=0;int len=0;
            if(CMVideoFormatDescriptionGetH264ParameterSetAtIndex(fmt,i,&p,&n,NULL,&len)||len!=4||n>65532)return nil;
            put32(out,n+4);put32(out,1);[out appendBytes:p length:n];
        }
    }
    CMBlockBufferRef bb=CMSampleBufferGetDataBuffer(sample);
    if(!bb)return nil;
    size_t size=CMBlockBufferGetDataLength(bb);
    if(!size||size>6*1024*1024)return nil;
    [out appendBytes:"\004" length:1];put32(out,size);
    uint64_t time=CMTimeConvertScale(CMSampleBufferGetPresentationTimeStamp(sample),1000000,kCMTimeRoundingMethod_Default).value;
    put32(out,time>>32);put32(out,time);
    size_t flags=out.length;put32(out,turns<<8);
    NSUInteger offset=out.length;
    [out increaseLengthBy:size];
    uint8_t *bytes=out.mutableBytes,*p=bytes+offset;
    if(CMBlockBufferCopyDataBytes(bb,0,size,p))return nil;
    while(size){
        if(size<5)return nil;
        uint32_t n;memcpy(&n,p,4);n=ntohl(n);
        if(!n||n>size-4)return nil;
        if((p[4]&31)==5)bytes[flags+3]=1;
        memcpy(p,"\0\0\0\1",4);p+=n+4;size-=n+4;
    }
    return out;
}

@interface Upload : RPBroadcastSampleHandler
@property(atomic) BOOL stopped,active;
@property(atomic) BOOL paused;
@end
@implementation Upload {
    VTCompressionSessionRef _encoder;
    size_t _width,_height;
    BOOL _busy,_key,_config,_wired,_light,_fast;
    NSData *_pending;
    int _socketFD;
    VideoPacing _pacing;
    int _bitrate,_turns,_pendingTurns;
    CGSize _pendingSize;
    unsigned _generation;
    SessionControl *_control;
}
-(void)fail:(NSString *)message{
    if(self.stopped)return;
    self.stopped=YES;
    [self finishBroadcastWithError:[NSError errorWithDomain:@"flowly" code:1 userInfo:@{NSLocalizedDescriptionKey:message}]];
}
-(void)broadcastStartedWithSetupInfo:(NSDictionary *)info{
    flowInstall(@"upload");flowPhase(SharingVideo);
    _socketFD=-1;
    NSString *code=info[@"code"];
    BOOL usb=[info[@"usb"] boolValue];
    BOOL pcCode=NO;
    NSString *session=nil;
    if(!code){
        NSURL *url=ticketURL();
        NSDictionary *ticket=url?[NSDictionary dictionaryWithContentsOfURL:url]:nil;
        if([ticket[@"chooser"] boolValue]?![ticket[@"session"] isEqual:info[@"session"]]:info[@"session"]!=nil){
            [self fail:@"Откройте меню показа заново в flowly."];return;
        }
        if(url)[[NSFileManager defaultManager] removeItemAtURL:url error:nil];
        NSDate *expires=ticket[@"until"];
        if(expires.timeIntervalSinceNow>0&&expires.timeIntervalSinceNow<=120){
            code=ticket[@"code"];usb=[ticket[@"usb"] boolValue];pcCode=[ticket[@"pcCode"] boolValue];
            _light=[ticket[@"light"] boolValue];session=ticket[@"session"];
        }
    }
    if(!validCode(code)){[self fail:@"Сначала получите код в flowly."];return;}
    _wired=usb;_control=[[SessionControl alloc]initWithSession:session];
    __weak Upload *owner=self;
    _control.stopStream=^{[owner interrupt];};
    dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED,0),^{
        [self serve:code usb:usb pcCode:pcCode];
        [self->_control close];
    });
}
-(void)serve:(NSString *)code usb:(BOOL)usb pcCode:(BOOL)pcCode{
    int listener=usb?cable_listen(pcCode):socket(AF_INET,SOCK_STREAM,0),one=1,fd=-1;
    struct sockaddr_in addr={.sin_family=AF_INET,.sin_port=htons(42781)};
    if(!usb&&listener>=0)setsockopt(listener,SOL_SOCKET,SO_REUSEADDR,&one,sizeof one);
    if(listener>=0&&(usb||(!bind(listener,(void*)&addr,sizeof addr)&&!listen(listener,1)))){
        double deadline=CACurrentMediaTime()+120;
        struct pollfd p={listener,POLLIN,0};
        while(!self.stopped&&CACurrentMediaTime()<deadline){
            if(![_control tick:NULL paused:self.paused])break;
            int rc=poll(&p,1,150);
            if(rc<0&&errno==EINTR)continue;
            if(rc<0)break;
            if(!rc)continue;
            if(usb){fd=cable_accept(listener,1);break;}
            socklen_t len=sizeof addr;
            fd=accept(listener,(void*)&addr,&len);
            if(fd<0)break;
            if(localIP(addr.sin_addr))break;
            close(fd);fd=-1;
        }
    }
    if(listener>=0)close(listener);
    if(fd<0){[self fail:@"Не удалось дождаться зрителя. Повторите запуск."];return;}
    @synchronized(self){_socketFD=fd;}
    tune(fd);
    if(!usb){int bytes=32768;setsockopt(fd,SOL_SOCKET,SO_SNDBUF,&bytes,sizeof bytes);}
    SSL *s=self.stopped?NULL:pair_socket(fd,code.UTF8String,1);
    int fast=0;
    BOOL paired=s&&begin_screen(s,1,0,0,0,UI_USER_INTERFACE_IDIOM()==UIUserInterfaceIdiomPad,0,usb,&fast);
    if(paired){
        [_control paired:supportsPointer(fast)];
        _fast=fast==PCFeedback;
        self.active=YES;
        double last=CACurrentMediaTime();
        int frames=0,previousTurns=0;
        while(!self.stopped&&CACurrentMediaTime()-last<22)@autoreleasepool{
            if(![_control tick:s paused:self.paused||(frames&&(!self.active||CACurrentMediaTime()-last>5))])break;
            int rc=ready(s,2);
            if(rc<0)break;
            if(rc){
                uint8_t t;
                if(!receive_all(s,&t,1))break;
                last=CACurrentMediaTime();
                if(t==1){if(!send_all(s,"\001",1))break;}
                else if(t==22&&sendsFeedback(fast)){
                    @synchronized(self){if(!acknowledgePicture(&_pacing,last))break;}
                }else if(t==9&&supportsPointer(fast)){
                    if(![_control gesture:s])break;
                }
                else if(t==11||t==12){
                    if(t==11&&frames)[_control cancel];
                    @synchronized(self){self.active=t==12;_key=YES;_pending=nil;_generation++;}
                }else break;
            }
            NSData *out=nil;
            int turns=0;
            CGSize size=CGSizeZero;
            @synchronized(self){
                if(!self.paused&&self.active&&_pending&&(!sendsFeedback(fast)||reservePicture(&_pacing,CACurrentMediaTime()))){
                    out=_pending;_pending=nil;turns=_pendingTurns;size=_pendingSize;
                }
            }
            if(out){
                if(frames&&(previousTurns!=turns||((const uint8_t *)out.bytes)[0]==3))[_control cancel];
                if(!send_all(s,out.bytes,(int)out.length))break;
                if(!frames)[_control firstFrame:size turns:turns];
                previousTurns=turns;frames++;
            }
        }
    }
    self.active=NO;[_control close];
    SSL_free(s);
    @synchronized(self){close(fd);_socketFD=-1;}
    [self fail:paired?@"Зритель отключился.":@"Проверьте код и повторите показ."];
}
-(void)broadcastPaused{
    [_control cancel];
    @synchronized(self){self.paused=YES;_pending=nil;_config=YES;_generation++;}
}
-(void)broadcastResumed{@synchronized(self){_key=YES;self.paused=NO;}}
-(void)broadcastFinished{
    self.stopped=YES;self.active=NO;[_control cancel];[self interrupt];
    [self releaseEncoder];
}
-(void)interrupt{
    @synchronized(self){if(_socketFD>=0)shutdown(_socketFD,SHUT_RDWR);}
}
-(void)releaseEncoder{
    if(_encoder){VTCompressionSessionInvalidate(_encoder);CFRelease(_encoder);_encoder=NULL;}
}
-(void)processSampleBuffer:(CMSampleBufferRef)sample withType:(RPSampleBufferType)type{
    if(type!=RPSampleBufferTypeVideo||!self.active||self.stopped||self.paused)return;
    CVPixelBufferRef image=CMSampleBufferGetImageBuffer(sample);
    int fps=captureRate(_wired,_light);
    if(!image)return;
    BOOL force,config;
    unsigned generation;
    int bitrate,turns=0;
    @synchronized(self){
        if(_busy||_pending||!pictureDue(&_pacing,CACurrentMediaTime(),fps))return;
        bitrate=bitrateFor(_wired,_light,_pacing.level);
        _busy=YES;force=_key;_key=NO;generation=_generation;
    }
    if(@available(iOS 11.0,*)){
        NSNumber *orientation=(__bridge NSNumber *)CMGetAttachment(sample,(__bridge CFStringRef)RPVideoSampleOrientationKey,NULL);
        if(_fast)turns=orientation?quarterTurns(orientation.intValue):_turns;
    }
    if(_turns!=turns){_turns=turns;force=YES;}
    size_t w=CVPixelBufferGetWidth(image),h=CVPixelBufferGetHeight(image);
    if(!_encoder||w!=_width||h!=_height){
        [self releaseEncoder];_width=w;_height=h;
        double scale=MIN(1.,(_wired?1280.:_light?640.:960.)/MAX(w,h));
        if(VTCompressionSessionCreate(NULL,((int)(w*scale))&~1,((int)(h*scale))&~1,kCMVideoCodecType_H264,
                                      NULL,NULL,NULL,NULL,NULL,&_encoder)){
            [self fail:@"Не удалось открыть кодировщик H.264."];return;
        }
        NSDictionary *settings=@{(__bridge id)kVTCompressionPropertyKey_RealTime:@YES,
            (__bridge id)kVTCompressionPropertyKey_AllowFrameReordering:@NO,
            (__bridge id)kVTCompressionPropertyKey_ExpectedFrameRate:@(fps),
            (__bridge id)kVTCompressionPropertyKey_AverageBitRate:@(bitrate),
            (__bridge id)kVTCompressionPropertyKey_MaxKeyFrameInterval:@(fps),
            (__bridge id)kVTCompressionPropertyKey_ProfileLevel:(__bridge id)kVTProfileLevel_H264_Baseline_AutoLevel};
        if(VTSessionSetProperties(_encoder,(__bridge CFDictionaryRef)settings)){
            [self fail:@"Не удалось настроить кодировщик H.264."];return;
        }
        _bitrate=bitrate;
        // Optional on older VideoToolbox implementations.
        VTSessionSetProperty(_encoder,kVTCompressionPropertyKey_MaxFrameDelayCount,(__bridge CFNumberRef)@0);
        VTCompressionSessionPrepareToEncodeFrames(_encoder);
        @synchronized(self){_config=YES;}
    }else if(_bitrate!=bitrate){
        VTSessionSetProperty(_encoder,kVTCompressionPropertyKey_AverageBitRate,(__bridge CFNumberRef)@(bitrate));
        _bitrate=bitrate;
    }
    @synchronized(self){config=_config;}
    NSDictionary *opts=force||config?@{(__bridge id)kVTEncodeFrameOptionKey_ForceKeyFrame:@YES}:nil;
    OSStatus rc=VTCompressionSessionEncodeFrameWithOutputHandler(_encoder,image,CMSampleBufferGetPresentationTimeStamp(sample),
        kCMTimeInvalid,(__bridge CFDictionaryRef)opts,NULL,^(OSStatus status,VTEncodeInfoFlags flags,CMSampleBufferRef output){
        @autoreleasepool{
            NSData *data=!status&&output?packet(output,config,turns):nil;
            @synchronized(self){
                if(data&&self.active&&!self.paused&&!self.stopped&&generation==self->_generation){
                    self->_pending=data;self->_config=NO;self->_pendingTurns=turns;
                    self->_pendingSize=turns%2?CGSizeMake(h,w):CGSizeMake(w,h);
                }
                else {self->_key=YES;if(config)self->_config=YES;}
                self->_busy=NO;
            }
        }
    });
    if(rc)[self fail:@"Ошибка кодирования экрана."];
}
@end
