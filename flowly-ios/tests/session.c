#include "../link.h"
#include "../cable.h"
#include "../Pointer.h"
#include <arpa/inet.h>
#include <string.h>
#include <unistd.h>
int main(int argc,char **argv){
    if(argc!=4)return 1;
    int reverse=!strncmp(argv[1],"reverse",7),usb=reverse||!strncmp(argv[1],"usb",3);
    int host=!strcmp(argv[1],"send")||strstr(argv[1],"Send")!=NULL,bad=!strcmp(argv[1],"wrong");
    int listener=usb?cable_listen(reverse):-1;
    struct sockaddr_in addr={.sin_family=AF_INET,.sin_port=htons(atoi(argv[2])),.sin_addr.s_addr=htonl(INADDR_LOOPBACK)};
    int fd=socket(AF_INET,SOCK_STREAM,0);
    if(connect(fd,(void*)&addr,sizeof addr))return 1;
    if(usb){
        if(listener<0||write(fd,"\001",1)!=1)return 1;
        close(fd);fd=cable_accept(listener,host);close(listener);
        if(fd<0)return 1;
    }
    SSL *s=pair_socket(fd,bad?"000000":"012345",host);
    if(!s)return !bad;
    int fast=0;
    int ok=!bad&&begin_screen(s,host,reverse||!strcmp(argv[1],"extend"),1334,750,0,0,usb,&fast)&&fast==atoi(argv[3]);
    if(ok&&fast&&!host){
        uint8_t t,b[21];uint64_t grant;
        if(!receive_all(s,&t,1)||t!=8||!receive_all(s,&grant,8))return 1;
        double p[]={-.5,1.3};
        for(int kind=24;kind<=31;kind++){
            int n=pointerFrame(b,grant,kind,p,1,-2);
            if(n!=17||!send_all(s,b,n))return 1;
        }
        if(!receive_all(s,b,8)||memcmp(b,"\023\0\0\0\3\1\2\3",8)||!send_all(s,"\026",1))return 1;
    }else if(ok&&fast&&host){
        const uint8_t frame[]={4,0,0,0,3,0,0,0,0,0,0,0,1,0,0,0,1,1,2,3};
        uint8_t ack=0;
        if(!send_all(s,frame,sizeof frame)||!receive_all(s,&ack,1)||ack!=22)return 1;
    }
    ok=ok&&send_all(s,"\001",1);
    SSL_free(s);close(fd);
    return !ok;
}
