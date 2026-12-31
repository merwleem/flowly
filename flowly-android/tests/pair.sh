#!/bin/bash
set -eu
cd "$(dirname "$0")/.."
B=${BUILD_DIR:-"$PWD/out"}
D=$(mktemp -d "$B/test.XXXXXX")
trap 'rm -rf "$D"' EXIT
libs="$B/libs/bc.jar:$B/libs/pk.jar:$B/libs/util.jar"
java -m jdk.compiler/com.sun.tools.javac.Main -cp "$libs" -d "$D" src/flowly/{ScreenPorts,Host,Link,Touch,FrameRate}.java tests/PairTest.java
java -cp "$D:$libs" ru.merwleem.flowly.PairTest
