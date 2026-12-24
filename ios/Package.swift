// swift-tools-version:5.9
import PackageDescription

let package = Package(
    name: "BloodPdfNative",
    platforms: [.iOS(.v15), .macOS(.v12)],
    products: [.library(name: "BloodPdfNative", targets: ["BloodPdfNative"])],
    targets: [
        .target(name: "BloodPdfNative"),
        .testTarget(name: "BloodPdfNativeTests", dependencies: ["BloodPdfNative"]),
    ]
)
