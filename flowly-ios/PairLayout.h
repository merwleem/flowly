#pragma once
#include <math.h>

typedef enum {DeskMac,BookMac,PadBlack,PhoneBlack} FormFactor;
typedef struct {double x,y,w,h,r,alpha;} MorphRect;
typedef enum {Neck,Foot,Rim,Bezel,Chin,Deck,Camera,Speaker,HomeRing,HomeSquare,Glass,Badge,PartCount} MorphPart;
static const FormFactor pairCycle[][2]={
    {DeskMac,PadBlack},{DeskMac,PhoneBlack},{BookMac,PhoneBlack},
    {PadBlack,PhoneBlack},{PadBlack,DeskMac},{PadBlack,BookMac},
    {PhoneBlack,BookMac},{PhoneBlack,DeskMac},{PhoneBlack,PadBlack},{BookMac,PadBlack}
};
enum { PairCount=sizeof(pairCycle)/sizeof(pairCycle[0]) };
static inline double housingWidth(FormFactor type){
    const double widths[]={180,160,126,64};
    return widths[type];
}
// 60 pt constant gap. Even during a morph the cable endpoints stay on the bezels.
static inline double linkCenter(unsigned frame){
    const FormFactor *pair=pairCycle[frame%PairCount];
    return 190+(housingWidth(pair[0])-housingWidth(pair[1]))/2;
}
static inline MorphRect devicePart(unsigned frame,int side,MorphPart part){
    FormFactor type=pairCycle[frame%PairCount][side];
    double width=housingWidth(type);
    double x=linkCenter(frame)+(side?1:-1)*(30+width/2);
    int desktop=type==DeskMac,laptop=type==BookMac,pad=type==PadBlack,phone=type==PhoneBlack;
    double y=desktop?7:laptop?12:pad?25:8, h=desktop?115:laptop?95:pad?98:134;
    double homeX=x+(pad?54.5:0),homeY=pad?74:y+h-9, r=phone?6.2:4.5;
    double sw=desktop?166:laptop?146:pad?96:56, sh=desktop?89:laptop?81:pad?72:99;
    double sy=desktop?14:laptop?19:pad?38:25;
    double badge=desktop?65:laptop?55:pad?46:36;
    switch(part){
    case Neck:return (MorphRect){x-15,desktop?111:y+h-4,30,desktop?29:1,1,desktop};
    case Foot:return (MorphRect){x-32,desktop?138:y+h-2,64,desktop?5:1,2,desktop};
    case Rim:return (MorphRect){x-width/2,y,width,h,pad||phone?9:7,1};
    case Bezel:return (MorphRect){x-width/2+1,y+1,width-2,desktop?101:h-2,pad||phone?8:6,1};
    case Chin:return (MorphRect){x-2,desktop?113:y+h-5,4,4,2,desktop};
    case Deck:return (MorphRect){x-(laptop?94:width/2),y+h-2,laptop?188:width,laptop?35:1,0,laptop};
    case Camera:return (MorphRect){x+(pad?-57:phone?-17:-1.5),pad?72:y+(phone?7:2),3,3,1.5,1};
    case Speaker:return (MorphRect){x-9,phone?15:y+3,18,2.4,1.2,phone};
    case HomeRing:return (MorphRect){homeX-r,homeY-r,2*r,2*r,r,pad||phone};
    case HomeSquare:return (MorphRect){homeX-2,homeY-2,4,4,1,pad};
    case Glass:return (MorphRect){x-sw/2,sy,sw,sh,1,1};
    case Badge:return (MorphRect){x-badge/2,sy+(sh-badge)/2,badge,badge,0,1};
    default:return (MorphRect){0};
    }
}
