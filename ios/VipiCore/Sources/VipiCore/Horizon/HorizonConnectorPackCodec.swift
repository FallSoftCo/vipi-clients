import CryptoKit
import Foundation

public struct HorizonPackConnector: Equatable, Sendable {
    public let id: String
    public let name: String
    public let leftTerrain: String
    public let rightTerrain: String
    public let kind: String
    public let viewBoxW: Float
    public let viewBoxH: Float
    public let groundY: Float
    public let primitives: [HorizonPackPrimitive]
    public let litPrimitives: [HorizonPackPrimitive]
}

public struct HorizonResolvedConnector: Equatable, Sendable {
    public let connector: HorizonPackConnector
    public let mirrored: Bool
}

public struct HorizonConnectorPack: Equatable, Sendable {
    public let version: Int
    public let viewBoxW: Float
    public let viewBoxH: Float
    public let groundY: Float
    public let terrains: [String]
    public let connectors: [HorizonPackConnector]
    private let byIdMap: [String: HorizonPackConnector]

    public init(
        version: Int,
        viewBoxW: Float,
        viewBoxH: Float,
        groundY: Float,
        terrains: [String],
        connectors: [HorizonPackConnector]
    ) {
        self.version = version
        self.viewBoxW = viewBoxW
        self.viewBoxH = viewBoxH
        self.groundY = groundY
        self.terrains = terrains
        self.connectors = connectors
        var map: [String: HorizonPackConnector] = [:]
        for c in connectors { map[c.id] = c }
        self.byIdMap = map
    }

    public func byId(_ id: String) -> HorizonPackConnector? { byIdMap[id] }

    public func resolveConnector(leftTerrain: String, rightTerrain: String) -> HorizonResolvedConnector? {
        if leftTerrain == rightTerrain { return nil }
        if let direct = byIdMap["\(leftTerrain)__\(rightTerrain)"] {
            return HorizonResolvedConnector(connector: direct, mirrored: false)
        }
        if let reverse = byIdMap["\(rightTerrain)__\(leftTerrain)"] {
            return HorizonResolvedConnector(connector: reverse, mirrored: true)
        }
        return nil
    }
}

public enum HorizonConnectorPackCodec: Sendable {
    public static let maxPackGzipBytes: Int = 36_864
    public static let packV1Sha256: String = "25c0ebdc74ffcc7050a03d5b452a4bf6770588016f274d6c993adf1a5143833a"

    public static let connectorsPackV1: HorizonConnectorPack = {
        guard
            let url = Bundle.module.url(forResource: "connectors-pack-v1.json", withExtension: "gz")
                ?? Bundle.module.url(forResource: "connectors-pack-v1", withExtension: "json.gz")
                ?? Bundle.module.url(forResource: "connectors-pack-v1", withExtension: "gz", subdirectory: nil),
            let gz = try? Data(contentsOf: url),
            gz.count <= maxPackGzipBytes,
            let raw = MirrorV3CatalogCodec.gunzip(gz),
            let json = String(data: raw, encoding: .utf8),
            let pack = decodePackJson(json, expectedSha256: packV1Sha256)
        else {
            preconditionFailure("Missing or tampered connectors-pack-v1.json.gz resource")
        }
        return pack
    }()

    public static func decodePackJson(_ rawJson: String, expectedSha256: String? = nil) -> HorizonConnectorPack? {
        let data = Data(rawJson.utf8)
        if let expectedSha256 {
            let digest = SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
            if digest != expectedSha256 { return nil }
        }
        guard let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
            (root["format"] as? String) == "vipi-horizon-connectors-pack-v1",
            let version = root["version"] as? Int,
            let vbW = HorizonBuildingPackCodec.jFloat(root["viewBoxW"]),
            let vbH = HorizonBuildingPackCodec.jFloat(root["viewBoxH"]),
            let groundY = HorizonBuildingPackCodec.jFloat(root["groundY"]),
            let terrains = root["terrains"] as? [String],
            terrains.count >= 2,
            let arr = root["connectors"] as? [[String: Any]]
        else { return nil }
        var parsed: [HorizonPackConnector] = []
        parsed.reserveCapacity(arr.count)
        for item in arr {
            guard let c = decodeConnector(item) else { return nil }
            parsed.append(c)
        }
        return HorizonConnectorPack(
            version: version,
            viewBoxW: vbW,
            viewBoxH: vbH,
            groundY: groundY,
            terrains: terrains,
            connectors: parsed
        )
    }

    private static func decodeConnector(_ m: [String: Any]) -> HorizonPackConnector? {
        guard let id = m["id"] as? String,
            let name = m["name"] as? String,
            let leftTerrain = m["leftTerrain"] as? String,
            let rightTerrain = m["rightTerrain"] as? String,
            let kind = m["kind"] as? String,
            let primsArr = m["primitives"] as? [[String: Any]],
            let prims = HorizonBuildingPackCodec.decodePrimitives(primsArr),
            !prims.isEmpty
        else { return nil }
        let litArr = (m["litPrimitives"] as? [[String: Any]]) ?? []
        let litPrims = HorizonBuildingPackCodec.decodePrimitives(litArr) ?? []
        return HorizonPackConnector(
            id: id,
            name: name,
            leftTerrain: leftTerrain,
            rightTerrain: rightTerrain,
            kind: kind,
            viewBoxW: HorizonBuildingPackCodec.jFloat(m["viewBoxW"]) ?? 140,
            viewBoxH: HorizonBuildingPackCodec.jFloat(m["viewBoxH"]) ?? 120,
            groundY: HorizonBuildingPackCodec.jFloat(m["groundY"]) ?? 72,
            primitives: prims,
            litPrimitives: litPrims
        )
    }
}
