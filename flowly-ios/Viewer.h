#import "Network.h"
#import <AVFoundation/AVFoundation.h>
@interface Viewer : NSObject
@property(nonatomic,strong) UIImageView *canvas;
#if defined(FLOWLY_LEGACY) && !defined(FLOWLY_VIDEO_IMPL)
@property(nonatomic,strong) CALayer *video;
#else
@property(nonatomic,strong) AVSampleBufferDisplayLayer *video;
#endif
@property(nonatomic,copy) void (^status)(NSString *,BOOL);
@property(nonatomic,copy) void (^permission)(BOOL);
@property(nonatomic,copy) void (^resized)(void);
@property(nonatomic,copy) void (^stats)(NSString *);
@property(nonatomic) BOOL usb,pcCode;
@property(nonatomic) uint16_t screenPort;
@property(atomic,readonly) BOOL trackpad,mobile,singlePointer;
@property(atomic) CGSize dimensions;
-(void)event:(uint8_t)kind points:(CGPoint *)points count:(int)count;
-(void)mouse:(uint8_t)kind at:(CGPoint)point steps:(int)steps;
-(void)identify;
-(void)start:(NSString *)ip code:(NSString *)code extend:(BOOL)extend;
-(void)stop;
@end
