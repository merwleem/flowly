#import "Theme.h"

// Independent HSV editor. Keep the hue even when saturation or value reaches zero.
@interface AccentTrack : UIControl
@property(nonatomic) CGFloat fraction;
@property(nonatomic,strong) NSArray *stops;
@end
@implementation AccentTrack
-(instancetype)init{
    if((self=[super initWithFrame:CGRectZero])){
        self.backgroundColor=UIColor.clearColor;self.contentMode=UIViewContentModeRedraw;
        self.isAccessibilityElement=YES;self.accessibilityTraits=UIAccessibilityTraitAdjustable;
        tall(self,44);
    }
    return self;
}
-(void)setFraction:(CGFloat)n{
    _fraction=MAX(0,MIN(1,n));
    self.accessibilityValue=self.tag?[NSString stringWithFormat:@"%.0f%%",_fraction*100]:[NSString stringWithFormat:@"%.0f°",_fraction*360];
    [self setNeedsDisplay];
}
-(void)change:(CGFloat)n{
    self.fraction=n;
    [self sendActionsForControlEvents:UIControlEventValueChanged];
}
-(void)accessibilityIncrement{[self change:_fraction+.01];}
-(void)accessibilityDecrement{[self change:_fraction-.01];}
-(BOOL)beginTrackingWithTouch:(UITouch *)touch withEvent:(UIEvent *)event{
    [self change:([touch locationInView:self].x-16)/MAX(1,self.bounds.size.width-32)];return YES;
}
-(BOOL)continueTrackingWithTouch:(UITouch *)touch withEvent:(UIEvent *)event{
    return [self beginTrackingWithTouch:touch withEvent:event];
}
-(void)drawRect:(CGRect)dirty{
    if(!_stops.count||CGRectGetWidth(self.bounds)<33)return;
    CGFloat w=self.bounds.size.width,y=CGRectGetMidY(self.bounds);
    UIBezierPath *path=[UIBezierPath bezierPathWithRoundedRect:CGRectMake(4,y-10,w-8,20) cornerRadius:10];
    CGContextRef ctx=UIGraphicsGetCurrentContext();
    CGContextSaveGState(ctx);[path addClip];
    CGColorSpaceRef space=CGColorSpaceCreateDeviceRGB();
    CGGradientRef gradient=CGGradientCreateWithColors(space,(__bridge CFArrayRef)_stops,NULL);
    CGContextDrawLinearGradient(ctx,gradient,CGPointMake(16,y),CGPointMake(w-16,y),
        kCGGradientDrawsBeforeStartLocation|kCGGradientDrawsAfterEndLocation);
    CGGradientRelease(gradient);CGColorSpaceRelease(space);CGContextRestoreGState(ctx);
    [[UIColor colorWithWhite:0 alpha:.20]setStroke];[path stroke];
    CGFloat x=16+(w-32)*_fraction;
    UIBezierPath *ring=[UIBezierPath bezierPathWithOvalInRect:CGRectMake(x-13,y-13,26,26)];
    CGContextSetShadowWithColor(ctx,CGSizeMake(0,1),3,[UIColor colorWithWhite:0 alpha:.55].CGColor);
    ring.lineWidth=4;[UIColor.whiteColor setStroke];[ring stroke];
}
@end

@interface AccentPicker : UIStackView
-(instancetype)initWithTheme:(FlowTheme *)theme;
-(void)loadSeed:(uint32_t)seed;
@property(nonatomic,copy) void (^preview)(uint32_t);
@end
@implementation AccentPicker {
    AccentTrack *_h,*_s,*_v;
    UILabel *_sample;
}
-(AccentTrack *)track:(NSString *)label tag:(NSInteger)tag theme:(FlowTheme *)theme{
    [self addArrangedSubview:[theme text:label size:14 weight:UIFontWeightMedium color:theme.muted]];
    AccentTrack *a=[AccentTrack new];a.tag=tag;a.accessibilityLabel=label;
    [a addTarget:self action:@selector(updatePreview) forControlEvents:UIControlEventValueChanged];
    [self addArrangedSubview:a];return a;
}
-(instancetype)initWithTheme:(FlowTheme *)theme{
    if((self=[super initWithFrame:CGRectZero])){
        self.axis=UILayoutConstraintAxisVertical;self.spacing=3;
        _sample=[theme text:@"" size:30 weight:UIFontWeightBold color:theme.ink];
        _sample.textAlignment=NSTextAlignmentCenter;_sample.layer.cornerRadius=theme.classic?9:22;
        _sample.clipsToBounds=YES;_sample.layer.borderWidth=1;
        _sample.layer.borderColor=[theme.ink colorWithAlphaComponent:.14].CGColor;
        tall(_sample,84);[self addArrangedSubview:_sample];
        [self addArrangedSubview:({UIView *v=[UIView new];tall(v,6);v;})];
        _h=[self track:@"Оттенок" tag:0 theme:theme];
        _s=[self track:@"Насыщенность" tag:1 theme:theme];
        _v=[self track:@"Яркость" tag:2 theme:theme];
        NSMutableArray *stops=[NSMutableArray array];
        for(int i=0;i<=6;i++)[stops addObject:(__bridge id)[UIColor colorWithHue:i/6. saturation:1 brightness:1 alpha:1].CGColor];
        _h.stops=stops;[self loadSeed:theme.seed];
    }return self;
}
-(void)loadSeed:(uint32_t)seed{
    CGFloat h=0,s=0,v=0;
    [rgb(seed)getHue:&h saturation:&s brightness:&v alpha:NULL];
    _h.fraction=h;_s.fraction=s;_v.fraction=v;[self updatePreview];
}
-(void)updatePreview{
    CGFloat h=_h.fraction,s=_s.fraction,v=_v.fraction;
    UIColor *color=[UIColor colorWithHue:h saturation:s brightness:v alpha:1];
    CGFloat red=0,green=0,blue=0;
    [color getRed:&red green:&green blue:&blue alpha:NULL];
    uint32_t seed=(lround(red*255)<<16)|(lround(green*255)<<8)|lround(blue*255);
    _sample.text=[NSString stringWithFormat:@"#%06X",seed];_sample.backgroundColor=color;
    _sample.textColor=luminance(seed)>.179?UIColor.blackColor:UIColor.whiteColor;
    _s.stops=@[(__bridge id)[UIColor colorWithWhite:v alpha:1].CGColor,
               (__bridge id)[UIColor colorWithHue:h saturation:1 brightness:v alpha:1].CGColor];
    _v.stops=@[(__bridge id)UIColor.blackColor.CGColor,
               (__bridge id)[UIColor colorWithHue:h saturation:s brightness:1 alpha:1].CGColor];
    [_s setNeedsDisplay];[_v setNeedsDisplay];
    if(self.preview)self.preview(seed);
}
@end
