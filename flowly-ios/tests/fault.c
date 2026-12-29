#include "../CrashSignal.h"
#include <assert.h>
#include <sys/wait.h>
#include <stdio.h>
#include <stdlib.h>
#include <sys/resource.h>
static void check(const char *path,int signalNumber){
    pid_t pid=fork();assert(pid>=0);
    if(!pid){
        struct rlimit zero={0,0};setrlimit(RLIMIT_CORE,&zero);
        flowWatch(path);flowStage=4;
        raise(signalNumber);_exit(1);
    }
    int status=0;
    assert(waitpid(pid,&status,0)==pid&&WIFSIGNALED(status)&&WTERMSIG(status)==signalNumber);
    int fd=open(path,O_RDONLY);FlowFault record;
    assert(fd>=0&&read(fd,&record,sizeof record)==sizeof record);
    assert(record.stage==4&&record.number==(unsigned)signalNumber&&record.version==21910&&record.stamp>0);
    close(fd);
}
int main(int argc,char **argv){
    assert(argc==2);
    check(argv[1],SIGABRT);check(argv[1],SIGSEGV);
    unlink(argv[1]);
    puts("Native signal marker, replacement and exit status OK");
}
