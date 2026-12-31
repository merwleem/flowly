#include "../Discovery.h"
#include "../LegacyProfile.h"
#include "../ScreenPorts.h"
#include <assert.h>
#include <stdio.h>
#include <unistd.h>
#include <sys/time.h>
#include <stdlib.h>

int main(int argc,char **argv){
    assert(flowPortAt(0,0)==42781&&flowPortAt(0,1)==42784&&flowPortAt(0,2)==42786);
    assert(flowPortAt(42786,0)==42786&&flowPortAt(42786,1)==42781&&flowPortAt(42786,2)==42784);
    assert(flowPortAt(42784,0)==42784&&flowPortAt(42784,1)==42781&&flowPortAt(42784,2)==42786);
    assert(flowPortAt(1234,0)==42781&&flowPortIndex(42782)<0&&flowPortIndex(42791)<0);
    unsigned char nonce[8]={7,6,5,4,0,1,2,3},q[12],reply[64];
    flowQuery(q,nonce);
    assert(!memcmp(q,"PRLQ",4)&&!flowAnswer(q,q,12));
    memcpy(reply,q,12);reply[3]='A';
    assert(flowAnswer(q,reply,12)&&!flowAnswer(q,reply,11)&&!flowAnswer(q,reply,13));
    reply[11]^=1;assert(!flowAnswer(q,reply,12));
    assert(flowBroadcast(inet_addr("192.168.3.12"),inet_addr("255.255.255.0"))==inet_addr("192.168.3.255"));
    assert(flowBroadcast(inet_addr("10.13.2.29"),inet_addr("255.255.252.0"))==inet_addr("10.13.3.255"));
    assert(!flowBroadcast(inet_addr("10.1.1.1"),0));
    LegacyProfile mirror=legacyProfile(0,1,1280,2048,1536,0),modern=legacyProfile(1,0,1280,2048,1536,0);
    assert(!mirror.jpeg&&mirror.width==1280&&mirror.height==960);
    assert(!modern.jpeg&&modern.width==1280&&modern.height==960);
    puts("Discovery packets, directed broadcasts, iPad mirror and arm64 profiles OK");
    if(argc==3){
        struct sockaddr_in dst={.sin_family=AF_INET,.sin_port=htons(atoi(argv[2]))};
        assert(inet_pton(AF_INET,argv[1],&dst.sin_addr)==1);
        int fd=socket(AF_INET,SOCK_DGRAM,0);
        struct timeval tv={2,0};
        assert(fd>=0&&!setsockopt(fd,SOL_SOCKET,SO_RCVTIMEO,&tv,sizeof tv));
        assert(!connect(fd,(void*)&dst,sizeof dst));
        assert(send(fd,q,sizeof q,0)==12);
        assert(flowAnswer(q,reply,recv(fd,reply,sizeof reply,0)));
        close(fd);
        puts("Live UDP code reply OK");
    }
}
