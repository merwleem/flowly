#import "Near.h"
#include <ifaddrs.h>
#include <net/if.h>
#include <fcntl.h>
#include "Discovery.h"
#include "ScreenPorts.h"

@implementation Near {
    int _fd;
    NSTimer *_timer;
    NSData *_hello;
    NSString *_beacon;
    NSMutableDictionary *_peers,*_last,*_ports;
    double _sent;
    unsigned char _query[12];
    BOOL _announce;
}
-(uint16_t)screenPort:(NSString *)ip{return [_ports[ip] unsignedShortValue];}
-(void)stop{
    [_timer invalidate];_timer=nil;
    if(_fd>=0&&_hello)close(_fd);
    _fd=-1;_hello=nil;
    if(_peers.count&&self.changed)self.changed(@{});
    _last=nil;_peers=nil;_ports=nil;
}
-(void)start{
    [self stop];
    NSUserDefaults *settings=NSUserDefaults.standardUserDefaults;
    if([settings boolForKey:@"private"])return;
    _peers=[NSMutableDictionary dictionary];_last=[NSMutableDictionary dictionary];
    _types=[NSMutableDictionary dictionary];_ports=[NSMutableDictionary dictionary];
    _fd=socket(AF_INET,SOCK_DGRAM,0);
    if(_fd<0)return;
    int one=1;
    setsockopt(_fd,SOL_SOCKET,SO_BROADCAST,&one,sizeof one);
    setsockopt(_fd,SOL_SOCKET,SO_REUSEADDR,&one,sizeof one);
    struct sockaddr_in local={.sin_len=sizeof local,.sin_family=AF_INET,.sin_port=htons(42796)};
    _announce=bind(_fd,(void*)&local,sizeof local)==0;
    // The code responder also accepts probes from an ephemeral source port.
    local.sin_port=0;
    if((!_announce&&bind(_fd,(void*)&local,sizeof local))||fcntl(_fd,F_SETFL,O_NONBLOCK)){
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
    to.sin_len=sizeof to;
    if(_announce)sendto(_fd,_hello.bytes,_hello.length,0,(void*)&to,sizeof to);
}
-(void)probe:(struct sockaddr_in)to{
    [self emit:to];
    to.sin_len=sizeof to;
    for(int i=0;i<FlowPortCount;i++){
        to.sin_port=htons(flowPorts[i]);
        sendto(_fd,_query,sizeof _query,0,(void*)&to,sizeof to);
    }
}
-(void)tick:(NSTimer *)timer{
    double now=NSProcessInfo.processInfo.systemUptime;
    BOOL changed=NO;
    if(now-_sent>=2){
        _sent=now;
        unsigned char nonce[8];arc4random_buf(nonce,sizeof nonce);flowQuery(_query,nonce);
        struct ifaddrs *list=NULL;
        if(!getifaddrs(&list)){
            for(struct ifaddrs *a=list;a;a=a->ifa_next){
                if(!a->ifa_addr||a->ifa_addr->sa_family!=AF_INET||!(a->ifa_flags&IFF_UP)||
                   !(a->ifa_flags&IFF_BROADCAST)||!a->ifa_netmask)continue;
                struct in_addr addr=((struct sockaddr_in*)a->ifa_addr)->sin_addr;
                if(!localIP(addr))continue;
                struct sockaddr_in dst={.sin_family=AF_INET,.sin_port=htons(42796)};
                dst.sin_addr.s_addr=flowBroadcast(addr.s_addr,((struct sockaddr_in*)a->ifa_netmask)->sin_addr.s_addr);
                if(dst.sin_addr.s_addr)[self probe:dst];
            }
            freeifaddrs(list);
        }
        struct sockaddr_in all={.sin_family=AF_INET,.sin_port=htons(42796),.sin_addr.s_addr=INADDR_BROADCAST};
        [self probe:all];
        for(NSString *ip in _last.allKeys)if(now-[_last[ip] doubleValue]>10){
            [_last removeObjectForKey:ip];[_peers removeObjectForKey:ip];[_types removeObjectForKey:ip];[_ports removeObjectForKey:ip];changed=YES;
        }
    }
    for(int i=0;i<32;i++){
        struct sockaddr_in from={0};socklen_t size=sizeof from;
        char bytes[385];
        ssize_t n=recvfrom(_fd,bytes,sizeof bytes,0,(void*)&from,&size);
        if(n<0)break;
        if(n>=385||!localIP(from.sin_addr))continue;
        if(flowPortIndex(ntohs(from.sin_port))>=0&&flowAnswer(_query,bytes,n)){
            NSString *ip=[NSString stringWithUTF8String:inet_ntoa(from.sin_addr)];
            if(!_last[ip]&&_last.count>=32)continue;
            _last[ip]=@(now);
            _ports[ip]=@(ntohs(from.sin_port));
            if(!_peers[ip]){
                _peers[ip]=[NSString stringWithFormat:@"Показ по коду  ·  %@",ip];
                changed=YES;
            }
            continue;
        }
        if(from.sin_port!=htons(42796))continue;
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
        _types[ip]=f[2];
        NSString *label=[NSString stringWithFormat:@"%@  ·  %@",f[3],ip];
        if(![_peers[ip] isEqual:label]){_peers[ip]=label;changed=YES;}
    }
    if(changed&&self.changed)self.changed([_peers copy]);
}
@end
