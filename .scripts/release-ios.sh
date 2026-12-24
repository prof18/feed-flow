#!/usr/bin/env bash
# Builds, signs and verifies the iOS release on this Mac, like ios-release.yml.
# See "Local Apple release" in docs/DISTRIBUTION.md.
set -euo pipefail

usage() {
  cat <<'USAGE'
Usage: .scripts/release-ios.sh [--preflight | --upload] [--build-number N]

  (no mode)         Dry run: build, sign and verify the ipa. Uploads nothing.
  --preflight       Only check the prerequisites of a real release and list what is missing.
  --upload          Build and verify, then upload the dSYMs to Crashlytics and the ipa to TestFlight.
  --build-number N  Use N instead of the next free build number in App Store Connect.
USAGE
}

cd "$(dirname "${BASH_SOURCE[0]}")/.."
# shellcheck source=.scripts/lib/release-apple.sh
source .scripts/lib/release-apple.sh
trap 'rm -rf "$WORK"' EXIT
trap 'exit 130' INT TERM
parse_args "" "$@"

DEV_PROFILES="FeedFlowGHActionDevProvisioning FeedFlowWidgetGHActionDevProvisioning FeedFlowShareExtensionGHActionDevProvisioning"
DIST_PROFILE="FeedFlowGHActionDistributionProvisioning"
WIDGET_DIST_PROFILE="FeedFlowWidgetGHActionDistributionProvisioning"
SHARE_DIST_PROFILE="FeedFlowShareExtGHActionDistributionProvisioning"
IOS_PROFILES="$DEV_PROFILES $DIST_PROFILE $WIDGET_DIST_PROFILE $SHARE_DIST_PROFILE"

# --- Preflight ---------------------------------------------------------------------------------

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

begin_preflight iOS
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
end_preflight

# --- Build and verify --------------------------------------------------------------------------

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

step "Archive and export iOS"
build_ios
verify_ipa

# --- Upload ------------------------------------------------------------------------------------

stop_if_dry_run

# The ipa comes last: a build number cannot be uploaded twice, so nothing after it should fail.
step "Upload the dSYMs to Crashlytics"
find "$ARCHIVE/dSYMs" -name '*.dSYM' -print0 |
  xargs -0 -n 1 "$UPLOAD_SYMBOLS" -gsp iosApp/GoogleService-Info.plist -p ios
step "Upload the ipa to App Store Connect"
asc builds upload --app "$APP_ID" --ipa "$IPA"

step "iOS $VERSION ($BUILD_NUMBER) finished"
printf 'Packages: %s\n' "$OUT"
