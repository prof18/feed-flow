import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import java.util.Properties

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.hot.reload)
    alias(libs.plugins.about.libraries)
    alias(libs.plugins.feedflow.detekt)
    alias(libs.plugins.feedflow.versioning)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

@Suppress("UNCHECKED_CAST")
val appVersionName = extra["appVersionName"] as () -> String
@Suppress("UNCHECKED_CAST")
val appVersionCode = extra["appVersionCode"] as () -> Int

val generateDesktopBuildInfo = tasks.register("generateDesktopBuildInfo") {
    val versionName = appVersionName()
    inputs.property("versionName", versionName)
    val outputDirectory = layout.buildDirectory.dir("generated/desktop-build-info/kotlin")
    outputs.dir(outputDirectory)
    doLast {
        val output = outputDirectory.get().file(
            "com/prof18/feedflow/desktop/DesktopBuildInfo.kt",
        ).asFile
        output.parentFile.mkdirs()
        output.writeText(
            """
            package com.prof18.feedflow.desktop

            internal object DesktopBuildInfo {
                const val VERSION = "$versionName"
            }
            """.trimIndent() + "\n",
        )
    }
}

group = "com.prof18"

val isMacOS = System.getProperty("os.name").lowercase().contains("mac")
val isLinux = System.getProperty("os.name").lowercase().contains("linux")
val isWindows = System.getProperty("os.name").startsWith("Windows", ignoreCase = true)

// Generated on every build from the resolved dependencies, so it stays out of the source tree.
val generatedLicensesDir = layout.buildDirectory.dir("generated/aboutlibraries")

aboutLibraries {
    collect {
        configPath.set(file("config/aboutlibraries"))
    }
    export {
        outputFile.set(generatedLicensesDir.map { it.file("aboutlibraries.json") })
    }
}

dependencies {
    components {
        withModule("de.jangassen:jfa") {
            allVariants {
                withDependencies {
                    // jfa requests an obsolete jpms classifier; Jewel supplies the regular JNA artifact.
                    removeAll { it.group == "net.java.dev.jna" && it.name == "jna" }
                }
            }
        }
    }
    modules {
        module("org.jetbrains.intellij.deps.kotlinx:kotlinx-coroutines-core-jvm") {
            replacedBy("org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm", "Use the upstream coroutine runtime")
        }
    }
}

java {
    toolchain {
        vendor = JvmVendorSpec.JETBRAINS
        languageVersion = JavaLanguageVersion.of(25)
    }
}

kotlin {
    jvmToolchain {
        vendor = JvmVendorSpec.JETBRAINS
        languageVersion = JavaLanguageVersion.of(25)
    }

    jvm()

    sourceSets {
        jvmMain {
            kotlin.srcDir(generateDesktopBuildInfo)
            resources.srcDir(tasks.named("exportLibraryDefinitions").map { generatedLicensesDir.get() })
            dependencies {
                implementation(libs.jewel.int.ui.standalone)
                implementation(libs.jewel.platform.icons)
                implementation(libs.jewel.markdown.core)
                implementation(libs.jewel.markdown.standalone.styling)
                implementation(libs.jewel.markdown.images)
                implementation(libs.jewel.markdown.tables)
                implementation(libs.jewel.markdown.strikethrough)
                implementation(libs.jewel.markdown.autolink)
                implementation(libs.saket.swipe)
                implementation(libs.about.libraries.core)
                implementation(project(":i18n"))
                implementation(libs.lyricist)
                implementation(libs.io.coil.compose)
                implementation(libs.io.coil.network)
                implementation(libs.io.coil.svg)
                implementation(libs.jsystem.theme.detector)
                implementation(project(":shared"))
                implementation(project(":database"))
                implementation(libs.sqldelight.runtime)
                implementation(compose.desktop.currentOs) {
                    exclude(group = "org.jetbrains.compose.material", module = "material")
                }
                implementation(libs.compose.multiplatform.ui.tooling.preview)
                implementation(libs.compose.multiplatform.material.icons.extended)
                implementation(libs.compose.multiplatform.components.resources)
                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.slf4j.nop)

                implementation(project.dependencies.platform(libs.koin.bom))
                implementation(libs.koin.core)
                implementation(libs.koin.composeVM)

                implementation(libs.jetbrains.navigation3.ui)
                implementation(libs.jetbrains.lifecycle.viewmodel.navigation3)
                implementation(libs.ktor.client.core)
                implementation(libs.ktor.client.okhttp)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.kotlinx.date.time)
                implementation(libs.flatlaf)
                implementation(libs.winkeep)
            }
        }

        jvmTest {
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.kotlinx.coroutines.test)
                implementation(libs.turbine)
                implementation(libs.multiplatform.settings)
                implementation(libs.multiplatform.settings.test)
                implementation(libs.sqlite.jdbc)
                implementation(libs.sqldelight.sqlite.driver)
                implementation(compose.desktop.uiTestJUnit4)
                implementation(compose.desktop.currentOs) {
                    exclude(group = "org.jetbrains.compose.material", module = "material")
                }
                implementation(libs.spectre.core)
                implementation(libs.spectre.recording)
                implementation(libs.spectre.testing)
                implementation(libs.spectre.agent)
                runtimeOnly(libs.spectre.agent.runtime)
                when {
                    isMacOS -> runtimeOnly(libs.spectre.recording.macos)
                    isLinux -> runtimeOnly(libs.spectre.recording.linux)
                    isWindows -> runtimeOnly(libs.spectre.recording.windows)
                }
                // Spectre's shared rule lifecycle references the Jupiter API even under JUnit 4.
                implementation(libs.junit.jupiter.api)
            }
        }
    }
}

dependencies {
    constraints {
        // Jewel markdown images pins older Coil JVM artifacts, which drag in an incompatible Skiko.
        val coilVersion = libs.versions.io.coil.get()
        add("jvmMainImplementation", "io.coil-kt.coil3:coil-svg-jvm:$coilVersion")
        add("jvmMainImplementation", "io.coil-kt.coil3:coil-network-ktor3-jvm:$coilVersion")
    }
}

tasks.withType<Test>().configureEach {
    javaLauncher.set(javaToolchains.launcherFor {
        languageVersion = JavaLanguageVersion.of(25)
        vendor = JvmVendorSpec.JETBRAINS
    })
    if (isLinux) {
        // End each native worker before surfaces from multiple classes accumulate.
        forkEvery = 1
        maxParallelForks = 1
        systemProperty("skiko.renderApi", "SOFTWARE")
    }
}

// Desktop E2E flows launch the real app (e2e/desktop/README.md). They run only through desktopE2eTest.
val desktopE2ePackage = "com.prof18.feedflow.desktop.e2e.*"
tasks.named<Test>("jvmTest") {
    filter { excludeTestsMatching(desktopE2ePackage) }
}
val jvmTestCompilation = kotlin.jvm().compilations.getByName("test")
tasks.register<Test>("desktopE2eTest") {
    description = "Runs the desktop E2E flows against the real app (macOS, local only)."
    group = "verification"
    testClassesDirs = jvmTestCompilation.output.classesDirs
    classpath = files(jvmTestCompilation.output.allOutputs, jvmTestCompilation.runtimeDependencyFiles)
    val suite = providers.gradleProperty("feedflow.e2eSuite").orElse("all").get()
    filter {
        if (suite == "all") {
            includeTestsMatching(desktopE2ePackage)
        } else {
            includeTestsMatching("com.prof18.feedflow.desktop.e2e.$suite.*")
        }
    }
    maxParallelForks = 1
    outputs.upToDateWhen { false }
    systemProperty("feedflow.e2e.repoRoot", rootProject.projectDir.absolutePath)
}

val isAppStoreRelease = project.property("macOsAppStoreRelease").toString().toBoolean()
val macSigningIdentity = "Marco Gomiero"
// Full identity name for codesign. Compose's MacSigner derives this same form
// internally (see ValidatedMacOSSigningSettings.fullDeveloperID).
val macCodesignIdentity = if (isAppStoreRelease) {
    "3rd Party Mac Developer Application: $macSigningIdentity"
} else {
    "Developer ID Application: $macSigningIdentity"
}
val macMinimumSystemVersion = "12.0"
val macEntitlementsFile = if (isAppStoreRelease) {
    project.file("entitlements.plist")
} else {
    project.file("default.entitlements")
}

val propsFile = project.file("src/jvmMain/resources/props.properties")
val props = Properties()
if (propsFile.exists()) {
    propsFile.inputStream().use(props::load)
}
val isReleaseBuild = props.getProperty("is_release", "false").toBoolean()

compose {
    resources {
        packageOfResClass = "com.prof18.feedflow.desktop.resources"
        generateResClass = always
    }

    desktop {
        application {
            mainClass = "com.prof18.feedflow.desktop.MainKt"

            javaHome = javaToolchains.launcherFor {
                languageVersion = JavaLanguageVersion.of(25)
                vendor = JvmVendorSpec.JETBRAINS
            }.get().metadata.installationPath.asFile.absolutePath

            // Enable only to test translations
//            jvmArgs.add("-Duser.language=zh")
//            jvmArgs.add("-Duser.country=CN")

            buildTypes.release.proguard {
                isEnabled = false
            }

            nativeDistributions {
                outputBaseDir.set(layout.buildDirectory.asFile.get().resolve("release"))

                if (isMacOS) {
                    if (isAppStoreRelease) {
                        appResourcesRootDir.set(project.layout.projectDirectory.dir("resources-sandbox"))
                    } else {
                        appResourcesRootDir.set(project.layout.projectDirectory.dir("resources"))
                    }
                }

                // jdk.accessibility holds the Java Access Bridge that AWT loads on Windows
                // whenever the OS reports an assistive-technology client (#1744).
                // jdk.charsets holds Big5, EUC-KR, Shift_JIS and the other non-java.base page encodings.
                modules(
                    "java.instrument",
                    "java.sql",
                    "jdk.unsupported",
                    "jdk.httpserver",
                    "jdk.accessibility",
                    "jdk.charsets",
                )

                // No TargetFormat.AppImage: since Compose 1.13 packageAppImage writes into the
                // createDistributable directory that packageDeb/packageRpm read, which Gradle rejects.
                // .scripts/package-appimage.sh packages the createReleaseDistributable output instead.
                targetFormats(
                    TargetFormat.Dmg,
                    TargetFormat.Pkg,
                    TargetFormat.Msi,
                    TargetFormat.Exe,
                    TargetFormat.Deb,
                    TargetFormat.Rpm,
                )
                packageName = "FeedFlow"
                packageVersion = appVersionName()

                description = "FeedFlow - RSS Reader"
                copyright = "© 2024 Marco Gomiero. All rights reserved."
                vendor = "Marco Gomiero"

                val iconsRoot = if (isReleaseBuild) {
                    project.file("src/jvmMain/resources/icons/")
                } else {
                    project.file("src/jvmMain/resources/icons-debug/")
                }

                linux {
                    iconFile.set(iconsRoot.resolve("icon.png"))

                    rpmLicenseType = "Apache-2.0"
                    menuGroup = "Network;News;"
                    appCategory = "News"
                }

                windows {
                    iconFile.set(iconsRoot.resolve("icon.ico"))

                    perUserInstall = true
                    menuGroup = "Marco Gomiero"

                    upgradeUuid = "2a997274-d04e-40ae-b912-8f86970bd181".uppercase()
                }

                macOS {
                    iconFile.set(iconsRoot.resolve("icon.icns"))

                    packageName = "FeedFlow"
                    bundleID = "com.prof18.feedflow"

                    packageBuildVersion = appVersionCode().toString()

                    appStore = isAppStoreRelease

                    signing {
                        sign.set(true)
                        identity.set(macSigningIdentity)
                    }

                    minimumSystemVersion = macMinimumSystemVersion

                    entitlementsFile.set(macEntitlementsFile)
                    if (isAppStoreRelease) {
                        runtimeEntitlementsFile.set(project.file("runtime-entitlements.plist"))
                        provisioningProfile.set(project.file("embedded.provisionprofile"))
                        runtimeProvisioningProfile.set(project.file("runtime.provisionprofile"))
                    }

                    appCategory = "public.app-category.news"

                    notarization {
                        appleID.set("mgp.dev.studio@gmail.com")
                        password.set("@keychain:NOTARIZATION_PASSWORD")
                    }

                    infoPlist {
                        extraKeysRawXml = macExtraPlistKeys
                    }
                }
            }
        }
    }
}

// TODO: remove when moving to Compose Multiplatform 1.13.1. Compose 1.13.0 doesn't pass
// --resource-dir to the installer step of the pkg build, so jpackage falls back to its default
// product-def.plist (macOS 10.11) and App Store Connect rejects the pkg (CMP-11207).
if (isAppStoreRelease) {
    val pkgResourcesDir = layout.buildDirectory.dir("compose/pkg-resources")
    // Copied out: inside the task block, the task's own macMinimumSystemVersion property shadows the script value.
    val pkgMinimumSystemVersion = macMinimumSystemVersion
    tasks.withType<AbstractJPackageTask>().matching {
        it.name == "packagePkg" || it.name == "packageReleasePkg"
    }.configureEach {
        freeArgs.addAll("--resource-dir", pkgResourcesDir.get().asFile.absolutePath)
        doFirst {
            val dir = pkgResourcesDir.get().asFile.apply { mkdirs() }
            dir.resolve("product-def.plist").writeText(
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
                <plist version="1.0">
                <dict>
                    <key>os</key>
                    <array>
                        <string>$pkgMinimumSystemVersion</string>
                    </array>
                </dict>
                </plist>
                """.trimIndent(),
            )
        }
    }
}

if (isLinux) {
    tasks.withType<AbstractJPackageTask>().matching {
        it.name == "packageRpm" || it.name == "packageReleaseRpm"
    }.configureEach {
        freeArgs.addAll(
            "--linux-package-deps",
            listOf(
                "libX11.so.6()(64bit)",
                "libXext.so.6()(64bit)",
                "libXi.so.6()(64bit)",
                "libXrender.so.1()(64bit)",
                "libXtst.so.6()(64bit)",
                "libEGL.so.1()(64bit)",
                "libGL.so.1()(64bit)",
                "libfontconfig.so.1()(64bit)",
                "libfreetype.so.6()(64bit)",
                "libstdc++.so.6()(64bit)",
            ).joinToString(","),
        )
    }
}

val macExtraPlistKeys: String
    get() = """
        <key>CFBundleIconName</key>
        <string>AppIcon</string>
        <key>ITSAppUsesNonExemptEncryption</key>
        <false/>
        <key>CFBundleLocalizations</key>
        <array>
          <string>en</string>
          <string>it</string>
          <string>fr</string>
          <string>hu</string>
          <string>pl</string>
          <string>nb-rNO</string>
          <string>de</string>
          <string>sk</string>
          <string>pt-BR</string>
          <string>es</string>
          <string>zh-CN</string>
          <string>ru</string>
          <string>et</string>
          <string>gl</string>
          <string>vi</string>
          <string>ta</string>
          <string>he</string>
          <string>uk</string>
          <string>ja</string>
          <string>cs</string>
          <string>lv</string>
          <string>tr</string>
          <string>ar</string>
          <string>sq</string>
          <string>ca</string>
          <string>ro</string>
          <string>id</string>
          <string>zh-Hant</string>
        </array>
        <key>NSUbiquitousContainers</key>
        <dict>
            <key>iCloud.com.prof18.feedflow</key>
            <dict>
                <key>NSUbiquitousContainerIsDocumentScopePublic</key>
                <true/>
                <key>NSUbiquitousContainerName</key>
                <string>FeedFlow</string>
                <key>NSUbiquitousContainerSupportedFolderLevels</key>
                <string>Any</string>
            </dict>
        </dict>
        <key>CFBundleURLTypes</key>
        <array>
          <dict>
            <key>CFBundleURLName</key>
            <string>com.prof18.feedflow</string>
            <key>CFBundleURLSchemes</key>
            <array>
              <string>feedflow</string>
              <string>feed</string>
              <string>feeds</string>
            </array>
          </dict>
        </array>
    """.trimIndent()

// The App Store build buys through RevenueCat's Swift SDK, built from store-macos. No other build has it.
val storeBundleDir = layout.buildDirectory.dir("store-bundle")
if (isAppStoreRelease) {
    val buildStoreLibrary = tasks.register("buildStoreLibrary") {
        val packageDir = project.file("store-macos")
        val scratchDir = layout.buildDirectory.dir("store-macos")
        val library = project.file("resources-sandbox/macos-arm64/libfeedflowstore.dylib")
        val bundleDir = storeBundleDir
        inputs.file(packageDir.resolve("Package.swift"))
        inputs.dir(packageDir.resolve("Sources"))
        outputs.file(library)
        outputs.dir(bundleDir)
        doLast {
            fun run(vararg command: String): String {
                val process = ProcessBuilder(*command).redirectErrorStream(true).start()
                val output = process.inputStream.bufferedReader().readText()
                val result = process.waitFor()
                if (result != 0) throw GradleException("${command.first()} failed with exit code $result:\n$output")
                return output
            }

            val scratch = scratchDir.get().asFile
            run(
                "swift", "build", "-c", "release",
                "--package-path", packageDir.absolutePath,
                "--scratch-path", scratch.absolutePath,
            )
            val products = scratch.resolve("release")
            products.resolve(library.name).copyTo(library, overwrite = true)
            run("strip", "-x", library.absolutePath)
            // Swift adds the path of the local Xcode, which does not exist on other Macs.
            run("otool", "-l", library.absolutePath).lines()
                .mapNotNull { Regex("""^\s*path (.*\.xctoolchain.*) \(offset \d+\)$""").find(it)?.groupValues?.get(1) }
                .forEach { run("install_name_tool", "-delete_rpath", it, library.absolutePath) }
            // The edits above break the signature. Compose signs again with the store certificate.
            run("codesign", "--force", "--sign", "-", library.absolutePath)

            // The SDK stops the app when this bundle is missing from Contents/Resources.
            val bundle = products.resolve("RevenueCat_RevenueCat.bundle")
            if (!bundle.isDirectory) throw GradleException("$bundle is missing")
            val target = bundleDir.get().asFile
            target.deleteRecursively()
            bundle.copyRecursively(target.resolve(bundle.name))
        }
    }
    tasks.matching { it.name == "prepareAppResources" }
        .configureEach { dependsOn(buildStoreLibrary) }
}

// Copy the Liquid Glass asset catalog (Assets.car) into Contents/Resources/ of the
// packaged .app. macOS 26's CFBundleIconName lookup requires Assets.car at that
// bundle-level path. jpackage / Compose don't know about this file, so we copy it
// ourselves after the distributable is assembled.
val assetsCarSource = if (isAppStoreRelease || isReleaseBuild) {
    project.file("macos-icon/release/Assets.car")
} else {
    project.file("macos-icon/debug/Assets.car")
}

// When Compose signs the .app via jpackage during createDistributable, the bundle's
// CodeResources seal captures every file under Contents/. Copying Assets.car in
// afterward invalidates the signature and notarization rejects the app. After the
// copy we re-sign the bundle with the same identity and entitlements so the seal
// matches the final contents.
val copyAssetsCarDebug = tasks.register("copyAssetsCarDebug") {
    val appDirProvider = layout.buildDirectory.dir("release/main/app/FeedFlow.app")
    val assetsCarFile = assetsCarSource
    val identity = macCodesignIdentity
    val entitlements = macEntitlementsFile
    val storeBundle = if (isAppStoreRelease) storeBundleDir.map { it.dir("RevenueCat_RevenueCat.bundle") } else null
    doLast {
        val appDir = appDirProvider.get().asFile
        val target = appDir.resolve("Contents/Resources/Assets.car")
        target.parentFile.mkdirs()
        assetsCarFile.copyTo(target, overwrite = true)
        storeBundle?.get()?.asFile?.let { it.copyRecursively(target.resolveSibling(it.name), overwrite = true) }
        // Re-sign only if the bundle was signed in the first place (local dev
        // builds may skip signing when no identity is available).
        if (appDir.resolve("Contents/_CodeSignature").exists()) {
            val process = ProcessBuilder(
                "codesign", "--force", "--timestamp", "--options", "runtime",
                "--sign", identity,
                "--entitlements", entitlements.absolutePath,
                appDir.absolutePath,
            ).redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().readText()
            val result = process.waitFor()
            println("codesign: $output")
            if (result != 0) {
                throw GradleException("codesign re-sign of ${appDir.name} failed with exit code $result:\n$output")
            }
        }
    }
}

val copyAssetsCarRelease = tasks.register("copyAssetsCarRelease") {
    val appDirProvider = layout.buildDirectory.dir("release/main-release/app/FeedFlow.app")
    val assetsCarFile = assetsCarSource
    val identity = macCodesignIdentity
    val entitlements = macEntitlementsFile
    val storeBundle = if (isAppStoreRelease) storeBundleDir.map { it.dir("RevenueCat_RevenueCat.bundle") } else null
    val signLibraries = isAppStoreRelease
    doLast {
        val appDir = appDirProvider.get().asFile
        val target = appDir.resolve("Contents/Resources/Assets.car")
        target.parentFile.mkdirs()
        assetsCarFile.copyTo(target, overwrite = true)
        storeBundle?.get()?.asFile?.let { it.copyRecursively(target.resolveSibling(it.name), overwrite = true) }
        // Re-sign only if the bundle was signed in the first place (local dev
        // builds may skip signing when no identity is available).
        if (appDir.resolve("Contents/_CodeSignature").exists()) {
            fun sign(file: File, vararg options: String) {
                val process = ProcessBuilder(
                    "codesign", "--force", "--timestamp", "--options", "runtime",
                    "--sign", identity,
                    *options,
                    file.absolutePath,
                ).redirectErrorStream(true).start()
                val output = process.inputStream.bufferedReader().readText()
                val result = process.waitFor()
                println("codesign: $output")
                if (result != 0) {
                    throw GradleException("codesign re-sign of ${file.name} failed with exit code $result:\n$output")
                }
            }
            if (signLibraries) {
                // Provisioning profiles downloaded with a browser are quarantined, and App Store Connect
                // rejects a pkg with that attribute (ITMS-91109).
                appDir.walk().filter { it.extension == "provisionprofile" }.forEach { profile ->
                    // With -r a file without the attribute is not an error.
                    val result = ProcessBuilder("xattr", "-dr", "com.apple.quarantine", profile.absolutePath)
                        .inheritIO().start().waitFor()
                    if (result != 0) throw GradleException("Removing the quarantine of $profile failed with exit code $result")
                }
                // jpackage looks the certificate up by name only, so on a Mac that also has the Developer ID
                // one it signs these libraries with it, and App Store Connect rejects the pkg (ITMS-90284).
                appDir.resolve("Contents/app").walk().filter { it.extension == "dylib" }.forEach { sign(it) }
            }
            sign(appDir, "--entitlements", entitlements.absolutePath)
        }
    }
}

tasks.matching { it.name == "createDistributable" }
    .configureEach { finalizedBy(copyAssetsCarDebug) }
tasks.matching { it.name == "createReleaseDistributable" }
    .configureEach { finalizedBy(copyAssetsCarRelease) }

tasks.withType(KotlinCompile::class.java) {
    dependsOn("exportLibraryDefinitions")
}

tasks.named("jvmProcessResources") {
    dependsOn("exportLibraryDefinitions")
}
