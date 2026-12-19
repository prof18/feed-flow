# Local setup

A fresh clone or git worktree has none of the gitignored configuration files the build needs. Before the first build or gate run in a worktree, copy `local.properties`, `keystore.properties`, the `google-services.json` files, both `GoogleService-Info*.plist` files, `iosApp/Assets/Config.xcconfig` and `desktopApp/src/jvmMain/resources/props.properties` from the main checkout, or create them from the dummies below.

- Without the iOS files, `allTests` fails in `generate-project.sh`'s XcodeGen spec validation.
- Without `keystore.properties`, debug builds have no RevenueCat test-store key, so Settings hides Support the project, and no Dropbox key.
- Without `props.properties`, the desktop app has no Dropbox key, Sentry DSN or TelemetryDeck ID, so it hides Dropbox and the desktop Dropbox E2E flows fail. It has no dummy: copy it from the main checkout.

## Creating the files from the dummies

```bash
# Android: Copy dummy google-services.json
cp config/dummy-google-services.json androidApp/src/debug/google-services.json
cp config/dummy-google-services.json androidApp/src/release/google-services.json

# Android: baseline profile build types also need it (profile generation/benchmarks)
mkdir -p androidApp/src/nonMinifiedRelease androidApp/src/benchmarkRelease
cp config/dummy-google-services.json androidApp/src/nonMinifiedRelease/google-services.json
cp config/dummy-google-services.json androidApp/src/benchmarkRelease/google-services.json

# iOS: Copy dummy GoogleService-Info.plist
cp config/dummy-google-service.plist iosApp/GoogleService-Info-dev.plist
cp config/dummy-google-service.plist iosApp/GoogleService-Info.plist

# iOS: Create Config.xcconfig
cp iosApp/Assets/Config.xcconfig.template iosApp/Assets/Config.xcconfig
```

For compile-only local or CI iOS builds without real sync credentials, use `cp config/dummy-config.xcconfig iosApp/Assets/Config.xcconfig` instead.
