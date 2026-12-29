#import "Settings.h"
#import "SwitchState.h"
#import "AccentPicker.h"

@implementation FlowSettings {
    FlowTheme *_theme;
    NSUserDefaults *_prefs;
    UITextField *_name,*_custom;
    AccentPicker *_picker;
    UILabel *_nameNote,*_colorNote;
    NSMutableArray<NSString *> *_flags;
    NSArray<NSNumber *> *_limits;
    NSInteger _firstAppearance;
}
-(UILabel *)heading:(NSString *)title{
    return [_theme text:title size:18 weight:UIFontWeightSemibold color:_theme.ink];
}
-(UIStackView *)toggle:(NSString *)label detail:(NSString *)detail key:(NSString *)key{
    FlowSwitch *flag=[[FlowSwitch alloc]initWithTheme:_theme];
    flag.tag=_flags.count;[_flags addObject:key];
    flag.on=switchPreference([_prefs boolForKey:key],[key isEqual:@"noMotion"]);
    flag.accessibilityLabel=label;flag.accessibilityHint=detail;
    [flag addTarget:self action:@selector(toggleFlag:) forControlEvents:UIControlEventValueChanged];
    UIStackView *words=column(4);
    [words addArrangedSubview:[_theme text:label size:16 weight:UIFontWeightMedium color:_theme.ink]];
    if(detail.length)[words addArrangedSubview:[_theme hint:detail]];
    [flag setContentCompressionResistancePriority:UILayoutPriorityRequired forAxis:UILayoutConstraintAxisHorizontal];
    return row(@[words,flag],10);
}
-(void)toggleFlag:(FlowSwitch *)sender{
    NSString *key=_flags[sender.tag];
    [_prefs setBool:switchPreference(sender.on,[key isEqual:@"noMotion"]) forKey:key];
    if(self.changed)self.changed(key);
}
-(FlowChoices *)choices:(NSArray *)titles index:(NSInteger)index action:(SEL)action{
    FlowChoices *choices=[[FlowChoices alloc]initWithTheme:_theme titles:titles icons:nil selected:index];
    [choices addTarget:self action:action forControlEvents:UIControlEventValueChanged];return choices;
}
-(void)appearance:(FlowChoices *)sender{
    [_prefs setInteger:sender.index+_firstAppearance forKey:@"appearance"];
    if(self.changed)self.changed(@"appearance");
}
-(void)resolution:(FlowChoices *)sender{[_prefs setObject:_limits[sender.index] forKey:@"resolution"];}
-(void)sensitivity:(FlowChoices *)sender{[_prefs setInteger:sender.index+1 forKey:@"speed"];}
-(void)saveColor:(uint32_t)seed{
    [_prefs setInteger:seed forKey:@"accent"];
    if(self.changed)self.changed(@"accent");
}
-(void)choose:(UIButton *)swatch{[self saveColor:(uint32_t)swatch.tag];}
-(void)editedHex{
    NSString *hex=_custom.text;
    if([hex hasPrefix:@"#"])hex=[hex substringFromIndex:1];
    if(hex.length==6&&[hex rangeOfCharacterFromSet:[[NSCharacterSet characterSetWithCharactersInString:@"0123456789ABCDEFabcdef"] invertedSet]].location==NSNotFound)
        [_picker loadSeed:(uint32_t)strtoul(hex.UTF8String,NULL,16)];
}
-(void)customColor{
    [_custom resignFirstResponder];
    NSString *hex=[_custom.text stringByTrimmingCharactersInSet:NSCharacterSet.whitespaceAndNewlineCharacterSet];
    if([hex hasPrefix:@"#"])hex=[hex substringFromIndex:1];
    NSCharacterSet *invalid=[[NSCharacterSet characterSetWithCharactersInString:@"0123456789ABCDEFabcdef"] invertedSet];
    if(hex.length!=6||[hex rangeOfCharacterFromSet:invalid].location!=NSNotFound){
        _colorNote.textColor=_theme.warning;_colorNote.text=@"Введите 6 знаков, например #5A40C1.";return;
    }
    [self saveColor:(uint32_t)strtoul(hex.UTF8String,NULL,16)];
}
-(void)saveName{
    [_name resignFirstResponder];
    NSString *name=[_name.text stringByTrimmingCharactersInSet:NSCharacterSet.whitespaceAndNewlineCharacterSet];
    if(name.length>32||[name rangeOfCharacterFromSet:[NSCharacterSet characterSetWithCharactersInString:@"|<>"]].location!=NSNotFound||
       [name rangeOfCharacterFromSet:NSCharacterSet.controlCharacterSet].location!=NSNotFound){
        _nameNote.textColor=_theme.warning;_nameNote.text=@"До 32 символов, без |, <, > и переносов строки.";return;
    }
    [_prefs setObject:name forKey:@"deviceName"];
    _nameNote.textColor=_theme.primary;_nameNote.text=name.length?@"Имя сохранено":@"Выбрано стандартное имя";
    if(self.changed)self.changed(@"deviceName");
}
-(UIStackView *)swatches{
    NSArray *names=@[@"Ирис",@"Океан",@"Шалфей",@"Коралл",@"Вишня"];
    NSArray *seeds=@[@0x5a40c1,@0x006ab4,@0x137555,@0xc65230,@0xb53871];
    UIStackView *box=row(@[],3);box.distribution=UIStackViewDistributionFillEqually;
    for(int i=0;i<seeds.count;i++){
        uint32_t seed=[seeds[i] unsignedIntValue];BOOL chosen=seed==_theme.seed;
        FlowButton *b=[FlowButton buttonWithType:UIButtonTypeCustom];b.tag=seed;
        b.accessibilityLabel=names[i];b.accessibilityTraits=UIAccessibilityTraitButton|(chosen?UIAccessibilityTraitSelected:0);
        UIGraphicsBeginImageContextWithOptions(CGSizeMake(44,44),NO,0);
        if(chosen){
            [_theme.ink setStroke];UIBezierPath *path=[UIBezierPath bezierPathWithOvalInRect:CGRectMake(1,1,42,42)];
            path.lineWidth=2;[path stroke];
        }
        [rgb(blend(seed,0xffffff,_theme.dark?.32:0)) setFill];
        [[UIBezierPath bezierPathWithOvalInRect:CGRectMake(5,5,34,34)] fill];
        if(chosen)[flowSymbol(CheckIcon,21,_theme.dark?rgb(0x121219):UIColor.whiteColor) drawAtPoint:CGPointMake(11.5,11.5)];
        [b setImage:UIGraphicsGetImageFromCurrentImageContext() forState:UIControlStateNormal];UIGraphicsEndImageContext();
        [b addTarget:self action:@selector(choose:) forControlEvents:UIControlEventTouchUpInside];tall(b,48);[box addArrangedSubview:b];
    }
    return box;
}
-(instancetype)initWithTheme:(FlowTheme *)theme left:(UIStackView *)left right:(UIStackView *)right{
    if(!(self=[super init]))return nil;
    _theme=theme;_prefs=NSUserDefaults.standardUserDefaults;_flags=[NSMutableArray array];
    [left addArrangedSubview:[theme text:@"Настройки" size:32 weight:UIFontWeightBold color:theme.ink]];
    NSArray *modes=@[@"Система",@"Светлая",@"Тёмная"];
    if(@available(iOS 13.0,*)){_firstAppearance=0;}else{_firstAppearance=1;modes=@[@"Светлая",@"Тёмная"];}
    _custom=[theme field:@"#5A40C1" type:UIKeyboardTypeASCIICapable];
    _custom.text=[NSString stringWithFormat:@"#%06X",theme.seed];_custom.accessibilityLabel=@"Свой цвет в формате HEX";
    _colorNote=[theme hint:@"Для сохранения нажмите «Применить цвет». Контраст кнопок подстроится под тему."];
    _picker=[[AccentPicker alloc]initWithTheme:theme];
    __weak FlowSettings *owner=self;
    _picker.preview=^(uint32_t seed){
        FlowSettings *page=owner;if(!page)return;
        page->_custom.text=[NSString stringWithFormat:@"#%06X",seed];
        page->_colorNote.textColor=page->_theme.muted;
        page->_colorNote.text=@"Для сохранения нажмите «Применить цвет».";
    };
    [_custom addTarget:self action:@selector(editedHex) forControlEvents:UIControlEventEditingChanged];
    UIButton *apply=[theme button:@"Применить цвет" icon:CheckIcon style:PrimaryButton target:self action:@selector(customColor)];
    apply.accessibilityLabel=@"Применить цвет";
    [left addArrangedSubview:[theme card:@[[self heading:@"Кастомизация"],
        [self toggle:@"Дизайн iOS 6" detail:@"Полосатый фон, блики и объёмные кнопки" key:@"classic"],
        [self choices:modes index:theme.mode-_firstAppearance action:@selector(appearance:)],
        [self heading:@"Цвет приложения"],[self swatches],_picker,_custom,apply,_colorNote,
        [self toggle:@"Анимации" detail:UIAccessibilityIsReduceMotionEnabled()?@"В iOS включено уменьшение движения.":@"Переходы и иллюстрации" key:@"noMotion"]]]];
    _name=[theme field:UI_USER_INTERFACE_IDIOM()==UIUserInterfaceIdiomPad?@"iPad":@"iPhone" type:UIKeyboardTypeDefault];
    _name.text=[_prefs stringForKey:@"deviceName"];_name.accessibilityLabel=@"Имя в сети";
    _nameNote=[theme hint:@"Имя видно другим устройствам в локальной сети."];
    UIButton *save=[theme button:@"" icon:CheckIcon style:TonalButton target:self action:@selector(saveName)];
    save.accessibilityLabel=@"Сохранить имя";
    [left addArrangedSubview:[theme card:@[[self heading:@"Это устройство"],row(@[_name,save],8),_nameNote,
        [self toggle:@"Скрыть в сети" detail:@"Выключает поиск и видимость по Wi-Fi." key:@"private"]]]];
    _limits=@[@0,@640,@960,@1280,@1920];
    NSUInteger current=[_limits indexOfObject:@([_prefs integerForKey:@"resolution"])];
    [right addArrangedSubview:[theme card:@[[self heading:@"Изображение с ПК"],
        [theme hint:@"Длинная сторона, пикселей. Авто: до 960 по Wi-Fi и 1280 по кабелю."],
        [self choices:@[@"Авто",@"640",@"960",@"1280",@"1920"] index:current==NSNotFound?0:current action:@selector(resolution:)],
        [self toggle:@"Лёгкий Wi-Fi" detail:@"В режиме «Авто» — до 640. Снижает нагрузку и при показе iPhone." key:@"lightWifi"],
        [self toggle:@"Совместимый JPEG" detail:@"Если H.264 не показывает картинку. Больше трафика." key:@"jpeg"],
        [self toggle:@"Статистика" detail:@"Частота кадров, разрешение и время отклика сети." key:@"stats"]]]];
    NSInteger speed=[_prefs integerForKey:@"speed"];
    [right addArrangedSubview:[theme card:@[[self heading:@"Скорость трекпада"],
        [self choices:@[@"Точно",@"Обычно",@"Быстро"] index:speed?speed-1:1 action:@selector(sensitivity:)],
        [theme hint:@"Разрешите управление на ПК и выберите «Трекпад» в панели просмотра. Палец двигает курсор, два пальца прокручивают, щипок меняет масштаб."],
        [theme hint:@"Для управления с другого устройства начните показ и нажмите «Разрешить на этот сеанс». Сервер и AssistiveTouch не нужны. Системные касания доступны только на совместимых устройствах с джейлбрейком."]]]];
    [right addArrangedSubview:[theme hint:@"flowly 2.19.10 · merwleem\nПараметры видео применятся при следующем подключении."]];
    return self;
}
@end
