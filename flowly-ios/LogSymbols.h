#pragma once
// Shared artwork for the iOS 6 client and modern iOS, including pre-SF Symbols systems.
static UIImage *logSymbol(BOOL trash,CGFloat size,UIColor *color){
    UIGraphicsBeginImageContextWithOptions(CGSizeMake(size,size),NO,0);
    CGContextRef ctx=UIGraphicsGetCurrentContext();
    CGContextScaleCTM(ctx,size/24.,size/24.);
    CGContextSetLineCap(ctx,kCGLineCapRound);CGContextSetLineJoin(ctx,kCGLineJoinRound);
    CGContextSetLineWidth(ctx,1.8);[color setStroke];
    if(trash){
        CGPoint bin[]={{5,6},{6.2,20},{7.4,21.5},{16.6,21.5},{17.8,20},{19,6}};
        CGPoint lid[]={{8.5,5.5},{9.5,2.5},{14.5,2.5},{15.5,5.5}};
        CGContextAddLines(ctx,bin,6);CGContextAddLines(ctx,lid,4);
        CGContextMoveToPoint(ctx,3,5.5);CGContextAddLineToPoint(ctx,21,5.5);
        for(int x=10;x<=14;x+=4){
            CGContextMoveToPoint(ctx,x,9.5);CGContextAddLineToPoint(ctx,x,17.5);
        }
    }else{
        CGPoint arrow[]={{7.7,6.7},{12,2.4},{16.3,6.7}};
        CGContextAddLines(ctx,arrow,3);
        CGContextMoveToPoint(ctx,12,2.5);CGContextAddLineToPoint(ctx,12,15);
        CGContextMoveToPoint(ctx,8,10);CGContextAddLineToPoint(ctx,5,10);
        CGContextAddArcToPoint(ctx,4,10,4,12,1);
        CGContextAddArcToPoint(ctx,4,21.5,6,21.5,2);
        CGContextAddArcToPoint(ctx,20,21.5,20,19.5,2);
        CGContextAddArcToPoint(ctx,20,10,18,10,1);
        CGContextAddLineToPoint(ctx,16,10);
    }
    CGContextStrokePath(ctx);
    UIImage *result=UIGraphicsGetImageFromCurrentImageContext();UIGraphicsEndImageContext();
    return result;
}
