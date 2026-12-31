#pragma once
#include <arpa/inet.h>
#include <errno.h>
#include <fcntl.h>
#include <poll.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/time.h>

// Keep in sync with Android ScreenPorts. Discovery can change only the order.
enum { FlowPortCount=3 };
static const uint16_t flowPorts[FlowPortCount]={42781,42784,42786};
static inline int flowPortIndex(uint16_t port){
    for(int i=0;i<FlowPortCount;i++)if(flowPorts[i]==port)return i;
    return -1;
}
static inline uint16_t flowPortAt(uint16_t preferred,int index){
    int first=flowPortIndex(preferred);
    if(first>0){
        if(index==0)return preferred;
        if(index<=first)return flowPorts[index-1];
    }
    return flowPorts[index];
}

// A busy port may accept TCP connections without being a flowly sender.
// Wait only for its greeting. Leave the bytes for the normal pairing routine.
static inline int flowConnectScreen(int fd,struct sockaddr_in peer,uint16_t port){
    if(flowPortIndex(port)<0)return 0;
    peer.sin_port=htons(port);
    if(fcntl(fd,F_SETFL,O_NONBLOCK)<0)return 0;
    if(connect(fd,(struct sockaddr *)&peer,sizeof peer)<0){
        if(errno!=EINPROGRESS)return 0;
        int error=0;
        socklen_t len=sizeof error;
        struct pollfd wait={fd,POLLOUT,0};
        if(poll(&wait,1,2200)<=0||getsockopt(fd,SOL_SOCKET,SO_ERROR,&error,&len)||error)return 0;
    }
    if(fcntl(fd,F_SETFL,0)<0)return 0;
    struct timeval deadline={1,800000};
    if(setsockopt(fd,SOL_SOCKET,SO_RCVTIMEO,&deadline,sizeof deadline))return 0;
    char magic[4];
    return recv(fd,magic,sizeof magic,MSG_PEEK|MSG_WAITALL)==sizeof magic&&!memcmp(magic,"PRL1",4);
}
