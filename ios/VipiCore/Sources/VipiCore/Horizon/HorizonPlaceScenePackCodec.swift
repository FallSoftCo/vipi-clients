import CryptoKit
import Foundation

public struct HorizonPlaceScene: Equatable, Sendable {
    public let id: String
    public let name: String
    public let subtitle: String
    public let viewBoxW: Float
    public let viewBoxH: Float
    public let groundY: Float
    public let layers: [String: [HorizonPackPrimitive]]

    public func layerPrimitives(_ name: String) -> [HorizonPackPrimitive] { layers[name] ?? [] }

    public func totalPrimitives() -> Int { layers.values.reduce(0) { $0 + $1.count } }
}

public struct HorizonPlaceScenePack: Equatable, Sendable {
    public let version: Int
    public let viewBoxW: Float
    public let viewBoxH: Float
    public let groundY: Float
    public let layerOrder: [String]
    public let scenes: [HorizonPlaceScene]
    private let byIdMap: [String: HorizonPlaceScene]

    public init(
        version: Int,
        viewBoxW: Float,
        viewBoxH: Float,
        groundY: Float,
        layerOrder: [String],
        scenes: [HorizonPlaceScene]
    ) {
        self.version = version
        self.viewBoxW = viewBoxW
        self.viewBoxH = viewBoxH
        self.groundY = groundY
        self.layerOrder = layerOrder
        self.scenes = scenes
        var map: [String: HorizonPlaceScene] = [:]
        for s in scenes { map[s.id] = s }
        self.byIdMap = map
    }

    public func byId(_ id: String) -> HorizonPlaceScene? { byIdMap[id] }
}

public enum HorizonPlaceScenePackCodec: Sendable {
    public static let maxPackGzipBytes: Int = 1_048_576
    public static let packV1Sha256: String = "30930828ac95885b2c8406b4ad00373dcb1980e835697c5207ea37afbe605b6f"

    public static let placeScenesV1: HorizonPlaceScenePack = {
        guard
            let url = Bundle.module.url(forResource: "place-scenes-v1.json", withExtension: "gz")
                ?? Bundle.module.url(forResource: "place-scenes-v1", withExtension: "json.gz")
                ?? Bundle.module.url(forResource: "place-scenes-v1", withExtension: "gz", subdirectory: nil),
            let gz = try? Data(contentsOf: url),
            gz.count <= maxPackGzipBytes,
            let raw = MirrorV3CatalogCodec.gunzip(gz),
            let json = String(data: raw, encoding: .utf8),
            let pack = decodePackJson(json, expectedSha256: packV1Sha256)
        else {
            preconditionFailure("Missing or tampered place-scenes-v1.json.gz resource")
        }
        return pack
    }()

    public static func decodePackJson(_ rawJson: String, expectedSha256: String? = nil) -> HorizonPlaceScenePack? {
        let data = Data(rawJson.utf8)
        if let expectedSha256 {
            let digest = SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
            if digest != expectedSha256 { return nil }
        }
        guard let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
            (root["format"] as? String) == "vipi-horizon-place-scenes-v1",
            let version = root["version"] as? Int,
            let vbW = HorizonBuildingPackCodec.jFloat(root["viewBoxW"]),
            let vbH = HorizonBuildingPackCodec.jFloat(root["viewBoxH"]),
            let groundY = HorizonBuildingPackCodec.jFloat(root["groundY"]),
            let layerOrder = root["layerOrder"] as? [String],
            !layerOrder.isEmpty,
            let arr = root["scenes"] as? [[String: Any]],
            !arr.isEmpty
        else { return nil }
        var parsed: [HorizonPlaceScene] = []
        parsed.reserveCapacity(arr.count)
        for item in arr {
            guard let s = decodeScene(item, layerOrder: layerOrder) else { return nil }
            parsed.append(s)
        }
        return HorizonPlaceScenePack(
            version: version,
            viewBoxW: vbW,
            viewBoxH: vbH,
            groundY: groundY,
            layerOrder: layerOrder,
            scenes: parsed
        )
    }

    private static func decodeScene(_ m: [String: Any], layerOrder: [String]) -> HorizonPlaceScene? {
        guard let id = m["id"] as? String,
            let name = m["name"] as? String,
            let layersObj = m["layers"] as? [String: [[String: Any]]]
        else { return nil }
        var decoded: [String: [HorizonPackPrimitive]] = [:]
        var total = 0
        for layerName in layerOrder {
            guard let rawLayer = layersObj[layerName] else { continue }
            guard let prims = HorizonBuildingPackCodec.decodePrimitives(rawLayer) else { return nil }
            decoded[layerName] = prims
            total += prims.count
        }
        guard total > 0 else { return nil }
        return HorizonPlaceScene(
            id: id,
            name: name,
            subtitle: (m["subtitle"] as? String) ?? "",
            viewBoxW: HorizonBuildingPackCodec.jFloat(m["viewBoxW"]) ?? 960,
            viewBoxH: HorizonBuildingPackCodec.jFloat(m["viewBoxH"]) ?? 320,
            groundY: HorizonBuildingPackCodec.jFloat(m["groundY"]) ?? 232,
            layers: decoded
        )
    }
}
