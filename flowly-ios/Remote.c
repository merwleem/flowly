#include "Remote.h"
#include "Pointer.h"
#include <arpa/inet.h>
#include <netinet/tcp.h>
#include <sys/socket.h>
#include <sys/time.h>
#include <poll.h>
#include <unistd.h>
#ifdef __APPLE__
#include <CommonCrypto/CommonCryptor.h>
#else
#define OPENSSL_SUPPRESS_DEPRECATED
#include <openssl/des.h>
#endif
#include <openssl/crypto.h>

static int readBytes(int fd,void *buf,int n){
    return recv(fd,buf,n,MSG_WAITALL)==n;
}
static int writeBytes(int fd,const void *buf,int n){
    return send(fd,buf,n,0)==n;
}
static int skip(int fd,uint32_t n){
    uint8_t tmp[256];
    if(n>4096)return 0;
    while(n){
        int size=n>sizeof tmp?sizeof tmp:n;
        if(!readBytes(fd,tmp,size))return 0;
        n-=size;
    }
    return 1;
}
// Standard RFB VNC Authentication (RFC 6143 §7.2.2), only to 127.0.0.1.
static int authenticateVNC(int fd,const uint8_t password[8]){
    uint8_t challenge[16],reply[16],key[8]={0};
    if(!readBytes(fd,challenge,sizeof challenge))return 0;
    for(int i=0;i<8;i++)for(int j=0;j<8;j++)key[i]|=((password[i]>>j)&1)<<(7-j);
#ifdef __APPLE__
    size_t written=0;
    int ok=CCCrypt(kCCEncrypt,kCCAlgorithmDES,kCCOptionECBMode,key,8,NULL,challenge,16,reply,16,&written)==kCCSuccess&&written==16;
#else
    DES_key_schedule schedule;
    DES_set_key_unchecked((DES_cblock *)key,&schedule);
    for(int i=0;i<16;i+=8)DES_ecb_encrypt((DES_cblock *)(challenge+i),(DES_cblock *)(reply+i),&schedule,DES_ENCRYPT);
    OPENSSL_cleanse(&schedule,sizeof schedule);
    int ok=1;
#endif
    OPENSSL_cleanse(key,sizeof key);
    uint32_t status;
    ok=ok&&writeBytes(fd,reply,16)&&readBytes(fd,&status,4)&&status==0;
    OPENSSL_cleanse(reply,sizeof reply);
    return ok;
}
static int start(LocalPointer *p,const uint8_t password[8]){
    int fd=p->fd;
    char version[12];
    if(!readBytes(fd,version,12))return 0;
    int old=!memcmp(version,"RFB 003.003\n",12);
    if(!old&&memcmp(version,"RFB 003.007\n",12)&&memcmp(version,"RFB 003.008\n",12))return 0;
    if(!writeBytes(fd,version,12))return 0;
    if(old){
        uint32_t type;
        if(!readBytes(fd,&type,4)||ntohl(type)!=2)return 0;
    }else{
        uint8_t n,list[32];
        if(!readBytes(fd,&n,1)||!n||n>sizeof list||!readBytes(fd,list,n)||!memchr(list,2,n)||
           memchr(list,1,n)||!writeBytes(fd,"\002",1))return 0;
    }
    if(!authenticateVNC(fd,password)||!writeBytes(fd,"\001",1))return 0;
    uint8_t info[24];
    if(!readBytes(fd,info,sizeof info))return 0;
    p->width=info[0]*256+info[1];p->height=info[2]*256+info[3];
    uint32_t n;memcpy(&n,info+20,4);
    return p->width>=32&&p->width<=8192&&p->height>=32&&p->height<=8192&&skip(fd,ntohl(n));
}
int localPointerOpen(LocalPointer *p,int port,const uint8_t password[8]){
    if(p->fd>=0||(port!=5900&&port!=5901))return 0;
    for(int i=0;i<8;i++)if(password[i]<33||password[i]>126)return 0;
    int fd=socket(AF_INET,SOCK_STREAM,0),one=1;
    if(fd<0)return 0;
    struct sockaddr_in addr={.sin_family=AF_INET,.sin_port=htons(port),.sin_addr.s_addr=htonl(INADDR_LOOPBACK)};
    struct timeval deadline={1,0};
    setsockopt(fd,SOL_SOCKET,SO_RCVTIMEO,&deadline,sizeof deadline);
    setsockopt(fd,SOL_SOCKET,SO_SNDTIMEO,&deadline,sizeof deadline);
    setsockopt(fd,IPPROTO_TCP,TCP_NODELAY,&one,sizeof one);
#ifdef SO_NOSIGPIPE
    setsockopt(fd,SOL_SOCKET,SO_NOSIGPIPE,&one,sizeof one);
#endif
    *p=(LocalPointer){.fd=fd};
    if(connect(fd,(void*)&addr,sizeof addr)||!start(p,password)){localPointerClose(p);return 0;}
    return 1;
}
int localPointerLive(LocalPointer *p){
    if(p->fd<0)return 0;
    struct pollfd s={p->fd,POLLIN,0};int n=poll(&s,1,0);
    if(!n)return 1;
    if(n<0||s.revents&(POLLHUP|POLLERR|POLLNVAL))return 0;
    // Discard bell/clipboard announcements; never request pixels, clipboard or keys.
    uint8_t b[8];uint32_t len;
    if(!readBytes(p->fd,b,1))return 0;
    if(b[0]==2)return 1;
    if(b[0]!=3||!readBytes(p->fd,b+1,7))return 0;
    memcpy(&len,b+4,4);return skip(p->fd,ntohl(len));
}
int localPointerMatches(LocalPointer *p,int width,int height){
    // A scaled framebuffer is fine. Never click through an orientation or
    // aspect mismatch between the VNC service and ReplayKit's visible area.
    if(width<1||height<1||!p->width||!p->height)return 0;
    double ratio=width*(double)p->height/(height*(double)p->width);
    return ratio>=.97&&ratio<=1.03;
}
static int position(LocalPointer *p,int down){
    uint8_t msg[]={5,(uint8_t)down,p->x>>8,p->x&255,p->y>>8,p->y&255};
    p->held=down;
    return writeBytes(p->fd,msg,6);
}
void localPointerClose(LocalPointer *p){
    if(p->fd>=0){
        if(p->held)position(p,0);
        close(p->fd);
    }
    *p=(LocalPointer){.fd=-1};
}
int localPointerInput(LocalPointer *p,uint64_t grant,const uint8_t *event,int length){
    if(!grant||p->fd<0||length<12||memcmp(event,&grant,8))return 1;
    unsigned kind=event[8],dt=event[9]*256+event[10],count=event[11];
    if(kind==TouchCancel&&length==12&&count==0&&!dt)return !p->held||position(p,0);
    if(count!=1||length!=16||!dt||dt>50||(kind!=TouchDown&&kind!=TouchMove&&kind!=TouchUp))return 0;
    if(kind==TouchDown?p->held:!p->held)return 0;
    p->x=((uint32_t)(event[12]*256+event[13])*(p->width-1)+32767)/65535;
    p->y=((uint32_t)(event[14]*256+event[15])*(p->height-1)+32767)/65535;
    return position(p,kind!=TouchUp);
}
