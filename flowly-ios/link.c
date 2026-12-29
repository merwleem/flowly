#include "link.h"
#include "build/group.h"
#include <openssl/rand.h>
#include <openssl/hmac.h>
#include <arpa/inet.h>
#include <unistd.h>
#include <string.h>

#define REQUIRE(x) do { if (!(x)) return 0; } while(0)
int receive_all(SSL *s,void *b,int n){
    while(n>0){int k=SSL_read(s,b,n); REQUIRE(k>0); b=(char*)b+k;n-=k;}
    return n==0;
}
int send_all(SSL *s,const void *b,int n){
    while(n>0){int k=SSL_write(s,b,n); REQUIRE(k>0); b=(const char*)b+k;n-=k;}
    return n==0;
}
static int send_field(SSL *s,const void *b,int n){
    uint16_t len=htons(n);
    return send_all(s,&len,2)&&send_all(s,b,n);
}
static int field(SSL *s,unsigned char *b,int limit){
    uint16_t n;
    REQUIRE(receive_all(s,&n,2));
    n=ntohs(n);
    REQUIRE(n && n<=limit && receive_all(s,b,n));
    return n;
}
static int number(SSL *s,BIGNUM *v,int write){
    unsigned char b[385]={0};
    if(write){
        int n=BN_bn2bin(v,b+1),pad=!n||(b[1]&128);
        return send_field(s,b+1-pad,n+pad);
    }
    int n=field(s,b,sizeof b);
    return n && !(b[0]&128) && BN_bin2bn(b,n,v);
}
typedef struct {
    BN_CTX *ctx;
    BIGNUM *p,*q,*g;
    SSL *s;
    char me[52],peer[52];
} Group;

// Bouncy Castle hashes length-prefixed unsigned integers and interprets
// the digest as a signed Java BigInteger.
static int challenge(Group a,BIGNUM *h,BIGNUM *base,BIGNUM *commit,BIGNUM *pub,const char *id){
    unsigned char buf[1300],digest[32];
    BIGNUM *v[]={base,commit,pub};
    int pos=0;
    for(int i=0;i<4;i++){
        int n=i==3?(int)strlen(id):BN_num_bytes(v[i]);
        uint32_t len=htonl(n);
        REQUIRE(n<=384);
        memcpy(buf+pos,&len,4);pos+=4;
        if(i==3)memcpy(buf+pos,id,n);else BN_bn2bin(v[i],buf+pos);
        pos+=n;
    }
    REQUIRE(SHA256(buf,pos,digest)&&BN_bin2bn(digest,32,h));
    if(digest[0]&128){
        BIGNUM *top=BN_CTX_get(a.ctx);
        REQUIRE(top&&BN_set_bit(top,256)&&BN_sub(h,h,top));
    }
    return BN_nnmod(h,h,a.q,a.ctx);
}
static int power(Group a,BIGNUM *out,const BIGNUM *base,const BIGNUM *exp){
    return BN_mod_exp_mont_consttime(out,base,exp,a.p,a.ctx,NULL);
}
static int mul(Group a,BIGNUM *out,BIGNUM *x,BIGNUM *y){
    return BN_mod_mul(out,x,y,a.p,a.ctx);
}
static int proof(Group a,BIGNUM *base,BIGNUM *pub,BIGNUM *secret){
    BN_CTX *c=a.ctx;
    BIGNUM *nonce=BN_CTX_get(c),*commit=BN_CTX_get(c),*r=BN_CTX_get(c),
           *h=BN_CTX_get(c),*tmp=BN_CTX_get(c);
    REQUIRE(tmp);
    if(secret){
        REQUIRE(BN_priv_rand_range(nonce,a.q)&&power(a,commit,base,nonce));
        REQUIRE(challenge(a,h,base,commit,pub,a.me));
        REQUIRE(BN_mod_mul(tmp,secret,h,a.q,c)&&BN_mod_sub(r,nonce,tmp,a.q,c));
        return number(a.s,commit,1)&&number(a.s,r,1);
    }
    REQUIRE(number(a.s,commit,0)&&number(a.s,r,0)&&BN_cmp(r,a.q)<0);
    REQUIRE(!BN_is_zero(pub)&&BN_cmp(pub,a.p)<0&&power(a,tmp,pub,a.q)&&BN_is_one(tmp));
    REQUIRE(challenge(a,h,base,commit,pub,a.peer));
    REQUIRE(power(a,tmp,base,r)&&power(a,nonce,pub,h)&&mul(a,tmp,tmp,nonce));
    return BN_cmp(tmp,commit)==0;
}
static int confirm(Group a,unsigned char key[32],BIGNUM **gx,int sending){
    unsigned char buf[1700],tag[32],other[32];
    int n=snprintf((char*)buf,sizeof buf,"KC_1_U%s%s",sending?a.me:a.peer,sending?a.peer:a.me);
    for(int i=0;i<4;i++)n+=BN_bn2bin(gx[(i+(sending?0:2))%4],buf+n);
    REQUIRE(HMAC(EVP_sha256(),key,32,buf,n,tag,NULL));
    int offset=0;
    while(offset<31 && tag[offset]==((tag[offset+1]&128)?255:0))offset++;
    if(sending)return send_field(a.s,tag+offset,32-offset);
    n=field(a.s,other,32);
    REQUIRE(n);
    unsigned char full[32];
    memset(full,(other[0]&128)?255:0,32-n);
    memcpy(full+32-n,other,n);
    return !CRYPTO_memcmp(tag,full,32);
}
static int authenticate(Group a,const char *code,unsigned char key[32]){
    BN_CTX *c=a.ctx;
    a.p=BN_CTX_get(c);a.q=BN_CTX_get(c);a.g=BN_CTX_get(c);
    REQUIRE(a.g&&BN_hex2bn(&a.p,GROUP_P)&&BN_hex2bn(&a.q,GROUP_Q)&&BN_hex2bn(&a.g,GROUP_G));
    BIGNUM *gx[4],*x[2];
    for(int i=0;i<4;i++){gx[i]=BN_CTX_get(c);REQUIRE(gx[i]);}
    for(int i=0;i<2;i++){
        x[i]=BN_CTX_get(c);
        REQUIRE(x[i]&&BN_priv_rand_range(x[i],a.q)&&!BN_is_zero(x[i]));
        REQUIRE(power(a,gx[i],a.g,x[i])&&number(a.s,gx[i],1));
    }
    for(int i=0;i<2;i++)REQUIRE(proof(a,a.g,gx[i],x[i]));
    REQUIRE(number(a.s,gx[2],0)&&number(a.s,gx[3],0)&&!BN_is_one(gx[3]));
    for(int i=2;i<4;i++)REQUIRE(proof(a,a.g,gx[i],NULL));
    BIGNUM *shared=BN_CTX_get(c),*ga=BN_CTX_get(c),*gb=BN_CTX_get(c),
           *xs=BN_CTX_get(c),*A=BN_CTX_get(c),*B=BN_CTX_get(c);
    REQUIRE(B&&mul(a,shared,gx[0],gx[2])&&mul(a,ga,shared,gx[3])&&mul(a,gb,shared,gx[1]));
    REQUIRE(!BN_is_one(ga)&&!BN_is_one(gb));
    REQUIRE(BN_bin2bn((const unsigned char*)code,6,xs)&&BN_mod_mul(xs,xs,x[1],a.q,c));
    REQUIRE(power(a,A,ga,xs)&&number(a.s,A,1)&&proof(a,ga,A,xs));
    REQUIRE(number(a.s,B,0)&&!BN_is_one(B)&&proof(a,gb,B,NULL));
    REQUIRE(BN_sub(xs,a.q,xs)&&power(a,A,gx[3],xs)&&mul(a,A,A,B)&&power(a,shared,A,x[1]));
    unsigned char data[392];
    int n=BN_bn2bin(shared,data);
    memcpy(data+n,"JPAKE_KC",8);
    int ok=SHA256(data,n+8,key)!=NULL;
    OPENSSL_cleanse(data,sizeof data);
    return ok&&confirm(a,key,gx,1)&&confirm(a,key,gx,0);
}
static int identity(SSL *s,X509 *cert,EVP_PKEY *k){
    REQUIRE(cert&&k&&X509_set_version(cert,2)&&ASN1_INTEGER_set(X509_get_serialNumber(cert),1));
    REQUIRE(X509_gmtime_adj(X509_getm_notBefore(cert),-60)&&X509_gmtime_adj(X509_getm_notAfter(cert),86400));
    X509_NAME *dn=X509_get_subject_name(cert);
    REQUIRE(X509_NAME_add_entry_by_txt(dn,"CN",MBSTRING_ASC,(unsigned char*)"flowly",-1,-1,0));
    return X509_set_issuer_name(cert,dn)&&X509_set_pubkey(cert,k)&&X509_sign(cert,k,EVP_sha256())>0
        &&SSL_use_certificate(s,cert)&&SSL_use_PrivateKey(s,k);
}
static int handshake(Group a,int fd,int host,const char *code,unsigned char key[32]){
    unsigned char hello[36]={'P','R','L','1'},digest[32],text[45];
    SSL *s=a.s;
    REQUIRE(SSL_set_fd(s,fd)&&SSL_set_min_proto_version(s,TLS1_2_VERSION));
    if(host){
        EVP_PKEY *k=EVP_EC_gen("prime256v1");
        X509 *cert=X509_new();
        int ok=identity(s,cert,k)&&X509_digest(cert,EVP_sha256(),hello+4,NULL);
        EVP_PKEY_free(k);X509_free(cert);
        REQUIRE(ok&&write(fd,hello,36)==36&&SSL_accept(s)==1);
    }else{
        REQUIRE(recv(fd,hello,36,MSG_WAITALL)==36&&!memcmp(hello,"PRL1",4)&&SSL_connect(s)==1);
        X509 *cert=SSL_get0_peer_certificate(s);
        REQUIRE(cert&&sk_X509_num(SSL_get_peer_cert_chain(s))==1&&X509_digest(cert,EVP_sha256(),digest,NULL));
        REQUIRE(!CRYPTO_memcmp(digest,hello+4,32));
    }
    REQUIRE(EVP_EncodeBlock(text,hello+4,32)==44);
    snprintf(a.me,sizeof a.me,"%s/%s",host?"send":"view",text);
    snprintf(a.peer,sizeof a.peer,"%s/%s",host?"view":"send",text);
    return authenticate(a,code,key);
}
SSL *pair_socket(int fd,const char *code,int host){
    REQUIRE(strlen(code)==6&&strspn(code,"0123456789")==6);
    SSL_CTX *ctx=SSL_CTX_new(TLS_method());
    REQUIRE(ctx);
    SSL *s=SSL_new(ctx);
    SSL_CTX_free(ctx);
    Group a={.s=s,.ctx=BN_CTX_secure_new()};
    unsigned char key[32];
    int ok=s&&a.ctx&&handshake(a,fd,host,code,key);
    OPENSSL_cleanse(key,sizeof key);
    BN_CTX_free(a.ctx);
    if(!ok){SSL_free(s);return NULL;}
    return s;
}
int begin_screen(SSL *s,int host,int extend,int width,int height,int tablet,int jpeg,int wired,int *fastPC){
    // V212: desktop modes, adaptive dimensions and fresh screenKey.
    static const char caps[]="\026\020\027\017\030\016\031\011\032\010\033\005\034\004\035\003\036\002";
    unsigned char name[192],b[192];
    // A hint for Windows encoder settings. Keep the existing capability suffix intact.
    int n=snprintf((char*)name,sizeof name,"%s%s%s\021\025\022\024%s%s",tablet?"\u200ciPad":"\u200diPhone",!wired&&!jpeg?"\014\032":"",host&&!wired?"\017\027":jpeg&&!wired?"\016\030":"",
        wired&&!host?"\023\023\024\022\025\021":"",caps);
    REQUIRE(send_field(s,name,n));
    n=field(s,b,sizeof b);
    REQUIRE(n>=18&&!memcmp(b+n-18,caps,18));
    int pc=!memcmp(b,"\u200b",3);
    // Preserve 2.17 USB flow control; Wi-Fi feedback and trackpad messages
    // need explicit support from the authenticated Windows peer.
    *fastPC=pc&&(wired?(n>=26&&!memcmp(b+n-26,"\021\025\023\023\024\022\025\021",8)):
                        (n>=24&&!memcmp(b+n-24,"\021\025\024\022\025\021",6)));
    // A mobile viewer opts into ACKs separately from PC input and rotation.
    if(host&&!wired&&!pc&&n>=26&&!memcmp(b+n-26,"\017\027\020\026\024\022\025\021",8))
        *fastPC=n>=28&&!memcmp(b+n-28,"\014\032",2)?AndroidPointer:AndroidFeedback;
    // Keep ACK pacing independent of single-pointer input. No capability
    // grants control: the owner must still allow the current session.
    if(!wired&&!pc&&host&&n>=24&&!memcmp(b+n-24,"\014\032\021\025\022\024",6))*fastPC=ApplePointer;
    if(!wired&&!pc&&!host&&n>=26&&!memcmp(b+n-26,"\014\032\017\027\021\025\022\024",8))*fastPC=ApplePointer;
    REQUIRE(host||pc||!extend);
    if(wired&&!host)REQUIRE(pc&&n>=24&&!memcmp(b+n-24,"\023\023\024\022\025\021",6));
    REQUIRE(RAND_bytes(b,16)&&send_all(s,b,16)&&receive_all(s,b,16));
    unsigned char id[33];
    REQUIRE(RAND_bytes(b,16));
    for(int i=0;i<16;i++)sprintf((char*)id+2*i,"%02x",b[i]);
    REQUIRE(send_field(s,id,32)&&field(s,b,32)==32&&memcmp(id,b,32));
    for(int i=0;i<32;i++)REQUIRE(b[i]&&strchr("0123456789abcdef",b[i]));
    uint16_t count=0;
    REQUIRE(send_all(s,&count,2)&&receive_all(s,&count,2)&&ntohs(count)<=256);
    for(int i=0;i<ntohs(count);i++)REQUIRE(receive_all(s,b,32));
    if(host)return send_all(s,"\002",1);
    REQUIRE(receive_all(s,b,1)&&b[0]==2);
    if(pc){
        b[0]=extend?14:13;
        uint32_t w=htonl(width),h=htonl(height);
        memcpy(b+1,&w,4);memcpy(b+5,&h,4);b[9]=jpeg?1:0;
        REQUIRE(send_all(s,b,10));
    }
    return pc?2:1;
}
