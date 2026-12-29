#include "Remote.h"
#include "Pointer.h"

static int releaseContact(LocalPointer *p){
    if(!p->held)return 1;
    if(!p->send||!p->send(p->context,TouchCancel,p->x,p->y))return 0;
    p->held=0;
    return 1;
}
void localPointerClose(LocalPointer *p){
    releaseContact(p);
    *p=(LocalPointer){0};
}

int localPointerInput(LocalPointer *p,uint64_t grant,const uint8_t *event,int length){
    if(!grant||!p->send||length<12||memcmp(event,&grant,8))return 1;
    unsigned kind=event[8],dt=event[9]*256+event[10],count=event[11];
    if(kind==TouchCancel&&length==12&&count==0&&!dt)return releaseContact(p);
    if(count!=1||length!=16||!dt||dt>50||(kind!=TouchDown&&kind!=TouchMove&&kind!=TouchUp))return 0;
    if(kind==TouchDown?p->held:!p->held)return 0;
    double x=(event[12]*256+event[13])/65535.,y=(event[14]*256+event[15])/65535.;
    // Map rotated viewer coordinates back to the native display.
    switch(p->turns){
        case 0:p->x=x;p->y=y;break;
        case 1:p->x=y;p->y=1-x;break;
        case 2:p->x=1-x;p->y=1-y;break;
        case 3:p->x=1-y;p->y=x;break;
        default:return 0;
    }
    if(!p->send(p->context,kind,p->x,p->y))return 0;
    p->held=kind!=TouchUp;
    return 1;
}
