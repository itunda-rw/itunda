// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "IrisLiteRTiOSSpike",
    platforms: [.iOS(.v15), .macOS(.v12)],
    products: [.library(name: "IrisLiteRTiOSSpike", targets: ["IrisLiteRTiOSSpike"])],
    dependencies: [
        .package(url: "https://github.com/google-ai-edge/LiteRT-LM", exact: "0.21.0"),
    ],
    targets: [
        .target(name: "IrisLiteRTiOSSpike", dependencies: [
            .product(name: "LiteRTLM", package: "LiteRT-LM"),
        ]),
        .testTarget(name: "IrisLiteRTiOSSpikeTests", dependencies: [
            "IrisLiteRTiOSSpike",
            .product(name: "LiteRTLM", package: "LiteRT-LM"),
        ]),
    ]
)
