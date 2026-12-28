#!/bin/bash
# Compiles our own files into build/geoid-plus-parts.zip, then assembles "build/GeoID Plus.app" from them.
# Needs a JDK (17-21), the Xcode command line tools and the official app.
set -euo pipefail
cd "$(dirname "$0")"
ORIG="${ORIG:-/Applications/Georgian ID Card.app}"; R="$ORIG/Contents/Resources"
JDK="${JDK:-$(/usr/libexec/java_home)}"
W=build/work; P=build/parts
rm -rf build/work build/parts; mkdir -p "$W"/{fx,container,ui,icon.iconset} "$P"

"$JDK/bin/jimage" extract --dir "$W/fx" --include 'regex:/javafx\..*' "$R/jre/lib/modules"
CP="$(find "$W/fx" -maxdepth 1 -name 'javafx.*' | paste -sd: -):$R/org.eclipse.osgi.jar:$R/geoeid-unitool.jar:$(ls "$R"/plugins/*.jar | paste -sd: -)"
compile() { "$JDK/bin/javac" -nowarn -source 14 -target 14 -Xlint:-options -encoding UTF-8 -cp "$CP" -d "$1" "${@:2}"; }
compile "$W/container" src/container/app/geoidplus/container/*.java
compile "$W/ui" src/ui/app/geoidplus/ui/*.java
cp src/res/app.css "$W/ui/"
"$JDK/bin/jar" cf "$P/container.jar" -C "$W/container" .
"$JDK/bin/jar" cfm "$P/ui.jar" src/res/ui.mf -C "$W/ui" .
clang -fobjc-arc -O2 -arch arm64 -arch x86_64 -mmacosx-version-min=12.0 -framework Cocoa src/host/main.m -o "$P/host"
swift src/res/icon.swift "$W/icon.iconset"; iconutil -c icns "$W/icon.iconset" -o "$P/AppIcon.icns"
cp src/res/Info.plist src/res/log4j2.properties "$P/"
rm -f build/geoid-plus-parts.zip; (cd "$P" && zip -qX ../geoid-plus-parts.zip ./*)

ORIG="$ORIG" PARTS="$PWD/$P" DEST="${DEST:-$PWD/build/GeoID Plus.app}" NO_LINK=1 NO_OPEN=1 ./install.sh
