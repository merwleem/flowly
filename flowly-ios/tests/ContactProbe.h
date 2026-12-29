#pragma once
#include "../Pointer.h"
#include "../Remote.h"

typedef struct {
    int calls,kind,fail;
    double x,y;
} Probe;
static int probe(void *context,int kind,double x,double y){
    Probe *p=context;
    if(p->fail)return 0;
    p->calls++;p->kind=kind;p->x=x;p->y=y;
    return 1;
}
static int nearPoint(Probe p,double x,double y){
    return fabs(p.x-x)<.00002&&fabs(p.y-y)<.00002;
}
