#include <dlfcn.h>
#include <limits.h>
#include <mach-o/dyld.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

// Keep the app's bundle identity for TCC, the Dock and the menu bar. Run
// libjli in this process, without depending on a system Java installation.
typedef int (*Launch)(int,char **,int,const char **,int,const char **,
                      const char *,const char *,const char *,const char *,
                      unsigned char,unsigned char,unsigned char,int);
int main(int argc,char **argv){
    char executable[PATH_MAX],dir[PATH_MAX],jli[PATH_MAX];
    uint32_t len=sizeof executable;
    if(_NSGetExecutablePath(executable,&len)||!realpath(executable,dir))return 1;
    char *end=strrchr(dir,'/');
    if(!end)return 1;
    *end=0;
    if(chdir(dir)||chdir("../Resources")||!realpath("runtime/lib/libjli.dylib",jli))return 2;
    void *lib=dlopen(jli,RTLD_NOW|RTLD_GLOBAL);
    if(!lib){fprintf(stderr,"flowly: %s\n",dlerror());return 3;}
    Launch launch=(Launch)dlsym(lib,"JLI_Launch");
    if(!launch)return 4;
    int test=argc==2&&!strcmp(argv[1],"--self-test");
    char *args[]={executable,"-Xmx512m","-Djava.net.preferIPv4Stack=true","-Dfile.encoding=UTF-8",
        "-Dapple.awt.application.name=flowly","-Xdock:name=flowly","-Xdock:icon=mark.png",
        "-cp","flowly.jar:bc.jar:pk.jar:util.jar:flatlaf.jar:jna.jar",
        test?"ru.pereliv.flow.MacSmoke":"ru.pereliv.flow.App",NULL};
    return launch((int)(sizeof args/sizeof args[0])-1,args,0,NULL,0,NULL,"21.0.13.1+2","21",
                  "java","openjdk",0,0,0,0);
}
