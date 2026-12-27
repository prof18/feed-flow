// swift-tools-version:5.9
import PackageDescription

let package = Package(
    name: "FeedFlowStore",
    platforms: [.macOS(.v12)],
    products: [
        .library(name: "feedflowstore", type: .dynamic, targets: ["FeedFlowStore"]),
    ],
    dependencies: [
        // Keep the version equal to the one in iosApp/project.yml.
        .package(url: "https://github.com/RevenueCat/purchases-ios-spm.git", exact: "5.114.0"),
    ],
    targets: [
        .target(
            name: "FeedFlowStore",
            dependencies: [.product(name: "RevenueCat", package: "purchases-ios-spm")]
        ),
    ]
)
