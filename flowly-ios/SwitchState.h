#pragma once
#include <math.h>
#include <stdbool.h>

// Values are in UIKit points, including on Retina screens.
enum { RailWidth=79, RailHeight=27, ThumbTravel=RailWidth-RailHeight };
typedef struct {
    double start;
    bool initial, dragged;
} SwitchTouch;

static inline double switchMove(SwitchTouch *s,double x){
    double delta=x-s->start;
    if(fabs(delta)>6)s->dragged=true;
    if(!s->dragged)return s->initial;
    return fmin(1,fmax(0,(double)s->initial+delta/ThumbTravel));
}
static inline bool switchRelease(SwitchTouch *s,double x,bool inside){
    if(!inside)return s->initial;
    double position=switchMove(s,x);
    return s->dragged?position>=.5:!s->initial;
}
// The "animations" preference is persisted as "noMotion".
static inline bool switchPreference(bool value,bool inverted){return value!=inverted;}
