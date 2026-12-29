#include "../link.h"
#include "ContactProbe.h"
#include "../LegacyProfile.h"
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
    int pad=!strcmp(argv[1],"ipad")||!strcmp(argv[1],"reversePad");
    int modern=!strcmp(argv[1],"arm64")||!strcmp(argv[1],"reverse64");
    int extend=pad||modern||reverse||!strcmp(argv[1],"extend");
    LegacyProfile profile=legacyProfile(extend,!modern,usb?1280:960,2048,1536,0);
    int fast=0;
    int ok=!bad&&begin_screen(s,host,extend,(pad||modern)?profile.width:1334,(pad||modern)?profile.height:750,pad||modern,((pad||modern)&&profile.jpeg)||!strcmp(argv[1],"jpeg"),usb,&fast)&&fast==atoi(argv[3]);
    if(ok&&(!strcmp(argv[1],"tap")||!strcmp(argv[1],"jpeg"))){
        uint8_t t,b[21];uint64_t grant;
        if(!strcmp(argv[1],"jpeg")&&(!receive_all(s,b,17)||b[0]!=16||b[9]!=19||b[13]!=3))return 1;
        if(!receive_all(s,&t,1)||t!=8||!receive_all(s,&grant,8))return 1;
        double xy[]={.25,.75};int kinds[]={4,5,6,2,3,18};
        for(int i=0;i<6;i++){
            int n=pointerFrame(b,grant,kinds[i],xy,i<3,0);
            if(!n||!send_all(s,b,n))return 1;
        }
        if(!receive_all(s,&t,1)||t!=8||!receive_all(s,&grant,8)||grant)return 1;
    }else if(ok&&fast&&pad){
        uint8_t t;uint32_t dims[2],size;
        if(!receive_all(s,&t,1)||t!=16||!receive_all(s,dims,8)||ntohl(dims[0])!=960||ntohl(dims[1])!=720)return 1;
        for(int i=0;i<4;i++){
            if(!receive_all(s,&t,1)||t!=19||!receive_all(s,&size,4))return 1;
            uint8_t jpg[65536];size=ntohl(size);
            if(size<100||size>sizeof jpg||!receive_all(s,jpg,size))return 1;
            if(jpg[0]!=255||jpg[1]!=216||jpg[size-2]!=255||jpg[size-1]!=217)return 1;
            if(!send_all(s,"\026\021",2))return 1;
        }
    }else if(ok&&fast&&!host){
        uint8_t t,b[21];uint64_t grant;
        if(!receive_all(s,&t,1)||t!=8||!receive_all(s,&grant,8))return 1;
        double p[]={-.5,1.3};
        for(int kind=24;kind<=31;kind++){
            int n=pointerFrame(b,grant,kind,p,1,-2);
            if(n!=17||!send_all(s,b,n))return 1;
        }
        if(!receive_all(s,b,8)||memcmp(b,"\023\0\0\0\3\1\2\3",8)||!send_all(s,"\026",1))return 1;
    }else if(ok&&sendsFeedback(fast)&&host){
        const uint8_t frame[]={4,0,0,0,3,0,0,0,0,0,0,0,1,0,0,0,1,1,2,3};
        uint8_t ack=0;
        if(!send_all(s,frame,sizeof frame)||!receive_all(s,&ack,1)||ack!=22)return 1;
        if(fast==AndroidPointer&&supportsPointer(fast)){
            Probe record={0};
            LocalPointer pointer={.context=&record,.send=probe};
            uint8_t grant[]={8,1,2,3,4,5,6,7,8};
            uint64_t token;
            memcpy(&token,grant+1,8);
            if(!send_all(s,grant,9))return 1;
            int x[]={0,500,1000,0,0},y[]={2000,1000,0,2000,2000};
            for(int i=0;i<5;i++){
                uint8_t type,buf[16];
                if(!receive_all(s,&type,1)||type!=9||!receive_all(s,buf,12)||buf[11]>1||!receive_all(s,buf+12,buf[11]*4))return 1;
                if(!localPointerInput(&pointer,token,buf,12+buf[11]*4))return 1;
                const int kinds[]={TouchDown,TouchMove,TouchUp,TouchDown,TouchCancel};
                if(record.calls!=i+1||record.kind!=kinds[i]||!nearPoint(record,x[i]/1000.,y[i]/2000.))return 1;
            }
            localPointerClose(&pointer);
            memset(grant+1,0,8);
            if(!send_all(s,grant,9))return 1;
        }
    }
    ok=ok&&send_all(s,"\001",1);
    SSL_free(s);close(fd);
    return !ok;
}
