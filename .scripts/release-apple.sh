#!/usr/bin/env bash
# Builds, signs and verifies the Apple releases on this Mac, like the GitHub release workflows.
# See "Local Apple release" in docs/DISTRIBUTION.md.
set -euo pipefail

usage() {
  cat <<'USAGE'
Usage: .scripts/release-apple.sh [--preflight | --upload] [--build-number N] [target ...]

Targets: ios, macos-dmg, macos-testflight, all (default)

  (no mode)         Dry run: build, sign and verify. Uploads nothing.
  --preflight       Only check the prerequisites of a real release and list what is missing.
  --upload          Build and verify every target, then upload: TestFlight for ios and
                    macos-testflight, Apple's notary service for macos-dmg.
  --build-number N  Use N instead of the next free build number in App Store Connect.
USAGE
}

APP_ID="6447210518"
BUNDLE_ID="com.prof18.feedflow"
TEAM_ID="Q7CUB3RNAK"
SIGNER="Marco Gomiero ($TEAM_ID)"
NOTARY_PROFILE="feedflow-notary"
DEV_PROFILES="FeedFlowGHActionDevProvisioning FeedFlowWidgetGHActionDevProvisioning FeedFlowShareExtensionGHActionDevProvisioning"
DIST_PROFILE="FeedFlowGHActionDistributionProvisioning"
WIDGET_DIST_PROFILE="FeedFlowWidgetGHActionDistributionProvisioning"
SHARE_DIST_PROFILE="FeedFlowShareExtGHActionDistributionProvisioning"
IOS_PROFILES="$DEV_PROFILES $DIST_PROFILE $WIDGET_DIST_PROFILE $SHARE_DIST_PROFILE"
RESOURCES="desktopApp/src/jvmMain/resources"
PROPS="$RESOURCES/props.properties"

cd "$(dirname "${BASH_SOURCE[0]}")/.."

fail() {
  printf 'error: %s\n' "$1" >&2
  exit "${2:-1}"
}

step() {
  printf '\n[%s] %s\n' "$(date '+%H:%M:%S')" "$1"
}

MODE="dry-run"
BUILD_NUMBER=""
TARGETS=""
while [[ $# -gt 0 ]]; do
  case "$1" in
    --preflight | --upload)
      [[ "$MODE" == "dry-run" ]] || fail "use only one of --preflight and --upload" 2
      MODE="${1#--}"
      ;;
    --build-number)
      BUILD_NUMBER="${2:-}"
      [[ "$BUILD_NUMBER" =~ ^[1-9][0-9]*$ && "$BUILD_NUMBER" -gt 6000 ]] ||
        fail "--build-number needs an integer above 6000" 2
      shift
      ;;
    ios | macos-dmg | macos-testflight) TARGETS="$TARGETS $1" ;;
    all) TARGETS=" ios macos-dmg macos-testflight" ;;
    -h | --help) usage; exit 0 ;;
    *) usage >&2; fail "unknown argument: $1" 2 ;;
  esac
  shift
done
TARGETS="${TARGETS:- ios macos-dmg macos-testflight}"

selected() {
  [[ " $TARGETS " == *" $1 "* ]]
}

WORK="$(mktemp -d)"
MOUNT="$WORK/dmg"
cleanup() {
  [[ ! -d "$MOUNT" ]] || hdiutil detach "$MOUNT" -quiet || true
  restore_props
  rm -rf "$WORK"
}

# The local file is set up for debug builds; the workflows write these two values.
use_release_props() {
  cp -p "$PROPS" "$WORK/props.backup"
  {
    grep -vE '^(is_release|version)=' "$WORK/props.backup"
    printf 'is_release=true\nversion=%s\n' "$VERSION"
  } >"$WORK/props.release"
  cp "$WORK/props.release" "$PROPS"
}

restore_props() {
  [[ ! -f "$WORK/props.backup" ]] || mv -f "$WORK/props.backup" "$PROPS"
}
trap cleanup EXIT
trap 'exit 130' INT TERM

version_part() {
  sed -n "s/^$1=//p" version.properties
}
VERSION="$(version_part MAJOR).$(version_part MINOR).$(version_part PATCH)"

# --- Preflight ---------------------------------------------------------------------------------

MISSING=0

ok() {
  printf '  ok       %s\n' "$1"
}

missing() {
  printf '  MISSING  %s\n' "$1"
  MISSING=$((MISSING + 1))
}

# Only an upload needs it, so a dry run goes on without it.
missing_for_upload() {
  if [[ "$MODE" == "dry-run" ]]; then
    printf '  warn     %s (needed for --upload)\n' "$1"
  else
    missing "$1"
  fi
}

check_tools() {
  local tool
  for tool in "$@"; do
    if command -v "$tool" >/dev/null; then ok "$tool"; else missing "$tool is not installed"; fi
  done
}

check_xcode() {
  local xcode
  xcode="$(xcodebuild -version 2>/dev/null | sed -n 's/^Xcode //p')" || true
  if [[ "$(printf '27.1\n%s\n' "$xcode" | sort -V | head -1)" == "27.1" ]]; then
    ok "Xcode $xcode"
  else
    missing "Xcode 27.1 or newer (selected: ${xcode:-none})"
  fi
}

check_identity() {
  if grep -qF "\"$1" <<<"$IDENTITIES"; then
    ok "signing identity: $1"
  else
    missing "signing identity in the keychain: $1"
  fi
}

check_file() {
  if [[ -s "$1" ]]; then ok "$1"; else missing "$1"; fi
}

# check_keys <file> <key>...: names the empty or absent keys, never a value.
check_keys() {
  local file="$1" key absent=""
  shift
  if [[ ! -s "$file" ]]; then
    missing "$file"
    return
  fi
  for key in "$@"; do
    grep -Eq "^[[:space:]]*${key}[[:space:]]*=[[:space:]]*[^[:space:]]" "$file" || absent="$absent $key"
  done
  if [[ -z "$absent" ]]; then ok "$file"; else missing "$file has no value for:$absent"; fi
}

decode_profile() {
  security cms -D -i "$1" >"$WORK/profile.plist" 2>/dev/null
}

# A profile is usable when it has not expired and this keychain holds one of its certificates.
check_profile() {
  local name="$1" file="$2" expires certificate sha index=0
  if [[ ! -s "$file" ]] || ! decode_profile "$file"; then
    missing "provisioning profile: $name"
    return
  fi
  expires="$(plutil -extract ExpirationDate raw -o - "$WORK/profile.plist")"
  if [[ "$expires" < "$(date -u '+%Y-%m-%dT%H:%M:%SZ')" ]]; then
    missing "provisioning profile: $name expired on $expires"
    return
  fi
  while certificate="$(plutil -extract "DeveloperCertificates.$index" raw -o - "$WORK/profile.plist" 2>/dev/null)"; do
    sha="$(printf '%s' "$certificate" | base64 -d | shasum | cut -c1-40 | tr 'a-f' 'A-F')"
    if grep -qF "$sha" <<<"$IDENTITIES"; then
      ok "provisioning profile: $name, until ${expires%T*}"
      return
    fi
    index=$((index + 1))
  done
  missing_for_upload "provisioning profile: $name for a certificate in the keychain (it has another one)"
}

# CI downloads the profiles on every run too: installed copies can be stale and share a name.
check_ios_profiles() {
  local list name id
  mkdir -p "$WORK/profiles"
  if ! list="$(asc profiles list --name "${IOS_PROFILES// /,}" --limit 200 --output json)"; then
    missing "access to the provisioning profiles in App Store Connect (asc auth status)"
    return
  fi
  for name in $IOS_PROFILES; do
    id="$(jq -r --arg name "$name" \
      '[.data[] | select(.attributes.name == $name and .attributes.profileState == "ACTIVE") | .id][0] // empty' \
      <<<"$list")"
    [[ -z "$id" ]] ||
      asc profiles download --id "$id" --output "$WORK/profiles/$name.mobileprovision" >/dev/null || true
    check_profile "$name" "$WORK/profiles/$name.mobileprovision"
  done
}

# Apple closes a version for new builds once it is approved.
check_version_open() {
  local platform="$1" state
  if ! state="$(asc versions list --app "$APP_ID" --version "$VERSION" --platform "$platform" --output json |
    jq -r '.data[0].attributes.appVersionState // "not created yet"')"; then
    missing_for_upload "state of $platform $VERSION in App Store Connect"
    return
  fi
  case "$state" in
    READY_FOR_DISTRIBUTION | PENDING_DEVELOPER_RELEASE | PENDING_APPLE_RELEASE | \
      PROCESSING_FOR_DISTRIBUTION | REPLACED_WITH_NEW_VERSION)
      missing_for_upload "a new version in version.properties: $platform $VERSION is already $state"
      ;;
    *) ok "$platform $VERSION is open for builds ($state)" ;;
  esac
}

check_notary_profile() {
  if xcrun notarytool history --keychain-profile "$NOTARY_PROFILE" >/dev/null 2>&1; then
    ok "notarytool keychain profile: $NOTARY_PROFILE"
  else
    missing_for_upload "notarytool keychain profile. Run once in a terminal, it asks for an app-specific password: xcrun notarytool store-credentials $NOTARY_PROFILE --apple-id <your Apple ID> --team-id $TEAM_ID"
  fi
}

# One number above every recent build of both platforms, so the packages of a release share it.
# The second query also counts uploads of this version that Apple has not listed as builds yet.
find_build_number() {
  local latest next
  latest="$(asc builds list --app "$APP_ID" --limit 50 --output json 2>/dev/null |
    jq -er '[.data[].attributes.version | tonumber] | max')" || return 1
  next="$(asc builds next-build-number --app "$APP_ID" --version "$VERSION" --output json |
    jq -er '.nextBuildNumber')" || return 1
  BUILD_NUMBER=$((latest + 1 > next ? latest + 1 : next))
}

preflight() {
  step "Preflight for:$TARGETS"
  check_xcode
  check_tools asc jq git
  IDENTITIES="$(security find-identity -v)"

  if selected ios; then
    check_tools xcodegen
    check_identity "iPhone Distribution: $SIGNER"
    check_identity "Apple Development: "
    check_file iosApp/GoogleService-Info-dev.plist
    if cmp -s iosApp/GoogleService-Info.plist config/dummy-google-service.plist; then
      missing "iosApp/GoogleService-Info.plist is the dummy file"
    else
      check_file iosApp/GoogleService-Info.plist
    fi
    check_keys iosApp/Assets/Config.xcconfig \
      DROPBOX_URL_SCHEME DROPBOX_API_KEY GID_CLIENT_ID GID_REVERSED_CLIENT_ID REVENUECAT_API_KEY
    check_ios_profiles
    check_version_open IOS
  fi

  if selected macos-dmg || selected macos-testflight; then
    command -v atc >/dev/null || printf '  warn     atc is not installed: Gradle runs directly\n'
    check_file "$RESOURCES/credentials.json"
    check_keys "$PROPS" sentry_dns dropbox_key tdeck_salt tdeck_app_id
  fi
  if selected macos-testflight; then
    check_identity "3rd Party Mac Developer Application: $SIGNER"
    check_identity "3rd Party Mac Developer Installer: $SIGNER"
    check_profile embedded.provisionprofile desktopApp/embedded.provisionprofile
    check_profile runtime.provisionprofile desktopApp/runtime.provisionprofile
    check_version_open MAC_OS
  fi
  if selected macos-dmg; then
    check_identity "Developer ID Application: $SIGNER"
    check_notary_profile
  fi

  if [[ -z "$(git status --porcelain --untracked-files=no)" ]]; then
    ok "no modified tracked file"
  else
    missing_for_upload "a clean checkout: tracked files are modified"
  fi
  if [[ -n "$BUILD_NUMBER" ]] || find_build_number; then
    ok "version $VERSION, build $BUILD_NUMBER, commit $(git rev-parse --short HEAD)"
  else
    missing "the next build number from App Store Connect (or pass --build-number)"
  fi
}

preflight
if [[ "$MISSING" -gt 0 ]]; then
  printf '\nPreflight failed: %s missing.\n' "$MISSING"
  exit 1
fi
if [[ "$MODE" == "preflight" ]]; then
  printf '\nPreflight passed.\n'
  exit 0
fi

# --- Build and verify --------------------------------------------------------------------------

# version.sh and the versioning plugin both compute the build number as GITHUB_RUN_NUMBER + 6000.
export GITHUB_RUN_NUMBER=$((BUILD_NUMBER - 6000))
OUT="$PWD/build/release-apple/$VERSION-$BUILD_NUMBER"
mkdir -p "$OUT"
DMG="$OUT/FeedFlow-$VERSION.dmg"
PKG="$OUT/FeedFlow-$VERSION.pkg"
IPA="$OUT/FeedFlow.ipa"
ARCHIVE="$OUT/FeedFlow.xcarchive"
DERIVED_DATA="$PWD/build/release-apple/DerivedData"
UPLOAD_SYMBOLS="$DERIVED_DATA/SourcePackages/checkouts/firebase-ios-sdk/Crashlytics/upload-symbols"

run_logged() {
  local log="$1"
  shift
  printf '  log      %s\n' "$log"
  "$@" >"$log" 2>&1 || {
    grep -E 'error:|FAILED' "$log" | head -20 >&2 || true
    fail "$1 failed, see $log"
  }
}

gradle() {
  local task="$1" property="${2:-}"
  if command -v atc >/dev/null; then
    atc exec gradle tasks "$task" --brief ${property:+--property "$property"} --wait 3600
  else
    ./gradlew --quiet --console=plain "$task" ${property:+"-P$property"}
  fi
}

# build_desktop <task> <package built by the task> <copy in OUT> [gradle property]
build_desktop() {
  rm -f "$2" "$3"
  use_release_props
  gradle "$1" "${4:-}"
  restore_props
  # ATC exits 0 when it refuses a request.
  [[ -f "$2" ]] || fail "$1 did not produce $2"
  cp "$2" "$3"
}

check_app_version() {
  local plist="$1" version build
  version="$(plutil -extract CFBundleShortVersionString raw -o - "$plist")"
  build="$(plutil -extract CFBundleVersion raw -o - "$plist")"
  [[ "$version" == "$VERSION" && "$build" == "$BUILD_NUMBER" ]] ||
    fail "$plist is $version ($build), expected $VERSION ($BUILD_NUMBER)"
  ok "$(basename "$(dirname "${plist/\/Contents/}")") is $version ($build)"
}

check_signature() {
  local bundle="$1" authority="$2" details
  codesign --verify --deep --strict "$bundle"
  details="$(codesign -dvv "$bundle" 2>&1)"
  grep -qxF "Authority=$authority: $SIGNER" <<<"$details" || fail "$bundle is not signed by $authority"
  ok "$(basename "$bundle") is signed by $authority"
}

is_debuggable() {
  local entitlements
  entitlements="$(codesign -d --entitlements - --xml "$1" 2>/dev/null)" || true
  grep -Eq 'get-task-allow</key>[[:space:]]*<true/>' <<<"$entitlements"
}

# What Apple's notary service requires of every binary. syspolicy_check is no help here: it rejects
# any app that is not notarized yet.
check_notarization_requirements() {
  local app="$1" file details gatekeeper count=0
  while IFS= read -r -d '' file; do
    [[ "$(file -b "$file")" == *Mach-O* ]] || continue
    details="$(codesign -dvv "$file" 2>&1)" || fail "$file is not signed"
    [[ "$details" == *"Authority=Developer ID Application: $SIGNER"* ]] ||
      fail "$file is not signed by Developer ID Application"
    [[ "$details" =~ flags=[^$'\n']*runtime ]] || fail "$file has no hardened runtime"
    [[ "$details" == *"Timestamp="* ]] || fail "$file has no secure timestamp"
    ! is_debuggable "$file" || fail "$file is signed for development (get-task-allow)"
    count=$((count + 1))
  done < <(find "$app" -type f -print0)
  gatekeeper="$(spctl -a -vv "$app" 2>&1)" || true
  [[ "$gatekeeper" == *"Developer ID"* ]] || fail "Gatekeeper: $gatekeeper"
  ok "$count binaries meet the notarization requirements ($(sed -n 's/^source=//p' <<<"$gatekeeper"))"
}

verify_dmg() {
  local app="$MOUNT/FeedFlow.app"
  mkdir "$MOUNT"
  hdiutil attach "$DMG" -nobrowse -readonly -quiet -mountpoint "$MOUNT"
  check_app_version "$app/Contents/Info.plist"
  check_signature "$app" "Developer ID Application"
  check_notarization_requirements "$app"
  hdiutil detach "$MOUNT" -quiet
  rmdir "$MOUNT"
}

# jpackage signs with the Developer ID installer certificate when the keychain has both; CI has only
# the App Store one. productbuild has access to that key here; productsign would open a prompt.
sign_pkg_for_app_store() {
  rm -f "$PKG"
  pkgutil --expand-full "$WORK/jpackage.pkg" "$WORK/jpackage"
  productbuild --component "$WORK/jpackage/$BUNDLE_ID.pkg/Payload/FeedFlow.app" /Applications \
    --product desktopApp/build/compose/pkg-resources/product-def.plist \
    --sign "3rd Party Mac Developer Installer: $SIGNER" "$PKG" >/dev/null
}

verify_pkg() {
  local signature app="$WORK/pkg/$BUNDLE_ID.pkg/Payload/FeedFlow.app"
  signature="$(pkgutil --check-signature "$PKG")" || fail "the signature of $PKG is not valid"
  grep -qF "3rd Party Mac Developer Installer: $SIGNER" <<<"$signature" ||
    fail "$PKG is not signed by 3rd Party Mac Developer Installer"
  ok "$(basename "$PKG") is signed by 3rd Party Mac Developer Installer"
  pkgutil --expand-full "$PKG" "$WORK/pkg"
  grep -q 'min="12.0"' "$WORK/pkg/Distribution" || fail "the minimum macOS of $PKG is not 12.0"
  check_app_version "$app/Contents/Info.plist"
  check_signature "$app" "3rd Party Mac Developer Application"
}

build_ios() {
  local name uuid dist_uuid="" widget_uuid="" share_uuid=""
  for name in $IOS_PROFILES; do
    asc profiles local install --path "$WORK/profiles/$name.mobileprovision" --force >/dev/null
    decode_profile "$WORK/profiles/$name.mobileprovision"
    uuid="$(plutil -extract UUID raw -o - "$WORK/profile.plist")"
    case "$name" in
      "$DIST_PROFILE") dist_uuid="$uuid" ;;
      "$WIDGET_DIST_PROFILE") widget_uuid="$uuid" ;;
      "$SHARE_DIST_PROFILE") share_uuid="$uuid" ;;
    esac
  done

  iosApp/.scripts/generate-project.sh

  # Direct xcodebuild: ATC's archive operation takes no archive path, iOS destination or settings.
  # The dSYMs go to Crashlytics in the upload step, not while archiving.
  rm -rf "$ARCHIVE" "$IPA"
  run_logged "$OUT/ios-archive.log" xcodebuild \
    -project iosApp/FeedFlow.xcodeproj -scheme FeedFlow -configuration Release \
    -sdk iphoneos -destination "generic/platform=iOS" \
    -derivedDataPath "$DERIVED_DATA" -archivePath "$ARCHIVE" \
    DEVELOPMENT_TEAM="$TEAM_ID" CODE_SIGN_STYLE=Manual FEEDFLOW_SKIP_SYMBOL_UPLOAD=YES archive

  cat >"$WORK/ExportOptions.plist" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>destination</key><string>export</string>
  <key>method</key><string>app-store-connect</string>
  <key>signingStyle</key><string>manual</string>
  <key>signingCertificate</key><string>iPhone Distribution: $SIGNER</string>
  <key>stripSwiftSymbols</key><true/>
  <key>teamID</key><string>$TEAM_ID</string>
  <key>uploadSymbols</key><true/>
  <key>manageAppVersionAndBuildNumber</key><false/>
  <key>provisioningProfiles</key>
  <dict>
    <key>$BUNDLE_ID</key><string>$dist_uuid</string>
    <key>$BUNDLE_ID.Widget</key><string>$widget_uuid</string>
    <key>$BUNDLE_ID.ShareExtension</key><string>$share_uuid</string>
  </dict>
</dict>
</plist>
PLIST
  # Without the network: when Xcode is signed in to an Apple account, an App Store export reserves
  # the build number in App Store Connect, even if it only writes a file.
  run_logged "$OUT/ios-export.log" sandbox-exec -p '(version 1)(allow default)(deny network*)' \
    xcodebuild -exportArchive \
    -exportOptionsPlist "$WORK/ExportOptions.plist" -archivePath "$ARCHIVE" -exportPath "$WORK/export"
  mv "$WORK/export/FeedFlow.ipa" "$IPA"
  [[ -x "$UPLOAD_SYMBOLS" && -d "$ARCHIVE/dSYMs/FeedFlow.app.dSYM" ]] ||
    fail "no dSYMs in $ARCHIVE, or no Crashlytics upload tool in $DERIVED_DATA"
}

verify_ipa() {
  local app="$WORK/ipa/Payload/FeedFlow.app" bundle
  unzip -q "$IPA" -d "$WORK/ipa"
  for bundle in "$app" "$app/PlugIns/WidgetExtension.appex" "$app/PlugIns/ShareExtension.appex"; do
    check_app_version "$bundle/Info.plist"
    check_signature "$bundle" "iPhone Distribution"
    ! is_debuggable "$bundle" || fail "$bundle is signed for development (get-task-allow)"
  done
}

if selected ios; then
  step "Archive and export iOS"
  build_ios
  verify_ipa
fi

if selected macos-dmg; then
  step "Build the DMG"
  build_desktop :desktopApp:packageReleaseDmg \
    "desktopApp/build/release/main-release/dmg/FeedFlow-$VERSION.dmg" "$DMG"
  verify_dmg
fi

if selected macos-testflight; then
  step "Build the App Store pkg"
  build_desktop :desktopApp:packageReleasePkg \
    "desktopApp/build/release/main-release/pkg/FeedFlow-$VERSION.pkg" "$WORK/jpackage.pkg" macOsAppStoreRelease=true
  sign_pkg_for_app_store
  verify_pkg
fi

# --- Upload ------------------------------------------------------------------------------------

if [[ "$MODE" == "dry-run" ]]; then
  step "Dry run finished: nothing was uploaded"
  printf 'Packages: %s\nReal run: .scripts/release-apple.sh --upload%s\n' "$OUT" "$TARGETS"
  exit 0
fi

# TestFlight comes last: a build number cannot be uploaded twice, so nothing after it should fail.
if selected macos-dmg; then
  step "Notarize the DMG"
  xcrun notarytool submit "$DMG" --keychain-profile "$NOTARY_PROFILE" --wait
  xcrun stapler staple "$DMG"
  xcrun stapler validate "$DMG"
fi

if selected ios; then
  step "Upload the dSYMs to Crashlytics"
  find "$ARCHIVE/dSYMs" -name '*.dSYM' -print0 |
    xargs -0 -n 1 "$UPLOAD_SYMBOLS" -gsp iosApp/GoogleService-Info.plist -p ios
  step "Upload the ipa to App Store Connect"
  asc builds upload --app "$APP_ID" --ipa "$IPA"
fi

if selected macos-testflight; then
  step "Upload the pkg to App Store Connect"
  asc builds upload --app "$APP_ID" --pkg "$PKG" --version "$VERSION" --build-number "$BUILD_NUMBER"
fi

step "Release $VERSION ($BUILD_NUMBER) finished"
printf 'Packages: %s\n' "$OUT"
