#!/bin/bash
# GeoID Plus installer for macOS.
#   curl -fsSL https://raw.githubusercontent.com/Tengizo/geoid-plus/main/install.sh | bash
#
# Puts the app together on this Mac from our own files and the modules of the official "Georgian ID Card" app,
# which must already be installed. The official app is only read. Options, as environment variables:
#   ORIG=<path>   the official app          DEST=<path>  where to install
#   PARTS=<dir>   use local files instead of downloading the release
#   NO_LINK=1     do not make this the app that opens my.gov.ge links
set -euo pipefail

REPO="Tengizo/geoid-plus"
MODULES="plugin-interface driver-interface geoeseal-driver network geoeid-driver cmssigner certificate-tool
         visual-signer web-signer card-tool signer validation extend-signature"

fail() { echo "✗ $1" >&2; exit 1; }

main() {
  [ "$(uname)" = Darwin ] || fail "ეს ინსტალატორი მხოლოდ macOS-ისთვისაა."
  local orig="${ORIG:-/Applications/Georgian ID Card.app}" dest="${DEST:-/Applications/GeoID Plus.app}"
  local r="$orig/Contents/Resources" m
  [ -d "$orig" ] || fail "ჯერ დააყენე ოფიციალური აპი Georgian ID Card: https://id.ge/download/ და გაუშვი ეს თავიდან."
  for m in $MODULES; do [ -f "$r/plugins/$m.jar" ] || fail "ოფიციალურ აპს აკლია $m.jar. შეიძლება მისი ვერსია შეიცვალა."; done
  if [ "$(uname -m)" = arm64 ] && ! arch -x86_64 /usr/bin/true 2>/dev/null; then
    fail "საჭიროა Rosetta (ოფიციალურ აპსაც სჭირდება). გაუშვი: softwareupdate --install-rosetta"
  fi
  if [ -e "$dest" ]; then
    [ "$(plutil -extract CFBundleIdentifier raw "$dest/Contents/Info.plist" 2>/dev/null)" = local.geoidplus ] \
      || fail "${dest}: აქ სხვა აპი დევს, არ შევეხები."
    ! pgrep -qf "$dest/Contents/Resources/jre/bin/java" || fail "GeoID Plus ახლა ღიაა. დახურე და გაუშვი თავიდან."
  fi

  WORK=$(mktemp -d); trap 'rm -rf "${WORK:?}"' EXIT
  local parts="${PARTS:-}"
  if [ -z "$parts" ]; then
    echo "→ ვწერ GeoID Plus-ის ფაილებს"
    curl -fsSL "https://github.com/$REPO/releases/latest/download/geoid-plus-parts.zip" -o "$WORK/parts.zip" \
      || fail "ფაილები ვერ ჩამოიწერა. შეამოწმე ინტერნეტი."
    parts="$WORK/parts"; ditto -x -k "$WORK/parts.zip" "$parts"
  fi

  echo "→ ვაწყობ აპს"
  local app="$WORK/GeoID Plus.app" c="$WORK/GeoID Plus.app/Contents"
  mkdir -p "$c/MacOS" "$c/Resources/plugins"
  cp "$parts/Info.plist" "$c/"
  cp "$parts/host" "$c/MacOS/GeoID Plus"; chmod 755 "$c/MacOS/GeoID Plus"
  cp "$parts/container.jar" "$parts/ui.jar" "$parts/log4j2.properties" "$parts/AppIcon.icns" "$c/Resources/"
  cp "$r/org.eclipse.osgi.jar" "$r/geoeid-unitool.jar" "$c/Resources/"
  for m in $MODULES; do cp "$r/plugins/$m.jar" "$c/Resources/plugins/"; done
  cp -R "${JRE:-$r/jre}" "$c/Resources/jre"
  xattr -cr "$app"
  codesign --force --deep -s - "$app" 2>/dev/null
  codesign --verify --strict "$app" || fail "აპის ხელმოწერა ვერ შემოწმდა."

  mkdir -p "$(dirname "$dest")"
  [ ! -e "$dest" ] || mv "$dest" "$WORK/previous.app"
  ditto "$app" "$dest" || fail "ვერ ჩაიწერა: $dest"
  echo "✓ დაყენდა: $dest"

  if [ -z "${NO_LINK:-}" ]; then
    /System/Library/Frameworks/CoreServices.framework/Frameworks/LaunchServices.framework/Support/lsregister -f "$dest"
    if "$dest/Contents/MacOS/GeoID Plus" --become-handler </dev/null \
      && [ "$("$dest/Contents/MacOS/GeoID Plus" --handler </dev/null)" = "$dest" ]; then
      echo "✓ my.gov.ge ამიერიდან ამ აპს გახსნის"
    else
      echo "! my.gov.ge-ს ბმული ვერ გადაირთო. გახსენი აპი და დააჭირე „გახსენი ამ აპით“."
    fi
  fi
}

main "$@"
