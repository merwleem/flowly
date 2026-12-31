#import "Network.h"
@interface Near : NSObject
@property(nonatomic,strong) NSMutableDictionary *types;
@property(nonatomic,copy) void (^changed)(NSDictionary *);
-(void)start;
-(uint16_t)screenPort:(NSString *)ip;
-(void)stop;
@end
