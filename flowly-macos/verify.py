"""Verify distribution layout, Mach-O targets, permissions and Java contents."""
import io
import hashlib
from pathlib import Path
import plistlib
import re
import struct
import sys
import zipfile

def check_directory(data,offset,length,name,extras):
    """Validate SHA-256 page hashes for ad hoc signatures (no CMS certificate)."""
    signature=data[offset:offset+length]
    magic,size,entries=struct.unpack_from('>3I',signature)
    assert magic==0xfade0cc0 and size<=len(signature) and entries<=32,name
    blobs={}
    for i in range(entries):
        key,start=struct.unpack_from('>2I',signature,12+i*8)
        size=struct.unpack_from('>I',signature,start+4)[0]
        blobs[key]=signature[start:start+size]
    cd=blobs[0]
    magic,_,_,_,table,_,special,pages,limit,hash_size,hash_type,_,shift=struct.unpack_from('>9I4B',cd)
    assert magic==0xfade0c02 and hash_size==32 and hash_type==2 and limit==offset,name
    step=1<<shift
    assert pages==(limit+step-1)//step
    for i in range(pages):
        chunk=data[i*step:min(limit,(i+1)*step)]
        pos=table+i*32
        assert hashlib.sha256(chunk).digest()==cd[pos:pos+32],(name,i)
    for slot,raw in {**blobs,**extras}.items():
        if 1<=slot<=special:
            pos=table-slot*32
            assert hashlib.sha256(raw).digest()==cd[pos:pos+32],(name,slot)

def macho(data,cpu,name,extras):
    magic,arch,_,_,n=struct.unpack_from('<5I',data)
    if (magic,arch)!=(0xfeedfacf,cpu):
        raise ValueError(f'Incorrect Mach-O architecture: {name}')
    pos=32
    signed=False
    for _ in range(n):
        kind,size=struct.unpack_from('<II',data,pos)
        if kind==0x1d:
            offset,length=struct.unpack_from('<II',data,pos+8)
            signed=data[offset:offset+4]==bytes.fromhex('fade0cc0') and offset+length<=len(data)
            check_directory(data,offset,length,name,extras)
        if kind in (0x32,0x24):
            minimum=struct.unpack_from('<I',data,pos+(12 if kind==0x32 else 8))[0]
            if minimum>0x0c0300:
                raise ValueError(f'{name} requires macOS {minimum>>16}.{minimum>>8&255}')
        if kind in (12,0x80000018,0x8000001f):
            start=struct.unpack_from('<I',data,pos+8)[0]
            path=data[pos+start:pos+size].strip(b'\0')
            if not path.startswith((b'/usr/lib/',b'/System/Library/',b'@rpath/',b'@loader_path/',b'@executable_path/')):
                raise ValueError(f'{name} links to {path!r}')
        pos+=size
    if not signed:
        raise ValueError('Missing code signature: '+name)

def verify(path):
    version,arch=re.fullmatch(r'flowly-([0-9.]+)-macOS-(arm64|x86_64)\.zip',path.name).groups()
    cpu=0x100000c if arch=='arm64' else 0x1000007
    root='flowly.app/Contents/'
    with zipfile.ZipFile(path) as z:
        files=z.namelist()
        assert len(set(files))==len(files) and all(f.startswith(root) and '..' not in f.split('/') for f in files)
        assert not any(f.lower().endswith(('.exe','.dll','.p12','.jks','.key','.keystore','.class')) for f in files)
        info=plistlib.loads(z.read(root+'Info.plist'))
        assert info['CFBundleExecutable']=='flowly' and info['CFBundleShortVersionString']==version
        assert info['LSMinimumSystemVersion']=='12.3' and info['NSLocalNetworkUsageDescription']
        assert z.read(root+'Resources/flowly.icns')[:4]==b'icns'
        signed=z.read(root+'_CodeSignature/CodeResources')
        resources=plistlib.loads(signed)['files2']
        for name,entry in resources.items():
            if 'hash2' in entry:
                assert entry['hash2']==hashlib.sha256(z.read(root+name)).digest(),name
        for name in ['MacOS/flowly','Resources/adb/adb','Resources/ffmpeg','Resources/runtime/bin/java',
                     'Resources/runtime/lib/jspawnhelper','Resources/libflowly.dylib',
                     'Resources/runtime/lib/libjli.dylib','Resources/runtime/lib/server/libjvm.dylib']:
            if not name.endswith('.dylib'):
                assert z.getinfo(root+name).external_attr>>16&0o111, name
            macho(z.read(root+name),cpu,name,{1:z.read(root+'Info.plist'),3:signed} if name=='MacOS/flowly' else {})
        for lib in ['bc','pk','util','flatlaf','jna','flowly']:
            with zipfile.ZipFile(io.BytesIO(z.read(root+'Resources/'+lib+'.jar'))) as jar:
                assert jar.testzip() is None
                if lib=='flowly':
                    for cls in ['App','DesktopFrames','MacNative','MacMux','MacSmoke','Near','Media','Link','UsbBridge','DesktopOS']:
                        b=jar.read('ru/pereliv/flow/'+cls+'.class')
                        assert struct.unpack_from('>H',b,6)[0]==65
                        if cls=='DesktopOS':
                            assert version.encode() in b
                    assert not any(n.endswith(('/Setup.class','/Driver.class','/Loopback.class')) for n in jar.namelist())
        assert z.testzip() is None
    print(f'{arch}: {len(files)} files; ZIP CRC, plist, architecture, minimum OS, signed pages, resources, permissions and JARs OK')

if __name__=='__main__':
    for arg in sys.argv[1:]:
        verify(Path(arg))
