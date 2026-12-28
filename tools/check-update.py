"""Verify the update index and GitHub release list with old and current clients."""
import argparse
import json
from pathlib import Path
import re
import subprocess
import tempfile
import urllib.request

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("directory", type=Path)
parser.add_argument("--previous", type=Path, help="Find unchanged APK and EXE files in an earlier release")
parser.add_argument("--legacy-jar", type=Path, help="Test the installed Windows 2.17.0 client too")
parser.add_argument("--releases", type=Path, help="Also test a saved GitHub releases API response")
parser.add_argument("--repo", type=Path, help="Use a local Git clone with tag v2.16.4")
args = parser.parse_args()
directory = args.directory.resolve()
root = Path(__file__).resolve().parents[1]
index = directory / "flowly-updates.json"
lists = [str(index)]
if args.releases:
    lists.append(str(args.releases.resolve()))

test = '''
import java.nio.file.*;
class Test {
    public static void main(String[] args) throws Exception {
        boolean pc=args[0].equals("windows");
        String from=args[1], target=args[2];
        String name="flowly-"+target+(pc?"-Windows-x64-Setup.exe":"-stable.apk");
        String url="https://github.com/merwleem/flowly/releases/download/v"+target+"/"+name;
        for(int i=3;i<args.length;i++){
            Path file=Path.of(args[i]);
            Release r=Release.parse(Files.readString(file),pc);
            if(from.equals(target)){
                if(r!=null)throw new AssertionError("Unexpected update for "+from);
                System.out.println(file.getFileName()+" "+args[0]+" "+from+": no duplicate update");
            }else{
                if(r==null||!r.version.equals(target)||!r.filename.equals(name)||!r.url.equals(url)
                        ||!r.verified(Path.of(name).toFile())||r.verified(file.toFile()))
                    throw new AssertionError("Invalid asset for "+args[0]+" "+from);
                System.out.println(file.getFileName()+" "+args[0]+" "+from+" -> "+target+": URL and SHA-256 OK");
            }
        }
    }
}
'''

for platform in ("windows", "android"):
    path = f"flowly-{platform}/src/flowly/Release.java"
    source = (root / path).read_text()
    current = re.search(r'flowly/([0-9.]+)"', source)[1]
    if args.repo:
        old = subprocess.check_output(["git", "-C", args.repo, "show", "v2.16.4:" + path], text=True)
    else:
        url = f"https://raw.githubusercontent.com/merwleem/flowly/v2.16.4/{path}"
        with urllib.request.urlopen(url, timeout=20) as result:
            old = result.read().decode().replace("\r\n", "\n")
    suffix = "-Windows-x64-Setup.exe" if platform == "windows" else "-stable.apk"
    entries = [(r["tag_name"], a) for r in json.loads(index.read_text()) for a in r["assets"]
               if a["name"].endswith(suffix)]
    if len(entries) != 1 or entries[0][0] != "v" + current:
        raise SystemExit(f"{platform}: unexpected release tag or asset count")
    package = source.splitlines()[0].split()[1].rstrip(";")
    for version in dict.fromkeys(["2.16.4", "2.17.0", current]):
        with tempfile.TemporaryDirectory() as work:
            base = Path(work)
            (base / "Test.java").write_text("package " + package + ";\n" + test)
            compile_args = ["javac", "-d", work, base / "Test.java"]
            cp = work
            if platform == "windows" and version == "2.17.0" and args.legacy_jar:
                jar = args.legacy_jar.resolve()
                compile_args.extend(["-cp", jar])
                cp += ":" + str(jar)
            else:
                (base / "Release.java").write_text(old if version == "2.16.4" else source.replace(current, version))
                compile_args.append(base / "Release.java")
            subprocess.run(compile_args, check=True)
            subprocess.run(["java", "-cp", cp, package + ".Test", platform, version, current, *lists],
                           cwd=args.previous or directory, check=True)

if "macOS-" in index.read_text():
    version = re.search(r'VERSION="([0-9.]+)"', (root/"flowly-macos/src/flowly/DesktopOS.java").read_text())[1]
    with tempfile.TemporaryDirectory() as work:
        check = Path(work)/"MacUpdate.java"
        check.write_text('''package ru.pereliv.flow;
import java.nio.file.*;
class MacUpdate {
    public static void main(String[] args) throws Exception {
        String version=args[0];
        for(int i=1;i<args.length;i++)for(String arch:new String[]{"arm64","x86_64"}){
            String suffix="-macOS-"+arch+".zip";
            String name="flowly-"+version+suffix;
            Path file=Path.of(args[i]);
            String json=Files.readString(file);
            Release r=Release.parse(json,suffix,"0.0");
            if(r==null||!r.filename.equals(name)||!r.url.equals("https://github.com/merwleem/flowly/releases/download/v"+version+"/"+name)
                    ||!r.verified(Path.of(name).toFile())||Release.parse(json,suffix,version)!=null)
                throw new AssertionError("Invalid asset for macOS "+arch);
            System.out.println(file.getFileName()+" macOS "+arch+": version, URL and SHA-256 OK");
        }
    }
}
''')
        subprocess.run(["javac","-d",work,root/"flowly-windows/src/flowly/Release.java",check],check=True)
        subprocess.run(["java","-cp",work,"ru.pereliv.flow.MacUpdate",version,*lists],cwd=directory,check=True)
