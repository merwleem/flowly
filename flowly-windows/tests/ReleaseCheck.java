package ru.pereliv.flow;
public class ReleaseCheck {
    static String item(String v,String suffix,boolean preview){
        return "{\"tag_name\":\"v"+v+"\",\"draft\":false,\"prerelease\":"+preview+
            ",\"assets\":[{\"digest\":\"sha256:"+"a".repeat(64)+"\",\"browser_download_url\":\"https://github.com\",\"name\":\"flowly-"+v+suffix+"\"}],\"body\":\"{hello}\"}";
    }
    public static void main(String[] args)throws Exception{
        String exe="-Windows-x64-Setup.exe";
        String json="["+item("2.20","-stable.apk",false)+","+item("3.0","-stable.apk",true)+","+item("2.19.14",exe,false)+","+item("2.19.13",exe,false)+","+item("2.19.15",exe,true)+"]";
        if(!"2.19.14".equals(Release.parse(json,true).version)||!"2.20".equals(Release.parse(json,false).version))throw new AssertionError();
        if(Release.parse(item("2.13","-stable.apk",false),false)!=null)throw new AssertionError();
        if(Release.parse(item("2.20","-unsigned.apk",false),false)!=null)throw new AssertionError();
        if(Release.parse(item("2.20",".apk",false),false)!=null)throw new AssertionError("Wrong Android package");
        if(Release.parse(item("2.19.13","-stable.apk",false),false)!=null)throw new AssertionError("Same version");
        if(Release.parse(item("2.19.13",exe,true),exe,"2.19.12")!=null)throw new AssertionError("Preview must not update stable");
        System.out.println("Release selection OK");
    }
}
