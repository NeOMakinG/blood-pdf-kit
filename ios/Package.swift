// swift-tools-version:5.9
import PackageDescription
import Foundation

// The Blood core (libpdfk.a, built by scripts/build_ios_native.sh) is linked when BLOOD_PDFK_LIB points at its directory.
let libDir = ProcessInfo.processInfo.environment["BLOOD_PDFK_LIB"]
let link: [LinkerSetting] = libDir.map { [.unsafeFlags(["-L\($0)", "-lpdfk"])] } ?? []

let package = Package(
    name: "BloodPdfNative",
    platforms: [.iOS(.v15), .macOS(.v12)],
    products: [.library(name: "BloodPdfNative", targets: ["BloodPdfNative"])],
    targets: [
        .target(name: "CPdfk"),
        .target(name: "BloodPdfNative", dependencies: libDir == nil ? [] : ["CPdfk"],
                swiftSettings: libDir == nil ? [] : [.define("BLOOD_CORE")], linkerSettings: link),
        .testTarget(name: "BloodPdfNativeTests", dependencies: ["BloodPdfNative"],
                    swiftSettings: libDir == nil ? [] : [.define("BLOOD_CORE")]),
    ]
)
