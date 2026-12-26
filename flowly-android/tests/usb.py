"""Exercise the actual Android screens and perform a desktop handshake on an isolated emulator."""
import re,subprocess as sp,time,os,shutil,xml.etree.ElementTree as ET
package='ru.merwleem.flowly.stable'
def adb(*args):
    return sp.check_output(['adb','-e',*args],timeout=35).decode(errors='replace')
def ui():
    adb('shell','uiautomator','dump','/sdcard/flowly-ui.xml')
    return ET.fromstring(adb('exec-out','cat','/sdcard/flowly-ui.xml'))
def tap(label):
    for attempt in range(3):
        screen=ui()
        for node in screen.iter('node'):
            if label in (node.get('text'),node.get('content-desc')):
                x,y,r,b=map(int,re.findall('[0-9]+',node.get('bounds')))
                adb('shell','input','tap',str((x+r)//2),str((y+b)//2));time.sleep(.6);return
        adb('shell','input','swipe','420','850','420','270','400')
    raise RuntimeError([i.get('text') for i in screen.iter('node') if i.get('text')])
def check(mode,pin=None):
    env=dict(os.environ)
    env.pop('FLOWLY_PIN',None)
    if pin:env['FLOWLY_PIN']=pin
    sp.run(['java','-cp','win/dist/*:win/dist','ru.pereliv.flow.AdbCheck',str(mode),shutil.which('adb')],env=env,timeout=45,check=True)
    forwards=adb('forward','--list')
    assert 'tcp:42782' not in forwards and 'flowly.stable.cable' not in forwards
for mode,label,manual in [(2,'Запросить экран',False),(3,'Второй монитор',False),(1,'Показать свой экран',False),(2,'Запросить экран',True)]:
    adb('shell','am','force-stop',package)
    adb('shell','am','start','-W','-n',package+'/ru.merwleem.flowly.MainActivity')
    time.sleep(2.5)
    tap('Кабель')
    if mode==2 and not manual:
        screen=ui()
        if any(node.get('text')=='Настройки разработчика' for node in screen.iter('node')):
            tap('Настройки разработчика')
            time.sleep(1)
            adb('shell','am','start','-W','-n',package+'/ru.merwleem.flowly.MainActivity')
            time.sleep(1)
        check(0)
        time.sleep(1.7)
        screen=ui()
        assert any(node.get('text')=='Отладка по USB включена' for node in screen.iter('node')), 'No USB indicator'
        assert not any('включите отладку по usb' in node.get('content-desc','').lower() for node in screen.iter('node')), 'Guide still visible'
        print('USB guide dismissed OK',flush=True)
    tap(label);tap('Подключиться по USB')
    pin=next(x.get('text').replace(' ','') for x in ui().iter('node') if re.fullmatch(r'[0-9]{3} ?[0-9]{3}',x.get('text','')))
    check(mode,pin if manual else None)
    print(label,'OK, no port left open',flush=True)
