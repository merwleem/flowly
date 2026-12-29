#import "Theme.h"
#import "LogSymbols.h"
#import "LegacySkin.h"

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
    if(kind==ShareLogIcon||kind==TrashIcon)return logSymbol(kind==TrashIcon,size,ink);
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
@interface FlowArt : UIView
@property(nonatomic,strong) FlowTheme *colors;
@property(nonatomic,strong) UIView *group;
@end
@implementation FlowArt
-(void)layoutSubviews{
    [super layoutSubviews];
    if(!_group)return;
    CGFloat w=self.bounds.size.width,h=self.bounds.size.height;
    _group.center=CGPointMake(w/2,h/2);CGFloat s=MIN(w/412.,h/180.);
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
    star(CGPointMake(-125,-45),14,_colors.primary);star(CGPointMake(126,-57),16,_colors.primary);
    star(CGPointMake(103,-71),7,_colors.primary);star(CGPointMake(-121,46),9,_colors.primary);
}
@end
UIView *flowPaper(FlowTheme *theme){
    if(theme.classic){
        UIView *v=[UIView new];v.userInteractionEnabled=NO;
        UIGraphicsBeginImageContextWithOptions(CGSizeMake(7,2),YES,0);
        [theme.paper setFill];UIRectFill(CGRectMake(0,0,7,2));
        [[UIColor colorWithWhite:0 alpha:.06] setFill];UIRectFillUsingBlendMode(CGRectMake(0,0,1,2),kCGBlendModeNormal);
        [[UIColor colorWithWhite:1 alpha:.10] setFill];UIRectFillUsingBlendMode(CGRectMake(1,0,1,2),kCGBlendModeNormal);
        v.backgroundColor=[UIColor colorWithPatternImage:UIGraphicsGetImageFromCurrentImageContext()];
        UIGraphicsEndImageContext();return v;
    }
    FlowArt *art=[FlowArt new];art.colors=theme;art.userInteractionEnabled=NO;art.backgroundColor=theme.paper;
    art.contentMode=UIViewContentModeRedraw;return art;
}
UIView *flowHero(FlowTheme *theme){
    LegacyArt *hero=[LegacyArt new];hero.seed=theme.seed;hero.dark=theme.dark;
    if(theme.classic)return hero;
    FlowArt *art=(FlowArt *)flowPaper(theme);art.backgroundColor=theme.tonal;
    art.layer.cornerRadius=40;art.clipsToBounds=YES;
    hero.frame=CGRectMake(0,0,380,150);
    art.group=hero;[art addSubview:hero];
    return art;
}
