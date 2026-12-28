package ru.pereliv.flow;

import com.sun.jna.*;
import java.nio.file.Path;

/** Loaded lazily; Wi-Fi discovery and viewing do not require capture privileges. */
interface MacNative extends Library {
    MacNative API=Native.load(Path.of("libflowly.dylib").toAbsolutePath().toString(),MacNative.class);
    int flow_access(int mode);
    int flow_key(byte[] key,int create);
    int flow_primary();
    int flow_displays(int[] ids,int max);
    int flow_bounds(int id,int[] bounds,byte[] uuid);
    Pointer flow_create(int width,int height,int fps,int[] id);
    void flow_remove(Pointer display);
    Pointer flow_start(int id,int width,int height,int fps,int sound);
    int flow_video(Pointer stream,Pointer pixels,int size);
    int flow_audio(Pointer stream,byte[] samples,int size);
    void flow_close(Pointer stream);
    int flow_pen(int type,int x,int y,int pressure,int eraser);
}
