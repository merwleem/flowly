#import "Theme.h"

@interface FlowSettings : NSObject
@property(nonatomic,copy) void (^changed)(NSString *key);
-(instancetype)initWithTheme:(FlowTheme *)theme left:(UIStackView *)left right:(UIStackView *)right;
@end
