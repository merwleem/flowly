#import "Near.h"
#include <ifaddrs.h>
#include <net/if.h>
#include <fcntl.h>

@implementation Near {
    int _fd;
    NSTimer *_timer;
    NSData *_hello;
    NSString *_beacon;
    NSMutableDictionary *_peers,*_last;
    double _sent;
}
-(void)stop{
    [_timer invalidate];_timer=nil;
    if(_fd>=0&&_hello)close(_fd);
    _fd=-1;_hello=nil;
    if(_peers.count&&self.changed)self.changed(@{});
}
-(void)start{
    [self stop];
    NSUserDefaults *settings=NSUserDefaults.standardUserDefaults;
    if([settings boolForKey:@"private"])return;
    _peers=[NSMutableDictionary dictionary];_last=[NSMutableDictionary dictionary];
    _fd=socket(AF_INET,SOCK_DGRAM,0);
    if(_fd<0)return;
    int one=1;
    setsockopt(_fd,SOL_SOCKET,SO_BROADCAST,&one,sizeof one);
    setsockopt(_fd,SOL_SOCKET,SO_REUSEADDR,&one,sizeof one);
    struct sockaddr_in local={.sin_family=AF_INET,.sin_port=htons(42796)};
    if(bind(_fd,(void*)&local,sizeof local)||fcntl(_fd,F_SETFL,O_NONBLOCK)){
        close(_fd);_fd=-1;return;
    }
    BOOL tablet=UI_USER_INTERFACE_IDIOM()==UIUserInterfaceIdiomPad;
    NSString *name=[settings stringForKey:@"deviceName"];
    if(!name.length)name=tablet?@"iPad":@"iPhone";
    _beacon=[NSUUID.UUID.UUIDString.lowercaseString stringByReplacingOccurrencesOfString:@"-" withString:@""];
    _hello=[[NSString stringWithFormat:@"PL22|%@|%@|%@|Hios",_beacon,tablet?@"tablet":@"phone",name] dataUsingEncoding:NSUTF8StringEncoding];
    _sent=-10;
    _timer=[NSTimer scheduledTimerWithTimeInterval:.45 target:self selector:@selector(tick:) userInfo:nil repeats:YES];
    [self tick:_timer];
}
-(void)emit:(struct sockaddr_in)to{
    sendto(_fd,_hello.bytes,_hello.length,0,(void*)&to,sizeof to);
}
-(void)tick:(NSTimer *)timer{
    double now=NSProcessInfo.processInfo.systemUptime;
    BOOL changed=NO;
    if(now-_sent>=2){
        _sent=now;
        struct ifaddrs *list=NULL;
        if(!getifaddrs(&list)){
            for(struct ifaddrs *a=list;a;a=a->ifa_next){
                if(!a->ifa_addr||a->ifa_addr->sa_family!=AF_INET||!(a->ifa_flags&IFF_BROADCAST)||!a->ifa_broadaddr)continue;
                if(!localIP(((struct sockaddr_in*)a->ifa_addr)->sin_addr))continue;
                struct sockaddr_in dst=*(struct sockaddr_in*)a->ifa_broadaddr;
                dst.sin_port=htons(42796);[self emit:dst];
            }
            freeifaddrs(list);
        }
        struct sockaddr_in all={.sin_family=AF_INET,.sin_port=htons(42796),.sin_addr.s_addr=INADDR_BROADCAST};
        [self emit:all];
        for(NSString *ip in _last.allKeys)if(now-[_last[ip] doubleValue]>10){
            [_last removeObjectForKey:ip];[_peers removeObjectForKey:ip];changed=YES;
        }
    }
    for(int i=0;i<32;i++){
        struct sockaddr_in from={0};socklen_t size=sizeof from;
        char bytes[385];
        ssize_t n=recvfrom(_fd,bytes,sizeof bytes,0,(void*)&from,&size);
        if(n<0)break;
        if(n>=385||from.sin_port!=htons(42796)||!localIP(from.sin_addr))continue;
        NSString *text=[[NSString alloc]initWithBytes:bytes length:n encoding:NSUTF8StringEncoding];
        NSArray<NSString*> *f=[text componentsSeparatedByString:@"|"];
        if(f.count!=5||![f[0] isEqual:@"PL22"]||[f[1] isEqual:_beacon]||f[1].length!=32||
           [f[1] rangeOfCharacterFromSet:[[NSCharacterSet characterSetWithCharactersInString:@"0123456789abcdef"] invertedSet]].location!=NSNotFound||
           ![@[@"pc",@"phone",@"tablet"] containsObject:f[2]]||!f[3].length||f[3].length>64||
           [f[3] rangeOfCharacterFromSet:NSCharacterSet.controlCharacterSet].location!=NSNotFound||
           ![@[@"H",@"H3",@"H4",@"Hios"] containsObject:f[4]])continue;
        NSString *ip=[NSString stringWithUTF8String:inet_ntoa(from.sin_addr)];
        if(!_last[ip]&&_last.count>=32)continue;
        if(!_last[ip])[self emit:from];
        _last[ip]=@(now);
        NSString *label=[NSString stringWithFormat:@"%@  ·  %@",f[3],ip];
        if(![_peers[ip] isEqual:label]){_peers[ip]=label;changed=YES;}
    }
    if(changed&&self.changed)self.changed([_peers copy]);
}
@end
