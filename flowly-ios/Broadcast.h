#import "SessionControl.h"
@interface Broadcast : NSObject
@property(nonatomic,readonly) NSString *state,*code;
@property(nonatomic,readonly) BOOL prepared;
@property(nonatomic,copy) void (^changed)(void);
-(instancetype)initWithCode:(NSString *)code usb:(BOOL)usb pcCode:(BOOL)pcCode port:(int)port password:(NSString *)password;
-(void)refresh;
-(BOOL)allow;
-(BOOL)revoke;
-(BOOL)finish;
@end
