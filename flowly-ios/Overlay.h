#import "Viewer.h"
@interface Overlay : UIView
@property(nonatomic,copy) void (^close)(void);
@property(nonatomic) BOOL allowed;
@property(nonatomic,strong) UILabel *meter;
-(instancetype)initWithViewer:(Viewer *)viewer extended:(BOOL)extended;
-(void)fit:(CGSize)size;
@end
