#import "Network.h"
#include <sys/un.h>
#include <fcntl.h>
#include <openssl/crypto.h>

// Only the app and its ReplayKit extension share this directory. The server
// password goes through a local datagram, never a plist, preferences or TLS.
typedef struct {
    char session[32];
    uint8_t action,port,password[8];
    double time;
} LocalCommand;
enum { AllowOnce=1, RevokeNow=2, EndNow=3 };
static inline NSURL *sharedFile(NSString *file){
    return [[ticketURL() URLByDeletingLastPathComponent] URLByAppendingPathComponent:file];
}
static inline BOOL writeProtected(NSDictionary *data,NSURL *to){
    if(!to)return NO;
    NSData *encoded=[NSPropertyListSerialization dataWithPropertyList:data format:NSPropertyListBinaryFormat_v1_0 options:0 error:nil];
    return [encoded writeToURL:to options:NSDataWritingAtomic|NSDataWritingFileProtectionComplete error:nil];
}
static inline BOOL localAddress(NSString *session,struct sockaddr_un *addr){
    if(session.length!=32||[session rangeOfCharacterFromSet:[[NSCharacterSet characterSetWithCharactersInString:@"0123456789abcdef"] invertedSet]].location!=NSNotFound)return NO;
    NSURL *url=sharedFile([@"c-" stringByAppendingString:[session substringToIndex:10]]);
    if(!url||strlen(url.fileSystemRepresentation)>=sizeof addr->sun_path)return NO;
    *addr=(struct sockaddr_un){.sun_family=AF_UNIX,.sun_len=sizeof *addr};
    strlcpy(addr->sun_path,url.fileSystemRepresentation,sizeof addr->sun_path);return YES;
}
static inline BOOL localCommand(NSString *session,int action,int port,NSData *password){
    struct sockaddr_un addr;
    if(!localAddress(session,&addr)||(action==AllowOnce&&password.length!=8))return NO;
    int fd=socket(AF_UNIX,SOCK_DGRAM,0);
    if(fd<0)return NO;
    fcntl(fd,F_SETFL,O_NONBLOCK);
    LocalCommand c={.action=action,.port=port==5901,.time=NSProcessInfo.processInfo.systemUptime};
    memcpy(c.session,session.UTF8String,32);
    if(action==AllowOnce)memcpy(c.password,password.bytes,8);
    BOOL ok=sendto(fd,&c,sizeof c,0,(void*)&addr,sizeof addr)==sizeof c;
    OPENSSL_cleanse(&c,sizeof c);close(fd);return ok;
}
@interface SessionControl : NSObject
@property(nonatomic,copy) void (^stopStream)(void);
-(instancetype)initWithSession:(NSString *)session;
-(void)paired:(BOOL)compatible;
-(void)firstFrame:(CGSize)size;
-(BOOL)tick:(SSL *)s paused:(BOOL)paused;
-(BOOL)gesture:(SSL *)s;
-(void)cancel;
-(void)close;
@end
