#pragma once
#include <openssl/ssl.h>
#include <stdint.h>
SSL *pair_socket(int fd, const char *code, int host);
int receive_all(SSL *s, void *b, int n);
int send_all(SSL *s, const void *b, int n);
int begin_screen(SSL *s,int host,int extend,int width,int height,int tablet,int jpeg,int wired,int *fastPC);
