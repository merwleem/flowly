#import "Diagnostics.h"
#import "Network.h"
#import "Theme.h"
#import <ReplayKit/ReplayKit.h>
@interface Setup : UIViewController
@end
@implementation Setup {
    NSString *_code,*_session;
    FlowChoices *_cable;
    UIStackView *_page;
    UIScrollView *_scroll;
}
-(void)viewDidLoad{
    flowInstall(@"setup");flowPhase(BroadcastSetup);
    [super viewDidLoad];
    NSURL *url=[[ticketURL() URLByDeletingLastPathComponent] URLByAppendingPathComponent:@"colors.plist"];
    NSDictionary *saved=url?[NSDictionary dictionaryWithContentsOfURL:url]:nil;
    FlowTheme *theme=saved?[[FlowTheme alloc]initWithMode:[saved[@"mode"] integerValue] seed:[saved[@"seed"] unsignedIntValue] classic:[saved[@"classic"] boolValue]]:[FlowTheme new];
    self.view.backgroundColor=theme.paper;self.view.tintColor=theme.primary;
    if(@available(iOS 13.0,*))self.overrideUserInterfaceStyle=theme.dark?UIUserInterfaceStyleDark:UIUserInterfaceStyleLight;
    NSURL *file=ticketURL();
    NSDictionary *ticket=file?[NSDictionary dictionaryWithContentsOfURL:file]:nil;
    NSTimeInterval remaining=[ticket[@"until"] timeIntervalSinceNow];
    if([ticket[@"chooser"] boolValue]&&remaining>0&&remaining<=120&&validCode(ticket[@"code"])){
        _session=ticket[@"session"];
    }
    _code=_session?ticket[@"code"]:newCode();
    _scroll=[UIScrollView new];[self.view addSubview:_scroll];_page=column(14);[_scroll addSubview:_page];
    [_page addArrangedSubview:[theme text:@"Показ экрана" size:27 weight:UIFontWeightBold color:theme.ink]];
    _cable=[[FlowChoices alloc]initWithTheme:theme titles:@[@"Wi-Fi",@"Кабель USB"] icons:nil selected:0];
    if(_session)[_page addArrangedSubview:[theme hint:[ticket[@"usb"] boolValue]?@"Кабель USB":@"Wi-Fi"]];
    else [_page addArrangedSubview:_cable];
    [_page addArrangedSubview:[theme text:_code size:42 weight:UIFontWeightBold color:theme.primary]];
    [_page addArrangedSubview:[theme hint:_session?@"Зритель увидит экран и уведомления. Управление можно разрешить отдельно в flowly.":@"Запомните код. Зритель с кодом увидит экран и уведомления. Управление выключено."]];
    [_page addArrangedSubview:[theme button:@"Начать показ" icon:CastIcon style:PrimaryButton target:self action:@selector(start)]];
    [_page addArrangedSubview:[theme button:@"Отмена" icon:NoIcon style:PlainButton target:self action:@selector(cancel)]];
}
-(void)viewDidLayoutSubviews{
    [super viewDidLayoutSubviews];_scroll.frame=self.view.bounds;
    CGFloat w=MAX(0,MIN(460,_scroll.bounds.size.width-36));
    CGSize size=[_page systemLayoutSizeFittingSize:CGSizeMake(w,0) withHorizontalFittingPriority:UILayoutPriorityRequired verticalFittingPriority:UILayoutPriorityFittingSizeLevel];
    _page.frame=CGRectMake((_scroll.bounds.size.width-w)/2,24,w,size.height);_scroll.contentSize=CGSizeMake(0,size.height+48);
}
-(void)cancel{
    [self.extensionContext cancelRequestWithError:[NSError errorWithDomain:NSCocoaErrorDomain code:NSUserCancelledError userInfo:nil]];
}
-(void)start{
    NSURL *url=[NSURL URLWithString:@"https://localhost/flowly"];
    NSDictionary *info=_session?@{@"session":_session}:@{@"code":_code,@"usb":@(_cable.index==1)};
    if(@available(iOS 11.0,*))[self.extensionContext completeRequestWithBroadcastURL:url setupInfo:info];
    else [self.extensionContext completeRequestWithBroadcastURL:url broadcastConfiguration:[RPBroadcastConfiguration new] setupInfo:info];
}
@end
