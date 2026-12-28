#include "../Remote.h"
#include "../Pointer.h"
#include <arpa/inet.h>
#include <assert.h>
#include <signal.h>
#include <stdio.h>
#include <sys/socket.h>
#include <sys/wait.h>
#include <unistd.h>

// The mock owns the loopback port before any client connects. No external
// service, device, framebuffer or user credentials are involved.
enum Scenario { V33, V37, V38, NoPassword, OptionalPassword, Denied, BadDimensions, Unknown };
static void receive(int fd,void *b,int n){assert(recv(fd,b,n,MSG_WAITALL)==n);}
static void sendBytes(int fd,const void *b,int n){assert(send(fd,b,n,0)==n);}
static void checkEvent(int fd,int down,int x,int y){
    uint8_t packet[6],expected[]={5,down,x>>8,x&255,y>>8,y&255};
    receive(fd,packet,6);assert(!memcmp(packet,expected,6));
}
static void service(int server,int scenario){
    struct sockaddr_in addr;
    socklen_t len=sizeof addr;
    int fd=accept(server,(void *)&addr,&len);
    assert(fd>=0&&addr.sin_addr.s_addr==htonl(INADDR_LOOPBACK));
    char *version=scenario==V33?"RFB 003.003\n":scenario==V37?"RFB 003.007\n":
        scenario==Unknown?"RFB 004.000\n":"RFB 003.008\n";
    uint8_t buf[16]={0};
    sendBytes(fd,version,12);
    if(scenario==Unknown)goto done;
    receive(fd,buf,12);assert(!memcmp(buf,version,12));
    if(scenario==NoPassword){sendBytes(fd,"\1\1",2);goto done;}
    if(scenario==OptionalPassword){sendBytes(fd,"\2\1\2",3);goto done;}
    if(scenario==V33)sendBytes(fd,"\0\0\0\2",4);
    else {sendBytes(fd,"\1\2",2);receive(fd,buf,1);assert(buf[0]==2);}
    memset(buf,0,sizeof buf);sendBytes(fd,buf,16);
    receive(fd,buf,16);
    const uint8_t expected[]={0xe6,0xd9,0x1b,0x75,0xc9,0x41,0xf8,0x23};
    assert(!memcmp(buf,expected,8)&&!memcmp(buf+8,expected,8));
    if(scenario==Denied){sendBytes(fd,"\0\0\0\1",4);goto done;}
    sendBytes(fd,"\0\0\0\0",4);receive(fd,buf,1);assert(buf[0]==1);
    uint8_t init[24]={2,238,5,54}; // 750 x 1334
    if(scenario==BadDimensions)init[0]=64;
    sendBytes(fd,init,24);
    if(scenario==BadDimensions)goto done;
    checkEvent(fd,1,0,1333);
    checkEvent(fd,1,375,667);
    checkEvent(fd,0,749,0);
    checkEvent(fd,1,749,0);
    checkEvent(fd,0,749,0);
    checkEvent(fd,1,749,0);
    checkEvent(fd,0,749,0);
done:
    assert(read(fd,buf,1)==0);close(fd);
}
static void test(int server,int port,int scenario){
    pid_t pid=fork();assert(pid>=0);
    if(!pid){alarm(5);service(server,scenario);_exit(0);}
    LocalPointer p={.fd=-1};
    const uint8_t demo[]="abcdefgh";
    assert(!localPointerOpen(&p,80,demo));
    assert(!localPointerOpen(&p,port,(const uint8_t *)"abcdefg "));
    assert(localPointerOpen(&p,port,demo)==(scenario<=V38));
    if(scenario<=V38){
        assert(localPointerLive(&p)&&p.width==750&&p.height==1334);
        assert(localPointerMatches(&p,375,667)&&localPointerMatches(&p,538,960));
        assert(!localPointerMatches(&p,667,375)&&!localPointerMatches(&p,640,480));
        uint8_t data[21];uint64_t token=0x1234;
        double pos[]={0,1};
        int n=pointerFrame(data,token,TouchDown,pos,1,0);
        assert(localPointerInput(&p,0,data+1,n-1)&&!p.held);
        assert(localPointerInput(&p,token+1,data+1,n-1)&&!p.held);
        assert(!localPointerInput(&p,token,data+1,n-2));
        assert(localPointerInput(&p,token,data+1,n-1)&&p.held);
        assert(!localPointerInput(&p,token,data+1,n-1));
        pos[0]=pos[1]=.5;
        n=pointerFrame(data,token,TouchMove,pos,1,0);
        assert(localPointerInput(&p,token,data+1,n-1));
        pos[0]=1;pos[1]=0;
        n=pointerFrame(data,token,TouchUp,pos,1,0);
        assert(localPointerInput(&p,token,data+1,n-1)&&!p.held);
        assert(!localPointerInput(&p,token,data+1,n-1));
        n=pointerFrame(data,token,RightClick,pos,1,0);
        assert(!localPointerInput(&p,token,data+1,n-1));
        n=pointerFrame(data,token,TouchDown,pos,1,0);
        assert(localPointerInput(&p,token,data+1,n-1)&&p.held);
        n=pointerFrame(data,token,TouchCancel,NULL,0,0);
        assert(localPointerInput(&p,token,data+1,n-1)&&!p.held);
        n=pointerFrame(data,token,TouchDown,pos,1,0);
        assert(localPointerInput(&p,token,data+1,n-1)&&p.held);
        localPointerClose(&p);
        assert(!localPointerLive(&p)&&!p.held);
    }
    assert(p.fd==-1);
    int status;
    assert(waitpid(pid,&status,0)==pid&&WIFEXITED(status)&&WEXITSTATUS(status)==0);
}
int main(void){
    alarm(20);
    int server=socket(AF_INET,SOCK_STREAM,0),one=1;
    assert(server>=0);
    setsockopt(server,SOL_SOCKET,SO_REUSEADDR,&one,sizeof one);
    struct sockaddr_in addr={.sin_family=AF_INET,.sin_port=htons(5901),.sin_addr.s_addr=htonl(INADDR_LOOPBACK)};
    if(bind(server,(void *)&addr,sizeof addr)){
        addr.sin_port=htons(5900);assert(!bind(server,(void *)&addr,sizeof addr));
    }
    assert(!listen(server,1));
    for(int i=V33;i<=Unknown;i++)test(server,ntohs(addr.sin_port),i);
    close(server);
    puts("Local RFB: 3.3/3.7/3.8, password required, grant, move, lift and cancel OK");
}
