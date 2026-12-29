#pragma once
#include <signal.h>
#include <stdint.h>
#include <unistd.h>
#include <fcntl.h>
#include <time.h>
// Native fault handler: pre-opened private file, fixed-size record, no
// allocation, Objective-C objects, formatting, locks or stack unwinding.
typedef struct {
    uint32_t version,stamp,number,stage;
} FlowFault;
static volatile sig_atomic_t flowFD=-1,flowStage=0;
static void flowFault(int sig){
#ifdef FLOWLY_LEGACY
    const uint32_t version=21907;
#else
    const uint32_t version=21910;
#endif
    FlowFault record={version,(uint32_t)time(NULL),(uint32_t)sig,(uint32_t)flowStage};
    int fd=flowFD;
    if(fd>=0&&lseek(fd,0,SEEK_SET)>=0) (void)write(fd,&record,sizeof record);
    // SA_RESETHAND restores the OS handler. Preserve the native exit status.
    kill(getpid(),sig);
}
static void flowWatch(const char *path){
    if(flowFD>=0)return;
    int fd=open(path,O_WRONLY|O_CREAT|O_NOFOLLOW,0600);
    if(fd<0)return;
    fcntl(fd,F_SETFD,FD_CLOEXEC);
    flowFD=fd;
    int signals[]={SIGABRT,SIGILL,SIGBUS,SIGSEGV,SIGFPE,SIGTRAP};
    struct sigaction action={0};
    action.sa_handler=flowFault;
    action.sa_flags=SA_RESETHAND;
    sigfillset(&action.sa_mask);
    for(unsigned i=0;i<sizeof signals/sizeof *signals;i++){
        struct sigaction old={0};
        if(!sigaction(signals[i],NULL,&old)&&old.sa_handler==SIG_DFL)
            sigaction(signals[i],&action,NULL);
    }
}
