#import "SwitchState.h"
#import "Theme.h"

UIImage *retroGlass(UIColor *base){
    UIGraphicsBeginImageContextWithOptions(CGSizeMake(8,48),YES,0);
    CGRect r=CGRectMake(0,0,8,48);
    [base setFill];UIRectFill(r);
    CGContextRef ctx=UIGraphicsGetCurrentContext();
    CGFloat rgba[]={1,1,1,.28, 1,1,1,.10, 0,0,0,.02, 0,0,0,.14};
    CGFloat stops[]={0,.47,.49,1};
    CGColorSpaceRef space=CGColorSpaceCreateDeviceRGB();
    CGGradientRef g=CGGradientCreateWithColorComponents(space,rgba,stops,4);
    CGContextDrawLinearGradient(ctx,g,CGPointZero,CGPointMake(0,48),0);
    CGGradientRelease(g);CGColorSpaceRelease(space);
    [[UIColor colorWithWhite:1 alpha:.45]setFill];UIRectFillUsingBlendMode(CGRectMake(0,1,8,1),kCGBlendModeNormal);
    UIImage *result=UIGraphicsGetImageFromCurrentImageContext();UIGraphicsEndImageContext();return result;
}
static void bevel(UIView *v,CGFloat radius){
    v.layer.cornerRadius=radius;v.clipsToBounds=YES;v.layer.borderWidth=1;
    v.layer.borderColor=[UIColor colorWithWhite:.25 alpha:.38].CGColor;
}
@implementation FlowButton
-(void)setHighlighted:(BOOL)highlighted{
    [super setHighlighted:highlighted];
    [UIView animateWithDuration:motionEnabled()?(highlighted?.09:.21):0 delay:0
        options:UIViewAnimationOptionAllowUserInteraction|UIViewAnimationOptionBeginFromCurrentState animations:^{
        self.alpha=highlighted?.79:1;
        self.transform=highlighted&&motionEnabled()?CGAffineTransformMakeScale(.968,.968):CGAffineTransformIdentity;
    } completion:nil];
}
@end
@implementation FlowTheme
-(instancetype)init{
    NSUserDefaults *d=NSUserDefaults.standardUserDefaults;
    NSInteger mode=[d objectForKey:@"appearance"]?[d integerForKey:@"appearance"]:
        [d objectForKey:@"night"]?([d boolForKey:@"night"]?2:1):0;
    uint32_t seed=[d objectForKey:@"accent"]?(uint32_t)[d integerForKey:@"accent"]:0x5a40c1;
    BOOL classic=[d boolForKey:@"classic"];
    if(classic&&![d objectForKey:@"accent"])seed=0x1464da;
    return [self initWithMode:mode seed:seed classic:classic];
}
-(instancetype)initWithMode:(NSInteger)mode seed:(uint32_t)seed{
    return [self initWithMode:mode seed:seed classic:NO];
}
-(instancetype)initWithMode:(NSInteger)mode seed:(uint32_t)seed classic:(BOOL)classic{
    if((self=[super init])){
        _classic=classic;
        _seed=seed&0xffffff;_mode=mode;_dark=mode==2;
        if(@available(iOS 13.0,*)){
            if(!mode)_dark=UIScreen.mainScreen.traitCollection.userInterfaceStyle==UIUserInterfaceStyleDark;
        }else if(!mode)_mode=1;
        Palette p=paletteFor(_seed,_dark);
        _paper=rgb(p.paper);_surface=rgb(p.surface);_soft=rgb(p.soft);_tonal=rgb(p.tonal);
        _ink=rgb(p.ink);_muted=rgb(p.muted);_primary=rgb(p.primary);_onPrimary=rgb(p.onPrimary);
        _spark=rgb(p.spark);_warning=rgb(p.warning);
    }
    return self;
}
-(UILabel *)text:(NSString *)title size:(CGFloat)size weight:(UIFontWeight)weight color:(UIColor *)color{
    UILabel *label=[UILabel new];label.numberOfLines=0;label.text=title;label.textColor=color;
    label.font=[UIFont systemFontOfSize:size weight:weight];
    [label setContentCompressionResistancePriority:UILayoutPriorityRequired forAxis:UILayoutConstraintAxisVertical];
    [label setContentCompressionResistancePriority:740 forAxis:UILayoutConstraintAxisHorizontal];
    return label;
}
-(UILabel *)hint:(NSString *)text{
    return [self text:text size:15 weight:UIFontWeightRegular color:_muted];
}
-(UIView *)card:(NSArray *)children{
    UIView *plate=[UIView new];plate.backgroundColor=_surface;plate.layer.cornerRadius=24;
    if(_classic)bevel(plate,10);
    UIStackView *stack=column(10);stack.translatesAutoresizingMaskIntoConstraints=NO;
    for(UIView *view in children)[stack addArrangedSubview:view];
    [plate addSubview:stack];
    [NSLayoutConstraint activateConstraints:@[
        [stack.leftAnchor constraintEqualToAnchor:plate.leftAnchor constant:15],
        [stack.rightAnchor constraintEqualToAnchor:plate.rightAnchor constant:-15],
        [stack.topAnchor constraintEqualToAnchor:plate.topAnchor constant:15],
        [stack.bottomAnchor constraintEqualToAnchor:plate.bottomAnchor constant:-15]]];
    return plate;
}
-(UITextField *)field:(NSString *)placeholder type:(UIKeyboardType)type{
    UITextField *f=[UITextField new];f.backgroundColor=_soft;f.textColor=_ink;f.tintColor=_primary;
    f.keyboardType=type;f.keyboardAppearance=_dark?UIKeyboardAppearanceDark:UIKeyboardAppearanceLight;
    f.font=[UIFont monospacedDigitSystemFontOfSize:17 weight:UIFontWeightMedium];
    f.layer.cornerRadius=16;f.leftView=[[UIView alloc]initWithFrame:CGRectMake(0,0,15,12)];f.leftViewMode=UITextFieldViewModeAlways;
    if(_classic){bevel(f,7);f.backgroundColor=_surface;}
    f.attributedPlaceholder=[[NSAttributedString alloc]initWithString:placeholder attributes:@{NSForegroundColorAttributeName:_muted}];
    f.accessibilityLabel=placeholder;f.autocorrectionType=UITextAutocorrectionTypeNo;
    f.autocapitalizationType=UITextAutocapitalizationTypeNone;f.returnKeyType=UIReturnKeyDone;
    [f addTarget:f action:@selector(resignFirstResponder) forControlEvents:UIControlEventEditingDidEndOnExit];
    UIToolbar *bar=[UIToolbar new];[bar sizeToFit];bar.barStyle=_dark?UIBarStyleBlack:UIBarStyleDefault;
    bar.barTintColor=_surface;bar.tintColor=_primary;
    bar.items=@[[[UIBarButtonItem alloc]initWithBarButtonSystemItem:UIBarButtonSystemItemFlexibleSpace target:nil action:nil],
                [[UIBarButtonItem alloc]initWithTitle:@"Готово" style:UIBarButtonItemStyleDone target:f action:@selector(resignFirstResponder)]];
    f.inputAccessoryView=bar;tall(f,52);return f;
}
-(UIButton *)button:(NSString *)title icon:(FlowIcon)icon style:(FlowStyle)style target:(id)target action:(SEL)action{
    FlowButton *b=[FlowButton buttonWithType:UIButtonTypeCustom];
    b.backgroundColor=@[_primary,_tonal,_soft,UIColor.clearColor,[_warning colorWithAlphaComponent:.12]][style];
    UIColor *fg=@[_onPrimary,_ink,_ink,_primary,_warning][style];
    [b setTitleColor:fg forState:UIControlStateNormal];[b setTitle:title forState:UIControlStateNormal];
    BOOL small=!title.length;
    if(icon)[b setImage:flowSymbol(icon,small?23:22,fg) forState:UIControlStateNormal];
    CGFloat h=small?46:style==PlainButton?44:56;
    b.layer.cornerRadius=h/2;b.titleLabel.font=[UIFont systemFontOfSize:style==PlainButton?15:17 weight:UIFontWeightSemibold];
    b.titleLabel.adjustsFontSizeToFitWidth=YES;b.titleLabel.minimumScaleFactor=.72;
    if(!small){
        b.contentEdgeInsets=UIEdgeInsetsMake(0,14,0,14);
        if(icon){b.imageEdgeInsets=UIEdgeInsetsMake(0,-6,0,6);b.titleEdgeInsets=UIEdgeInsetsMake(0,5,0,-5);}
    }else [b.widthAnchor constraintEqualToConstant:h].active=YES;
    if(_classic&&style!=PlainButton){
        UIColor *base=style==DangerButton?_soft:b.backgroundColor;
        [b setBackgroundImage:retroGlass(base) forState:UIControlStateNormal];
        bevel(b,8);
        b.titleLabel.shadowOffset=CGSizeMake(0,_dark?-1:1);
        [b setTitleShadowColor:[UIColor colorWithWhite:(_dark||style==PrimaryButton)?0:1 alpha:.3] forState:UIControlStateNormal];
    }
    tall(b,h);[b addTarget:target action:action forControlEvents:UIControlEventTouchUpInside];return b;
}
@end

@implementation FlowChoices {
    FlowTheme *_theme;
    UIView *_pill;
    NSArray<UIButton *> *_buttons;
    NSArray *_icons;
}
-(instancetype)initWithTheme:(FlowTheme *)theme titles:(NSArray *)titles icons:(NSArray *)icons selected:(NSInteger)selected{
    if((self=[super initWithFrame:CGRectZero])){
        _theme=theme;_icons=icons;self.backgroundColor=theme.soft;
        _pill=theme.classic?[[UIImageView alloc]initWithImage:retroGlass(icons?theme.tonal:theme.primary)]:[UIView new];_pill.userInteractionEnabled=NO;_pill.backgroundColor=icons?theme.tonal:theme.primary;
        [self addSubview:_pill];
        NSMutableArray *buttons=[NSMutableArray array];
        for(NSString *text in titles){
            UIButton *b=[UIButton buttonWithType:UIButtonTypeCustom];b.tag=buttons.count;
            [b setTitle:text forState:UIControlStateNormal];b.titleLabel.font=[UIFont systemFontOfSize:icons?16:14 weight:UIFontWeightSemibold];
            b.titleLabel.adjustsFontSizeToFitWidth=YES;b.titleLabel.minimumScaleFactor=.7;
            b.contentEdgeInsets=UIEdgeInsetsMake(0,6,0,6);
            if(icons){b.imageEdgeInsets=UIEdgeInsetsMake(0,-4,0,4);b.titleEdgeInsets=UIEdgeInsetsMake(0,4,0,-4);}
            [b addTarget:self action:@selector(choose:) forControlEvents:UIControlEventTouchUpInside];
            [self addSubview:b];[buttons addObject:b];
        }
        _buttons=[buttons copy];[self select:selected animated:NO];
        if(!icons)tall(self,54);
    }
    return self;
}
-(void)choose:(UIButton *)b{
    if(b.tag==_index)return;
    [self select:b.tag animated:YES];[self sendActionsForControlEvents:UIControlEventValueChanged];
}
-(void)select:(NSInteger)index animated:(BOOL)animated{
    _index=MIN((NSInteger)_buttons.count-1,MAX(index,0));
    for(UIButton *b in _buttons){
        BOOL chosen=b.tag==_index;
        UIColor *ink=chosen?(_icons?_theme.ink:_theme.onPrimary):_theme.muted;
        [b setTitleColor:ink forState:UIControlStateNormal];
        if(_icons)[b setImage:flowSymbol([_icons[b.tag] integerValue],21,ink) forState:UIControlStateNormal];
        b.accessibilityTraits=UIAccessibilityTraitButton|(chosen?UIAccessibilityTraitSelected:0);
    }
    [self setNeedsLayout];
    [UIView animateWithDuration:animated&&motionEnabled()?.35:0 delay:0 usingSpringWithDamping:.82 initialSpringVelocity:.3
            options:UIViewAnimationOptionAllowUserInteraction|UIViewAnimationOptionBeginFromCurrentState
            animations:^{[self layoutIfNeeded];} completion:nil];
}
-(void)layoutSubviews{
    [super layoutSubviews];
    CGFloat w=MAX(0,self.bounds.size.width-10)/_buttons.count,h=MAX(0,self.bounds.size.height-10);
    self.layer.cornerRadius=self.bounds.size.height/2;_pill.layer.cornerRadius=h/2;
    if(_theme.classic){bevel(self,9);bevel(_pill,6);}
    for(UIButton *b in _buttons)b.frame=CGRectMake(5+w*b.tag,5,w,h);
    _pill.frame=_buttons[_index].frame;
}
@end

// The two markings travel with the thumb, under the rim of the recessed track.
// All noninteractive artwork is inside _track, leaving the full 44 pt hit area.
static CAGradientLayer *switchGradient(CGRect frame,NSArray *colors){
    CAGradientLayer *layer=[CAGradientLayer layer];
    layer.frame=frame;layer.colors=colors;
    if(colors.count==4)layer.locations=@[@0,@.46,@.51,@1];
    return layer;
}
@implementation FlowSwitch {
    UISwitch *_native;
    UIView *_track,*_slide;
    CGFloat _progress;
    SwitchTouch _touch;
}
-(instancetype)initWithTheme:(FlowTheme *)theme{
    if(!(self=[super initWithFrame:CGRectZero]))return nil;
    self.isAccessibilityElement=YES;
    self.accessibilityTraits=UIAccessibilityTraitButton;
    [self setContentHuggingPriority:UILayoutPriorityRequired forAxis:UILayoutConstraintAxisHorizontal];
    [self setContentCompressionResistancePriority:UILayoutPriorityRequired forAxis:UILayoutConstraintAxisHorizontal];
    if(!theme.classic){
        _native=[UISwitch new];[_native sizeToFit];_native.onTintColor=theme.primary;
        _native.thumbTintColor=theme.dark?theme.ink:UIColor.whiteColor;
        _native.isAccessibilityElement=NO;
        [_native addTarget:self action:@selector(nativeChange) forControlEvents:UIControlEventValueChanged];
        [self addSubview:_native];
    }else [self buildRail:theme.seed];
    self.on=NO;return self;
}
-(void)buildRail:(uint32_t)seed{
    _track=[UIView new];_track.userInteractionEnabled=NO;
    [self addSubview:_track];bevel(_track,RailHeight*.5);
    _track.layer.borderColor=[UIColor colorWithWhite:0 alpha:.38].CGColor;
    _track.layer.borderWidth=.75;
    CALayer *off=switchGradient(CGRectMake(0,0,RailWidth,RailHeight),
        @[(__bridge id)rgb(0x9a9a9a).CGColor,(__bridge id)rgb(0xe4e4e4).CGColor,(__bridge id)rgb(0xfafafa).CGColor]);
    [_track.layer addSublayer:off];
    _slide=[UIView new];[_track addSubview:_slide];
    uint32_t color=blend(chromeColor(seed),seed,.52);
    while(contrastRatio(color,0xffffff)<3.8)color=blend(color,0,.09);
    CALayer *on=switchGradient(CGRectMake(0,0,ThumbTravel+RailHeight*.5,RailHeight),
        @[(__bridge id)rgb(blend(color,0,.29)).CGColor,(__bridge id)rgb(blend(color,0xffffff,.16)).CGColor,
          (__bridge id)rgb(color).CGColor,(__bridge id)rgb(blend(color,0xffffff,.15)).CGColor]);
    [_slide.layer addSublayer:on];
    CALayer *bar=[CALayer layer];bar.frame=CGRectMake(25,7,3,13);bar.cornerRadius=.6;
    bar.backgroundColor=UIColor.whiteColor.CGColor;
    bar.shadowColor=UIColor.blackColor.CGColor;bar.shadowOpacity=.4;bar.shadowRadius=.5;bar.shadowOffset=CGSizeMake(0,-1);
    [_slide.layer addSublayer:bar];
    CALayer *ring=[CALayer layer];ring.frame=CGRectMake(ThumbTravel+RailHeight+18,6.5,14,14);
    ring.cornerRadius=7;ring.borderColor=rgb(0x737373).CGColor;ring.borderWidth=2.5;
    ring.shadowColor=UIColor.whiteColor.CGColor;ring.shadowRadius=.5;ring.shadowOpacity=.9;ring.shadowOffset=CGSizeMake(0,1);
    [_slide.layer addSublayer:ring];
    CALayer *knob=switchGradient(CGRectMake(ThumbTravel,0,RailHeight,RailHeight),
        @[(__bridge id)rgb(0xbcbcbc).CGColor,(__bridge id)rgb(0xededed).CGColor,(__bridge id)UIColor.whiteColor.CGColor]);
    knob.cornerRadius=RailHeight*.5;knob.borderWidth=.75;knob.borderColor=rgb(0x858585).CGColor;
    knob.shadowOpacity=.6;knob.shadowRadius=1.5;knob.shadowOffset=CGSizeMake(0,.5);
    [_slide.layer addSublayer:knob];
    CALayer *highlight=[CALayer layer];highlight.frame=CGRectInset(knob.bounds,1,1);
    highlight.cornerRadius=RailHeight*.5-1;highlight.borderWidth=.75;
    highlight.borderColor=[UIColor colorWithWhite:1 alpha:.86].CGColor;
    [knob addSublayer:highlight];
}
-(CGSize)intrinsicContentSize{return CGSizeMake(_native?_native.intrinsicContentSize.width:RailWidth,44);}
-(void)layoutSubviews{
    [super layoutSubviews];
    if(_native){_native.center=CGPointMake(CGRectGetMidX(self.bounds),CGRectGetMidY(self.bounds));return;}
    _track.frame=CGRectMake((self.bounds.size.width-RailWidth)/2,(self.bounds.size.height-RailHeight)/2,RailWidth,RailHeight);
    [self presentProgress:_progress];
}
-(void)presentProgress:(CGFloat)value{
    _progress=value;
    _slide.frame=CGRectMake(ThumbTravel*(value-1),0,RailWidth+ThumbTravel,RailHeight);
}
-(void)setOn:(BOOL)on{
    _on=on;
    if(_native&&_native.on!=on)[_native setOn:on animated:NO];
    self.accessibilityValue=on?@"Включено":@"Выключено";
    [self presentProgress:on?1:0];
}
-(void)finish:(BOOL)value{
    BOOL changed=value!=_on;
    [UIView animateWithDuration:motionEnabled()?.19:0 delay:0
        options:UIViewAnimationOptionBeginFromCurrentState|UIViewAnimationOptionAllowUserInteraction
        animations:^{self.on=value;} completion:nil];
    if(changed)[self sendActionsForControlEvents:UIControlEventValueChanged];
}
-(void)nativeChange{[self finish:_native.on];}
-(BOOL)accessibilityActivate{[self finish:!_on];return YES;}
-(BOOL)beginTrackingWithTouch:(UITouch *)touch withEvent:(UIEvent *)event{
    _touch=(SwitchTouch){.start=[touch locationInView:self].x,.initial=_on};
    return YES;
}
-(BOOL)continueTrackingWithTouch:(UITouch *)touch withEvent:(UIEvent *)event{
    [self presentProgress:switchMove(&_touch,[touch locationInView:self].x)];
    return YES;
}
-(void)endTrackingWithTouch:(UITouch *)touch withEvent:(UIEvent *)event{
    if(!touch){[self finish:_on];return;}
    CGPoint point=[touch locationInView:self];
    BOOL inside=CGRectContainsPoint(CGRectInset(self.bounds,-16,-10),point);
    [self finish:switchRelease(&_touch,point.x,inside)];
}
-(void)cancelTrackingWithEvent:(UIEvent *)event{[self finish:_on];}
@end
