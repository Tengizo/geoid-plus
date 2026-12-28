#!/bin/bash
# GeoID Plus installer for macOS.
#   curl -fsSL https://raw.githubusercontent.com/Tengizo/geoid-plus/main/install.sh | bash
#
# Puts the app together on this Mac from our own files and the modules of the official "Georgian ID Card" app.
# If the official app is not installed, it is downloaded from id.ge, checked against PSDA's signature, used and
# deleted again. An installed one is only read. Options, as environment variables:
#   ORIG=<path>   the official app          DEST=<path>  where to install
#   DMG=<path>    an official disk image that is already on disk
#   PARTS=<dir>   use local files instead of downloading the release
#   FRESH=1       download the official app even if it is installed
#   NO_LINK=1     do not make this the app that opens my.gov.ge links
#   NO_OPEN=1     do not open the app at the end
set -euo pipefail

REPO="Tengizo/geoid-plus"
OFFICIAL_URL="https://id.ge/installer/unitool/latest/geoeid-unitool.dmg"
# What Apple's codesign must confirm about the download before anything in it is used
OFFICIAL_IS='identifier "ge.id.card.Georgian-ID-Card" and anchor trusted and certificate leaf[subject.CN] = "Public Service Development Agency"'
MODULES="plugin-interface driver-interface geoeseal-driver network geoeid-driver cmssigner certificate-tool
         visual-signer web-signer card-tool signer validation extend-signature"

fail() { echo "✗ $1" >&2; exit 1; }

cleanup() {
  [ ! -d "$WORK/mnt" ] || hdiutil detach -quiet "$WORK/mnt" 2>/dev/null || hdiutil detach -quiet -force "$WORK/mnt" 2>/dev/null || true
  rm -rf "${WORK:?}"
}

# Sets ORIG to a verified copy of the official app
fetch_official() {
  local dmg="${DMG:-}"
  if [ -z "$dmg" ]; then
    echo "→ ვწერ ოფიციალურ ფაილებს id.ge-დან (დაახლოებით 230 MB)"
    dmg="$WORK/official.dmg"
    curl -fL --progress-bar --retry 3 "$OFFICIAL_URL" -o "$dmg" || fail "id.ge-დან ვერ ჩამოიწერა. შეამოწმე ინტერნეტი და სცადე თავიდან."
  fi
  mkdir "$WORK/mnt"
  hdiutil attach -quiet -nobrowse -readonly -noautoopen -mountpoint "$WORK/mnt" "$dmg" </dev/null 2>/dev/null \
    || fail "ოფიციალური ფაილი დაზიანებულია. სცადე თავიდან."
  ORIG="$WORK/mnt/Georgian ID Card.app"
  codesign --verify --deep --strict -R="$OFFICIAL_IS" "$ORIG" 2>/dev/null \
    || fail "ჩამოწერილ ფაილს PSDA-ს ხელმოწერა არ უდასტურდება. არაფერი დაყენდა."
  echo "✓ PSDA-ს ხელმოწერა დადასტურდა"
}

main() {
  [ "$(uname)" = Darwin ] || fail "ეს ინსტალატორი მხოლოდ macOS-ისთვისაა."
  local apps=/Applications m
  [ -w "$apps" ] || apps="$HOME/Applications"
  local dest="${DEST:-$apps/GeoID Plus.app}"
  if [ -e "$dest" ]; then
    [ "$(plutil -extract CFBundleIdentifier raw "$dest/Contents/Info.plist" 2>/dev/null)" = local.geoidplus ] \
      || fail "${dest}: აქ სხვა აპი დევს, არ შევეხები."
    ! pgrep -qf "$dest/Contents/Resources/jre/bin/java" || fail "GeoID Plus ახლა ღიაა. დახურე და გაუშვი თავიდან."
  fi

  if [ "$(uname -m)" = arm64 ] && ! arch -x86_64 /usr/bin/true 2>/dev/null; then
    echo "→ საჭიროა Apple-ის Rosetta. macOS პირობებზე თანხმობას გკითხავს: აკრიფე A და დააჭირე Enter"
    softwareupdate --install-rosetta </dev/tty || fail "Rosetta ვერ დაყენდა."
  fi

  WORK=$(mktemp -d); trap cleanup EXIT
  if [ -n "${DMG:-}${FRESH:-}" ]; then fetch_official
  elif [ -z "${ORIG:-}" ]; then
    ORIG="/Applications/Georgian ID Card.app"
    [ -d "$ORIG" ] || fetch_official
  fi
  local r="$ORIG/Contents/Resources"
  for m in $MODULES; do [ -f "$r/plugins/$m.jar" ] || fail "ოფიციალურ აპში ვერ ვიპოვე $m.jar. შეიძლება მისი ვერსია შეიცვალა."; done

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
      echo "! my.gov.ge-ს ბმული ვერ გადაირთო. აპში დააჭირე „გახსენი ამ აპით“."
    fi
  fi
  if [ -z "${NO_OPEN:-}" ]; then
    echo "→ ვხსნი აპს. პირველად ნახევარ წუთამდე შეიძლება დასჭირდეს."
    open "$dest"
  fi
}

main "$@"
