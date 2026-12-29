#import <UIKit/UIKit.h>
typedef NS_ENUM(int, FlowStage) {
    StartingFlow, HomeFlow, WirelessView, UsbView, WirelessMonitor, UsbMonitor,
    ReadingVideo, SharingVideo, BroadcastSetup
};
void flowInstall(NSString *part);
void flowPhase(FlowStage stage);
void flowExport(UIViewController *owner,UIView *anchor);
BOOL flowClear(void);
