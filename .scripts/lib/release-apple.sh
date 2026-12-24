# Shared by release-ios.sh and release-macos.sh, which source it. Works on macOS's bash 3.2.
# shellcheck shell=bash
# shellcheck disable=SC2034 # the scripts use these

APP_ID="6447210518"
BUNDLE_ID="com.prof18.feedflow"
TEAM_ID="Q7CUB3RNAK"

fail() {
  printf 'error: %s\n' "$1" >&2
  exit "${2:-1}"
}

step() {
  printf '\n[%s] %s\n' "$(date '+%H:%M:%S')" "$1"
}

# parse_args <targets the script accepts> <argument>...
# Sets MODE, BUILD_NUMBER and TARGETS, which defaults to every target.
parse_args() {
  local accepted="$1"
  shift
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
      -h | --help) usage; exit 0 ;;
      *)
        [[ -n "$1" && " $accepted " == *" $1 "* ]] || { usage >&2; fail "unknown argument: $1" 2; }
        TARGETS="$TARGETS $1"
        ;;
    esac
    shift
  done
  TARGETS="${TARGETS:-${accepted:+ $accepted}}"
}

version_part() {
  sed -n "s/^$1=//p" version.properties
}
VERSION="$(version_part MAJOR).$(version_part MINOR).$(version_part PATCH)"
WORK="$(mktemp -d)"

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

# One number above every recent build of both platforms, whichever script runs.
# The second query also counts uploads of this version that Apple has not listed as builds yet.
find_build_number() {
  local latest next
  latest="$(asc builds list --app "$APP_ID" --limit 50 --output json 2>/dev/null |
    jq -er '[.data[].attributes.version | tonumber] | max')" || return 1
  next="$(asc builds next-build-number --app "$APP_ID" --version "$VERSION" --output json |
    jq -er '.nextBuildNumber')" || return 1
  BUILD_NUMBER=$((latest + 1 > next ? latest + 1 : next))
}

begin_preflight() {
  step "Preflight for: $1"
  check_xcode
  check_tools asc jq git
  IDENTITIES="$(security find-identity -v)"
  # The name in the certificates, as in "Developer ID Application: <name> (<team>)".
  SIGNER="$(sed -n "/($TEAM_ID)\"/{s/^[^\"]*\"[^:]*: \(.* ($TEAM_ID)\)\".*/\1/p;q;}" <<<"$IDENTITIES")"
  SIGNER="${SIGNER:-($TEAM_ID)}"
}

# Exits unless the run goes on to build.
end_preflight() {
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

  if [[ "$MISSING" -gt 0 ]]; then
    printf '\nPreflight failed: %s missing.\n' "$MISSING"
    exit 1
  fi
  if [[ "$MODE" == "preflight" ]]; then
    printf '\nPreflight passed.\n'
    exit 0
  fi

  # version.sh and the versioning plugin both compute the build number as GITHUB_RUN_NUMBER + 6000.
  export GITHUB_RUN_NUMBER=$((BUILD_NUMBER - 6000))
  OUT="$PWD/build/release-apple/$VERSION-$BUILD_NUMBER"
  mkdir -p "$OUT"
}

# --- Verify ------------------------------------------------------------------------------------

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

# Every upload comes after this call.
stop_if_dry_run() {
  [[ "$MODE" == "dry-run" ]] || return 0
  step "Dry run finished: nothing was uploaded"
  printf 'Packages: %s\nReal run: .scripts/%s --upload%s\n' "$OUT" "$(basename "$0")" "$TARGETS"
  exit 0
}
