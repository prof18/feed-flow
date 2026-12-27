# Distribution

How release builds are signed and packaged, and how the stores are driven. The hard limits (what never to commit, what never to publish without being asked) are also in `AGENTS.md`.

## Local Android release build

CI signs releases from repository secrets. For a signed release on a local machine, run `tools/signing/build-release.sh [gradle task ...]` (default `:androidApp:bundleGooglePlayRelease`). It reads the signing values from the 1Password item named by `FEEDFLOW_SIGNING_ITEM`, writes a temporary `keystore.properties` for the build and restores the previous one afterwards.

If `FEEDFLOW_SIGNING_ITEM` is unset in an agent shell, read it with `zsh -ic 'printf %s "$FEEDFLOW_SIGNING_ITEM"'`; stop and ask if it is still empty. Verify the bundle with `jarsigner -verify` before using it.

## Google Play listing

To read the live Google Play listing locally, run `gplay metadata pull --package com.prof18.feedflow --dir "$(mktemp -d)"` (PollyGlot/google-play-cli; the service account is in the macOS Keychain and no key file is kept on disk). CI still publishes through Gradle Play Publisher with the `PLAY_CONFIG` secret.

`FEEDFLOW_PLAY_CONFIG_JSON=/path/to/play_config.json ./gradlew --quiet --console=plain :androidApp:bootstrapGooglePlayReleaseListing` overwrites `androidApp/src/googlePlay/play/` from the live store: it resets that directory, including tracked graphics and release notes. Don't assume an uncommitted repo-root `play_config.json` exists in automation worktrees.

## Local Apple release

Two scripts repeat the GitHub release workflows on a Mac, for when the GitHub runners are not available:

- `.scripts/release-ios.sh` for `ios-release.yml`.
- `.scripts/release-macos.sh [dmg] [testflight]` for `macos-release.yml` (`dmg`) and `macos-testflight-release.yml` (`testflight`). Without a target it does both.

Both have the same modes:

- `--preflight` checks what a real release needs (tools, signing identities, provisioning profiles, config files, notarization login, App Store version) and lists everything missing.
- No mode is a dry run: it builds, signs and verifies the packages and uploads nothing. They end up in `build/release-apple/<version>-<build>/`.
- `--upload` builds and verifies everything first. Then iOS uploads the dSYMs to Crashlytics and the ipa to TestFlight; macOS notarizes and staples the DMG and uploads the pkg to TestFlight.

They need the config files from [SETUP.md](SETUP.md) with their production values. macOS also needs `desktopApp/src/jvmMain/resources/credentials.json`, `desktopApp/embedded.provisionprofile` and `desktopApp/runtime.provisionprofile`. Both desktop profiles must include the Mac App Distribution certificate of the local keychain. The iOS profiles are downloaded with `asc` on every run. During a desktop build, `props.properties` is replaced by a copy with `is_release=true` and the current version, then restored.

Notarization uses a keychain profile, created once in a terminal (it asks for an app-specific password from account.apple.com):

```bash
xcrun notarytool store-credentials feedflow-notary --apple-id <Apple ID> --team-id Q7CUB3RNAK
```

The version comes from `version.properties`. The build number is one above the newest build in App Store Connect, on either platform; to give iOS and macOS the same number, pass the first script's number to the second with `--build-number N`. CI uses its run number plus 6000, so the next CI release can land on a number already used here: if Apple rejects it, start the CI release again. If one macOS target fails to upload, rerun only that target with the same `--build-number`.

The scripts never change the version, tag, or create a GitHub release: attach the DMG to the release by hand.

## macOS desktop code signing

Native libraries in `desktopApp/resources-sandbox/macos-arm64/` must be signed with the Mac App Store certificate when it is renewed.

```bash
codesign --force --timestamp --options runtime --sign "3rd Party Mac Developer Application: Marco Gomiero (Q7CUB3RNAK)" <path>
codesign -dvvv <path>   # verify
```

## Mac App Store purchases

`desktopApp/store-macos` is a Swift package that wraps RevenueCat. The `buildStoreLibrary` Gradle task builds it only with `-PmacOsAppStoreRelease=true`, so the DMG has neither the library nor RevenueCat's resource bundle. The bundle must be in `Contents/Resources`: the SDK stops the app at start without it. Compose signs the library again while packaging. Keep the RevenueCat version in `Package.swift` the same as in `iosApp/project.yml`.

Settings shows Support the project only when the app runs as a Mac App Store build, the library is there and `revenuecat_key` is set in `desktopApp/src/jvmMain/resources/props.properties`. That is the public App Store key the iOS app uses. The page sells the packages of the RevenueCat offering `support`.

TestFlight builds buy in Apple's sandbox, so nothing is charged.

## Flatpak / Linux

- `.scripts/flatpak-build-setup.sh` prepares the project for Flatpak builds: it sets release props, disables the JetBrains JDK vendor and toolchain auto-provisioning, and comments out Android-only Gradle plugins.
- `.scripts/disable-android-for-flatpak.sh` comments out all Android-related Gradle config across all `build.gradle.kts` and build-logic files, and excludes `androidApp` from `settings.gradle.kts`.
- `desktopApp/packaging/flatpak/` holds the launch script, desktop entry, AppStream metadata and icons. The Flatpak manifest and the `flatpak-sources*.json` files live in the Flathub packaging repo (`flathub/com.prof18.feedflow`); to regenerate or verify them, use the `verify-flatpak` skill.
- The `flatpak=true` property in `desktopApp/src/jvmMain/resources/props.properties` disables platform-specific features (for example Google Drive sync) in Flatpak builds.
- HiDPI scaling for the JVM uses the `sun.java2d.uiScale` JVM argument. To test it locally: `./gradlew --quiet --console=plain desktopApp:run -PjvmArgs="-Dsun.java2d.uiScale=2.0"`.

## Microsoft Store (`pcenter`)

The Store is driven by [`pcenter`](https://github.com/prof18/pcenter-cli), which replaced the PowerShell scripts in `.github/scripts/`. Locally: `brew install prof18/tap/pcenter`. In CI it runs in `windows-release.yml`'s `publish-store` job, a separate Linux job that takes the MSIX from the Windows build artifact, so a publish that fails on its own terms is re-runnable in a minute instead of rebuilding the package for an hour. Bump `PCENTER_VERSION` in its "Install pcenter" step to move the pinned version.

- Reading changes nothing and is the place to start: `pcenter listing show`, `pcenter submission status`, `pcenter rollout status`, `pcenter locales list`.
- Credentials: `~/.config/pcenter/credentials.env` locally (`pcenter auth login`), `MS_STORE_*` from repository secrets in CI.
- `assets/storecopy/<locale>/` is the source of truth for listing copy. `.pcenter/` is a gitignored scratch snapshot.

For the workflows (syncing listing text, replacing screenshots, adding or removing a Store language, Store field limits, rescuing a stuck submission or rollout), use the repo-local `update-microsoft-store-listing` skill.

### MSIX package

The MSIX is built by `.scripts/package-msix.ps1`, which packs the jpackage app image (`createReleaseDistributable`) with `makeappx` against `.github/msix-manifest-template.xml`.

Don't reintroduce the MSIX Packaging Tool / MSI-conversion route: it needs the `Msix.PackagingTool.Driver` FOD, which cannot be installed on the hosted Windows image, and the tool's own DISM call times out after 10 minutes with no way to extend it.

Package languages come from `.github/msix-resources-template.xml`. `Identity/Name` and `Identity/Publisher` in the manifest must match Partner Center or the upload is rejected.

To test the package locally, `.scripts/install-msix-dev.ps1` unpacks it, rewrites the identity to `MarcoGomiero.FeedFlowRSSReaderDev` and the display name to "FeedFlow (Dev)", and registers it. The rename matters: registering under the shipping identity makes Windows treat the build as an update to an installed Store FeedFlow and replace it. It needs Developer Mode and no signing. It registers loose files out of `desktopApp/build`, so re-run it after every rebuild; clean up with `-Uninstall`. Running the app image directly is the quicker check, but only the registered package exercises the manifest, the Start-menu entry and the tiles.
