#import "Broadcast.h"

@implementation Broadcast {
    NSString *_session;
    NSMutableData *_secret;
    int _port;
    double _expires,_last;
    NSTimer *_timer;
}
-(instancetype)initWithCode:(NSString *)code usb:(BOOL)usb pcCode:(BOOL)pcCode port:(int)port password:(NSString *)password{
    if(!(self=[super init]))return nil;
    _session=[NSUUID.UUID.UUIDString.lowercaseString stringByReplacingOccurrencesOfString:@"-" withString:@""];
    _code=code;_state=@"ticket";_port=port;
    if(password.length){
        _secret=[[password dataUsingEncoding:NSASCIIStringEncoding] mutableCopy];
        if(_secret.length!=8)return nil;
    }
    _prepared=_secret.length==8;
    NSDictionary *ticket=@{@"session":_session,@"code":code,@"usb":@(usb),@"pcCode":@(pcCode),
        @"light":@([NSUserDefaults.standardUserDefaults boolForKey:@"lightWifi"]),@"until":[NSDate dateWithTimeIntervalSinceNow:120]};
    if(!writeProtected(ticket,ticketURL()))return nil;
    _expires=NSProcessInfo.processInfo.systemUptime+120;
    __weak Broadcast *weak=self;
    _timer=[NSTimer scheduledTimerWithTimeInterval:.55 repeats:YES block:^(NSTimer *timer){[weak refresh];}];
    return self;
}
-(void)clearPassword{
    if(_secret.length)OPENSSL_cleanse(_secret.mutableBytes,_secret.length);
    _secret=nil;_prepared=NO;
}
-(void)clearTicket{
    NSURL *url=ticketURL();
    if(url&&[[NSDictionary dictionaryWithContentsOfURL:url][@"session"] isEqual:_session])
        [[NSFileManager defaultManager] removeItemAtURL:url error:nil];
}
-(void)refresh{
    double now=NSProcessInfo.processInfo.systemUptime;
    NSDictionary *status=[NSDictionary dictionaryWithContentsOfURL:sharedFile(@"live.plist")];
    NSString *state=nil;
    if([status[@"id"] isEqual:_session]){
        double stamp=[status[@"time"] doubleValue];
        if(stamp>0&&stamp<=now+.1&&now-stamp<5){
            state=status[@"state"];_last=stamp;
        }
    }
    if([_state isEqual:@"finishing"]&&![state isEqual:@"ended"])state=nil;
    if(!state&&(_last?now-_last>25:now>_expires))state=@"expired";
    if(!state||[state isEqual:_state])return;
    _state=[state copy];
    if(![state isEqual:@"waiting"])_code=nil;
    if(![state isEqual:@"waiting"]&&![state isEqual:@"starting"]&&![state isEqual:@"ready"])[self clearPassword];
    if([state isEqual:@"ended"]||[state isEqual:@"expired"]){[_timer invalidate];[self clearTicket];}
    if(self.changed)self.changed();
}
-(BOOL)allow{
    if(![_state isEqual:@"ready"]||!_prepared)return NO;
    BOOL ok=localCommand(_session,AllowOnce,_port,_secret);
    [self clearPassword];return ok;
}
-(BOOL)revoke{return localCommand(_session,RevokeNow,0,nil);}
-(BOOL)finish{
    [self clearPassword];
    if([_state isEqual:@"ticket"]&&[[NSDictionary dictionaryWithContentsOfURL:ticketURL()][@"session"] isEqual:_session]){
        [self clearTicket];[_timer invalidate];return YES;
    }
    if(localCommand(_session,EndNow,0,nil))_state=@"finishing";
    return NO;
}
-(void)dealloc{[_timer invalidate];[self clearPassword];}
@end
