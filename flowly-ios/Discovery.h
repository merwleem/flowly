#pragma once
#include <stdint.h>
#include <string.h>
#include <arpa/inet.h>

// Keep the address and mask in network order. Darwin may omit ifa_broadaddr.
static inline uint32_t flowBroadcast(uint32_t address,uint32_t mask){
    uint32_t hosts=~ntohl(mask);
    if(!mask||hosts<3||(hosts&(hosts+1)))return 0;
    return address|~mask;
}
static inline void flowQuery(unsigned char query[12],const unsigned char nonce[8]){
    memcpy(query,"PRLQ",4);
    memcpy(query+4,nonce,8);
}
static inline int flowAnswer(const unsigned char query[12],const void *bytes,size_t size){
    return size==12&&!memcmp(bytes,"PRLA",4)&&!memcmp(query+4,(const unsigned char *)bytes+4,8);
}
