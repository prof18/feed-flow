#!/usr/bin/env bash
# Builds, signs and verifies the macOS releases on this Mac, like macos-release.yml and
# macos-testflight-release.yml. See "Local Apple release" in docs/DISTRIBUTION.md.
set -euo pipefail

usage() {
  cat <<'USAGE'
Usage: .scripts/release-macos.sh [--preflight | --upload] [--build-number N] [dmg] [testflight]

Without a target it does both.

  (no mode)         Dry run: build, sign and verify. Uploads nothing.
  --preflight       Only check the prerequisites of a real release and list what is missing.
  --upload          Build and verify every target, then notarize the DMG with Apple and upload the
                    pkg to TestFlight.
  --build-number N  Use N instead of the next free build number in App Store Connect.
USAGE
}

cd "$(dirname "${BASH_SOURCE[0]}")/.."
# shellcheck source=.scripts/lib/release-apple.sh
source .scripts/lib/release-apple.sh

NOTARY_PROFILE="feedflow-notary"
RESOURCES="desktopApp/src/jvmMain/resources"
PROPS="$RESOURCES/props.properties"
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

parse_args "dmg testflight" "$@"

selected() {
  [[ " $TARGETS " == *" $1 "* ]]
}

# --- Preflight ---------------------------------------------------------------------------------

check_notary_profile() {
  if xcrun notarytool history --keychain-profile "$NOTARY_PROFILE" >/dev/null 2>&1; then
    ok "notarytool keychain profile: $NOTARY_PROFILE"
  else
    missing_for_upload "notarytool keychain profile. Run once in a terminal, it asks for an app-specific password: xcrun notarytool store-credentials $NOTARY_PROFILE --apple-id <your Apple ID> --team-id $TEAM_ID"
  fi
}

begin_preflight "macOS$TARGETS"
command -v atc >/dev/null || printf '  warn     atc is not installed: Gradle runs directly\n'
check_file "$RESOURCES/credentials.json"
check_keys "$PROPS" sentry_dns dropbox_key tdeck_salt tdeck_app_id
if selected testflight; then
  check_identity "3rd Party Mac Developer Application: $SIGNER"
  check_identity "3rd Party Mac Developer Installer: $SIGNER"
  check_profile embedded.provisionprofile desktopApp/embedded.provisionprofile
  check_profile runtime.provisionprofile desktopApp/runtime.provisionprofile
  check_version_open MAC_OS
fi
if selected dmg; then
  check_identity "Developer ID Application: $SIGNER"
  check_notary_profile
fi
end_preflight

# --- Build and verify --------------------------------------------------------------------------

DMG="$OUT/FeedFlow-$VERSION.dmg"
PKG="$OUT/FeedFlow-$VERSION.pkg"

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

# App Store Connect rejects the pkg after the upload when one binary has another certificate (ITMS-90284).
check_app_store_signatures() {
  local app="$1" file details count=0
  while IFS= read -r -d '' file; do
    [[ "$(file -b "$file")" == *Mach-O* ]] || continue
    details="$(codesign -dvv "$file" 2>&1)" || fail "$file is not signed"
    [[ "$details" == *"Authority=3rd Party Mac Developer Application: $SIGNER"* ]] ||
      fail "$file is not signed by 3rd Party Mac Developer Application"
    count=$((count + 1))
  done < <(find "$app" -type f -print0)
  ok "$count binaries are signed by 3rd Party Mac Developer Application"
}

# A provisioning profile downloaded with a browser brings this attribute along (ITMS-91109).
check_no_quarantine() {
  local files
  files="$(find "$1" -xattrname com.apple.quarantine -print)"
  [[ -z "$files" ]] || fail "files with the com.apple.quarantine attribute: $files"
  ok "no file has the com.apple.quarantine attribute"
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
  check_app_store_signatures "$app"
  check_no_quarantine "$app"
}

if selected dmg; then
  step "Build the DMG"
  build_desktop :desktopApp:packageReleaseDmg \
    "desktopApp/build/release/main-release/dmg/FeedFlow-$VERSION.dmg" "$DMG"
  verify_dmg
fi

if selected testflight; then
  step "Build the App Store pkg"
  build_desktop :desktopApp:packageReleasePkg \
    "desktopApp/build/release/main-release/pkg/FeedFlow-$VERSION.pkg" "$WORK/jpackage.pkg" macOsAppStoreRelease=true
  sign_pkg_for_app_store
  verify_pkg
fi

# --- Upload ------------------------------------------------------------------------------------

stop_if_dry_run

# TestFlight comes last: a build number cannot be uploaded twice, so nothing after it should fail.
if selected dmg; then
  step "Notarize the DMG"
  xcrun notarytool submit "$DMG" --keychain-profile "$NOTARY_PROFILE" --wait
  xcrun stapler staple "$DMG"
  xcrun stapler validate "$DMG"
fi

if selected testflight; then
  step "Upload the pkg to App Store Connect"
  asc builds upload --app "$APP_ID" --pkg "$PKG" --version "$VERSION" --build-number "$BUILD_NUMBER"
fi

step "macOS $VERSION ($BUILD_NUMBER) finished"
printf 'Packages: %s\n' "$OUT"
