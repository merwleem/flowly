#import <QuartzCore/QuartzCore.h>

static UIColor *ink(unsigned n) {
    return [UIColor colorWithRed:(n>>16)/255. green:((n>>8)&255)/255. blue:(n&255)/255. alpha:1];
}
#ifdef FLOWLY_LEGACY
static UIImage *glaze(BOOL blue,BOOL selected){
    UIGraphicsBeginImageContextWithOptions(CGSizeMake(12,44),YES,0);
    CGContextRef ctx=UIGraphicsGetCurrentContext();
    NSArray *stops=blue?@[ink(0x67b5ff),ink(0x2884fe),ink(0x0766f3),ink(0x0047bf)]:
        @[ink(0xb4c6de),ink(0x859dbe),ink(0x748eb2),ink(0x456692)];
    CGFloat levels[]={0,.48,.5,1};
    CGColorSpaceRef cs=CGColorSpaceCreateDeviceRGB();
    NSMutableArray *colors=[NSMutableArray array];
    for(UIColor *c in stops)[colors addObject:(__bridge id)c.CGColor];
    CGGradientRef g=CGGradientCreateWithColors(cs,(__bridge CFArrayRef)colors,levels);
    CGContextDrawLinearGradient(ctx,g,CGPointZero,CGPointMake(0,44),0);
    CGGradientRelease(g);CGColorSpaceRelease(cs);
    [[UIColor colorWithWhite:1 alpha:.55]setFill];UIRectFill(CGRectMake(0,1,12,1));
    if(selected){[[UIColor colorWithWhite:0 alpha:.26]setFill];UIRectFillUsingBlendMode(CGRectMake(0,0,12,44),kCGBlendModeNormal);}
    UIImage *result=UIGraphicsGetImageFromCurrentImageContext();UIGraphicsEndImageContext();return result;
}
static UIColor *pinstripe(void){
    UIGraphicsBeginImageContextWithOptions(CGSizeMake(7,2),YES,0);
    [ink(0xd7dfea)setFill];UIRectFill(CGRectMake(0,0,7,2));
    [ink(0xcdd6e3)setFill];UIRectFill(CGRectMake(0,0,1,2));
    [ink(0xe2e8f1)setFill];UIRectFill(CGRectMake(1,0,1,2));
    UIImage *pattern=UIGraphicsGetImageFromCurrentImageContext();UIGraphicsEndImageContext();
    return [UIColor colorWithPatternImage:pattern];
}
#endif
static void classicBox(CGRect r,CGFloat radius,unsigned color){
    [ink(color)setFill];[[UIBezierPath bezierPathWithRoundedRect:r cornerRadius:radius]fill];
}
#import "Palette.h"

// The app icon is intentionally opaque for SpringBoard. Cut the leather
// badge to its stitched contour only inside the app.
static void paintBadge(UIImage *icon,CGRect r){
    CGContextRef ctx=UIGraphicsGetCurrentContext();
    CGContextSaveGState(ctx);
    [[UIBezierPath bezierPathWithRoundedRect:r cornerRadius:r.size.width*.237] addClip];
    [icon drawInRect:CGRectInset(r,-.012*r.size.width,-.012*r.size.height)];
    CGContextRestoreGState(ctx);
}
UIImage *flowBadge(uint32_t seed){
    UIImage *icon=[UIImage imageNamed:@"Icon72"];
    CGImageRef original=icon.CGImage;
    if(!original)return icon;
    size_t n=CGImageGetWidth(original);
    CGColorSpaceRef space=CGColorSpaceCreateDeviceRGB();
    CGContextRef ctx=CGBitmapContextCreate(NULL,n,n,8,n*4,space,kCGImageAlphaPremultipliedLast|kCGBitmapByteOrder32Big);
    CGColorSpaceRelease(space);
    if(!ctx)return icon;
    CGContextDrawImage(ctx,CGRectMake(0,0,n,n),original);
    // Re-map the blue dye and sparkle, keeping the white rabbit and grain.
    unsigned char *p=CGBitmapContextGetData(ctx);
    unsigned hue=accentLight(seed);
    for(size_t i=0;i<n*n;i++,p+=4){
        int blue=p[2]-p[0];
        if(blue<=0)continue;
        int neutral=p[0];
        for(int k=0;k<3;k++)p[k]=neutral+(blue*((hue>>(16-8*k))&255)+127)/255;
    }
    CGImageRef tinted=CGBitmapContextCreateImage(ctx);
    CGContextRelease(ctx);
    if(!tinted)return icon;
    UIGraphicsBeginImageContextWithOptions(CGSizeMake(n,n),NO,1);
    paintBadge([UIImage imageWithCGImage:tinted],CGRectMake(0,0,n,n));
    CGImageRelease(tinted);
    UIImage *result=UIGraphicsGetImageFromCurrentImageContext();
    UIGraphicsEndImageContext();
    return result;
}
#ifdef FLOWLY_LEGACY
static void screen(CGRect r,BOOL pc,UIImage *icon){
    if(pc){
        classicBox(CGRectMake(CGRectGetMidX(r)-10,CGRectGetMaxY(r)-2,20,16),2,0x939ba6);
        classicBox(CGRectMake(CGRectGetMidX(r)-22,CGRectGetMaxY(r)+11,44,4),2,0xc0c7d0);
    }
    classicBox(r,7,0x939daa);classicBox(CGRectInset(r,1,1),6,pc?0xd4d8de:0x15181e);
    if(pc)classicBox(CGRectMake(r.origin.x+1,r.origin.y+1,r.size.width-2,r.size.height-13),5,0x13161b);
    CGRect glass=CGRectInset(r,pc?6:9,pc?6:9);if(pc)glass.size.height-=10;
    classicBox(glass,1,0x071450);
    CGFloat z=MIN(glass.size.height,glass.size.width)*.78;
    paintBadge(icon,CGRectMake(CGRectGetMidX(glass)-z/2,CGRectGetMidY(glass)-z/2,z,z));
}
#endif
#import "DeviceMorph.h"
