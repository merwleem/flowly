#!/bin/bash
# Keep the meow layout available with only dpkg-deb on Linux.
set -euo pipefail
pack(){
    local root
    root=$(mktemp -d build/deb.XXXXXX)
    mkdir -p "$root/DEBIAN" "$root/$1/Applications"
    chmod 755 "$root" "$root/DEBIAN"
    cp -a build/Flowly.app "$root/$1/Applications/"
    install -m644 "$2" "$root/DEBIAN/control"
    for script in postinst postrm; do install -m755 refresh "$root/DEBIAN/$script"; done
    dpkg-deb --root-owner-group -Zgzip --uniform-compression --build "$root" "build/$3.deb"
    rm -rf "$root"
}
pack . control flowly-ios
pack var/jb control-rootless flowly-ios15-rootless
