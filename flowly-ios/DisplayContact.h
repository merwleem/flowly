#pragma once
#include "Remote.h"
// Owned by the ReplayKit upload session. Access serialized by SessionControl.
typedef struct {
    LocalPointer pointer;
    const void *client;
    int lockToken;
} DisplayContact;
int displayContactBegin(DisplayContact *p,int turns);
int displayContactAvailable(const DisplayContact *p);
void displayContactEnd(DisplayContact *p);
