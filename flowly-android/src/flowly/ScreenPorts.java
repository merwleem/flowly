package ru.merwleem.flowly;

import java.net.*;
import java.util.*;

// Keep in sync with flowly-ios/ScreenPorts.h. USB and files use separate ports.
final class ScreenPorts {
    static final int DEFAULT=42781;
    static final List<Integer> ALL=Collections.unmodifiableList(Arrays.asList(DEFAULT,42784,42786));

    static List<InetSocketAddress> at(InetAddress address){
        List<InetSocketAddress> endpoints=new ArrayList<>();
        for(int port:ALL)endpoints.add(new InetSocketAddress(address,port));
        return endpoints;
    }
}
