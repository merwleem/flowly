#pragma once
#include <math.h>

// Two complete, unacknowledged pictures at most. The send time includes TLS
// and transport backpressure. Clients without feedback keep the fixed profile.
typedef struct {
    double sent[2],since,next;
    int count,samples,slow,quick,steady,level;
} VideoPacing;
static inline int reservePicture(VideoPacing *p,double now){
    if(p->count>=2)return 0;
    p->sent[p->count++]=now;
    return 1;
}
static inline int acknowledgePicture(VideoPacing *p,double now){
    if(!p->count)return 0;
    double delay=now-p->sent[0];
    if(--p->count)p->sent[0]=p->sent[1];
    if(!p->samples)p->since=now;
    p->samples++;
    if(delay>.080)p->slow++;
    if(delay<.042)p->quick++;
    if(now-p->since>=1&&p->samples>=8){
        if(p->slow*2>=p->samples){
            if(p->level<3)p->level++;
            p->steady=0;
        }else if(!p->slow&&p->quick*5>=4*p->samples){
            if(++p->steady>=6){
                if(p->level)p->level--;
                p->steady=0;
            }
        }else p->steady=0;
        p->samples=p->slow=p->quick=0;
    }
    return 1;
}
static inline int bitrateFor(int wired,int light,int level){
    const int normal[]={1800000,1270000,900000,640000};
    const int reduced[]={850000,640000,520000,450000};
    return wired?4000000:(light?reduced[level]:normal[level]);
}
static inline int captureRate(int wired,int light){
    return !wired&&light?30:60;
}
static inline int pictureDue(VideoPacing *p,double now,int fps){
    if(p->count>=2||now+.003<p->next)return 0;
    // Carry fractional frame time across callbacks: a 30 Hz source can
    // deliver 24 fps without collapsing to every second sample.
    double interval=1./fps;
    if(!p->next||now-p->next>=interval)p->next=now;
    p->next+=interval;
    return 1;
}
static inline int quarterTurns(int exif){
    switch(exif){
        case 6:return 1;
        case 3:return 2;
        case 8:return 3;
        default:return 0;
    }
}
