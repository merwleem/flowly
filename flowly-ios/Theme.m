#import "Theme.h"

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
    return [self initWithMode:mode seed:seed];
}
-(instancetype)initWithMode:(NSInteger)mode seed:(uint32_t)seed{
    if((self=[super init])){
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
        _pill=[UIView new];_pill.userInteractionEnabled=NO;_pill.backgroundColor=icons?theme.tonal:theme.primary;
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
    for(UIButton *b in _buttons)b.frame=CGRectMake(5+w*b.tag,5,w,h);
    _pill.frame=_buttons[_index].frame;
}
@end
