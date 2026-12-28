#!/bin/bash
# Runs the built app against a software key. No card, reader or real PIN is involved.
#   tests/run.sh <work dir> <scenario> [app argument]
set -euo pipefail
cd "$(dirname "$0")/.."; T="${1:?work dir}"; S="${2:?scenario}"; shift 2
RES="$PWD/build/GeoID Plus.app/Contents/Resources"; JDK="${JDK:-$(/usr/libexec/java_home)}"
if [ ! -e "$T/res/ui.jar" ]; then
  mkdir -p "$T/res/plugins" "$T/cls"
  FX=$(find build/work/fx -maxdepth 1 -name 'javafx.*' | paste -sd: -)
  "$JDK/bin/javac" -nowarn -source 14 -target 14 -Xlint:none -encoding UTF-8 -cp "$FX:$RES/org.eclipse.osgi.jar:$(ls "$RES"/plugins/*.jar | paste -sd: -)" -d "$T/cls" tests/fake/app/geoidplus/fake/*.java
  # PSDA's driver jar with only its activator swapped, so other modules still find the classes they import
  cp "$RES/plugins/geoeid-driver.jar" "$T/fake.jar"
  unzip -p "$T/fake.jar" META-INF/MANIFEST.MF | tr -d '\r' | sed -e 's/^Bundle-Activator:.*/Bundle-Activator: app.geoidplus.fake.Activator/' -e '/^$/d' > "$T/mf"
  echo 'DynamicImport-Package: *' >> "$T/mf"
  "$JDK/bin/jar" --update --file "$T/fake.jar" -C "$T/cls" .
  (cd "$T" && mkdir -p META-INF && cp mf META-INF/MANIFEST.MF && zip -q fake.jar META-INF/MANIFEST.MF)
  for j in "$RES"/plugins/*.jar "$RES"/ui.jar; do case "$j" in *geoeid-driver.jar) cp "$T/fake.jar" "$T/res/plugins/geoeid-driver.jar";; *ui.jar) ln -s "$j" "$T/res/ui.jar";; *) ln -s "$j" "$T/res/plugins/";; esac; done
fi
D="${DATA:-$T/data-$S}"; mkdir -p "$D"; rm -f "${T:?}/${S:?}.log"
cd "$D"; exec "$RES/jre/bin/java" -XX:TieredStopAtLevel=1 -Dfile.encoding=UTF-8 -Dgeoid.res="$T/res" -Dgeoid.data="$D" \
  -Dgeoid.host="$RES/../MacOS/GeoID Plus" -Dgeoid.log=app.log -Dlog4j2.configurationFile="file://${RES// /%20}/log4j2.properties" \
  -Dgeoid.test="$S" -Dgeoid.test.dir="$T" ${JOPTS:-} -cp "$RES/container.jar:$RES/org.eclipse.osgi.jar:$RES/geoeid-unitool.jar" app.geoidplus.container.Main "$@"
