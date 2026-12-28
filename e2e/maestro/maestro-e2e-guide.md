# Maestro E2E Guide

This guide explains how to write and run FeedFlow Maestro tests. Use it together with:

- `e2e/maestro/maestro-e2e-tests.md`
- `e2e/maestro/maestro-e2e-tests.html`

## Structure

```text
e2e/
  maestro/
    android/smoke/
    android/regression/
    ios/smoke/
    ios/regression/
    shared/
  fixtures/
    articles/
    opml/
    csv/
  scripts/
    run-android.sh
    run-android-smoke.sh
    run-ios.sh
    run-ios-smoke.sh
```

Use platform-specific flow files when the setup or UI differs between Android and iOS. Shared flows are fine only for commands that are identical on both platforms.

Android REG-179 requires the native `android_share_feed.py` bridge in
`e2e/scripts/run-android.sh`: Maestro seeds the local fixture, ADB sends the real
text-share intent, then Maestro chooses FeedFlow in the system resolver and checks
the result and automatic return. The helper splits at the checked-in
`NATIVE_ACTION_SEND` comment and retains all assertions. Do not run its YAML
directly: Maestro does not provide an arbitrary ACTION_SEND command. Use an English
private device with no default text-share target; the parent runner pins the device
and restores development subscriptions even after failure.

## App IDs

- Android debug app: `com.prof18.feedflow.debug`
- iOS debug app: `com.prof18.feedflow.dev`

Every mobile flow must declare the correct `appId`:

```yaml
appId: com.prof18.feedflow.debug
---
- launchApp
```

## Seed Profiles

Tests should start from a deterministic seed state instead of depending on live feeds or previous app state.

Supported profiles:

- `empty`
- `content-rich`
- `card-layout`
- `big-image-layout`
- `grid-layout`
- `compact-list`
- `reader-mode`
- `external-browser`
- `read-behavior`
- `oldest-first`
- `swipe-actions`
- `swipe-left-only`
- `swipe-disabled`
- `notifications`
- `android-widget`
- `sync-linked-mock`
- `sync-upload-required`
- `large-content`
- `pagination-scroll-read`
- `reorder-drag`
- `feed-content`
- `rtl-content`
- `audio-episode`

`audio-episode` adds an audio episode and a plain control article above the existing content-rich items.
Both open from stored feed content. Feed source and unread indicators are hidden so the flow exercises
the independent audio badge. REG-173 uses the seed's inert enclosure URL; REG-174 and REG-176 use the
local WAV URL supplied by `e2e/scripts/run-audio-playback.sh`. REG-176 generates speech from the
seeded article and uses the podcast player to check visible duration, pause/seek/speed, source switching,
position retention, background/foreground return, and close behavior.

The focused playback runner starts `e2e/scripts/serve-audio-fixture.py` on an ephemeral port and
passes the URL to Maestro as `AUDIO_URL`. The local server supports HTTP byte ranges for native
players. On Android, the runner targets the first device from `adb devices` and maps its localhost
to the host server with `adb reverse`. iOS Simulator reaches the server at `127.0.0.1`. Runner logs
remain under `.tmp/audio-playback/` for diagnostics.

`e2e/scripts/run-audio-playback.sh android 175-now-playing-navigation` (or `ios`) runs
the focused compact-player navigation flow with the same local fixture and development-feed restoration.
Use `e2e/scripts/run-audio-playback.sh android 176-reader-speech-playback` or the corresponding `ios`
command for speech playback coverage. Android uses the first connected device by default; set
`ANDROID_SERIAL=<device-serial>` to target a specific connected device.

Seed deep links:

```text
feedflow://e2e/reset
feedflow://e2e/seed?profile=content-rich
feedflow://e2e/reset-and-seed?profile=content-rich
feedflow://e2e/reset-and-seed?profile=sync-linked-mock&account=fresh_rss
```

`sync-linked-mock` and `sync-upload-required` can select a seeded account with `account=fresh_rss`, `miniflux`, `bazqux`, `feedbin`, `dropbox`, or `icloud`.

`content-rich` also accepts `verification=pending` on `reset-and-seed` (Android and iOS, debug builds
only). The fixture points two seeded feeds at the reserved `https://feed-verification.invalid` website and
records them as waiting for website verification. The app then shows one foreground explanation for both;
Cancel hides it until the app restarts.
The feed source list offers **Verify website** for those feeds, which opens the same explanation and then
the verification browser. The fixture does not seed a clearance cookie or complete a live challenge.
REG-182 uses it.

The stable completion marker is:

- visible text: `E2E seed complete`
- accessibility id: `e2e_seed_complete`

On iOS, tap the completion marker after asserting it when testing bottom controls. This dismisses
the debug-only status banner so it cannot intercept playback-indicator taps.

## Seeding In Flows

Android uses a debug-only seed activity. After seeding, tap `e2e_open_app` to return to the real app.

```yaml
appId: com.prof18.feedflow.debug
---
- launchApp
- openLink: feedflow://e2e/reset-and-seed?profile=content-rich
- assertVisible: "E2E seed complete"
- tapOn:
    id: e2e_open_app
```

The Android `android-widget` profile also exposes `e2e_open_widget_settings`, which opens the widget configuration screen with test widget ID 1. REG-177 uses this entry point to exercise settings and the preview without requiring a launcher host; the seed resets that per-widget configuration before each run. It does not validate the home-screen widget refresh action.

REG-177 defaults to an English UI. For a localized device, pass `-e WIDGET_HEADER_TITLE="<localized Show header title label>"` to Maestro.

iOS handles the seed link inside the app. The simulator may show a system confirmation dialog for custom schemes, so keep the `Open` tap optional.

```yaml
appId: com.prof18.feedflow.dev
---
- launchApp
- openLink: feedflow://e2e/reset-and-seed?profile=content-rich
- tapOn:
    text: "^Open$"
    optional: true
- assertVisible:
    id: e2e_seed_complete
```

## Fixture Files

Import/export flows use deterministic files under `e2e/fixtures/`.

- Android fixtures are pushed to `/sdcard/Download/` by `e2e/scripts/push-android-fixtures.sh`. Android 15's Downloads provider can show an unindexed nested folder as empty after `adb push`; the Downloads root exposes the raw fixture files. The import flows choose the Downloads navigation root (`^Downloads?$`: Android 13 labels it "Download"), search the exact filename and select its document row.
- iOS fixtures are copied into the app Documents directory and the simulator Files provider by `e2e/scripts/push-ios-fixtures.sh`.
- The OPML fixture is named `feedflow-valid-opml-smoke.xml` so Android DocumentsUI exposes it through the Documents filter, but its contents are OPML.
- iOS Files may focus a grid item on the first tap; SM-011 deliberately double taps fixture thumbnails.

The wrapper scripts push fixtures after installing the app and before running Maestro flows.

Run Android SM-007 through `e2e/scripts/run-android.sh` (or its smoke wrapper). The runner uses `android_reader_tooltip.py` to preserve the flow's setup, tooltip visibility, five-second disappearance wait and complete reader-action tail. A native hierarchy must confirm the seeded app-owned reader and one app-owned, enabled, clickable, long-clickable browser button with valid bounds. If Android CLI also captures that button, its geometry must agree; duplicate nodes, conflicting bounds or an explicit disabled state fail the check. If the CLI snapshot omits the button, the helper uses the validated native bounds. It holds an SDK touch through the original presence assertion and releases it in guaranteed cleanup before running the original tail. This avoids Maestro 2.7.0's post-gesture hierarchy reads missing the transient tooltip and the original percentage point missing the button on some displays. Driver connections are released between Android CLI/native/Maestro inspection. No production tooltip duration or device accessibility setting changes.

Set `ANDROID_SERIAL` to select a private compatible device when several are connected. The runner binds installation, fixtures, assertions and development-feed restoration to that device; a failed restore makes the run fail. Results and split JUnit reports remain under `.tmp/android-e2e.*/reader-tooltip/`. Directly running the original YAML retains its stationary gesture and can still fail; use the runner for this coverage. The helper requires `--parent-restores` because its caller must arrange restoration even after failure. A tooltip assertion or touch-release failure never passes or skips into the reader tail.

The reader image-viewer journeys (REG-111 on both platforms, Android REG-166) tap the seeded `reader-mode` article's lead image by its alt text, `E2E reader image`. The reader's own hero image is decorative (`alt=""`) and invisible to Maestro, so a screen point was the only way to reach it and it drifted whenever the title or byline changed height. The image loads from the network; the flows wait for it before tapping.

Android search (REG-171) dismisses the keyboard with `hideKeyboard`, never `pressKey: Enter`. Maestro types through injected key events, which Gboard buffers as a composing word; a hardware Enter makes Gboard commit that word through its physical-keyboard correction ("Reader" became "Header" or "Readery") instead of reaching the field's Done action. Typing on the on-screen keyboard does not go through that path.

## Writing A New Flow

1. Pick the smallest seed profile that covers the scenario.
2. Put the flow under the right platform and suite folder, for example `e2e/maestro/android/smoke/003-library-filters.yaml`.
3. Start with `launchApp`, then reset and seed through the E2E deep link.
4. Tap by accessibility id whenever the element has one. Never replace an existing `id:` selector with `text:`, which is flakier and breaks when copy changes.
5. Use visible text for seeded article/feed assertions only when the text is intentionally stable.
6. Use regex text assertions for seeded titles that include real headline details, for example:

```yaml
- assertVisible:
    text: "E2E Newest Unread Article.*"
```

7. Keep each flow focused on one behavior. Do not make one long flow cover unrelated settings, reading, search, and import behavior.
8. Avoid live network dependencies, OAuth, real provider auth, and OS-owned state in smoke and regression tests.

On Android, Compose popups (`DropdownMenu`, dialogs) own their semantics tree, so the
`testTagsAsResourceId` flag set on the activity content does not reach them and their test tags stay
invisible to Maestro. Apply `Modifier.exposeTestTagsAsResourceIds()` to the popup content before
targeting its children by id, as `CompactSettingDropdownRow` does for its options.

## Common Commands

Tap:

```yaml
- tapOn:
    id: settings_button
```

Assert visible:

```yaml
- assertVisible:
    id: e2e_seed_complete
```

Assert not visible:

```yaml
- assertNotVisible: "E2E Hidden Feed Article"
```

Wait for content:

```yaml
- extendedWaitUntil:
    visible:
      text: "E2E Reader Mode Success Article.*"
    timeout: 5000
```

Scroll to content:

```yaml
- scrollUntilVisible:
    element:
      text: "E2E Pinned Feed Article.*"
    direction: DOWN
    timeout: 10000
```

Go back:

```yaml
- back
```

Use `back` only in Android flows. Prefer explicit visible navigation controls on iOS.

## Running Tests

Preconditions:

- Maestro is installed and available as `maestro`.
- For Android runs other than `apksim maestro`, a device or emulator is running. Default local target: `Resizable_Experimental`.
- For iOS, the `iPhone 18 Pro` simulator is booted and `iosApp/FeedFlow.xcodeproj` exists.

Run the full local automated wrappers before a release. These build, install, push fixtures, and run `smoke` followed by `regression`:

```bash
e2e/scripts/run-android.sh
e2e/scripts/run-ios.sh
```

The Android runner defaults to Google Play. To build and install the F-Droid
debug variant on a selected private device, use
`E2E_ANDROID_FLAVOR=fdroid ANDROID_SERIAL=<serial> e2e/scripts/run-android.sh`.
Only `googlePlay` and `fdroid` are accepted; an invalid flavor fails before
device discovery or installation. Both debug variants share the same app ID, so
run them sequentially on a compatible test device. `E2E_ANDROID_SUITES=smoke`
selects the existing smoke subset for either flavor. Restoration remains bound
to the selected device.

The canonical Android inventory defines 80 logical journeys. F-Droid selects
four capability-specific alternatives under `android/fdroid/regression` for
REG-118, REG-132, REG-133 and REG-147. Its existing flavor excludes Dropbox,
Google Drive and crash reporting. The alternatives check provider/reporting
absence, connected server-account states, absence of cloud-backup actions for
server/local accounts, and the same empty-library destinations. All other journeys, including the reader and share
helpers, use the canonical files. Google Play retains every original cloud
assertion; alternate files are replacements in the existing sequence, never
extra flows or skips.

Run the fast smoke subset while iterating:

```bash
e2e/scripts/run-android-smoke.sh
e2e/scripts/run-ios-smoke.sh
```

The smoke-only wrappers build, install, and run the current smoke flows sequentially:

- Android: `e2e/maestro/android/smoke`
- iOS: `e2e/maestro/ios/smoke`

While developing, run one Android flow on apksim, without a device (see "Maestro E2E tests" in the root `AGENTS.md` for the flows that need one):

```bash
source ~/.local/share/apksim-maestro/bin/activate
apksim maestro androidApp/build/outputs/apk/googlePlay/debug/androidApp-googlePlay-debug.apk e2e/maestro/android/smoke/002-seeded-timeline-loads.yaml
```

Run one Android flow on a device, against an already installed build:

```bash
maestro --platform android test e2e/maestro/android/smoke/002-seeded-timeline-loads.yaml
```

Run one iOS flow against an already installed build:

```bash
SIMULATOR_UDID=$(xcrun simctl list devices booted | awk -F '[()]' '/iPhone 18 Pro \(/ {print $2; exit}')
maestro --platform ios --device "$SIMULATOR_UDID" test e2e/maestro/ios/smoke/002-seeded-timeline-loads.yaml
```

Pin the platform when both Android and iOS devices are running. Otherwise Maestro may choose the wrong target.

## Debugging Failures

Maestro writes failure artifacts under:

```text
~/.maestro/tests/<timestamp>/
```

Look for:

- `maestro.log`
- `commands-*.json`
- `screenshot-*.png`
- iOS `xctest_runner_*.log` files

Useful checks:

```bash
adb devices
xcrun simctl list devices booted
maestro --platform android test e2e/maestro/android/smoke/001-first-launch-empty.yaml
maestro --platform ios --device "$SIMULATOR_UDID" test e2e/maestro/ios/smoke/001-first-launch-empty.yaml
```

When iterating as an agent, use the Maestro MCP if available:

1. `list_devices`
2. `inspect_screen`
3. `run` with one inline flow or a specific flow file

Maestro Viewer is available locally at `http://127.0.0.1:10003/` when the MCP server is running.

## When To Run Maestro

Run the relevant Maestro flow when:

- adding or changing a user-visible feature that can be covered through existing app UI, debug seed deep links, fixtures, or test tooling without adding production-only code paths
- adding or changing an E2E flow
- changing debug seed setup
- changing navigation or visible UI covered by existing flows
- changing a seeded profile used by flows

Run both wrapper scripts before handing off changes that affect shared E2E setup, app launch, seeded content, or cross-platform UI behavior.

Update `e2e/maestro/maestro-e2e-tests.md` whenever you add, remove, or significantly reshape a flow. If a feature cannot be covered by Maestro without production-only code changes or unstable OS/provider dependencies, record the reason in the Known Limitations section. If the physical flow inventory changes, update `e2e/maestro/maestro-e2e-tests.html` as well.

For non-E2E code changes, keep following the normal project gates in `AGENTS.md`.
