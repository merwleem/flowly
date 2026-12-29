#pragma once
#include <math.h>
#include <stdint.h>

// Keep custom accents legible, including very pale, dark and neutral seeds.
static inline uint32_t blend(uint32_t a,uint32_t b,double k){
    uint32_t rgb=0;
    for(int s=0;s<=16;s+=8)rgb|=(uint32_t)round(((a>>s)&255)*(1-k)+((b>>s)&255)*k)<<s;
    return rgb;
}
static inline double linearChannel(uint32_t byte){
    double v=(byte&255)/255.;
    return v<=.04045?v/12.92:pow((v+.055)/1.055,2.4);
}
static inline double luminance(uint32_t rgb){
    return .2126*linearChannel(rgb>>16)+.7152*linearChannel(rgb>>8)+.0722*linearChannel(rgb);
}
static inline double contrastRatio(uint32_t a,uint32_t b){
    double u=luminance(a)+.05,v=luminance(b)+.05;
    return fmax(u,v)/fmin(u,v);
}
typedef struct {
    uint32_t paper,surface,soft,tonal,ink,muted,primary,onPrimary,spark,warning;
} Palette;
// Lift dark seeds without forcing low-saturation colors into a vivid hue.
static inline uint32_t accentLight(uint32_t seed){
    unsigned peak=fmax(seed>>16,fmax((seed>>8)&255,seed&255));
    double gain=255./fmax(86,peak);
    return ((uint32_t)round((seed>>16)*gain)<<16)|
        ((uint32_t)round(((seed>>8)&255)*gain)<<8)|(uint32_t)round((seed&255)*gain);
}
static inline uint32_t chromeColor(uint32_t seed){
    uint32_t c=blend(0x373737,accentLight(seed),.48);
    while(contrastRatio(c,0xffffff)<5.2)c=blend(c,0,.10);
    return c;
}
static inline Palette paletteFor(uint32_t seed,int night){
    Palette p;
    uint32_t hue=accentLight(seed);
    p.paper=blend(night?0x171717:0xffffff,hue,night?.19:.17);
    p.surface=blend(night?0x292929:0xffffff,hue,night?.16:.054);
    p.soft=blend(night?0x373737:0xfafafa,hue,night?.17:.21);
    p.tonal=blend(night?0x303030:0xffffff,hue,night?.26:.27);
    p.ink=blend(night?0xffffff:0x101010,hue,.056);
    p.muted=blend(p.soft,p.ink,.80);
    p.onPrimary=night?0x101010:0xffffff;
    p.primary=night?blend(seed,0xffffff,.52):seed;
    uint32_t start=p.primary;
    for(int i=1;i<=20&&(contrastRatio(p.primary,p.onPrimary)<4.65||
            contrastRatio(p.primary,p.soft)<4.55||contrastRatio(p.primary,p.paper)<4.55||
            contrastRatio(p.primary,p.surface)<4.55);i++)
        p.primary=blend(start,night?0xffffff:0,i/20.);
    p.spark=blend(0xffffff,hue,.45);
    p.warning=night?0xffc7c1:0x861527;
    return p;
}
