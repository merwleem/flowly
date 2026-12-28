#include "cable.h"
#include <arpa/inet.h>
#include <sys/socket.h>
#include <unistd.h>
#include <errno.h>

// usbmux forwards to loopback. A PC-created code must never race a 2.17
// connection to the original port. The five bytes only select the TLS role.
int cable_listen(int pcCode){
    int fd=socket(AF_INET,SOCK_STREAM,0),one=1;
    if(fd<0)return -1;
    struct sockaddr_in addr={.sin_family=AF_INET,.sin_port=htons(pcCode?FLOW_PC_CODE:FLOW_PHONE_CODE),
                             .sin_addr.s_addr=htonl(INADDR_LOOPBACK)};
    setsockopt(fd,SOL_SOCKET,SO_REUSEADDR,&one,sizeof one);
    if(bind(fd,(void*)&addr,sizeof addr)||listen(fd,1)){close(fd);return -1;}
    return fd;
}
int cable_accept(int listener,int sending){
    struct sockaddr_in from={0};socklen_t n=sizeof from;
    int fd=accept(listener,(void*)&from,&n);
    if(fd<0)return -1;
    if(from.sin_family!=AF_INET||from.sin_addr.s_addr!=htonl(INADDR_LOOPBACK)){close(fd);return -1;}
    #ifdef SO_NOSIGPIPE
    int one=1;
    setsockopt(fd,SOL_SOCKET,SO_NOSIGPIPE,&one,sizeof one);
    #endif
    uint8_t hello[]={'F','U','S','1',sending?1:2};
    for(size_t i=0;i<sizeof hello;){
        ssize_t sent=send(fd,hello+i,sizeof hello-i,0);
        if(sent<0&&errno==EINTR)continue;
        if(sent<=0){close(fd);return -1;}
        i+=(size_t)sent;
    }
    return fd;
}
