#pragma once
#include "Pointer.h"

typedef struct {
    double x,y;
    double startX,startY,lastX,lastY,startSpan,lastSpan,remainder;
    double startTime,lastTime,tapTime,tapX,tapY;
    int fingers,moved,drag,second,axis,steps;
} Pad;

static inline void padCancel(Pad *p){
    p->fingers=p->drag=p->moved=p->second=p->axis=p->steps=0;p->tapTime=0;
}
static inline void padBegin(Pad *p,int fingers,double x,double y,double span,double time){
    p->second=fingers==1&&p->tapTime>0&&time-p->tapTime<.33&&hypot(x-p->tapX,y-p->tapY)<32;
    p->tapTime=0;p->fingers=fingers;p->moved=p->drag=p->axis=p->steps=0;
    p->startTime=p->lastTime=time;p->startX=p->lastX=x;p->startY=p->lastY=y;
    p->startSpan=p->lastSpan=span;p->remainder=0;
}
// Coordinates are in local view points. Only the normalized cursor and bounded
// wheel steps are transmitted. Lifting a finger ends the entire two-finger gesture.
static inline int padMove(Pad *p,double x,double y,double span,double time,double width,double height,double sensitivity){
    p->steps=0;
    if(!p->fingers)return 0;
    double dx=x-p->lastX,dy=y-p->lastY,dt=fmax(1./120.,time-p->lastTime);
    if(p->fingers==2){
        double scroll=y-p->startY,pinch=span-p->startSpan;
        if(!p->axis){
            if(fabs(pinch)>fmax(8,fabs(scroll)*1.25))p->axis=ZoomWheel;
            else if(fabs(scroll)>6)p->axis=Wheel;
            else {if(fabs(x-p->startX)>9)p->moved=1;return 0;}
        }
        p->moved=1;
        p->steps=wheelSteps(&p->remainder,p->axis==Wheel?dy:span-p->lastSpan,p->axis==Wheel?14:23);
        p->lastSpan=span;p->lastY=y;
        return p->steps?p->axis:0;
    }
    if(!p->moved&&hypot(x-p->startX,y-p->startY)<4)return 0;
    int begin=!p->moved&&(p->second||time-p->startTime>=.42);
    if(begin)p->drag=1;
    p->moved=1;
    double speed=hypot(dx,dy)/dt;
    p->x=unitPosition(p->x+cursorDelta(dx,speed,sensitivity,width));
    p->y=unitPosition(p->y+cursorDelta(dy,speed,sensitivity,height));
    p->lastTime=time;p->lastX=x;p->lastY=y;
    return begin?BeginDrag:p->drag?MoveDrag:Hover;
}
static inline int padEnd(Pad *p,double time){
    int result=0;
    if(p->fingers){
        if(p->drag)result=EndDrag;
        else if(!p->moved){
            if(p->fingers==2||time-p->startTime>=.5)result=RightClick;
            else {result=Click;p->tapX=p->startX;p->tapY=p->startY;p->tapTime=time;}
        }
    }
    p->drag=p->fingers=p->steps=0;
    return result;
}
