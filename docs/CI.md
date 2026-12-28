# Continuous integration

The checks run from `.github/workflows/code-checks.yaml`.

## Jobs

Every job starts in parallel:

- `checks` (macOS) runs `swiftlint --strict` (a warning fails the job), `swiftformat --lint`, `allTests` without the JVM/Android suites (Kotlin/Native, cloud sync, Swift `CloudSyncTests`), `.scripts/ios-tests.sh` and the macOS desktop tests.
- `jvm-checks` (Linux) runs detekt and the Android host/unit tests.
- `tests-desktop` runs `jvmTest` on Linux and Windows.
- `build-android-app`, `build-desktop-app` and `build-ios-app` build the apps.

PR runs cancel when a newer push arrives. macOS runners are the scarce, slow resource (7 GB RAM, few concurrent slots), so keep work that does not need macOS off the `checks` job.

A Linux job that fails in "Setup environment" with `429 Too Many Requests` hit Maven Central's rate limit after a Gradle cache miss, not a code problem: rerun it.

A macOS job cancelled after 15 minutes with "The job was not acquired by Runner of type hosted" never got an `xcode-27` machine. That is GitHub capacity, not a code problem either: rerun the job.

Every macOS job (`checks`, the iOS build and release jobs, and both macOS desktop release jobs) runs on GitHub's `xcode-27` runner (a preview image) and selects Xcode 27.1 with `maxim-lobanov/setup-xcode`: the iPhone Duo layout uses iOS 27.1 SDK APIs, so Xcode 27.0 cannot build the app, and Swift packages such as Nuke 14 need Swift 6.4, which the `macos-26` image's Xcode 26 lacks.

The App Store pkg must declare the same minimum macOS in its product definition as `LSMinimumSystemVersion` (12.0), or App Store Connect rejects the upload (error 90264). Compose Multiplatform 1.13.0 drops that product definition from the pkg step (CMP-11207), so `desktopApp/build.gradle.kts` writes `product-def.plist` itself and passes it with `--resource-dir` for App Store builds. Remove that block when moving to Compose 1.13.1.

## iOS

The iOS CI build forces the arm64 simulator architecture:

```bash
cd iosApp
xcodebuild -project FeedFlow.xcodeproj -configuration Debug -scheme FeedFlow -sdk iphonesimulator -destination "generic/platform=iOS Simulator" -clonedSourcePackagesDirPath ../build/ios-source-packages ARCHS=arm64 ONLY_ACTIVE_ARCH=YES build | xcbeautify --renderer github-actions
```

Swift packages are cloned into `build/ios-source-packages`, which is cached by `project.yml` hash; only `main` saves the cache.

## Swift tests

The `checks` job runs `.scripts/ios-tests.sh` after `allTests`. The Swift `CloudSyncTests` run inside `allTests` instead, because they read snapshots the Kotlin cloud-sync tests write first; the other Swift test targets need nothing from Gradle beyond the FeedFlowKit framework, so they are not bound to it.

Both runs share `build/ios-test-derived-data` and the same xcodebuild settings so the Swift packages compile once; keep the settings in `SwiftCloudSyncTest` and `ios-tests.sh` identical.

The `IosSimulatorTestLock` build service lets only one simulator test task (any project's Kotlin/Native simulator tests or `swiftCloudSyncTest`) run at a time, and the CI step retries `allTests` once, because overlapping runs stalled Kotlin/Native tests on the 3-core runner. CI boots the simulator (`.scripts/ios-test-simulator.sh`) at the start of the job so it is ready by the time the tests run.

A new Swift test target must be added to the `iOSTests` scheme in `iosApp/project.yml`, or CI won't run it.
