#pragma once
#include <stdint.h>

// Pointer-only client for an existing, password-protected local RFB service.
// The endpoint, permission and password are chosen on the iPhone, never by the peer.
typedef struct {
    int fd;
    uint16_t width,height,x,y;
    int held;
} LocalPointer;
int localPointerOpen(LocalPointer *p,int port,const uint8_t password[8]);
int localPointerMatches(LocalPointer *p,int width,int height);
int localPointerLive(LocalPointer *p);
void localPointerClose(LocalPointer *p);
int localPointerInput(LocalPointer *p,uint64_t grant,const uint8_t *event,int length);
