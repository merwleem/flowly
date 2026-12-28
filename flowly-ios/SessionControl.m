#import "SessionControl.h"
#import "Remote.h"
#include <sys/stat.h>

@implementation SessionControl {
    NSString *_session,*_state;
    int _channel;
    LocalPointer _pointer;
    CGSize _size;
    dispatch_source_t _watch;
    uint64_t _grant,_announced;
    double _updated,_deadline,_lastMove,_network;
    BOOL _compatible,_offered,_cancelled,_ended,_closed;
}
-(instancetype)initWithSession:(NSString *)session{
    if((self=[super init])){
        _channel=-1;_pointer.fd=-1;_session=[session copy];_state=@"waiting";
        if(!session)return self;
        struct sockaddr_un addr;
        if(localAddress(session,&addr)){
            int fd=socket(AF_UNIX,SOCK_DGRAM,0);
            if(fd>=0){
                if(!fcntl(fd,F_SETFL,O_NONBLOCK)&&!bind(fd,(void*)&addr,sizeof addr)){
                    if(!chmod(addr.sun_path,0600))_channel=fd;
                    else {close(fd);unlink(addr.sun_path);}
                }else close(fd);
            }
        }
        // A blocked write of a large video frame must never prevent revocation
        // or keep a finger pressed. Only the network loop accesses the TLS object.
        _watch=dispatch_source_create(DISPATCH_SOURCE_TYPE_TIMER,0,0,dispatch_queue_create("flowly.access",DISPATCH_QUEUE_SERIAL));
        dispatch_source_set_timer(_watch,DISPATCH_TIME_NOW,100*NSEC_PER_MSEC,10*NSEC_PER_MSEC);
        __weak SessionControl *owner=self;
        dispatch_source_set_event_handler(_watch,^{@autoreleasepool{[owner watch];}});
        dispatch_resume(_watch);
    }
    return self;
}
-(void)state:(NSString *)state{
    _state=state;_updated=0;
}
-(void)paired:(BOOL)compatible{
    @synchronized(self){
        _compatible=compatible&&_channel>=0;
        [self state:@"starting"];
    }
}
-(void)firstFrame:(CGSize)size{
    @synchronized(self){
        _size=size;
        _offered=_compatible&&!_cancelled;
        [self state:_offered?@"ready":@"view"];
    }
}
-(void)cancel{
    @synchronized(self){
        if(_closed)return;
        _cancelled=YES;_offered=NO;_grant=0;
        localPointerClose(&_pointer);
        if(_compatible)[self state:@"revoked"];
    }
}
-(void)watch{
    double now=NSProcessInfo.processInfo.systemUptime;
    LocalCommand c={0};
    BOOL connect=NO,stop=NO;
    @synchronized(self){
        if(_closed||_ended)return;
        if(_channel>=0){
            ssize_t n=recv(_channel,&c,sizeof c,0);
            if(n!=sizeof c||memcmp(c.session,_session.UTF8String,32))c.action=0;
        }
        if(c.action==EndNow){[self cancel];stop=_ended=YES;}
        else if(c.action==RevokeNow)[self cancel];
        else if(c.action==AllowOnce&&_offered&&!_cancelled&&now>=c.time&&now-c.time<3){
            _offered=NO;connect=YES;
        }
    }
    LocalPointer candidate={.fd=-1};
    if(connect)localPointerOpen(&candidate,c.port?5901:5900,c.password);
    OPENSSL_cleanse(&c,sizeof c);
    now=NSProcessInfo.processInfo.systemUptime;
    @synchronized(self){
        if(_closed){localPointerClose(&candidate);return;}
        if(connect){
            if(candidate.fd>=0&&!_cancelled&&now-_network<2&&localPointerMatches(&candidate,_size.width,_size.height)){
                _pointer=candidate;
                while(!_grant)arc4random_buf(&_grant,sizeof _grant);
                _deadline=now+1800;[self state:@"active"];
            }else{
                localPointerClose(&candidate);[self state:@"failed"];
            }
        }
        if(_grant&&(now>=_deadline||now-_network>3||(_pointer.held&&now-_lastMove>1.5)||!localPointerLive(&_pointer)))
            [self cancel];
        if(now-_updated>=1||!_updated){
            _updated=now;
            if(!writeProtected(@{@"id":_session,@"state":_state,@"time":@(now)},sharedFile(@"live.plist"))&&_grant){
                [self cancel];stop=_ended=YES;
            }
        }
    }
    if(stop&&self.stopStream)self.stopStream();
}
-(BOOL)tick:(SSL *)s paused:(BOOL)paused{
    if(!_session)return YES;
    uint64_t value;
    @synchronized(self){
        if(_ended||_closed)return NO;
        if(!s)return YES;
        if(paused&&!_cancelled)[self cancel];
        _network=NSProcessInfo.processInfo.systemUptime;
        value=_grant;
    }
    if(_announced==value)return YES;
    uint8_t message[9]={8};
    memcpy(message+1,&value,8);_announced=value;
    return send_all(s,message,9);
}
-(BOOL)gesture:(SSL *)s{
    uint8_t b[12+48*4];
    if(!receive_all(s,b,12)||b[11]>48||!receive_all(s,b+12,4*b[11]))return NO;
    @synchronized(self){
        if(_cancelled||!_grant||_grant!=_announced||memcmp(b,&_grant,8))return YES;
        _lastMove=NSProcessInfo.processInfo.systemUptime;
        if(_lastMove>=_deadline||!localPointerInput(&_pointer,_grant,b,12+4*b[11]))[self cancel];
    }
    return YES;
}
-(void)close{
    @synchronized(self){
        if(_closed)return;
        _closed=YES;_grant=0;
        if(_watch){dispatch_source_cancel(_watch);_watch=nil;}
        localPointerClose(&_pointer);
        if(_channel>=0){
            close(_channel);_channel=-1;
            struct sockaddr_un addr;
            if(localAddress(_session,&addr))unlink(addr.sun_path);
        }
        if(_session)writeProtected(@{@"id":_session,@"state":@"ended",@"time":@(NSProcessInfo.processInfo.systemUptime)},sharedFile(@"live.plist"));
    }
}
-(void)dealloc{[self close];}
@end
