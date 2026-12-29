#pragma once
#include "PairLayout.h"
// One fixed coordinate space for every screen size. Core Animation animates
// the layers on the compositor, including on iOS 6. No per-frame UIKit drawing.
static UIImage *laptopDeck(void){
    UIGraphicsBeginImageContextWithOptions(CGSizeMake(188,35),NO,0);
    CGContextRef c=UIGraphicsGetCurrentContext();
    classicBox(CGRectMake(0,28,188,7),3.5,0x939599);
    CGPoint corners[]={{14,0},{174,0},{188,30},{0,30}};
    CGContextAddLines(c,corners,4);CGContextClosePath(c);
    CGContextSaveGState(c);CGContextClip(c);
    CGFloat stops[]={.56,.57,.59,1, .93,.94,.95,1};
    CGColorSpaceRef cs=CGColorSpaceCreateDeviceRGB();
    CGGradientRef g=CGGradientCreateWithColorComponents(cs,stops,NULL,2);
    CGContextDrawLinearGradient(c,g,CGPointZero,CGPointMake(0,29),0);
    CGGradientRelease(g);CGColorSpaceRelease(cs);
    for(int row=0;row<5;row++){
        CGFloat pitch=9.1+row*.23, y=2+row*2.9;
        for(int col=0;col<14;col++){
            int span=row==4&&col==4?6:1;
            classicBox(CGRectMake(94+(col-7)*pitch+.6,y,pitch*span-1.2,2.1),.6,0x202124);
            col+=span-1;
        }
    }
    classicBox(CGRectMake(72,17,44,10),2,0xa4a5ab);
    classicBox(CGRectMake(73,18,42,8),1.5,0xd7d8db);
    CGContextRestoreGState(c);
    classicBox(CGRectMake(80,29,28,2),1,0x707174);
    UIImage *deck=UIGraphicsGetImageFromCurrentImageContext();
    UIGraphicsEndImageContext();return deck;
}

@interface LegacyArt : UIView
@property(nonatomic) BOOL cable;
@property(nonatomic) uint32_t seed;
@property(nonatomic) BOOL dark;
@end
@implementation LegacyArt {
    CALayer *_scene;
    BOOL _moving;
    CFTimeInterval _start;
    NSArray *_times,*_curves;
}
-(instancetype)initWithFrame:(CGRect)frame{
    if((self=[super initWithFrame:frame])){
        self.userInteractionEnabled=NO;
        self.backgroundColor=UIColor.clearColor;
        _seed=0x1464da;
        if(@available(iOS 8.0,*))
            [[NSNotificationCenter defaultCenter]addObserver:self selector:@selector(reduceChanged:) name:UIAccessibilityReduceMotionStatusDidChangeNotification object:nil];
    }
    return self;
}
-(void)dealloc{[[NSNotificationCenter defaultCenter]removeObserver:self];}
-(void)reduceChanged:(NSNotification *)note{[self rebuild];}
-(void)didMoveToWindow{[super didMoveToWindow];[self rebuild];}
-(void)setHidden:(BOOL)hidden{
    if(hidden==self.hidden)return;
    [super setHidden:hidden];[self rebuild];
}
-(void)setCable:(BOOL)v{if(v!=_cable){_cable=v;[self rebuild];}}
-(void)setSeed:(uint32_t)v{if(v!=_seed){_seed=v;[self rebuild];}}
-(void)setDark:(BOOL)v{if(v!=_dark){_dark=v;[self rebuild];}}
-(void)layoutSubviews{
    [super layoutSubviews];
    [CATransaction begin];[CATransaction setDisableActions:YES];
    CGFloat scale=MIN(self.bounds.size.width/380.,self.bounds.size.height/150.);
    _scene.position=CGPointMake(CGRectGetMidX(self.bounds),CGRectGetMidY(self.bounds));
    _scene.transform=CATransform3DMakeScale(scale,scale,1);
    [CATransaction commit];
}
// Each stop holds for 1.35 s and then morphs for 0.9 s. The last transition
// returns to the exact first pose; all parts share a single timeline.
-(void)animate:(CALayer *)layer key:(NSString *)key poses:(NSArray *)poses{
    [layer setValue:poses[0] forKeyPath:key];
    if(!_moving)return;
    NSMutableArray *values=[NSMutableArray arrayWithObject:poses[0]];
    BOOL different=NO;
    for(NSUInteger i=0;i<PairCount;i++){
        if(![poses[i] isEqual:poses[0]])different=YES;
        [values addObject:poses[i]];
        [values addObject:poses[(i+1)%PairCount]];
    }
    if(!different)return;
    CAKeyframeAnimation *animation=[CAKeyframeAnimation animationWithKeyPath:key];
    animation.values=values;animation.keyTimes=_times;animation.timingFunctions=_curves;
    animation.duration=PairCount*2.25;animation.beginTime=_start;animation.repeatCount=HUGE_VALF;
    [layer addAnimation:animation forKey:key];
}
-(void)devices{
    UIImage *badge=flowBadge(_seed),*keyboard=laptopDeck();
    uint32_t hue=accentLight(_seed);
    UIColor *metal=ink(0xc9cbce),*black=ink(0x101012),*edge=ink(0x858589),*clear=UIColor.clearColor;
    NSArray *fills=@[edge,metal,metal,black,ink(0x515254),clear,ink(0x535356),edge,ink(0x232326),clear,clear,clear];
    for(int side=0;side<2;side++)for(MorphPart part=Neck;part<PartCount;part++){
        CALayer *layer;
        if(part==Glass){
            CAGradientLayer *wall=[CAGradientLayer layer];
            wall.colors=@[(__bridge id)ink(blend(0x252525,hue,.70)).CGColor,(__bridge id)ink(blend(0x0b0b0b,hue,.24)).CGColor];
            layer=wall;
        }else layer=[CALayer layer];
        layer.backgroundColor=((UIColor *)fills[part]).CGColor;
        if(part==Deck)layer.contents=(__bridge id)keyboard.CGImage;
        if(part==Badge)layer.contents=(__bridge id)badge.CGImage;
        if(part==HomeRing||part==HomeSquare){
            layer.borderColor=metal.CGColor;layer.borderWidth=part==HomeRing?1:.65;
        }
        NSMutableArray *bounds=[NSMutableArray array],*centers=[NSMutableArray array];
        NSMutableArray *radii=[NSMutableArray array],*opacities=[NSMutableArray array];
        for(unsigned i=0;i<PairCount;i++){
            MorphRect r=devicePart(i,side,part);
            [bounds addObject:[NSValue valueWithCGRect:CGRectMake(0,0,r.w,r.h)]];
            [centers addObject:[NSValue valueWithCGPoint:CGPointMake(r.x+r.w/2,r.y+r.h/2)]];
            [radii addObject:@(r.r)];[opacities addObject:@(r.alpha)];
        }
        [_scene addSublayer:layer];
        [self animate:layer key:@"bounds" poses:bounds];[self animate:layer key:@"position" poses:centers];
        [self animate:layer key:@"cornerRadius" poses:radii];[self animate:layer key:@"opacity" poses:opacities];
    }
}
-(void)connection{
    UIColor *signal=ink(paletteFor(_seed,_dark).primary);
    CALayer *link=[CALayer layer];link.bounds=CGRectMake(0,0,60,60);
    [_scene addSublayer:link];
    NSMutableArray *points=[NSMutableArray array];
    for(unsigned i=0;i<PairCount;i++)
        [points addObject:[NSValue valueWithCGPoint:CGPointMake(linkCenter(i),74)]];
    [self animate:link key:@"position" poses:points];
    if(_cable){
        CAShapeLayer *wire=[CAShapeLayer layer];
        wire.strokeColor=signal.CGColor;wire.lineWidth=4;wire.fillColor=nil;
        UIBezierPath *path=[UIBezierPath bezierPath];
        [path moveToPoint:CGPointMake(0,30)];
        [path addCurveToPoint:CGPointMake(60,30) controlPoint1:CGPointMake(28,30) controlPoint2:CGPointMake(30,59)];
        wire.path=path.CGPath;[link addSublayer:wire];
        for(int i=0;i<2;i++){
            CALayer *plug=[CALayer layer];plug.backgroundColor=signal.CGColor;plug.cornerRadius=2;
            plug.frame=CGRectMake(i?50:0,25,10,10);[link addSublayer:plug];
        }
        return;
    }
    for(int i=0;i<3;i++){
        CAShapeLayer *arc=[CAShapeLayer layer];
        arc.path=[UIBezierPath bezierPathWithArcCenter:CGPointMake(3,30) radius:14+i*14 startAngle:-.68 endAngle:.68 clockwise:YES].CGPath;
        arc.lineWidth=4.5;arc.lineCap=kCALineCapRound;arc.strokeColor=signal.CGColor;arc.fillColor=nil;
        [link addSublayer:arc];
        if(_moving){
            CAKeyframeAnimation *wave=[CAKeyframeAnimation animationWithKeyPath:@"opacity"];
            wave.values=@[@.35,@1,@.35,@.35];wave.keyTimes=@[@0,@.23,@.60,@1];
            wave.duration=1.5;wave.beginTime=_start+i*.17;wave.repeatCount=HUGE_VALF;
            arc.opacity=.35;[arc addAnimation:wave forKey:@"signal"];
        }
    }
}
-(void)rebuild{
    [_scene removeFromSuperlayer];_scene=nil;
    if(self.hidden||!self.window)return;
    _moving=![[NSUserDefaults standardUserDefaults]boolForKey:@"noMotion"];
    if(@available(iOS 8.0,*))_moving=_moving&&!UIAccessibilityIsReduceMotionEnabled();
    [CATransaction begin];[CATransaction setDisableActions:YES];
    _scene=[CALayer layer];_scene.bounds=CGRectMake(0,0,380,150);
    [self.layer addSublayer:_scene];
    _start=[_scene convertTime:CACurrentMediaTime() fromLayer:nil];
    NSMutableArray *times=[NSMutableArray arrayWithObject:@0],*curves=[NSMutableArray array];
    CAMediaTimingFunction *ease=[CAMediaTimingFunction functionWithControlPoints:.36 :0 :.16 :1];
    for(unsigned i=0;i<PairCount;i++){
        [times addObject:@((i+.6)/PairCount)];[times addObject:@((i+1.)/PairCount)];
        [curves addObject:ease];[curves addObject:ease];
    }
    _times=times;_curves=curves;
    [self devices];[self connection];
    [CATransaction commit];[self setNeedsLayout];
}
@end
