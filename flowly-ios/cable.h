#pragma once
#include <stdint.h>

enum { FLOW_PHONE_CODE=42782, FLOW_PC_CODE=42783 };
int cable_listen(int pcCode);
int cable_accept(int listener,int sending);
