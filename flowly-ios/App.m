#import "Diagnostics.h"
#import "Overlay.h"
#import "Near.h"
#import "Settings.h"
#import "Broadcast.h"
#import <ReplayKit/ReplayKit.h>
#include <ifaddrs.h>

static NSString *addresses(void){
    struct ifaddrs *list=NULL;
    NSMutableOrderedSet *ips=[NSMutableOrderedSet orderedSet];
    if(!getifaddrs(&list)){
        for(struct ifaddrs *it=list;it;it=it->ifa_next){
            if(!it->ifa_addr||it->ifa_addr->sa_family!=AF_INET)continue;
            struct in_addr a=((struct sockaddr_in*)it->ifa_addr)->sin_addr;
            if(localIP(a))[ips addObject:[NSString stringWithUTF8String:inet_ntoa(a)]];
        }
        freeifaddrs(list);
    }
    return ips.count?[ips.array componentsJoinedByString:@"  ·  "]:@"Сеть не найдена";
}
typedef NS_ENUM(NSInteger, Connection){ChooseConnection,Wireless,Cable};
typedef NS_ENUM(NSInteger, Role){ChooseRole,Watch,Share,Extend};

@interface Home : UIViewController<RPBroadcastActivityViewControllerDelegate>
@end
@implementation Home {
    FlowTheme *_theme;
    FlowSettings *_settings;
    FlowChoices *_tabs;
    UIImageView *_chrome;
    UIView *_paper,*_hero,*_recordButton;
    NSLayoutConstraint *_heroHeight;
    UIScrollView *_scroll;
    UIStackView *_header,*_columns,*_left,*_right,*_devices;
    UITextField *_ip,*_pin;
    UILabel *_status;
    UIButton *_alternate;
    Near *_near;
    NSDictionary *_peers;
    Overlay *_overlay;
    Viewer *_viewer;
    Broadcast *_broadcast,*_pendingChoice;
    RPBroadcastController *_legacy;
    Connection _medium;
    Role _role;
    BOOL _pcCode,_help,_showSettings,_changing,_legacyLoading;
    NSString *_deviceIP,*_viewerCode,*_message;
}
-(void)viewDidLoad{
    [super viewDidLoad];
    _scroll=[UIScrollView new];[self.view addSubview:_scroll];
    _scroll.keyboardDismissMode=UIScrollViewKeyboardDismissModeOnDrag;
    _scroll.showsVerticalScrollIndicator=NO;
    if(@available(iOS 11.0,*))_scroll.contentInsetAdjustmentBehavior=UIScrollViewContentInsetAdjustmentNever;
    _near=[Near new];
    __weak Home *owner=self;
    _near.changed=^(NSDictionary *devices){
        Home *home=owner;if(!home)return;
        home->_peers=devices;[home updateNearby];
    };
    [self applyTheme:NO];
    NSNotificationCenter *c=NSNotificationCenter.defaultCenter;
    [c addObserver:self selector:@selector(background) name:UIApplicationDidEnterBackgroundNotification object:nil];
    [c addObserver:self selector:@selector(foreground) name:UIApplicationWillEnterForegroundNotification object:nil];
    [c addObserver:self selector:@selector(keyboard:) name:UIKeyboardWillChangeFrameNotification object:nil];
    [c addObserver:self selector:@selector(motionChanged) name:UIAccessibilityReduceMotionStatusDidChangeNotification object:nil];
    [self foreground];
}
-(BOOL)busy{return _viewer||_broadcast||_legacy.isBroadcasting||_legacyLoading;}
-(void)background{
    [_near stop];
    if(_viewer)[self stop];
    // iOS 10 ReplayKit can only share the current application.
    if(@available(iOS 11.0,*)){}else if(_broadcast&&_legacy.isBroadcasting){
        [_broadcast revoke];
        [self finishBroadcast];
    }
}
-(void)foreground{
    [_broadcast refresh];
    if(_medium!=Cable&&!self.busy)[_near start];else [_near stop];
    [self updateNearby];
}
-(void)motionChanged{if(!self.busy)[self render:0];}
-(void)keyboard:(NSNotification *)note{
    CGRect rect=[self.view convertRect:[note.userInfo[UIKeyboardFrameEndUserInfoKey] CGRectValue] fromView:nil];
    _scroll.contentInset=UIEdgeInsetsMake(0,0,MAX(0,CGRectGetMaxY(_scroll.frame)-rect.origin.y)+6,0);
    [self revealField:_columns];
}
-(BOOL)revealField:(UIView *)view{
    if(view.isFirstResponder){
        [_scroll scrollRectToVisible:CGRectInset([view convertRect:view.bounds toView:_scroll],0,-10) animated:motionEnabled()];return YES;
    }
    for(UIView *child in view.subviews)if([self revealField:child])return YES;
    return NO;
}
-(void)traitCollectionDidChange:(UITraitCollection *)previous{
    [super traitCollectionDidChange:previous];
    if(@available(iOS 13.0,*)){
        if(_theme&&!_changing&&!_theme.mode&&!self.busy&&[FlowTheme new].dark!=_theme.dark)[self applyTheme:YES];
    }
}
-(void)applyTheme:(BOOL)animated{
    _changing=YES;
    [self.view endEditing:YES];
    CGPoint offset=_scroll.contentOffset;
    void (^update)(void)=^{
        FlowTheme *t=self->_theme=[FlowTheme new];
        if(@available(iOS 13.0,*))self.overrideUserInterfaceStyle=t.mode==0?UIUserInterfaceStyleUnspecified:
            t.dark?UIUserInterfaceStyleDark:UIUserInterfaceStyleLight;
        self.view.backgroundColor=t.paper;self.view.tintColor=t.primary;
        [self->_paper removeFromSuperview];self->_paper=flowPaper(t);[self.view insertSubview:self->_paper atIndex:0];
        [self->_tabs removeFromSuperview];
        self->_tabs=[[FlowChoices alloc]initWithTheme:t titles:@[@"Экран",@"Настройки"] icons:@[@(CastIcon),@(GearIcon)] selected:self->_showSettings?1:0];
        [self->_tabs addTarget:self action:@selector(tab:) forControlEvents:UIControlEventValueChanged];
        [self.view addSubview:self->_tabs];[self render:0];
        [self.view layoutIfNeeded];self->_scroll.contentOffset=offset;
        [self setNeedsStatusBarAppearanceUpdate];
        writeProtected(@{@"mode":@(t.mode),@"seed":@(t.seed),@"classic":@(t.classic)},sharedFile(@"colors.plist"));
    };
    if(animated&&motionEnabled())[UIView transitionWithView:self.view duration:.22 options:UIViewAnimationOptionTransitionCrossDissolve animations:update completion:nil];
    else update();
    _changing=NO;
}
-(UIStatusBarStyle)preferredStatusBarStyle{
    if(!_theme||_theme.classic||_theme.dark||_scroll.hidden)return UIStatusBarStyleLightContent;
    if(@available(iOS 13.0,*))return UIStatusBarStyleDarkContent;
    return UIStatusBarStyleDefault;
}
-(void)viewDidAppear:(BOOL)animated{
    [super viewDidAppear:animated];[self setNeedsStatusBarAppearanceUpdate];
}
-(BOOL)prefersStatusBarHidden{return _scroll.hidden;}
-(void)viewDidLayoutSubviews{
    [super viewDidLayoutSubviews];
    CGRect bounds=self.view.bounds;_paper.frame=bounds;
    UIEdgeInsets safe=UIEdgeInsetsMake(20,0,0,0);
    if(@available(iOS 11.0,*))safe=self.view.safeAreaInsets;
    CGRect frame=UIEdgeInsetsInsetRect(bounds,safe);
    CGFloat width=frame.size.width,h=frame.size.height;
    BOOL wide=width>=740,compact=h<450;
    CGFloat edge=wide?32:width<=320?16:20;
    CGFloat w=MAX(1,MIN(wide?1056:504,width-2*edge)),x=CGRectGetMidX(frame)-w/2;
    CGFloat top=compact?50:64,foot=_tabs.hidden?0:compact?62:80;
    _header.frame=CGRectMake(x,frame.origin.y,w,top);
    _chrome.frame=CGRectMake(-x,-frame.origin.y,bounds.size.width,top+frame.origin.y);
    _scroll.frame=CGRectMake(frame.origin.x,frame.origin.y+top,width,MAX(0,h-top-foot));
    _columns.axis=wide?UILayoutConstraintAxisHorizontal:UILayoutConstraintAxisVertical;
    _columns.alignment=wide?UIStackViewAlignmentTop:UIStackViewAlignmentFill;
    _columns.distribution=wide?UIStackViewDistributionFillEqually:UIStackViewDistributionFill;
    _columns.spacing=wide?36:14;
    CGFloat artH=wide?MIN(280,MAX(156,h*.36)):MIN(218,MAX(130,(h-185)*.30));
    if(_heroHeight.constant!=artH)_heroHeight.constant=artH;
    CGSize size=[_columns systemLayoutSizeFittingSize:CGSizeMake(w,0) withHorizontalFittingPriority:UILayoutPriorityRequired
                           verticalFittingPriority:UILayoutPriorityFittingSizeLevel];
    CGFloat y=_showSettings||_help?12:MAX(12,(_scroll.bounds.size.height-size.height)/2-5);
    _columns.frame=CGRectMake((width-w)/2,y,w,ceil(size.height));
    _scroll.contentSize=CGSizeMake(width,CGRectGetMaxY(_columns.frame)+22);
    CGFloat tabW=MIN(w,410),tabH=compact?54:60;
    _tabs.frame=CGRectMake(CGRectGetMidX(frame)-tabW/2,CGRectGetMaxY(frame)-tabH-(compact?4:10),tabW,tabH);
    [_overlay fit:bounds.size];
}
-(void)shareReport:(UIButton *)sender{flowExport(self,sender);}
-(void)clearReport:(UIButton *)sender{
    [sender setTitle:flowClear()?@"Журнал очищен":@"Не удалось очистить" forState:UIControlStateNormal];
}
-(UIButton *)button:(NSString *)title icon:(FlowIcon)icon style:(FlowStyle)style action:(SEL)action{
    return [_theme button:title icon:icon style:style target:self action:action];
}
-(void)header{
    [_header removeFromSuperview];
    UIView *mark;
    if(_help||(!_showSettings&&_medium!=ChooseConnection&&!self.busy)){
        mark=[self button:@"" icon:BackIcon style:SoftButton action:@selector(back)];mark.accessibilityLabel=@"Назад";
    }else{
        UIImageView *face=[[UIImageView alloc]initWithImage:(_theme.classic?flowBadge(_theme.seed):[UIImage imageNamed:@"FollyFace"])];
        face.backgroundColor=_theme.classic?UIColor.clearColor:rgb(blend(_theme.seed,0x202020,_theme.dark?.3:.12));
        face.layer.cornerRadius=_theme.classic?9:15;face.clipsToBounds=YES;face.contentMode=UIViewContentModeScaleAspectFit;
        [face.widthAnchor constraintEqualToConstant:42].active=YES;tall(face,42);
        face.isAccessibilityElement=YES;face.accessibilityLabel=@"Белый зайчик Фолли";mark=face;
        if(motionEnabled()&&!_showSettings){
            face.transform=CGAffineTransformMakeScale(.55,.55);
            [UIView animateWithDuration:.52 delay:0 usingSpringWithDamping:.6 initialSpringVelocity:.4 options:0
                animations:^{face.transform=CGAffineTransformIdentity;} completion:nil];
        }
    }
    UILabel *title=[_theme text:@"flowly" size:24 weight:UIFontWeightBold color:_theme.ink];
    [title setContentHuggingPriority:200 forAxis:UILayoutConstraintAxisHorizontal];
    _header=row(@[mark,title],10);
    if(!_help&&!self.busy){
        UIButton *help=[self button:@"" icon:HelpIcon style:SoftButton action:@selector(help)];
        help.accessibilityLabel=@"Как подключиться";[_header addArrangedSubview:help];
    }
    _chrome=nil;
    if(_theme.classic){
        UIColor *base=rgb(chromeColor(_theme.seed));
        _chrome=[[UIImageView alloc]initWithImage:retroGlass(base)];
        _chrome.layer.shadowOffset=CGSizeMake(0,2);_chrome.layer.shadowOpacity=.24;_chrome.layer.shadowRadius=2;
        [_header insertSubview:_chrome atIndex:0];title.textColor=UIColor.whiteColor;
        title.shadowColor=[UIColor colorWithWhite:0 alpha:.48];title.shadowOffset=CGSizeMake(0,-1);
        title.textAlignment=NSTextAlignmentCenter;
    }
    [self.view addSubview:_header];
}
-(void)render:(NSInteger)direction{
    [self.view endEditing:YES];
    if(_ip)_deviceIP=_ip.text;
    _settings=nil;_ip=_pin=nil;
    _recordButton=nil;_alternate=nil;_devices=nil;_hero=nil;_heroHeight=nil;
    [_columns removeFromSuperview];_columns=column(14);_left=column(12);_right=column(11);
    [_columns addArrangedSubview:_left];[_columns addArrangedSubview:_right];[_scroll addSubview:_columns];
    _tabs.hidden=self.busy||_scroll.hidden;
    [self header];
    _status=[_theme hint:_message?:@""];_status.hidden=!_message.length;
    if(_help)[self guide];
    else if(_showSettings){
        _settings=[[FlowSettings alloc]initWithTheme:_theme left:_left right:_right];
        [_right addArrangedSubview:[_theme hint:@"Журнал сбоев хранится на устройстве. Отчёт можно отправить @merwleem в Telegram."]];
        [_right addArrangedSubview:[self button:@"Поделиться отчётом .txt" icon:ShareLogIcon style:TonalButton action:@selector(shareReport:)]];
        [_right addArrangedSubview:[self button:@"Очистить журнал" icon:TrashIcon style:SoftButton action:@selector(clearReport:)]];
        __weak Home *weak=self;
        _settings.changed=^(NSString *key){
            if([key isEqual:@"appearance"]||[key isEqual:@"classic"]||[key isEqual:@"accent"])[weak applyTheme:YES];
            else if([key isEqual:@"private"]||[key isEqual:@"deviceName"])[weak foreground];
        };
    }else if(_broadcast)[self broadcastPage];
    else if(_legacy.isBroadcasting||_legacyLoading){
        [self title:@"Показ экрана" detail:addresses()];
        [_right addArrangedSubview:[self button:@"Остановить показ" icon:StopIcon style:DangerButton action:@selector(finishLegacy)]];
    }else if(_viewer){
        [self title:_role==Extend?@"Второй монитор":@"Запрос экрана" detail:_medium==Cable?@"Кабель USB":@"Wi-Fi"];
        if(_viewerCode.length)[self code:_viewerCode];
        [_right addArrangedSubview:[self button:@"Отменить" icon:StopIcon style:SoftButton action:@selector(stop)]];
    }else if(_medium==ChooseConnection)[self landing];
    else if(_role==ChooseRole)[self roles];
    else [self entry];
    if(!_showSettings&&!_help)[_right addArrangedSubview:_status];
    _scroll.contentOffset=CGPointZero;[self.view setNeedsLayout];
    if(direction&&motionEnabled()){
        _columns.alpha=.15;
        [self.view layoutIfNeeded];
        _columns.transform=CGAffineTransformMakeTranslation(direction*26,6);
        [UIView animateWithDuration:.31 delay:0 usingSpringWithDamping:.91 initialSpringVelocity:.1 options:UIViewAnimationOptionAllowUserInteraction
            animations:^{self->_columns.transform=CGAffineTransformIdentity;self->_columns.alpha=1;} completion:nil];
    }
}
-(void)title:(NSString *)title detail:(NSString *)detail{
    [_left addArrangedSubview:[_theme text:title size:31 weight:UIFontWeightBold color:_theme.ink]];
    if(detail.length)[_left addArrangedSubview:[_theme hint:detail]];
}
-(void)info:(NSString *)message{
    _message=message;_status.text=message;_status.hidden=!message.length;
    [self.view setNeedsLayout];[self.view layoutIfNeeded];
    if(message.length&&_status.window){
        [_scroll scrollRectToVisible:[_status convertRect:_status.bounds toView:_scroll] animated:motionEnabled()];
        UIAccessibilityPostNotification(UIAccessibilityAnnouncementNotification,message);
    }
}
-(void)help{_help=YES;[self render:1];}
-(void)guide{
    [self title:@"Как подключиться" detail:@"Выберите способ на обоих устройствах. Код действует для одного подключения."];
    [_left addArrangedSubview:[_theme card:@[[_theme text:@"Беспроводное" size:18 weight:UIFontWeightSemibold color:_theme.ink],
        [_theme hint:@"Подключитесь к одной сети. Создайте код на отправителе. На устройстве просмотра выберите отправителя или укажите его IP и введите код. Сверьте устройство лично."]]]];
    [_right addArrangedSubview:[_theme card:@[[_theme text:@"Кабель USB" size:18 weight:UIFontWeightSemibold color:_theme.ink],
        [_theme hint:@"Откройте Apple Devices или iTunes, разблокируйте устройство и подтвердите доверие к ПК. В flowly выберите кабель. Создайте код на одном устройстве и введите на другом. Для показа iOS запустите трансляцию."]]]];
    [_right addArrangedSubview:[_theme card:@[[_theme text:@"Жесты на ПК" size:18 weight:UIFontWeightSemibold color:_theme.ink],
        [_theme hint:@"Выберите «Показ и управление» на ПК. В панели просмотра включите касания или трекпад. Касание — щелчок, два пальца — прокрутка, щипок — масштаб. Двойное касание с удержанием перетаскивает на трекпаде."]]]];
    [_right addArrangedSubview:[self button:@"Понятно" icon:CheckIcon style:TonalButton action:@selector(back)]];
}
-(void)tab:(FlowChoices *)tabs{
    if(self.busy)return;
    _help=NO;_showSettings=tabs.index==1;_message=nil;[self render:_showSettings?1:-1];
}
-(void)back{
    if(self.busy)return;
    if(_help)_help=NO;else if(_role)_role=ChooseRole;else {_medium=ChooseConnection;[self foreground];}
    _message=nil;[self render:-1];
}
-(void)landing{
    _hero=flowHero(_theme);
    _heroHeight=[_hero.heightAnchor constraintEqualToConstant:164];_heroHeight.active=YES;
    [_left addArrangedSubview:_hero];[self title:@"Как подключиться?" detail:nil];
    UIButton *wifi=[self button:@"Беспроводное" icon:WifiIcon style:PrimaryButton action:@selector(transport:)];
    UIButton *usb=[self button:@"Кабель USB" icon:CableIcon style:TonalButton action:@selector(transport:)];
    wifi.tag=Wireless;usb.tag=Cable;
    [_right addArrangedSubview:wifi];[_right addArrangedSubview:usb];
    [_right addArrangedSubview:[_theme hint:@"Wi-Fi или USB-кабель с передачей данных"]];
}
-(void)transport:(UIButton *)b{
    _medium=b.tag;_role=ChooseRole;_pcCode=NO;_message=nil;[self foreground];[self render:1];
}
-(void)roles{
    [self title:@"Что хотите сделать?" detail:_medium==Cable?@"Кабель USB  ·  Windows":@"Wi-Fi  ·  В одной сети"];
    NSArray *titles=@[@"Запросить экран",@"Показать свой экран",@"Второй монитор"];
    FlowIcon icons[]={ScreenIcon,CastIcon,DesktopIcon};
    for(int i=0;i<3;i++){
        UIButton *b=[self button:titles[i] icon:icons[i] style:i action:@selector(role:)];
        b.tag=i+1;[_right addArrangedSubview:b];
    }
    [_right addArrangedSubview:[_theme hint:_medium==Cable?
        @"Разблокируйте устройство и подтвердите доверие к ПК. Нужна служба Apple Mobile Device.":
        @"Для второго монитора нужны Windows и драйвер виртуального дисплея."]];
}
-(void)role:(UIButton *)button{_role=button.tag;_pcCode=NO;_message=nil;[self render:1];}
-(void)source:(FlowChoices *)control{_pcCode=control.index==1;_message=nil;[self render:0];}
-(void)entry{
    BOOL usb=_medium==Cable,send=_role==Share;
    NSString *detail=usb?@"На ПК откройте «Кабель USB» → «iPhone или iPad».":send?
        @"На другом устройстве выберите «Запросить экран» и введите IP и код.":@"На отправителе выберите «Показать свой экран» и создайте код.";
    [self title:@[@"",@"Запросить экран",@"Показать свой экран",@"Второй монитор"][_role] detail:detail];
    if(_role==Extend)[_left addArrangedSubview:[_theme hint:@"На ПК установите драйвер flowly и выберите режим «Расширить»."]];
    if(send)[_left addArrangedSubview:[_theme hint:@"Зритель с кодом увидит экран и уведомления. После подключения вы сможете отдельно разрешить касания."]];
    if(usb){
        if(@available(iOS 12.0,*)){}else if(send){[self legacyOption];return;}
        FlowChoices *method=[[FlowChoices alloc]initWithTheme:_theme titles:@[@"Создать код",@"Ввести код ПК"] icons:nil selected:_pcCode?1:0];
        [method addTarget:self action:@selector(source:) forControlEvents:UIControlEventValueChanged];
        [_right addArrangedSubview:method];
        [_right addArrangedSubview:[_theme hint:_pcCode?(send?
            @"На ПК нажмите «Смотреть экран iPhone или iPad».":@"На ПК нажмите «Показать экран ПК»."):
            @"После создания введите код в окне USB на ПК."]];
    }else if(!send){
        _devices=column(6);[_right addArrangedSubview:_devices];[self updateNearby];
        _ip=[_theme field:@"IPv4 отправителя" type:UIKeyboardTypeNumbersAndPunctuation];_ip.text=_deviceIP;
        [_right addArrangedSubview:_ip];
    }else [_left addArrangedSubview:[_theme text:addresses() size:17 weight:UIFontWeightSemibold color:_theme.primary]];
    if((!usb&&!send)||(usb&&_pcCode)){
        _pin=[_theme field:@"Код из 6 цифр" type:UIKeyboardTypeNumberPad];_pin.secureTextEntry=YES;[_right addArrangedSubview:_pin];
    }
    if(send){
        if(@available(iOS 12.0,*)){}
        else {[self legacyOption];return;}
    }
    NSString *title=send?(_pcCode?@"Подготовить показ":@"Получить код"):usb&&!_pcCode?@"Создать код USB":@"Подключиться";
    [_right addArrangedSubview:[self button:title icon:send?CastIcon:ArrowIcon style:PrimaryButton action:@selector(run)]];
    if(send&&!_pcCode)[self legacyOption];
}
-(void)updateNearby{
    if(!_devices)return;
    for(UIView *view in _devices.arrangedSubviews)[view removeFromSuperview];
    BOOL off=[NSUserDefaults.standardUserDefaults boolForKey:@"private"];
    [_devices addArrangedSubview:[_theme hint:off?@"Поиск выключен":_peers.count?@"Устройства рядом · проверьте имя и IP":@"Ищем устройства рядом…"]];
    for(NSString *ip in [_peers.allKeys sortedArrayUsingSelector:@selector(compare:)]){
        UIButton *b=[self button:_peers[ip] icon:ScreenIcon style:TonalButton action:@selector(peer:)];
        b.accessibilityIdentifier=ip;[_devices addArrangedSubview:b];
    }
    [self.view setNeedsLayout];
}
-(void)peer:(UIButton *)button{_ip.text=button.accessibilityIdentifier;[_pin becomeFirstResponder];}
-(void)code:(NSString *)code{
    UILabel *digits=[_theme text:[NSString stringWithFormat:@"%@  %@",[code substringToIndex:3],[code substringFromIndex:3]]
                            size:42 weight:UIFontWeightBold color:_theme.primary];
    digits.textAlignment=NSTextAlignmentCenter;digits.font=[UIFont monospacedDigitSystemFontOfSize:42 weight:UIFontWeightBold];
    [_right addArrangedSubview:[_theme card:@[digits]]];
}
-(void)run{
    if(self.busy)return;
    [self.view endEditing:YES];
    BOOL usb=_medium==Cable,send=_role==Share;
    NSString *code=_pin?[_pin.text stringByReplacingOccurrencesOfString:@" " withString:@""]:newCode();
    if(!validCode(code)){[self info:@"Нужны шесть цифр кода."];return;}
    if(send){
        _broadcast=[[Broadcast alloc]initWithCode:code usb:usb pcCode:_pcCode chooser:NO];
        if(!_broadcast){[self info:@"Недоступна общая группа ReplayKit. Для просмотра выберите «Через меню ReplayKit»."];return;}
        __weak Home *weak=self;
        _broadcast.changed=^{[weak broadcastChanged];};
        _message=nil;[_near stop];[self render:1];return;
    }
    NSString *ip=[_ip.text stringByTrimmingCharactersInSet:NSCharacterSet.whitespaceAndNewlineCharacterSet];
    _viewer=[Viewer new];_viewer.usb=usb;_viewer.pcCode=_pcCode;
    _viewerCode=usb&&!_pcCode?code:nil;_message=_viewerCode?@"Введите код на ПК в течение 2 минут.":usb?@"Ждём подключения ПК по USB…":@"Подключение…";
    _pin.text=@"";[_near stop];[self render:1];
    __weak Home *weak=self;__weak Viewer *current=_viewer;
    _overlay=[[Overlay alloc]initWithViewer:_viewer extended:_role==Extend];
    __weak Overlay *panel=_overlay;
    _overlay.close=^{[weak stop];};
    _viewer.permission=^(BOOL allowed){panel.allowed=allowed;};
    _viewer.stats=^(NSString *label){panel.meter.text=label;};
    _viewer.status=^(NSString *text,BOOL done){
        Home *home=weak;if(!home||!current||home->_viewer!=current)return;
        if(done){[home stop];[home info:text];return;}
        if(text){[home info:text];return;}
        home->_scroll.hidden=home->_header.hidden=home->_tabs.hidden=YES;
        [home.view addSubview:home->_overlay];[home->_overlay fit:home.view.bounds.size];
        home->_overlay.alpha=0;
        [UIView animateWithDuration:motionEnabled()?.2:0 animations:^{panel.alpha=1;}];
        UIApplication.sharedApplication.idleTimerDisabled=YES;[home setNeedsStatusBarAppearanceUpdate];
    };
    UIApplication.sharedApplication.idleTimerDisabled=YES;
    [_viewer start:ip code:code extend:_role==Extend];
}
-(void)stop{
    [_viewer stop];[_overlay removeFromSuperview];_overlay=nil;_viewer=nil;_viewerCode=nil;_message=nil;
    UIApplication.sharedApplication.idleTimerDisabled=NO;_scroll.hidden=NO;[self render:-1];
    [self foreground];[self setNeedsStatusBarAppearanceUpdate];
}
-(void)broadcastChanged{
    if(!_broadcast)return;
    if([_broadcast.state isEqual:@"expired"]||[_broadcast.state isEqual:@"ended"]){
        BOOL expired=[_broadcast.state isEqual:@"expired"];_broadcast=nil;
        if(_legacy.isBroadcasting)[_legacy finishBroadcastWithHandler:^(NSError *e){}];
        _legacy=nil;_message=nil;
        [self render:-1];[self foreground];[self info:expired?@"Срок подключения истёк. Проверьте индикатор записи iOS.":@"Показ завершён."];
    }else{_message=nil;[self render:0];}
}
-(void)broadcastPage{
    NSString *state=_broadcast.state;
    BOOL ticket=[state isEqual:@"ticket"],waiting=[state isEqual:@"waiting"];
    [self title:ticket?@"Начните трансляцию":waiting?@"Ждём зрителя":@"Идёт показ" detail:
        ticket&&_legacy?@"Ждём запуска flowly через ReplayKit…":ticket?@"Нажмите кнопку записи и выберите flowly в течение 2 минут.":@"Чтобы завершить показ, нажмите красный индикатор записи iOS."];
    if((ticket||waiting)&&_medium==Wireless)[_left addArrangedSubview:[_theme hint:addresses()]];
    if(_broadcast.code.length&&!_pcCode)[self code:_broadcast.code];
    if(ticket){
        if(_legacy){[_right addArrangedSubview:[_theme hint:@"Если показ не начался, отмените его и выберите flowly в меню ReplayKit."]];}
        else if(@available(iOS 12.0,*)){
            RPSystemBroadcastPickerView *picker=[[RPSystemBroadcastPickerView alloc]initWithFrame:CGRectMake(0,0,58,58)];
            picker.preferredExtension=@"ru.merwleem.flowly.upload";picker.showsMicrophoneButton=NO;
            picker.tintColor=_theme.primary;picker.backgroundColor=_theme.tonal;picker.layer.cornerRadius=29;
            [picker.widthAnchor constraintEqualToConstant:58].active=YES;tall(picker,58);
            _recordButton=picker;UIStackView *center=column(0);center.alignment=UIStackViewAlignmentCenter;
            [center addArrangedSubview:picker];[_right addArrangedSubview:center];
        }
    }else if(waiting)[_right addArrangedSubview:[_theme hint:_pcCode?@"Оставьте код на ПК открытым.":@"Введите этот код на устройстве просмотра."]];
    else if([state isEqual:@"starting"])[_right addArrangedSubview:[_theme hint:@"Зритель подключился. Готовим изображение…"]];
    else if([state isEqual:@"ready"]&&_broadcast.prepared){
        [_right addArrangedSubview:[_theme hint:@"Проверьте, кто видит экран. Зритель сможет нажимать и перетаскивать элементы во всех приложениях до 30 минут."]];
        [_right addArrangedSubview:[self button:@"Разрешить на этот сеанс" icon:TouchIcon style:PrimaryButton action:@selector(allow)]];
    }else if([state isEqual:@"ready"]){
        [_right addArrangedSubview:[_theme hint:@"Запрашиваем доступ к касаниям…"]];
    }else if([state isEqual:@"active"]){
        [_right addArrangedSubview:[_theme text:@"Касания разрешены" size:19 weight:UIFontWeightSemibold color:_theme.warning]];
        [_right addArrangedSubview:[_theme hint:@"Нажмите кнопку проверки с другого устройства. Если она не реагирует, эта версия iOS может блокировать ввод."]];
        [_right addArrangedSubview:[self button:@"Проверить касание" icon:TouchIcon style:SoftButton action:@selector(testContact)]];
        [_right addArrangedSubview:[self button:@"Отключить управление" icon:StopIcon style:DangerButton action:@selector(revoke)]];
    }else [_right addArrangedSubview:[_theme hint:[state isEqual:@"failed"]?
        @"На этом устройстве iOS не разрешила прямой ввод. Показ продолжается.":@"Только просмотр. Управление выключено."]];
    [_right addArrangedSubview:[self button:ticket?@"Отменить":@"Остановить показ" icon:StopIcon style:SoftButton action:@selector(finishBroadcast)]];
}
-(void)testContact{[self info:@"Касание получено"]; }
-(void)allow{
    if(UIApplication.sharedApplication.applicationState!=UIApplicationStateActive)return;
    BOOL sent=[_broadcast allow];[self render:0];
    if(!sent)[self info:@"Управление недоступно. Разрешён только просмотр."];
}
-(void)revoke{[self info:[_broadcast revoke]?@"Отключаем управление…":@"Остановите трансляцию красной кнопкой iOS."];}
-(void)finishBroadcast{
    if(_legacy){[_broadcast finish];_broadcast=nil;[self finishLegacy];return;}
    if([_broadcast finish]){_broadcast=nil;_message=nil;[self render:-1];[self foreground];}
    else [self info:@"Если показ продолжается, нажмите красный индикатор iOS."];
}
-(void)legacyOption{
    _alternate=[self button:@"Через меню ReplayKit" icon:NoIcon style:PlainButton action:@selector(legacy)];
    [_right addArrangedSubview:_alternate];
}
-(void)legacy{
    if(self.busy)return;
    // Direct launches from ReplayKit without an app-group session remain view-only.
    _pendingChoice=[[Broadcast alloc]initWithCode:newCode() usb:_medium==Cable pcCode:NO chooser:YES];
    _legacyLoading=YES;[self.view endEditing:YES];
    [RPBroadcastActivityViewController loadBroadcastActivityViewControllerWithHandler:^(RPBroadcastActivityViewController *vc,NSError *error){
        dispatch_async(dispatch_get_main_queue(),^{
            if(!self->_legacyLoading||!vc||!self->_alternate.window){self->_legacyLoading=NO;self->_pendingChoice=nil;[self info:@"ReplayKit недоступен."];return;}
            vc.delegate=self;vc.popoverPresentationController.sourceView=self->_alternate;
            vc.popoverPresentationController.sourceRect=self->_alternate.bounds;
            [self presentViewController:vc animated:YES completion:nil];
        });
    }];
}
-(void)broadcastActivityViewController:(RPBroadcastActivityViewController *)vc didFinishWithBroadcastController:(RPBroadcastController *)controller error:(NSError *)error{
    [vc dismissViewControllerAnimated:YES completion:nil];
    if(!controller){_pendingChoice=nil;_legacyLoading=NO;return;}
    if(!_legacyLoading||error){_legacyLoading=NO;_pendingChoice=nil;return;}
    _legacy=controller;
    [controller startBroadcastWithHandler:^(NSError *err){
        dispatch_async(dispatch_get_main_queue(),^{
            if(self->_legacy!=controller){if(!err)[controller finishBroadcastWithHandler:^(NSError *e){}];return;}
            self->_legacyLoading=NO;
            Broadcast *prepared=self->_pendingChoice;
            self->_pendingChoice=nil;
            if(err)self->_legacy=nil;
            else if(prepared){
                self->_broadcast=prepared;
                __weak Home *weak=self;
                prepared.changed=^{[weak broadcastChanged];};
                [self->_near stop];
                [self broadcastChanged];
                [prepared refresh];return;
            }
            [self render:1];[self info:err.localizedDescription?:@"Идёт показ через ReplayKit"];
        });
    }];
}
-(void)finishLegacy{
    _pendingChoice=nil;
    [_legacy finishBroadcastWithHandler:^(NSError *e){}];_legacy=nil;_legacyLoading=NO;
    _message=nil;[self render:-1];[self foreground];
}
@end
@interface App : UIResponder<UIApplicationDelegate>
@property(nonatomic,strong) UIWindow *window;
@end
@implementation App
-(BOOL)application:(UIApplication *)application didFinishLaunchingWithOptions:(NSDictionary *)opts{
    self.window=[[UIWindow alloc]initWithFrame:UIScreen.mainScreen.bounds];
    self.window.rootViewController=[Home new];[self.window makeKeyAndVisible];flowPhase(HomeFlow);return YES;
}
@end
int main(int argc,char **argv){
    @autoreleasepool{flowInstall(@"app");return UIApplicationMain(argc,argv,nil,NSStringFromClass(App.class));}
}
