#pragma once
#include <stdint.h>
#include <math.h>
#include <string.h>

// Kind and duration are the bounded Touch fields used by Windows. The grant
// is an opaque eight-byte token; it stays in wire order for the full session.
enum {
    EscapeKey=2,DesktopKey=3,TouchDown=4,TouchMove=5,TouchUp=6,TouchAdd=7,TouchCancel=18,
    Hover=24,Click=25,RightClick=26,BeginDrag=27,MoveDrag=28,EndDrag=29,Wheel=30,ZoomWheel=31
};
static inline double unitPosition(double n){return fmin(1.0,fmax(0.0,n));}
static inline int pointerFrame(uint8_t out[21],uint64_t grant,int kind,const double *xy,int count,int steps){
    if(!grant||count<0||count>2||(count&&!xy))return 0;
    int duration=count?16:0;
    switch(kind){
        case TouchCancel:case EscapeKey:case DesktopKey:if(count)return 0;break;
        case TouchDown:if(count!=1)return 0;break;
        case TouchMove:case TouchUp:if(!count)return 0;break;
        case TouchAdd:if(count!=2)return 0;break;
        case Hover:case Click:case RightClick:case BeginDrag:case MoveDrag:case EndDrag:if(count!=1)return 0;break;
        case Wheel:case ZoomWheel:
            if(count!=1||!steps||steps < -4||steps>4)return 0;
            duration=5+steps;break;
        default:return 0;
    }
    out[0]=9;memcpy(out+1,&grant,8);out[9]=(uint8_t)kind;
    out[10]=0;out[11]=(uint8_t)duration;out[12]=(uint8_t)count;
    for(int i=0;i<2*count;i++){
        if(!isfinite(xy[i]))return 0;
        uint16_t n=(uint16_t)lround(unitPosition(xy[i])*65535);
        out[13+i*2]=n>>8;out[14+i*2]=n&255;
    }
    return 13+count*4;
}
static inline double cursorDelta(double points,double speed,double sensitivity,double span){
    double gain=.60+1.4*unitPosition((speed-70.)/780.);
    return points*gain*sensitivity/fmax(150.,span);
}
static inline int wheelSteps(double *residual,double amount,double threshold){
    *residual+=amount;
    int steps=(int)fmax(-4,fmin(4,*residual/threshold));
    *residual-=steps*threshold;
    return steps;
}
