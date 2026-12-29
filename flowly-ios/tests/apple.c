#include "../link.h"
#include "../Pointer.h"
#include "ContactProbe.h"
#include <assert.h>
#include <sys/socket.h>
#include <sys/wait.h>
#include <unistd.h>
int main(void){
    int f[2],mode=0;
    assert(!socketpair(AF_UNIX,SOCK_STREAM,0,f));
    pid_t child=fork();
    assert(child>=0);
    int host=child!=0;
    close(f[!host]);
    SSL *s=pair_socket(f[host],"012345",host);
    assert(s&&begin_screen(s,host,0,0,0,!host,0,0,&mode)==1);
    assert(mode==ApplePointer&&supportsPointer(mode)&&!sendsFeedback(mode));
    uint8_t b[21]={8,9,8,7,6,5,4,3,2};
    uint64_t token=0;
    if(host){
        memcpy(&token,b+1,8);
        assert(send_all(s,b,9));
        Probe record={0};
        LocalPointer p={.context=&record,.send=probe};
        for(int i=0;i<3;i++){
            assert(receive_all(s,b,17)&&b[0]==9&&b[9]==TouchDown+i);
            assert(localPointerInput(&p,token,b+1,16));
            assert(record.calls==i+1&&record.kind==TouchDown+i&&nearPoint(record,i*.5,.25));
        }
        localPointerClose(&p);
        int status=0;
        assert(waitpid(child,&status,0)==child&&WIFEXITED(status)&&!WEXITSTATUS(status));
        puts("iOS to iOS: single touch, drag and release without a VNC connection OK");
    }else{
        assert(receive_all(s,b,9)&&b[0]==8);
        memcpy(&token,b+1,8);
        for(int i=0;i<3;i++){
            double xy[]={i*.5,.25};
            assert(pointerFrame(b,token,TouchDown+i,xy,1,0)==17&&send_all(s,b,17));
        }
    }
    SSL_free(s);close(f[host]);return 0;
}
