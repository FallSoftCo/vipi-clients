// swift-tools-version: 6.2
import PackageDescription

let package = Package(
    name: "VipiCore",
    platforms: [.iOS(.v18), .macOS(.v15)],
    products: [.library(name: "VipiCore", targets: ["VipiCore"])],
    targets: [
        .target(
            name: "VipiCore",
            resources: [
                .copy("Resources/arabic-vocalized.tsv.gz"),
                .copy("Resources/thai-reading.tsv.gz"),
                .copy("Resources/persian-reading.tsv.gz"),
                .copy("Resources/urdu-reading.tsv.gz"),
                .copy("Resources/hebrew-reading.tsv.gz"),
                .copy("Resources/core-pack-v3.json.gz"),
                .copy("Resources/buildings-pack-v1.json.gz"),
                .copy("Resources/world-geo-biomes-v1.json.gz"),
                .copy("Resources/connectors-pack-v1.json.gz"),
                .copy("Resources/place-scenes-v1.json.gz"),
                .copy("Resources/place-scenes-manifest-v1.json"),
                .copy("Resources/place-scenes-shard-02.json.gz"),
                .copy("Resources/place-scenes-shard-03.json.gz"),
                .copy("Resources/place-scenes-shard-04.json.gz"),
                .copy("Resources/place-scenes-shard-05.json.gz")
            ],
            swiftSettings: [.treatAllWarnings(as: .error)]
        ),
        .testTarget(
            name: "VipiCoreTests",
            dependencies: ["VipiCore"],
            swiftSettings: [.treatAllWarnings(as: .error)]
        )
    ]
)
