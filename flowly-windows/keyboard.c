// Windows x64 only. UI Automation runs outside the frame and input readers.
// Never fetch the field value or use the shared clipboard.
#define COBJMACROS
#define _WIN32_WINNT 0x0A00
#include <windows.h>
#include <shellapi.h>
#include <ole2.h>
#include <initguid.h>
#include <uiautomationclient.h>

static BOOL editor(IUIAutomationElement *el, RECT screen, BOOL tap) {
    BOOL enabled=FALSE, password=TRUE, focused=FALSE;
    CONTROLTYPEID type=0;
    RECT box, visible;
    POINT pt;
    if (FAILED(IUIAutomationElement_get_CurrentControlType(el,&type)) ||
        (type!=UIA_EditControlTypeId && type!=UIA_DocumentControlTypeId && type!=UIA_ComboBoxControlTypeId) ||
        FAILED(IUIAutomationElement_get_CurrentIsEnabled(el,&enabled)) || !enabled ||
        FAILED(IUIAutomationElement_get_CurrentHasKeyboardFocus(el,&focused)) || !focused ||
        FAILED(IUIAutomationElement_get_CurrentIsPassword(el,&password)) || password ||
        FAILED(IUIAutomationElement_get_CurrentBoundingRectangle(el,&box)) ||
        !IntersectRect(&visible,&screen,&box)) return FALSE;
    if (tap && (!GetCursorPos(&pt) || !PtInRect(&visible,pt))) return FALSE;

    VARIANT value;
    VariantInit(&value);
    HRESULT hr=IUIAutomationElement_GetCurrentPropertyValueEx(el,UIA_ValueIsReadOnlyPropertyId,TRUE,&value);
    BOOL known=SUCCEEDED(hr) && V_VT(&value)==VT_BOOL;
    BOOL writable=known && V_BOOL(&value)==VARIANT_FALSE;
    VariantClear(&value);
    if (known) return writable;
    // Rich editors may only expose TextPattern. Avoid treating every browser
    // document as editable when no text insertion point exists.
    GUITHREADINFO info={.cbSize=sizeof(info)};
    if (!GetGUIThreadInfo(0,&info) || !info.hwndCaret) return FALSE;
    POINT caret={info.rcCaret.left,info.rcCaret.top};
    return ClientToScreen(info.hwndCaret,&caret) && PtInRect(&visible,caret);
}

__declspec(dllexport) HWND focusedEditor(int x,int y,int w,int h,int tap) {
    HWND fg=GetForegroundWindow();
    if (!fg || fg==FindWindowW(L"OSKMainClass",NULL)) return NULL;
    DPI_AWARENESS_CONTEXT prev=SetThreadDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
    RECT screen={x,y,x+w,y+h};
    BOOL ok=FALSE;
    if (SUCCEEDED(CoInitializeEx(NULL,COINIT_MULTITHREADED))) {
        IUIAutomation *uia=NULL;
        if (SUCCEEDED(CoCreateInstance(&CLSID_CUIAutomation,NULL,CLSCTX_INPROC_SERVER,&IID_IUIAutomation,(void**)&uia))) {
            IUIAutomationElement *el=NULL,*again=NULL;
            if (SUCCEEDED(IUIAutomation_GetFocusedElement(uia,&el)) && el) {
                if (editor(el,screen,tap) && SUCCEEDED(IUIAutomation_GetFocusedElement(uia,&again)) && again) {
                    if (FAILED(IUIAutomation_CompareElements(uia,el,again,&ok))) ok=FALSE;
                    IUIAutomationElement_Release(again);
                }
                IUIAutomationElement_Release(el);
            }
            IUIAutomation_Release(uia);
        }
        CoUninitialize();
    }
    if (prev) SetThreadDpiAwarenessContext(prev);
    return ok && fg==GetForegroundWindow()?fg:NULL;
}

__declspec(dllexport) int typeText(HWND fg,const WCHAR *s,int n) {
    if (!fg || !s || n<1 || n>1024 || fg!=GetForegroundWindow()) return 0;
    for (int k=0;k<5;k++) {
        const int mods[]={VK_CONTROL,VK_MENU,VK_SHIFT,VK_LWIN,VK_RWIN};
        if (GetAsyncKeyState(mods[k])&0x8000) return 0;
    }
    INPUT *keys=calloc(n*2,sizeof(INPUT));
    if (!keys) return 0;
    for (int i=0;i<2*n;i++) {
        keys[i].type=INPUT_KEYBOARD;
        keys[i].ki.wScan=s[i/2];
        keys[i].ki.dwFlags=KEYEVENTF_UNICODE|((i&1)?KEYEVENTF_KEYUP:0);
    }
    int ok=fg==GetForegroundWindow() && SendInput(2*n,keys,sizeof(INPUT))==(UINT)(2*n);
    SecureZeroMemory(keys,2*n*sizeof(INPUT));
    free(keys);
    return ok;
}

__declspec(dllexport) int openKeyboard(HWND fg) {
    if (!fg || fg!=GetForegroundWindow()) return 0;
    HWND osk=FindWindowW(L"OSKMainClass",NULL);
    if (osk) {
        if (IsIconic(osk) || !IsWindowVisible(osk)) ShowWindowAsync(osk,SW_SHOWNOACTIVATE);
        return 1;
    }
    WCHAR path[MAX_PATH];
    UINT len=GetSystemDirectoryW(path,MAX_PATH);
    if (!len || len>=MAX_PATH-10) return 0;
    lstrcatW(path,L"\\osk.exe");
    return (INT_PTR)ShellExecuteW(NULL,L"open",path,NULL,NULL,SW_SHOWNOACTIVATE)>32;
}

// Leave the user's chosen position alone on the correct monitor.
__declspec(dllexport) int positionKeyboard(int x,int y,int w,int h) {
    HWND osk=FindWindowW(L"OSKMainClass",NULL);
    if (!osk || !IsWindowVisible(osk)) return 0;
    DPI_AWARENESS_CONTEXT prev=SetThreadDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
    RECT r,screen={x,y,x+w,y+h};
    if (GetWindowRect(osk,&r) && MonitorFromWindow(osk,MONITOR_DEFAULTTONEAREST)!=MonitorFromRect(&screen,MONITOR_DEFAULTTONEAREST)) {
        int width=min(w,r.right-r.left),height=min(h,r.bottom-r.top);
        SetWindowPos(osk,NULL,x+(w-width)/2,y+h-height,width,height,SWP_NOACTIVATE|SWP_NOZORDER|SWP_ASYNCWINDOWPOS);
    }
    if (prev) SetThreadDpiAwarenessContext(prev);
    return 1;
}
