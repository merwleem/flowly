#import "Theme.h"

static void box(CGRect r,CGFloat radius,UIColor *color){
    [color setFill];[[UIBezierPath bezierPathWithRoundedRect:r cornerRadius:radius] fill];
}
static void star(CGPoint c,CGFloat a,UIColor *color){
    UIBezierPath *path=[UIBezierPath bezierPath];
    [path moveToPoint:CGPointMake(c.x,c.y-a)];
    for(int i=0;i<4;i++){
        double t=i*M_PI_2;
        [path addQuadCurveToPoint:CGPointMake(c.x+a*cos(t),c.y+a*sin(t))
                     controlPoint:CGPointMake(c.x+a*.19*cos(t-M_PI_4),c.y+a*.19*sin(t-M_PI_4))];
    }
    [color setFill];[path fill];
}
static void flower(CGPoint c,CGFloat a,int count,UIColor *color){
    UIBezierPath *path=[UIBezierPath bezierPath];
    for(int i=0;i<180;i++){
        double angle=i*M_PI/90,r=a*(1+.085*cos(count*angle));
        CGPoint p=CGPointMake(c.x+r*cos(angle),c.y+r*sin(angle));
        if(!i)[path moveToPoint:p];else [path addLineToPoint:p];
    }
    [path closePath];[color setFill];[path fill];
}
UIImage *flowSymbol(FlowIcon kind,CGFloat size,UIColor *ink){
    UIGraphicsBeginImageContextWithOptions(CGSizeMake(size,size),NO,0);
    CGContextRef ctx=UIGraphicsGetCurrentContext();CGContextScaleCTM(ctx,size/24,size/24);
    UIBezierPath *p=[UIBezierPath bezierPath];
    void (^line)(CGFloat,CGFloat,CGFloat,CGFloat)=^(CGFloat x,CGFloat y,CGFloat a,CGFloat b){
        [p moveToPoint:CGPointMake(x,y)];[p addLineToPoint:CGPointMake(a,b)];
    };
    void (^rect)(CGFloat,CGFloat,CGFloat,CGFloat,CGFloat)=^(CGFloat x,CGFloat y,CGFloat w,CGFloat h,CGFloat r){
        [p appendPath:[UIBezierPath bezierPathWithRoundedRect:CGRectMake(x,y,w,h) cornerRadius:r]];
    };
    void (^arc)(CGFloat,CGFloat,CGFloat,CGFloat,CGFloat)=^(CGFloat x,CGFloat y,CGFloat r,CGFloat a,CGFloat b){
        [p appendPath:[UIBezierPath bezierPathWithArcCenter:CGPointMake(x,y) radius:r startAngle:a endAngle:b clockwise:YES]];
    };
    switch(kind){
        case WifiIcon:
            for(int r=5;r<=15;r+=5)arc(12,19,r,-2.36,-.78);
            box(CGRectMake(10.5,17.5,3,3),1.5,ink);break;
        case CableIcon:
            rect(6,5,12,8,2);line(9,2,9,5);line(15,2,15,5);line(12,13,12,16);
            [p addCurveToPoint:CGPointMake(4,17) controlPoint1:CGPointMake(12,23) controlPoint2:CGPointMake(4,23)];
            line(4,17,4,16);break;
        case CastIcon:
            line(2,8,2,6);[p addQuadCurveToPoint:CGPointMake(5,4) controlPoint:CGPointMake(2,4)];
            [p addLineToPoint:CGPointMake(19,4)];[p addQuadCurveToPoint:CGPointMake(22,7) controlPoint:CGPointMake(22,4)];
            [p addLineToPoint:CGPointMake(22,17)];[p addQuadCurveToPoint:CGPointMake(19,20) controlPoint:CGPointMake(22,20)];
            [p addLineToPoint:CGPointMake(14,20)];
            for(int r=4;r<=8;r+=4)arc(2.5,20,r,-M_PI_2,0);
            box(CGRectMake(1,18.5,3,3),1.5,ink);break;
        case ScreenIcon:case DesktopIcon:
            rect(2,4,20,14,2.7);line(8,21,16,21);
            if(kind==DesktopIcon)line(12,18,12,21);
            else {line(9,9,9,13);[p addLineToPoint:CGPointMake(14,11)];[p addLineToPoint:CGPointMake(9,9)];}
            break;
        case GearIcon:
            rect(8.7,8.7,6.6,6.6,3.3);
            for(int i=0;i<=32;i++){
                double a=M_PI*i/16,r=(i%4==0||i%4==1)?10.4:8.25;
                CGPoint v=CGPointMake(12+r*cos(a),12+r*sin(a));
                if(i)[p addLineToPoint:v];else [p moveToPoint:v];
            }break;
        case HelpIcon:
            rect(2,2,20,20,10);arc(12,9,3,-M_PI,M_PI*.46);
            [p addLineToPoint:CGPointMake(12,13.4)];box(CGRectMake(10.8,16,2.4,2.4),1.2,ink);break;
        case BackIcon:line(20,12,4,12);line(11,5,4,12);[p addLineToPoint:CGPointMake(11,19)];break;
        case ArrowIcon:line(4,12,20,12);line(13,5,20,12);[p addLineToPoint:CGPointMake(13,19)];break;
        case CheckIcon:line(4,12,10,18);[p addLineToPoint:CGPointMake(20,6)];break;
        case StopIcon:box(CGRectMake(5,5,14,14),3,ink);break;
        case PersonIcon:rect(8,3,8,8,4);arc(12,21,8,M_PI,2*M_PI);line(4,21,20,21);break;
        case KeyIcon:rect(2,7,10,10,5);line(12,12,22,12);line(21,12,21,16);line(17,12,17,15);break;
        case TouchIcon:rect(5,2,14,20,7);line(12,2,12,10);line(5,10,19,10);break;
        case SparkIcon:star(CGPointMake(10,13),10,ink);star(CGPointMake(18,5),4,ink);break;
        default:break;
    }
    p.lineWidth=1.95;p.lineCapStyle=kCGLineCapRound;p.lineJoinStyle=kCGLineJoinRound;[ink setStroke];[p stroke];
    UIImage *image=UIGraphicsGetImageFromCurrentImageContext();UIGraphicsEndImageContext();return image;
}

// Use cached device images and animate their layers. No per-frame redraw on an A8.
static UIImage *device(FlowTheme *theme,BOOL phone){
    CGFloat w=phone?62:136,h=phone?116:80,r=phone?11:7;
    UIGraphicsBeginImageContextWithOptions(CGSizeMake(w+16,h+36),NO,0);
    CGContextRef g=UIGraphicsGetCurrentContext();CGContextTranslateCTM(g,8,8);
    UIColor *edge=rgb(blend(0x17152a,theme.seed,.22));
    if(!phone){
        box(CGRectMake(w/2-9,h,18,21),3,edge);
        box(CGRectMake(w/2-28,h+17,56,6),3,edge);
    }
    box(CGRectMake(-5,-1,w+11,h+10),r+4,[edge colorWithAlphaComponent:.32]);
    box(CGRectMake(-5,-5,w+10,h+10),r+4,edge);
    CGContextSaveGState(g);
    [[UIBezierPath bezierPathWithRoundedRect:CGRectMake(0,0,w,h) cornerRadius:r] addClip];
    box(CGRectMake(0,0,w,h),0,rgb(0xffaf92));
    CGFloat d=MIN(w,h)*.47;
    box(CGRectMake(w*.67-d/2,h*.33-d/2,d,d),d/2,rgb(0xffedab));
    CGFloat waves[][3]={{.46,.06,.86},{.63,1.12,.17},{.79,.45,1.1}};
    NSArray *shades=@[rgb(blend(0xffffff,theme.seed,.51)),rgb(blend(0x7743db,theme.seed,.68)),rgb(blend(0x231842,theme.seed,.34))];
    for(int i=0;i<3;i++){
        UIBezierPath *path=[UIBezierPath bezierPath];[path moveToPoint:CGPointMake(-2,h*waves[i][0])];
        [path addCurveToPoint:CGPointMake(w+3,h*(waves[i][0]-.06))
                controlPoint1:CGPointMake(w*.38,h*waves[i][1]) controlPoint2:CGPointMake(w*.7,h*waves[i][2])];
        [path addLineToPoint:CGPointMake(w+3,h+2)];[path addLineToPoint:CGPointMake(-2,h+2)];
        [shades[i] setFill];[path fill];
    }
    if(phone){
        box(CGRectMake(w*.5-10,3,20,4),2,edge);
        box(CGRectMake(w*.5-11,h-6,22,2),1,UIColor.whiteColor);
    }
    CGContextRestoreGState(g);
    UIImage *image=UIGraphicsGetImageFromCurrentImageContext();UIGraphicsEndImageContext();return image;
}
static void drift(UIView *view,NSString *path,CGFloat a,CGFloat b,double time){
    if(!motionEnabled())return;
    CABasicAnimation *anim=[CABasicAnimation animationWithKeyPath:path];
    anim.fromValue=@(a);anim.toValue=@(b);anim.duration=time;anim.autoreverses=YES;anim.repeatCount=HUGE_VALF;
    anim.timingFunction=[CAMediaTimingFunction functionWithName:kCAMediaTimingFunctionEaseInEaseOut];
    [view.layer addAnimation:anim forKey:path];
}
@interface FlowArt : UIView
@property(nonatomic,strong) FlowTheme *colors;
@property(nonatomic,strong) UIView *group;
@end
@implementation FlowArt
-(void)layoutSubviews{
    [super layoutSubviews];
    if(!_group)return;
    CGFloat w=self.bounds.size.width,h=self.bounds.size.height;
    _group.center=CGPointMake(w/2,h/2);CGFloat s=MIN(w/326.,h/188.);
    _group.transform=CGAffineTransformMakeScale(s,s);
}
-(void)drawRect:(CGRect)dirty{
    CGFloat w=self.bounds.size.width,h=self.bounds.size.height;
    if(!_group){
        UIColor *ink=[_colors.primary colorWithAlphaComponent:_colors.dark?.075:.055];
        CGFloat a=MIN(w,h);
        flower(CGPointMake(.98*w,h*.19),a*.22,12,ink);star(CGPointMake(.72*w,.075*h),a*.049,ink);
        flower(CGPointMake(0,h*.76),a*.18,7,ink);star(CGPointMake(.84*w,.88*h),a*.08,ink);
        return;
    }
    CGFloat scale=MIN(w/326.,h/188.);
    CGContextRef g=UIGraphicsGetCurrentContext();
    CGContextTranslateCTM(g,w/2,h/2);CGContextScaleCTM(g,scale,scale);
    flower(CGPointZero,81,10,[_colors.primary colorWithAlphaComponent:.19]);
    star(CGPointMake(-125,-45),14,_colors.primary);star(CGPointMake(126,-57),16,rgb(0xf97c4a));
    star(CGPointMake(103,-71),7,_colors.primary);star(CGPointMake(-121,46),9,_colors.primary);
    UIBezierPath *wave=[UIBezierPath bezierPath];[wave moveToPoint:CGPointMake(-4,70)];
    for(int i=0;i<3;i++){
        CGFloat x=-4+20*i;
        [wave addCurveToPoint:CGPointMake(x+20,70) controlPoint1:CGPointMake(x+10,58) controlPoint2:CGPointMake(x+10,82)];
    }
    [_colors.primary setStroke];wave.lineWidth=3.5;wave.lineCapStyle=kCGLineCapRound;[wave stroke];
}
@end
UIView *flowPaper(FlowTheme *theme){
    FlowArt *art=[FlowArt new];art.colors=theme;art.userInteractionEnabled=NO;art.backgroundColor=theme.paper;
    art.contentMode=UIViewContentModeRedraw;return art;
}
UIView *flowHero(FlowTheme *theme){
    FlowArt *art=(FlowArt *)flowPaper(theme);art.backgroundColor=theme.tonal;
    art.layer.cornerRadius=40;art.clipsToBounds=YES;art.group=[[UIView alloc]initWithFrame:CGRectMake(0,0,326,188)];
    [art addSubview:art.group];
    for(int i=0;i<2;i++){
        UIImageView *screen=[[UIImageView alloc]initWithImage:device(theme,i==1)];
        screen.center=i?CGPointMake(93,103):CGPointMake(218,93);
        screen.transform=CGAffineTransformMakeRotation(i?-.15:.08);
        [art.group addSubview:screen];drift(screen,@"transform.translation.y",i?-4:4,i?4:-4,1.85);
    }
    UIGraphicsBeginImageContextWithOptions(CGSizeMake(66,66),NO,0);
    flower(CGPointMake(33,33),29,10,theme.spark);
    [flowSymbol(CastIcon,30,rgb(0x282044)) drawAtPoint:CGPointMake(18,18)];
    UIImageView *seal=[[UIImageView alloc]initWithImage:UIGraphicsGetImageFromCurrentImageContext()];
    UIGraphicsEndImageContext();seal.center=CGPointMake(143,99);
    [art.group addSubview:seal];drift(seal,@"transform.scale",.94,1.05,1.3);
    return art;
}
