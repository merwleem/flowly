#import "Overlay.h"
#import "Theme.h"
#import "Trackpad.h"

typedef NS_ENUM(NSInteger, InputMode){ViewOnly,Direct,Trackpad};
@implementation Overlay {
    Viewer *_viewer;
    FlowTheme *_theme;
    UIStackView *_bar,*_modes,*_actions;
    UIView *_plate,*_cursor;
    UILabel *_tip;
    UIButton *_bubble,*_view,*_direct,*_pad,*_esc,*_home,*_rotate,*_identify;
    BOOL _landscape,_collapsed,_moved;
    CGPoint _position,_first,_pan,_oldPan;
    CGFloat _zoom,_startZoom,_startDistance;
    double _sensitivity;
    NSInteger _notice;
    NSMutableArray<UITouch*> *_touches;
    InputMode _mode;
    Pad _pointer;
    NSTimer *_hold;
}
-(UIButton *)button:(NSString *)title action:(SEL)action{
    FlowButton *b=[FlowButton buttonWithType:UIButtonTypeCustom];
    [b setTitle:title forState:UIControlStateNormal];[b setTitleColor:_theme.ink forState:UIControlStateNormal];
    b.titleLabel.font=[UIFont systemFontOfSize:15 weight:UIFontWeightSemibold];
    b.titleLabel.adjustsFontSizeToFitWidth=YES;b.titleLabel.minimumScaleFactor=.65;
    b.contentEdgeInsets=UIEdgeInsetsMake(0,4,0,4);b.layer.cornerRadius=19;
    [b addTarget:self action:action forControlEvents:UIControlEventTouchUpInside];return b;
}
-(instancetype)initWithViewer:(Viewer *)viewer extended:(BOOL)extended{
    if(!(self=[super initWithFrame:CGRectZero]))return nil;
    _viewer=viewer;_theme=[FlowTheme new];_touches=[NSMutableArray array];
    __weak Overlay *owner=self;
    viewer.resized=^{[owner cancelTouches];[owner resetZoom];};
    _pointer.x=_pointer.y=.5;_zoom=1;
    NSInteger speed=[NSUserDefaults.standardUserDefaults integerForKey:@"speed"];
    _sensitivity=speed==1?.67:speed==3?1.58:1;
    self.multipleTouchEnabled=YES;self.clipsToBounds=YES;self.backgroundColor=UIColor.blackColor;
    [self addSubview:viewer.canvas];
    _cursor=[[UIView alloc]initWithFrame:CGRectMake(0,0,17,17)];
    _cursor.layer.cornerRadius=8.5;_cursor.layer.borderColor=UIColor.whiteColor.CGColor;_cursor.layer.borderWidth=2;
    _cursor.backgroundColor=rgb(blend(_theme.seed,0x15151c,.16));_cursor.layer.shadowOpacity=.75;
    _cursor.layer.shadowRadius=2;_cursor.layer.shadowOffset=CGSizeMake(0,1);_cursor.userInteractionEnabled=NO;
    [self addSubview:_cursor];
    _meter=[UILabel new];_meter.textColor=UIColor.whiteColor;_meter.textAlignment=NSTextAlignmentCenter;
    _meter.font=[UIFont monospacedDigitSystemFontOfSize:12 weight:UIFontWeightMedium];
    _meter.backgroundColor=[UIColor colorWithWhite:0 alpha:.66];_meter.adjustsFontSizeToFitWidth=YES;
    _meter.layer.cornerRadius=13;_meter.clipsToBounds=YES;
    _meter.hidden=![NSUserDefaults.standardUserDefaults boolForKey:@"stats"];[self addSubview:_meter];
    _tip=[_theme text:@"" size:14 weight:UIFontWeightMedium color:_theme.ink];_tip.alpha=0;
    _tip.textAlignment=NSTextAlignmentCenter;_tip.backgroundColor=[_theme.surface colorWithAlphaComponent:.95];
    _tip.layer.cornerRadius=16;_tip.clipsToBounds=YES;[self addSubview:_tip];
    _view=[self button:@"Просмотр" action:@selector(mode:)];
    _direct=[self button:@"Касания" action:@selector(mode:)];_direct.tag=Direct;
    _pad=[self button:@"Трекпад" action:@selector(mode:)];_pad.tag=Trackpad;
    _esc=[self button:@"Esc" action:@selector(esc)];
    _home=[self button:@"Win+D" action:@selector(home)];
    _rotate=[self button:@"Поворот" action:@selector(rotate)];
    _identify=[self button:@"№" action:@selector(identify)];
    _identify.hidden=!extended;_identify.accessibilityLabel=@"Определить монитор";
    UIButton *end=[self button:@"Выйти" action:@selector(end)];
    [end setTitleColor:_theme.warning forState:UIControlStateNormal];
    _modes=row(@[_view,_direct,_pad],2);_actions=row(@[_esc,_home,_identify,_rotate,end],2);
    _bar=column(2);_bar.distribution=UIStackViewDistributionFillEqually;
    for(UIStackView *r in @[_modes,_actions]){
        r.alignment=UIStackViewAlignmentFill;r.distribution=UIStackViewDistributionFillEqually;[_bar addArrangedSubview:r];
    }
    _plate=[UIView new];_plate.layer.cornerRadius=25;_plate.backgroundColor=[_theme.surface colorWithAlphaComponent:.96];
    [_plate addSubview:_bar];[self addSubview:_plate];
    _bubble=[self button:@"•••" action:@selector(fold)];
    _bubble.accessibilityLabel=@"Свернуть или открыть панель";_bubble.layer.cornerRadius=23;
    [_bubble setTitleColor:_theme.onPrimary forState:UIControlStateNormal];_bubble.backgroundColor=_theme.primary;
    [_bubble addGestureRecognizer:[[UIPanGestureRecognizer alloc]initWithTarget:self action:@selector(drag:)]];
    [self addSubview:_bubble];_position=CGPointMake(.96,.41);
    self.allowed=NO;return self;
}
-(void)fit:(CGSize)size{
    BOOL turn=_landscape&&size.height>size.width;
    CGSize next=turn?CGSizeMake(size.height,size.width):size;
    if(!CGSizeEqualToSize(self.bounds.size,next)){[self cancelTouches];[self resetZoom];}
    self.bounds=(CGRect){CGPointZero,next};self.center=CGPointMake(size.width/2,size.height/2);
    self.transform=turn?CGAffineTransformMakeRotation(M_PI_2):CGAffineTransformIdentity;
    [self setNeedsLayout];
}
-(CGRect)videoArea{
    CGSize dim=_viewer.dimensions;
    if(dim.width<1||dim.height<1)return CGRectZero;
    CGRect area=AVMakeRectWithAspectRatioInsideRect(dim,self.bounds);
    CGFloat w=area.size.width*_zoom,h=area.size.height*_zoom;
    CGFloat mx=MAX(0,(w-self.bounds.size.width)/2),my=MAX(0,(h-self.bounds.size.height)/2);
    _pan.x=MAX(-mx,MIN(mx,_pan.x));_pan.y=MAX(-my,MIN(my,_pan.y));
    return CGRectMake(CGRectGetMidX(self.bounds)-w/2+_pan.x,CGRectGetMidY(self.bounds)-h/2+_pan.y,w,h);
}
-(void)layoutSubviews{
    [super layoutSubviews];
    CGFloat w=self.bounds.size.width,h=self.bounds.size.height;
    CGRect area=[self videoArea];_viewer.canvas.frame=area;
    [CATransaction begin];[CATransaction setDisableActions:YES];_viewer.video.frame=_viewer.canvas.bounds;[CATransaction commit];
    UIEdgeInsets safe=UIEdgeInsetsZero;
    if(@available(iOS 11.0,*))safe=self.safeAreaInsets;
    CGFloat maxW=w-safe.left-safe.right-16,width=MIN(maxW,438);
    CGFloat center=safe.left+maxW/2+8,bottom=h-safe.bottom-10;
    CGFloat height=_modes.hidden?56:102;
    _plate.bounds=CGRectMake(0,0,width,height);_plate.center=CGPointMake(center,bottom-height/2);
    _bar.frame=CGRectInset(_plate.bounds,6,6);
    CGFloat meterW=MIN(maxW,292);
    _meter.frame=CGRectMake(center-meterW/2,safe.top+6,meterW,26);
    _tip.frame=CGRectMake(center-width/2,safe.top+(_meter.hidden?9:37),width,54);
    _bubble.bounds=CGRectMake(0,0,46,46);
    _bubble.center=CGPointMake(safe.left+29+_position.x*(maxW-42),
        safe.top+29+_position.y*MAX(0,bottom-safe.top-(_collapsed?48:height+58)));
    _cursor.center=CGPointMake(area.origin.x+_pointer.x*area.size.width,area.origin.y+_pointer.y*area.size.height);
}
-(void)drag:(UIPanGestureRecognizer *)gesture{
    CGPoint p=[gesture locationInView:self];
    _position=CGPointMake(unitPosition((p.x-29)/MAX(1,self.bounds.size.width-58)),
                          unitPosition((p.y-29)/MAX(1,self.bounds.size.height-58-(_collapsed?0:_plate.bounds.size.height))));
    [self setNeedsLayout];
}
-(void)fold{
    _collapsed=!_collapsed;[self setNeedsLayout];
    [UIView animateWithDuration:motionEnabled()?.22:0 animations:^{
        self->_plate.alpha=self->_collapsed?0:1;
        self->_plate.transform=self->_collapsed?CGAffineTransformMakeScale(.92,.92):CGAffineTransformIdentity;
        [self layoutIfNeeded];
    }];
}
-(void)rotate{
    [self cancelTouches];_landscape=!_landscape;
    [_rotate setTitle:_landscape?@"Авто":@"Поворот" forState:UIControlStateNormal];
    [UIView animateWithDuration:motionEnabled()?.28:0 animations:^{[self fit:self.superview.bounds.size];[self layoutIfNeeded];}];
}
-(void)setAllowed:(BOOL)allowed{
    [self cancelTouches];_allowed=allowed;_mode=allowed&&_viewer.mobile?Direct:ViewOnly;[self refresh];
    if(_viewer.mobile){
        [_esc setTitle:@"Назад" forState:UIControlStateNormal];
        [_home setTitle:@"Домой" forState:UIControlStateNormal];
        if(allowed)[self notice:_viewer.singlePointer?@"Управление одним пальцем. Для зума выберите «Просмотр».":@"Касания включены. Для зума картинки выберите «Просмотр»."];
    }
    if(!allowed&&self.window)[self notice:@"Управление отключено"];
}
-(void)refresh{
    _modes.hidden=!_allowed;_pad.hidden=!_viewer.trackpad;_cursor.hidden=_mode!=Trackpad;
    _home.hidden=_esc.hidden=_mode==ViewOnly||_viewer.singlePointer;
    for(UIButton *button in _modes.arrangedSubviews){
        BOOL active=button.tag==_mode;
        button.backgroundColor=active?_theme.primary:UIColor.clearColor;
        [button setTitleColor:active?_theme.onPrimary:_theme.ink forState:UIControlStateNormal];
        button.accessibilityTraits=UIAccessibilityTraitButton|(active?UIAccessibilityTraitSelected:0);
    }
    [self setNeedsLayout];
}
-(void)notice:(NSString *)text{
    _tip.text=text;NSInteger generation=++_notice;_tip.alpha=1;
    dispatch_after(dispatch_time(DISPATCH_TIME_NOW,3*NSEC_PER_SEC),dispatch_get_main_queue(),^{
        if(generation==self->_notice)[UIView animateWithDuration:motionEnabled()?.24:0 animations:^{self->_tip.alpha=0;}];
    });
}
-(void)mode:(UIButton *)b{
    if(!_allowed||(b.tag==Trackpad&&!_viewer.trackpad))return;
    [self cancelTouches];[self resetZoom];_mode=b.tag;[self refresh];
    [self notice:@[@"Щипок — приблизить\nДвойное касание — изменить масштаб",
        @"Коснитесь нужного места на экране\nДва пальца — прокрутка или правый клик",
        @"Палец — курсор, два — прокрутка\nДвойное касание с удержанием — перенос"][_mode]];
    if(!_collapsed)[self fold];
}
-(void)esc{[self cancelTouches];if(_mode!=ViewOnly)[_viewer event:EscapeKey points:NULL count:0];}
-(void)home{[self cancelTouches];if(_mode!=ViewOnly)[_viewer event:DesktopKey points:NULL count:0];}
-(void)identify{[_viewer identify];}
-(void)end{[self cancelTouches];self.close();}
-(void)removeFromSuperview{[self cancelTouches];[super removeFromSuperview];}
-(void)resetZoom{_zoom=1;_pan=CGPointZero;[self setNeedsLayout];}
-(void)cancelTouches{
    if(_touches.count&&_mode!=ViewOnly)[_viewer event:TouchCancel points:NULL count:0];
    [self clearTouches];padCancel(&_pointer);
}
-(void)clearTouches{
    [_touches removeAllObjects];[_hold invalidate];_hold=nil;_moved=NO;
}
-(CGPoint)centerOfFingers{
    CGPoint a=[_touches[0] locationInView:self];
    if(_touches.count<2)return a;
    CGPoint b=[_touches[1] locationInView:self];return CGPointMake((a.x+b.x)/2,(a.y+b.y)/2);
}
-(CGFloat)distance{
    if(_touches.count<2)return 0;
    CGPoint a=[_touches[0] locationInView:self],b=[_touches[1] locationInView:self];return hypot(a.x-b.x,a.y-b.y);
}
-(void)direct:(uint8_t)kind{
    CGRect area=[self videoArea];if(CGRectIsEmpty(area)||!_touches.count){[self cancelTouches];return;}
    CGPoint pts[2];
    for(int i=0;i<_touches.count;i++){
        CGPoint p=[_touches[i] locationInView:self];
        if((kind==TouchDown||kind==TouchAdd)&&!CGRectContainsPoint(area,p)){[self cancelTouches];return;}
        if(_touches.count==1&&!_moved&&kind!=TouchDown)p=_first;
        pts[i]=CGPointMake(unitPosition((p.x-area.origin.x)/area.size.width),unitPosition((p.y-area.origin.y)/area.size.height));
    }
    [_viewer event:kind points:pts count:(int)_touches.count];
}
-(void)mouse:(int)kind{
    if(!kind)return;
    [_viewer mouse:kind at:CGPointMake(_pointer.x,_pointer.y) steps:_pointer.steps];
    if(kind==Click||kind==RightClick||kind==BeginDrag){
        if(motionEnabled()){
            _cursor.transform=CGAffineTransformMakeScale(1.7,1.7);
            [UIView animateWithDuration:.22 animations:^{self->_cursor.transform=CGAffineTransformIdentity;}];
        }
    }
    [self setNeedsLayout];
}
-(void)keepDrag{
    if(!self.window||!_touches.count){[self cancelTouches];return;}
    if(_mode==Trackpad&&_pointer.drag)[self mouse:MoveDrag];
    if(_mode==Direct)[self direct:TouchMove];
}
-(void)touchesBegan:(NSSet *)touches withEvent:(UIEvent *)event{
    if(_touches.count+touches.count>((_mode==Direct&&_viewer.singlePointer)?1:2)){[self cancelTouches];return;}
    if(_mode==Trackpad&&_pointer.drag){[self cancelTouches];return;}
    for(UITouch *touch in touches){
        [_touches addObject:touch];_first=[self centerOfFingers];
        if(_mode==Direct){
            [self direct:_touches.count==1?TouchDown:TouchAdd];
            if(!_touches.count)return;
        }
    }
    _startDistance=MAX(1,[self distance]);_startZoom=_zoom;_oldPan=_pan;
    if(_mode==Trackpad)padBegin(&_pointer,(int)_touches.count,_first.x,_first.y,[self distance],event.timestamp);
    if(!_hold&&_mode!=ViewOnly){
        __weak Overlay *owner=self;
        _hold=[NSTimer scheduledTimerWithTimeInterval:.32 repeats:YES block:^(NSTimer *timer){[owner keepDrag];}];
    }
}
-(void)touchesMoved:(NSSet *)touches withEvent:(UIEvent *)event{
    if(!_touches.count)return;
    CGPoint now=[self centerOfFingers];
    CGFloat dx=now.x-_first.x,dy=now.y-_first.y;
    if(hypot(dx,dy)>4)_moved=YES;
    if(_mode==Direct){
        if(_moved||_touches.count==2)[self direct:TouchMove];
    }else if(_mode==Trackpad){
        CGFloat w=self.bounds.size.width,h=self.bounds.size.height;
        CGPoint previous=CGPointMake(_pointer.x,_pointer.y);
        int kind=padMove(&_pointer,now.x,now.y,[self distance],event.timestamp,w,h,_sensitivity);
        if(kind==BeginDrag){
            [_viewer mouse:BeginDrag at:previous steps:0];kind=MoveDrag;
        }
        [self mouse:kind];
    }else{
        if(_touches.count==2)_zoom=MAX(1,MIN(5,_startZoom*[self distance]/_startDistance));
        CGFloat ratio=_zoom/_startZoom;
        _pan=CGPointMake(_oldPan.x*ratio+dx+(_first.x-CGRectGetMidX(self.bounds))*(1-ratio),
                         _oldPan.y*ratio+dy+(_first.y-CGRectGetMidY(self.bounds))*(1-ratio));
        [self setNeedsLayout];
    }
}
-(void)touchesEnded:(NSSet *)touches withEvent:(UIEvent *)event{
    for(UITouch *touch in touches)if([_touches containsObject:touch]){
        if(_mode==Direct)[self direct:TouchUp];
        else if(_mode==Trackpad)[self mouse:padEnd(&_pointer,event.timestamp)];
        else if(_touches.count==1&&!_moved&&touch.tapCount==2){
            if(_zoom>1)[self resetZoom];
            else{
                _zoom=2;_pan=CGPointMake(CGRectGetMidX(self.bounds)-_first.x,CGRectGetMidY(self.bounds)-_first.y);[self setNeedsLayout];
            }
            [UIView animateWithDuration:motionEnabled()?.21:0 animations:^{[self layoutIfNeeded];}];
        }
        [self clearTouches];return;
    }
}
-(void)touchesCancelled:(NSSet *)touches withEvent:(UIEvent *)event{[self cancelTouches];}
@end
