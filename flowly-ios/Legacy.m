#import "Diagnostics.h"
#import "Viewer.h"
#import "Near.h"
#import "Pointer.h"
#import "LegacySkin.h"
#import "LogSymbols.h"

@interface Legacy : UIViewController <UITextFieldDelegate,UITableViewDelegate,UITableViewDataSource>
@end
@implementation Legacy {
    UIScrollView *form;
    UILabel *title,*note,*hint;
    UIButton *connect,*leave,*settings,*exportLog,*clearLog;
    BOOL showingSettings;
    UITextField *ip,*code;
    UISegmentedControl *transport;
    NSInteger modeIndex;
    UIImageView *bar;
    UIImage *blueBar;
    UIView *sidebar;
    LegacyArt *art;
    UITableView *list,*modes;
    NSArray *keys;
    UILabel *section;
    Near *near;
    NSDictionary *devices;
    Viewer *viewer;
    BOOL dragging;
}
-(UILabel *)label:(NSString *)text size:(CGFloat)size {
    UILabel *l=[UILabel new];l.text=text;l.numberOfLines=0;l.backgroundColor=UIColor.clearColor;
    l.font=[UIFont boldSystemFontOfSize:size];l.textColor=ink(0x465a76);l.shadowColor=UIColor.whiteColor;l.shadowOffset=CGSizeMake(0,1);[form addSubview:l];return l;
}
-(UIButton *)button:(NSString *)text action:(SEL)action {
    UIButton *b=[UIButton buttonWithType:UIButtonTypeCustom];
    [b setTitle:text forState:UIControlStateNormal];b.titleLabel.font=[UIFont boldSystemFontOfSize:15];
    b.layer.cornerRadius=8;b.clipsToBounds=YES;b.layer.borderWidth=1;b.layer.borderColor=ink(0x394f71).CGColor;
    [b setBackgroundImage:blueBar forState:UIControlStateNormal];
    [b setBackgroundImage:glaze(YES,YES) forState:UIControlStateHighlighted];
    [b setTitleColor:UIColor.whiteColor forState:UIControlStateNormal];
    [b setTitleShadowColor:ink(0x203757) forState:UIControlStateNormal];b.titleLabel.shadowOffset=CGSizeMake(0,-1);
    [b addTarget:self action:action forControlEvents:UIControlEventTouchUpInside];[form addSubview:b];return b;
}
-(UITextField *)field:(NSString *)placeholder {
    UITextField *f=[UITextField new];f.placeholder=placeholder;f.keyboardType=UIKeyboardTypeNumbersAndPunctuation;
    f.delegate=self;f.borderStyle=UITextBorderStyleRoundedRect;f.contentVerticalAlignment=UIControlContentVerticalAlignmentCenter;
    f.autocorrectionType=UITextAutocorrectionTypeNo;f.returnKeyType=UIReturnKeyDone;[form addSubview:f];return f;
}
-(BOOL)textFieldShouldReturn:(UITextField *)field {[field resignFirstResponder];return YES;}
-(void)textFieldDidBeginEditing:(UITextField *)field {
    form.contentInset=UIEdgeInsetsMake(0,0,320,0);
    [form setContentOffset:CGPointMake(0,MAX(0,field.frame.origin.y-35)) animated:YES];
}
-(void)textFieldDidEndEditing:(UITextField *)field {form.contentInset=UIEdgeInsetsZero;[form setContentOffset:CGPointZero animated:YES];}
-(UIStatusBarStyle)preferredStatusBarStyle{return UIStatusBarStyleLightContent;}
-(void)viewDidLoad {
    [super viewDidLoad];
    self.view.backgroundColor=UIColor.blackColor;

    blueBar=glaze(YES,NO);
    form=[UIScrollView new];form.backgroundColor=pinstripe();[self.view addSubview:form];
    sidebar=[UIView new];sidebar.backgroundColor=[ink(0x758eaa) colorWithAlphaComponent:.12];[form addSubview:sidebar];
    bar=[[UIImageView alloc]initWithImage:glaze(NO,NO)];bar.userInteractionEnabled=YES;
    bar.layer.shadowOpacity=.32;bar.layer.shadowOffset=CGSizeMake(0,2);bar.layer.shadowRadius=2;
    [self.view addSubview:bar];
    title=[self label:@"flowly" size:22];[bar addSubview:title];title.textAlignment=NSTextAlignmentCenter;
    title.textColor=UIColor.whiteColor;title.shadowColor=ink(0x415b78);title.shadowOffset=CGSizeMake(0,-1);
    title.numberOfLines=1;title.adjustsFontSizeToFitWidth=YES;
    hint=[self label:@"" size:14];hint.textAlignment=NSTextAlignmentCenter;
    section=[self label:@"Устройства рядом" size:16];
    art=[LegacyArt new];art.backgroundColor=UIColor.clearColor;art.contentMode=UIViewContentModeRedraw;[form addSubview:art];
    list=[[UITableView alloc]initWithFrame:CGRectZero style:UITableViewStylePlain];
    modes=[[UITableView alloc]initWithFrame:CGRectZero style:UITableViewStylePlain];
    for(UITableView *t in @[list,modes]){
        t.layer.cornerRadius=10;t.layer.borderWidth=1;t.layer.borderColor=ink(0xa6adba).CGColor;
        t.clipsToBounds=YES;t.rowHeight=t==list?56:44;t.scrollEnabled=t==list;
        t.dataSource=self;t.delegate=self;t.backgroundColor=UIColor.whiteColor;
        [form addSubview:t];
    }
    transport=[[UISegmentedControl alloc]initWithItems:@[@"Wi-Fi",@"USB"]];
    transport.selectedSegmentIndex=0;transport.tintColor=ink(0x135ccb);
    [transport setBackgroundImage:blueBar forState:UIControlStateSelected barMetrics:UIBarMetricsDefault];
    [transport setBackgroundImage:glaze(NO,NO) forState:UIControlStateNormal barMetrics:UIBarMetricsDefault];
    [transport setTitleTextAttributes:@{NSForegroundColorAttributeName:UIColor.whiteColor,NSFontAttributeName:[UIFont boldSystemFontOfSize:16]} forState:UIControlStateNormal];
    transport.layer.cornerRadius=7;transport.clipsToBounds=YES;[form addSubview:transport];
    [transport addTarget:self action:@selector(refresh) forControlEvents:UIControlEventValueChanged];
    ip=[self field:@"IP отправителя"];code=[self field:@"Код из 6 цифр"];code.secureTextEntry=YES;
    [ip addTarget:self action:@selector(editingAddress) forControlEvents:UIControlEventEditingChanged];
    connect=[self button:@"Подключиться" action:@selector(start)];
    connect.titleLabel.font=[UIFont boldSystemFontOfSize:20];
    note=[self label:@"" size:14];[self.view addSubview:note];note.textColor=UIColor.whiteColor;note.shadowColor=nil;note.textAlignment=NSTextAlignmentCenter;
    leave=[self button:@"Закрыть" action:@selector(stop)];[self.view addSubview:leave];leave.hidden=YES;
    settings=[self button:@"Настройки" action:@selector(toggleSettings)];
    [bar addSubview:settings];settings.titleLabel.font=[UIFont boldSystemFontOfSize:13];
    [settings setBackgroundImage:glaze(NO,YES) forState:UIControlStateNormal];
    exportLog=[self button:@"Поделиться отчётом .txt" action:@selector(shareReport:)];
    clearLog=[self button:@"Очистить журнал" action:@selector(clearReport)];
    for(UIButton *button in @[exportLog,clearLog]){
        [button setImage:logSymbol(button==clearLog,19,UIColor.whiteColor) forState:UIControlStateNormal];
        button.imageEdgeInsets=UIEdgeInsetsMake(0,-6,0,6);
        button.titleEdgeInsets=UIEdgeInsetsMake(0,3,0,-3);
        button.titleLabel.adjustsFontSizeToFitWidth=YES;
    }
    exportLog.hidden=clearLog.hidden=YES;
    near=[Near new];__weak Legacy *weak=self;
    near.changed=^(NSDictionary *peers){[weak update:peers];};
    [self refresh];
    NSNotificationCenter *n=NSNotificationCenter.defaultCenter;
    [n addObserver:self selector:@selector(background:) name:UIApplicationDidEnterBackgroundNotification object:nil];
    [n addObserver:self selector:@selector(foreground:) name:UIApplicationWillEnterForegroundNotification object:nil];
}
-(void)dealloc{[NSNotificationCenter.defaultCenter removeObserver:self];[near stop];[viewer stop];}
-(void)background:(NSNotification *)n{[self stop];[near stop];}
-(void)foreground:(NSNotification *)n{[self refresh];}
-(void)update:(NSDictionary *)peers{
    devices=peers;
    keys=[devices.allKeys sortedArrayUsingSelector:@selector(compare:)];
    [list reloadData];[self.view setNeedsLayout];
}
-(NSInteger)tableView:(UITableView *)table numberOfRowsInSection:(NSInteger)section{
    return table==modes?2:MAX(1,keys.count);
}
-(UITableViewCell *)tableView:(UITableView *)table cellForRowAtIndexPath:(NSIndexPath *)index{
    UITableViewCell *cell=[[UITableViewCell alloc]initWithStyle:UITableViewCellStyleSubtitle reuseIdentifier:nil];
    cell.textLabel.font=[UIFont boldSystemFontOfSize:16];cell.textLabel.adjustsFontSizeToFitWidth=YES;
    cell.textLabel.backgroundColor=cell.detailTextLabel.backgroundColor=UIColor.clearColor;
    cell.textLabel.textColor=ink(0x121e32);cell.detailTextLabel.textColor=ink(0x54647e);
    cell.backgroundColor=UIColor.whiteColor;cell.selectionStyle=UITableViewCellSelectionStyleNone;
    if(table==modes){
        cell.textLabel.text=index.row?@"Второй монитор":@"Повтор экрана";
        cell.accessoryType=index.row==modeIndex?UITableViewCellAccessoryCheckmark:UITableViewCellAccessoryNone;
    }else if(!keys.count){
        cell.textLabel.text=@"Ищем устройства…";cell.detailTextLabel.text=@"Можно ввести IP вручную";
    }else{
        NSString *addr=keys[index.row],*name=[devices[addr] componentsSeparatedByString:@"  ·  "][0];
        cell.textLabel.text=name;cell.detailTextLabel.text=addr;
        UIGraphicsBeginImageContextWithOptions(CGSizeMake(42,36),NO,0);
        CGContextScaleCTM(UIGraphicsGetCurrentContext(),.22,.22);
        BOOL computer=[near.types[addr] isEqual:@"pc"];
        BOOL phone=[near.types[addr] isEqual:@"phone"];
        screen(computer?CGRectMake(4,8,178,122):phone?CGRectMake(54,4,82,150):CGRectMake(10,14,164,128),computer,[UIImage imageNamed:@"Icon"]);
        cell.imageView.image=UIGraphicsGetImageFromCurrentImageContext();UIGraphicsEndImageContext();
        if([addr isEqual:ip.text]){
            cell.backgroundView=[[UIImageView alloc]initWithImage:blueBar];cell.backgroundColor=UIColor.clearColor;
            cell.textLabel.textColor=cell.detailTextLabel.textColor=UIColor.whiteColor;
            cell.accessoryType=UITableViewCellAccessoryCheckmark;
        }
    }
    return cell;
}
-(void)tableView:(UITableView *)table didSelectRowAtIndexPath:(NSIndexPath *)index{
    [form endEditing:YES];
    if(table==modes)modeIndex=index.row;
    else if(keys.count)ip.text=keys[index.row];
    [table reloadData];[self instructions];
}
-(void)choose{if(keys.count==1)ip.text=keys[0];}
-(void)editingAddress{[list reloadData];}
-(void)instructions{
    NSString *method=transport.selectedSegmentIndex==1?@"Доверьтесь ПК и введите код с него.":@"Выберите устройство или введите IP, затем код.";
    hint.text=modeIndex==1?[method stringByAppendingString:@" На ПК нужен драйвер виртуального дисплея."]:method;
}
-(void)shareReport:(UIButton *)sender{flowExport(self,sender);}
-(void)clearReport{hint.text=flowClear()?@"Журнал очищен.":@"Не удалось очистить журнал.";}
-(void)toggleSettings{
    showingSettings=!showingSettings;
    [self refresh];form.contentOffset=CGPointZero;
}
-(void)refresh{
    [form endEditing:YES];[near stop];
    transport.hidden=art.hidden=modes.hidden=code.hidden=connect.hidden=showingSettings;
    exportLog.hidden=clearLog.hidden=!showingSettings;
    title.text=showingSettings?@"Журнал сбоев":@"flowly";
    [settings setTitle:showingSettings?@"Назад":@"Настройки" forState:UIControlStateNormal];
    if(showingSettings){
        list.hidden=section.hidden=sidebar.hidden=ip.hidden=YES;
        hint.text=@"Отчёт хранится на устройстве. Файл можно отправить @merwleem в Telegram.";
        [self.view setNeedsLayout];return;
    }
    BOOL usb=transport.selectedSegmentIndex==1;
    list.hidden=section.hidden=sidebar.hidden=ip.hidden=usb;
    art.cable=usb;[art setNeedsDisplay];if(!usb)[near start];
    [self instructions];
    [self.view setNeedsLayout];
}
-(void)viewDidLayoutSubviews{
    [super viewDidLayoutSubviews];
    CGRect r=self.view.bounds;
    CGFloat W=r.size.width,H=r.size.height;
    CGFloat status=0;
    if([[[UIDevice currentDevice]systemVersion]floatValue]>=7)status=20;
    CGFloat barH=H<=340?36:44;
    bar.frame=CGRectMake(0,0,W,status+barH);
    title.frame=CGRectMake(78,status,W-156,barH);
    settings.frame=CGRectMake(showingSettings?7:W-93,status+(barH-30)/2,showingSettings?70:86,30);
    CGFloat top=status+barH;
    form.frame=CGRectMake(0,top,W,H-top);
    BOOL wide=W>=700&&!showingSettings,usb=transport.selectedSegmentIndex==1;
    CGFloat side=wide&&!usb?MIN(320,floor(W*.335)):0;
    CGFloat w=MIN(540,W-side-28),x=side+floor((W-side-w)/2),y=12;
    CGFloat content=H-top;
    if(showingSettings){
        y=MAX(20,(content-300)/2);
        exportLog.frame=CGRectMake(x,y,w,44);clearLog.frame=CGRectMake(x,y+54,w,44);y+=110;
    }else{
        if(side){
            sidebar.frame=CGRectMake(0,0,side,MAX(content,510));
            section.frame=CGRectMake(16,12,side-30,26);
            list.frame=CGRectMake(10,46,side-20,MIN(MAX(1,keys.count)*56,MAX(170,content-68)));
            y=MAX(12,(content-516)/2);
        }
        CGFloat artH=wide?145:content>=600?104:content>=480?72:54;
        art.frame=CGRectMake(x,y,w,artH);y+=artH+10;
        transport.frame=CGRectMake(x+(w-MIN(w,300))/2,y,MIN(w,300),34);y+=44;
        if(!usb&&!wide){
            section.frame=CGRectMake(x+5,y,w-10,23);y+=25;
            CGFloat rows=MIN(MAX(1,keys.count),content>520?3:2)*56;
            list.frame=CGRectMake(x,y,w,rows);y+=rows+10;
        }
        if(!usb&&w<355){
            ip.frame=CGRectMake(x,y,w,36);y+=42;
            code.frame=CGRectMake(x,y,w,36);
        }else{
            CGFloat left=usb?0:floor(w*.55);
            ip.frame=CGRectMake(x,y,MAX(0,left-7),38);
            code.frame=CGRectMake(x+left,y,w-left,38);
        }
        y+=48;modes.frame=CGRectMake(x,y,w,88);y+=100;
        connect.frame=CGRectMake(x,y,w,46);y+=54;
    }
    hint.frame=CGRectMake(x,y,w,MAX(60,[hint sizeThatFits:CGSizeMake(w,500)].height+12));
    form.contentSize=CGSizeMake(W,MAX(content,CGRectGetMaxY(hint.frame)+18));
    viewer.canvas.frame=r;viewer.video.frame=viewer.canvas.bounds;
    note.frame=CGRectMake(15,H/2-50,W-30,100);leave.frame=CGRectMake(W-106,24,98,38);
}
-(void)start{
    [form endEditing:YES];if(viewer)return;
    if(transport.selectedSegmentIndex==0&&!ip.text.length){
        if(devices.count==1)[self choose];
        else{hint.text=@"Выберите устройство или введите локальный IP отправителя.";return;}
    }
    if(!validCode(code.text)){hint.text=@"Введите ровно шесть цифр.";return;}
    viewer=[Viewer new];viewer.usb=transport.selectedSegmentIndex==1;viewer.pcCode=viewer.usb;
    if(!viewer.usb)viewer.screenPort=[near screenPort:ip.text];
    [near stop];
    art.hidden=YES;bar.hidden=form.hidden=YES;leave.hidden=NO;note.text=@"Подключение…";[self.view insertSubview:viewer.canvas belowSubview:note];
    [self.view setNeedsLayout];UIApplication.sharedApplication.idleTimerDisabled=YES;
    __weak Legacy *weak=self;__weak Viewer *source=viewer;
    viewer.permission=^(BOOL allowed){
        Legacy *owner=weak;if(!owner||!source||owner->viewer!=source)return;
        owner->dragging=NO;
        [owner->leave setTitle:allowed?@"Выйти ✕":@"Закрыть" forState:UIControlStateNormal];
        owner->leave.accessibilityLabel=allowed?@"Касания включены. Выйти":@"Завершить просмотр";
    };
    viewer.status=^(NSString *message,BOOL done){
        Legacy *owner=weak;if(!owner||!source||owner->viewer!=source)return;
        if(done){[owner stop];owner->hint.text=message?:@"Показ завершён.";}else owner->note.text=message;
    };
    [viewer start:ip.text code:code.text extend:modeIndex==1];code.text=@"";
}
-(void)stop{
    if(!viewer)return;
    [viewer stop];[viewer.canvas removeFromSuperview];viewer=nil;dragging=NO;
    note.text=nil;leave.hidden=YES;art.hidden=showingSettings;bar.hidden=form.hidden=NO;UIApplication.sharedApplication.idleTimerDisabled=NO;[self refresh];
}
-(void)send:(NSSet *)touches kind:(int)kind{
    CGSize size=viewer.dimensions,bounds=self.view.bounds.size;
    if(!size.width||!size.height)return;
    CGFloat scale=MIN(bounds.width/size.width,bounds.height/size.height);
    CGPoint p=[touches.anyObject locationInView:self.view];
    p.x=(p.x-bounds.width/2)/(scale*size.width)+.5;p.y=(p.y-bounds.height/2)/(scale*size.height)+.5;
    if(kind==TouchDown)dragging=CGRectContainsPoint(CGRectMake(0,0,1,1),p);
    if(!dragging)return;
    p.x=unitPosition(p.x);p.y=unitPosition(p.y);[viewer event:kind points:&p count:1];
    if(kind==TouchUp)dragging=NO;
}
-(void)touchesBegan:(NSSet *)t withEvent:(UIEvent *)e{[self send:t kind:TouchDown];}
-(void)touchesMoved:(NSSet *)t withEvent:(UIEvent *)e{[self send:t kind:TouchMove];}
-(void)touchesEnded:(NSSet *)t withEvent:(UIEvent *)e{[self send:t kind:TouchUp];}
-(void)touchesCancelled:(NSSet *)t withEvent:(UIEvent *)e{dragging=NO;[viewer event:TouchCancel points:NULL count:0];}
@end

@interface LegacyApp : UIResponder <UIApplicationDelegate>
@property(nonatomic,strong) UIWindow *window;
@end
@implementation LegacyApp
-(BOOL)application:(UIApplication *)application didFinishLaunchingWithOptions:(NSDictionary *)options{
    self.window=[[UIWindow alloc]initWithFrame:UIScreen.mainScreen.bounds];
    self.window.rootViewController=[Legacy new];[self.window makeKeyAndVisible];flowPhase(HomeFlow);return YES;
}
@end
int main(int argc,char **argv){@autoreleasepool{flowInstall(@"app");return UIApplicationMain(argc,argv,nil,NSStringFromClass(LegacyApp.class));}}
