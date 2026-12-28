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
static inline Palette paletteFor(uint32_t seed,int night){
    Palette p;
    p.paper=blend(night?0x0e0e12:0xffffff,seed,night?.035:.042);
    p.surface=blend(night?0x1b1b20:0xffffff,seed,night?.053:.015);
    p.soft=blend(night?0x24242a:0xf4f3f6,seed,.075);
    p.tonal=blend(night?0x1b1a24:0xffffff,seed,night?.24:.17);
    p.ink=blend(night?0xf9f8ff:0x15141a,seed,.065);
    p.muted=blend(p.soft,p.ink,night?.76:.78);
    p.onPrimary=night?0x101017:0xffffff;
    p.primary=night?blend(seed,0xffffff,.52):seed;
    uint32_t start=p.primary;
    for(int i=1;i<=20&&(contrastRatio(p.primary,p.onPrimary)<4.65||contrastRatio(p.primary,p.soft)<4.55);i++)
        p.primary=blend(start,night?0xffffff:0,i/20.);
    p.spark=blend(0xdcf892,seed,.10);
    p.warning=night?0xffb5aa:0x991d27;
    return p;
}
