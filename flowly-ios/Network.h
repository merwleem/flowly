#import <UIKit/UIKit.h>
#import "link.h"
#import "cable.h"
#include <arpa/inet.h>
#include <netinet/tcp.h>
#include <poll.h>
#include <unistd.h>

static inline BOOL localIP(struct in_addr addr){
    uint32_t v=ntohl(addr.s_addr);
    return v>>24==10 || v>>20==0xac1 || v>>16==0xc0a8 || v>>16==0xa9fe;
}
static inline void tune(int fd){
    int one=1;
    struct timeval deadline={20,0};
    setsockopt(fd,SOL_SOCKET,SO_NOSIGPIPE,&one,sizeof one);
    setsockopt(fd,IPPROTO_TCP,TCP_NODELAY,&one,sizeof one);
    setsockopt(fd,SOL_SOCKET,SO_RCVTIMEO,&deadline,sizeof deadline);
    setsockopt(fd,SOL_SOCKET,SO_SNDTIMEO,&deadline,sizeof deadline);
}
static inline int ready(SSL *s,int ms){
    if(SSL_pending(s))return 1;
    struct pollfd p={SSL_get_fd(s),POLLIN,0};
    return poll(&p,1,ms);
}
#ifndef FLOWLY_LEGACY
static inline NSURL *ticketURL(void){
    NSURL *group=[[NSFileManager defaultManager] containerURLForSecurityApplicationGroupIdentifier:@"group.ru.merwleem.flowly"];
    return [group URLByAppendingPathComponent:@"broadcast.plist"];
}
#endif
static inline NSString *newCode(void){
    return [NSString stringWithFormat:@"%06u",arc4random_uniform(1000000)];
}
static inline BOOL validCode(NSString *code){
    return [code isKindOfClass:NSString.class]&&code.length==6&&
        [code rangeOfCharacterFromSet:[[NSCharacterSet characterSetWithCharactersInString:@"0123456789"] invertedSet]].location==NSNotFound;
}
