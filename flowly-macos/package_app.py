"""Build a self-contained macOS application on macOS, or on Linux x86_64 with Zig."""
import argparse
import hashlib
import os
from pathlib import Path
import platform
import plistlib
import re
import shutil
import struct
import subprocess
import sys
import tarfile
import tempfile
import zipfile

base = Path(__file__).resolve().parent
root = base.parent
win = root / 'flowly-windows'
BUILD = Path(os.getenv('FLOWLY_MAC_BUILD', base / 'build')).resolve()
CACHE = BUILD / 'cache'
TOOLS = BUILD / 'tools'
native = platform.system() == 'Darwin'
VERSION = re.search(r'VERSION="([0-9.]+)"', (base/'src/flowly/DesktopOS.java').read_text())[1]
adb_root = 'https://github.com/meator/android-tools-static/releases/download/36.0.1/'
java_root = 'https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.13.1%2B2/'
wheel_root = 'https://files.pythonhosted.org/packages/'
dependencies = {
    'jre-arm64.tar.gz': ('848feb1906c7de79de4f8391636042193fbd46eff86e26299506c4656f62c260',
                         java_root+'OpenJDK21U-jre_aarch64_mac_hotspot_21.0.13.1_2.tar.gz'),
    'jre-x86_64.tar.gz': ('10cee6ba4cd83fd4613a3f0bb3ef9dddd68c68d5f3ccfcc7e456707c9e1eafe0',
                          java_root+'OpenJDK21U-jre_x64_mac_hotspot_21.0.13.1_2.tar.gz'),
    'ff-arm64.whl': ('113f7c0b6ea4bbc67005ddb0d8b63ed27a35b01c13c79ea9c459442f627aa4f3',
                     wheel_root+'dc/4d/6dd3d55215c69761ffcdd5042ac761cc8b70f2777f363e0e7850336523d0/imageio_ffmpeg-0.8.2-py3-none-macosx_12_0_arm64.whl'),
    'ff-x86_64.whl': ('f9cbd6416cf0238f0e94167d91b3326b22d4588eeae1fd788c2e7cac9fc0c7c5',
                      wheel_root+'9a/ba/3fec33193ac1ac28eb1a096d753955fa1db6cb09affc9eb935f3f6abbb2f/imageio_ffmpeg-0.8.2-py3-none-macosx_10_13_x86_64.whl'),
    'adb.tar.gz': ('0af4c15038b1a2065e5d071d8ba4d597497e83a862c4bae87c40e533b79b82a4',
                   adb_root+'android-tools-static-36.0.1-macos-nativelayout-universal2.tar.gz'),
    'sbom-x86_64.json': ('ea15852da315dfad175147c5955cb2461faf5dbb538cd6e181a937a7dc85dd5d',
                         adb_root+'android-tools-static-36.0.1-macos-x86_64-SBOM.json'),
    'sbom-arm64.json': ('996e3f4761243fc23ba2bfac7d82990519383a1ce05a3f6082f897350096fe1c',
                        adb_root+'android-tools-static-36.0.1-macos-aarch64-SBOM.json'),
    'GPL-3': ('fb981668c18a279e285fc4d83fba1e836cc84dd4daa73c9697d3cfd2d8aca6e0',
              'https://raw.githubusercontent.com/spdx/license-list-data/main/text/GPL-3.0-only.txt'),
    'zig.whl': ('6eb9d4d759b292c83810dbee2e9e8e3fbfbf01d864e6e9811bae711fd74e1c2f',
                wheel_root+'9d/ef/494f128ea7ec3345850bbd75d2cb7b987006fb5601c37543e8fa83e5e3d4/ziglang-0.14.1-py3-none-manylinux_2_12_x86_64.manylinux2010_x86_64.musllinux_1_1_x86_64.whl'),
    'rcodesign.tar.gz': ('dbe85cedd8ee4217b64e9a0e4c2aef92ab8bcaaa41f20bde99781ff02e600002',
                         'https://github.com/indygreg/apple-platform-rs/releases/download/apple-codesign/0.29.0/apple-codesign-0.29.0-x86_64-unknown-linux-musl.tar.gz'),
}
jars = {'bc':'org/bouncycastle/bcprov-jdk18on/1.84/bcprov-jdk18on-1.84.jar',
        'pk':'org/bouncycastle/bcpkix-jdk18on/1.84/bcpkix-jdk18on-1.84.jar',
        'util':'org/bouncycastle/bcutil-jdk18on/1.84/bcutil-jdk18on-1.84.jar',
        'flatlaf':'com/formdev/flatlaf/3.6.1/flatlaf-3.6.1.jar',
        'jna':'net/java/dev/jna/jna/5.17.0/jna-5.17.0.jar'}
jar_hashes = {Path(p).name:h for h,p in (line.split() for line in (win/'checksums.txt').read_text().splitlines())}
for jar, url in jars.items():
    dependencies[jar+'.jar'] = jar_hashes[jar+'.jar'], 'https://repo.maven.apache.org/maven2/'+url

def digest(path):
    with path.open('rb') as f:
        return hashlib.file_digest(f,'sha256').hexdigest()

def get(name,folder=CACHE):
    checksum,url=dependencies[name]
    path=folder/name
    if name.endswith('.jar') and (root/'win/dist'/name).is_file():
        path=root/'win/dist'/name
    if not path.is_file():
        with tempfile.TemporaryDirectory(dir=folder) as temp:
            part=Path(temp)/name
            urls=[url]
            if name.endswith('.jar'):
                urls.append(url.replace('repo.maven.apache.org','maven-central.storage-download.googleapis.com'))
            for location in urls:
                if subprocess.run(['curl','-fsSL','--retry','2','--max-time','300','-o',part,location]).returncode==0:
                    break
            if not part.is_file() or digest(part)!=checksum:
                raise ValueError(f'Could not obtain {name} with expected SHA-256')
            part.replace(path)
    if digest(path)!=checksum:
        raise ValueError(f'Invalid SHA-256: {path}')
    return path

def prepare_tools():
    CACHE.mkdir(parents=True,exist_ok=True)
    TOOLS.mkdir(parents=True,exist_ok=True)
    if native:
        return
    if platform.system()!='Linux' or platform.machine()!='x86_64':
        raise RuntimeError('Cross compilation requires Linux x86_64')
    if not os.getenv('ZIG'):
        wheel=get('zig.whl',TOOLS)
        if not (TOOLS/'ziglang/zig').exists():
            subprocess.run(['unzip','-qo',wheel,'-d',TOOLS],check=True)
        os.environ['ZIG']=str(TOOLS/'ziglang/zig')
    if not os.getenv('RCODESIGN'):
        with tarfile.open(get('rcodesign.tar.gz',TOOLS)) as archive:
            data=archive.extractfile(next(p for p in archive if p.name.endswith('/rcodesign'))).read()
            if not (TOOLS/'rcodesign').exists() or (TOOLS/'rcodesign').read_bytes()!=data:
                executable(TOOLS/'rcodesign',data)
        os.environ['RCODESIGN']=str(TOOLS/'rcodesign')

def executable(path,data):
    path.write_bytes(data)
    path.chmod(0o755)

def compile_java(resources,work):
    for lib in jars:
        shutil.copyfile(get(lib+'.jar'),resources/(lib+'.jar'))
    sources=list((base/'src/flowly').glob('*.java'))
    excluded={'Driver','Setup','Loopback'}|{p.stem for p in sources}
    sources.extend(p for p in (win/'src/flowly').glob('*.java') if p.stem not in excluded)
    classes=work/'classes'
    classes.mkdir()
    subprocess.run(['javac','--release','21','-encoding','UTF-8','-cp',str(resources/'*'),
                    '-d',classes,*sorted(sources),base/'native/AppIcon.java'],check=True)
    subprocess.run(['java','-Djava.awt.headless=true','-cp',classes,'ru.pereliv.flow.AppIcon',resources],check=True)
    (classes/'ru/pereliv/flow/AppIcon.class').unlink()
    subprocess.run(['jar','--create','--file',resources/'flowly.jar','-C',classes,'.'],check=True)

def runtime(resources,arch):
    with tarfile.open(get(f'jre-{arch}.tar.gz')) as bundle:
        for item in bundle:
            if not item.isfile() or '/Contents/Home/' not in item.name:
                continue
            relative=Path(item.name.split('/Contents/Home/',1)[1])
            if relative.is_absolute() or '..' in relative.parts:
                raise ValueError(item.name)
            path=resources/'runtime'/relative
            path.parent.mkdir(parents=True,exist_ok=True)
            with bundle.extractfile(item) as src,path.open('wb') as dst:
                shutil.copyfileobj(src,dst)
            path.chmod(0o755 if item.mode&0o111 else 0o644)
    with zipfile.ZipFile(get(f'ff-{arch}.whl')) as wheel:
        executable(resources/'ffmpeg',wheel.read(next(n for n in wheel.namelist() if '/binaries/ffmpeg-' in n)))
        (resources/'ImageIO-license.txt').write_bytes(wheel.read(next(n for n in wheel.namelist() if n.endswith('/licenses/LICENSE'))))
    with tarfile.open(get('adb.tar.gz')) as bundle:
        data=bundle.extractfile(next(p for p in bundle if p.name.endswith('/adb') and p.name.count('/')==1)).read()
    if struct.unpack_from('>2I',data)!=(0xcafebabe,2):
        raise ValueError('Expected universal ADB')
    cpu=0x100000c if arch=='arm64' else 0x1000007
    slices=[struct.unpack_from('>5I',data,n) for n in (8,28)]
    _,_,start,length,_=next(s for s in slices if s[0]==cpu)
    (resources/'adb').mkdir()
    executable(resources/'adb/adb',data[start:start+length])

def licenses(resources,arch):
    legal=resources/'legal'
    legal.mkdir()
    shutil.copyfile(win/'BouncyCastle-LICENSE.txt',resources/'BouncyCastle-LICENSE.txt')
    shutil.copyfile(get('GPL-3'),resources/'GPL-3')
    with zipfile.ZipFile(resources/'jna.jar') as jar:
        (resources/'LGPL-2.1').write_bytes(jar.read('META-INF/LGPL2.1'))
        (resources/'Apache-2.0').write_bytes(jar.read('META-INF/AL2.0'))
    shutil.copyfile(base/'components.txt',legal/'components.txt')
    shutil.copyfile(get(f'sbom-{arch}.json'),legal/'adb-sbom.json')
    text=(win/'adb-notices.txt').read_text().split('\nAbseil\n',1)[1]
    (legal/'adb-notices.txt').write_text('''Android Debug Bridge 36.0.1, macOS
Copyright The Android Open Source Project. Apache License 2.0 (see Apache-2.0).
Architecture slice of meator/android-tools-static universal2. See adb-sbom.json.
https://github.com/meator/android-tools-static/releases/download/36.0.1/android-tools-static-36.0.1-src.tar.gz

Abseil
'''+text)
    with (legal/'notices.txt').open('wb') as notices:
        notices.write((win/'JNA-NOTICE.txt').read_bytes())
        for name in jars:
            with zipfile.ZipFile(resources/(name+'.jar')) as jar:
                for entry in jar.namelist():
                    if re.fullmatch(r'(?:.*/)?(?:notice|copyright|license)(?:\.txt|\.md)?',entry,re.I):
                        notices.write(('\n'+name+'.jar · '+entry+'\n').encode()+jar.read(entry)+b'\n')

def sign(app):
    if native:
        resources=app/'Contents/Resources'
        for name in ['libflowly.dylib','ffmpeg','adb/adb']:
            subprocess.run(['codesign','--force','--sign','-',resources/name],check=True)
        subprocess.run(['codesign','--force','--sign','-',app],check=True)
        subprocess.run(['codesign','--verify','--strict',app],check=True)
    else:
        with (app.parent/'sign.log').open('w') as log:
            cmd=[os.environ['RCODESIGN'],'sign','--timestamp-url','none',app]
            if subprocess.run(cmd,stdout=log,stderr=subprocess.STDOUT).returncode:
                raise RuntimeError((app.parent/'sign.log').read_text()[-1600:])

def build(arch,output):
    work=BUILD/arch
    if work.exists():
        shutil.rmtree(work)
    app=work/'flowly.app'
    contents=app/'Contents'
    resources=contents/'Resources'
    resources.mkdir(parents=True)
    (contents/'MacOS').mkdir()
    info=dict(CFBundleName='flowly',CFBundleDisplayName='flowly',CFBundleExecutable='flowly',
              CFBundleIdentifier='ru.merwleem.flowly',CFBundleInfoDictionaryVersion='6.0',
              CFBundleIconFile='flowly.icns',CFBundleShortVersionString=VERSION,CFBundleVersion=VERSION,
              CFBundlePackageType='APPL',CFBundleDevelopmentRegion='ru',CFBundleSupportedPlatforms=['MacOSX'],
              LSMinimumSystemVersion='12.3',LSApplicationCategoryType='public.app-category.utilities',
              NSHighResolutionCapable=True,NSSupportsAutomaticGraphicsSwitching=True,
              NSLocalNetworkUsageDescription='flowly ищет ваши устройства и передаёт экран и файлы по локальной сети.',
              NSScreenCaptureUsageDescription='Передача выбранного экрана начинается после вашего подтверждения.',
              NSAudioCaptureUsageDescription='Звук Mac передаётся вместе с экраном только по вашему выбору.')
    (contents/'Info.plist').write_bytes(plistlib.dumps(info))
    subprocess.run([sys.executable,base/'native/build.py',arch,work/'native'],check=True)
    shutil.copy2(work/'native/flowly',contents/'MacOS/flowly')
    shutil.copy2(work/'native/libflowly.dylib',resources/'libflowly.dylib')
    compile_java(resources,work)
    runtime(resources,arch)
    licenses(resources,arch)
    sign(app)
    output.mkdir(exist_ok=True,parents=True)
    file=output/f'flowly-{VERSION}-macOS-{arch}.zip'
    with zipfile.ZipFile(file,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=6) as archive:
        for path in sorted(app.rglob('*')):
            if path.is_file():
                archive.write(path,path.relative_to(work).as_posix())
    subprocess.run([sys.executable,base/'verify.py',file],check=True)
    print(digest(file),file,flush=True)

if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--arch',choices=['arm64','x86_64','both'],default='both')
    parser.add_argument('--output',type=Path,default=root/f'release-{VERSION}')
    args=parser.parse_args()
    prepare_tools()
    for a in (['arm64','x86_64'] if args.arch=='both' else [args.arch]):
        build(a,args.output.resolve())
