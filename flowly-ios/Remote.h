#pragma once
#include <stdint.h>

// Screen coordinates are normalized, relative to the frame actually sent.
// The only supported input is a single contact. There is no input listener.
typedef int (*SendContact)(void *,int,double,double);
typedef struct {
    void *context;
    SendContact send;
    double x,y;
    int turns,held;
} LocalPointer;
void localPointerClose(LocalPointer *p);
int localPointerInput(LocalPointer *p,uint64_t grant,const uint8_t *event,int length);
