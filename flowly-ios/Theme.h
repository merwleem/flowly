#import <UIKit/UIKit.h>
#import "Palette.h"

typedef NS_ENUM(NSInteger, FlowIcon) {
    NoIcon, ScreenIcon, WifiIcon, CableIcon, CastIcon, DesktopIcon, GearIcon,
    BackIcon, HelpIcon, CheckIcon, ArrowIcon, StopIcon, PersonIcon, KeyIcon, TouchIcon, SparkIcon, ShareLogIcon, TrashIcon
};
typedef NS_ENUM(NSInteger, FlowStyle) { PrimaryButton, TonalButton, SoftButton, PlainButton, DangerButton };
static inline UIColor *rgb(uint32_t n){
    return [UIColor colorWithRed:(n>>16&255)/255. green:(n>>8&255)/255. blue:(n&255)/255. alpha:1];
}
static inline BOOL motionEnabled(void){
    return !UIAccessibilityIsReduceMotionEnabled()&&![NSUserDefaults.standardUserDefaults boolForKey:@"noMotion"];
}
static inline UIStackView *column(CGFloat gap){
    UIStackView *box=[UIStackView new];box.axis=UILayoutConstraintAxisVertical;box.spacing=gap;return box;
}
static inline UIStackView *row(NSArray *children,CGFloat gap){
    UIStackView *box=[[UIStackView alloc]initWithArrangedSubviews:children];
    box.alignment=UIStackViewAlignmentCenter;box.spacing=gap;return box;
}
static inline void tall(UIView *view,CGFloat h){
    NSLayoutConstraint *height=[view.heightAnchor constraintEqualToConstant:h];height.priority=999;height.active=YES;
}
@interface FlowButton : UIButton
@end
@interface FlowTheme : NSObject
@property(nonatomic,readonly) BOOL dark,classic;
@property(nonatomic,readonly) NSInteger mode;
@property(nonatomic,readonly) uint32_t seed;
@property(nonatomic,readonly) UIColor *paper,*surface,*soft,*tonal,*ink,*muted,*primary,*onPrimary,*spark,*warning;
-(instancetype)initWithMode:(NSInteger)mode seed:(uint32_t)seed;
-(instancetype)initWithMode:(NSInteger)mode seed:(uint32_t)seed classic:(BOOL)classic;
-(UILabel *)text:(NSString *)title size:(CGFloat)size weight:(UIFontWeight)weight color:(UIColor *)color;
-(UILabel *)hint:(NSString *)text;
-(UIView *)card:(NSArray *)children;
-(UITextField *)field:(NSString *)placeholder type:(UIKeyboardType)type;
-(UIButton *)button:(NSString *)title icon:(FlowIcon)icon style:(FlowStyle)style target:(id)target action:(SEL)action;
@end
UIImage *retroGlass(UIColor *base);
UIImage *flowSymbol(FlowIcon kind,CGFloat size,UIColor *ink);
UIView *flowHero(FlowTheme *theme);
UIView *flowPaper(FlowTheme *theme);

@interface FlowChoices : UIControl
@property(nonatomic,readonly) NSInteger index;
-(instancetype)initWithTheme:(FlowTheme *)theme titles:(NSArray *)titles icons:(NSArray *)icons selected:(NSInteger)selected;
-(void)select:(NSInteger)index animated:(BOOL)animated;
@end

UIImage *flowBadge(uint32_t seed);

@interface FlowSwitch : UIControl
@property(nonatomic,getter=isOn) BOOL on;
-(instancetype)initWithTheme:(FlowTheme *)theme;
@end
