#import "Network.h"
@interface Near : NSObject
@property(nonatomic,strong) NSMutableDictionary *types;
@property(nonatomic,copy) void (^changed)(NSDictionary *);
-(void)start;
-(void)stop;
@end
