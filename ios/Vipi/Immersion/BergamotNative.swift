import Foundation
#if !VIPI_NOTIFICATION_EXTENSION
import VipiBergamot
#endif

/// Ranked language hypothesis produced by on-device Apache-2.0 Google CLD3.
struct CLD3Hypothesis: Equatable, Sendable {
    let language: String
    let probability: Double
    let proportion: Double
    let isReliable: Bool
}

enum BergamotNativeError: Error, Equatable, Sendable {
    case unsupported
    case invalidArgument(String)
    case ioError(String)
    case corruptData(String)
    case limitExceeded(String)
    case notFound(String)
    case internalFailure(String)
}

/// Ownership: Thin Swift boundary over `VipiBergamot.xcframework`'s symbol-isolated C ABI
/// (`vipi_bergamot_*`, `vipi_zstd_decompress_file`, `vipi_cld3_identify`).
/// Security: Never linked into `VipiNotificationService.appex` or `VipiClip.app`.
enum BergamotNative {
    static var isSupported: Bool {
        #if !VIPI_NOTIFICATION_EXTENSION
        vipi_bergamot_is_supported()
        #else
        false
        #endif
    }

    static var hasDotProd: Bool {
        #if !VIPI_NOTIFICATION_EXTENSION
        vipi_bergamot_has_dotprod()
        #else
        false
        #endif
    }

    static func createModel(
        modelPath: String,
        vocabPaths: [String],
        shortlistPath: String?,
        workspaceMB: Int32 = 96
    ) throws -> UInt64 {
        #if !VIPI_NOTIFICATION_EXTENSION
        guard !vocabPaths.isEmpty, vocabPaths.count <= 2 else {
            throw BergamotNativeError.invalidArgument("Expected 1 or 2 vocab paths")
        }
        var handle: vipi_bergamot_handle_t = 0
        var errBuf = [CChar](repeating: 0, count: 512)
        let status: vipi_bergamot_status_t = modelPath.withCString { cModel in
            withOptionalCString(shortlistPath) { cShortlist in
                withCStringArray(vocabPaths) { cVocabs in
                    vipi_bergamot_create_model(
                        cModel,
                        cVocabs,
                        vocabPaths.count,
                        cShortlist,
                        workspaceMB,
                        &handle,
                        &errBuf,
                        errBuf.count
                    )
                }
            }
        }
        try checkStatus(status, errorBuffer: errBuf)
        guard handle != 0 else {
            throw BergamotNativeError.internalFailure("create_model returned zero handle")
        }
        return handle
        #else
        throw BergamotNativeError.unsupported
        #endif
    }

    static func translate(handle: UInt64, text: String) throws -> String {
        #if !VIPI_NOTIFICATION_EXTENSION
        guard handle != 0 else {
            throw BergamotNativeError.invalidArgument("Zero model handle")
        }
        var outPtr: UnsafeMutablePointer<CChar>?
        var outLen: Int = 0
        var errBuf = [CChar](repeating: 0, count: 512)
        let bytes = Array(text.utf8)
        guard !bytes.isEmpty else { return "" }
        let status: vipi_bergamot_status_t = bytes.withUnsafeBufferPointer { buf in
            let rawPtr = UnsafeRawPointer(buf.baseAddress!).assumingMemoryBound(to: CChar.self)
            return vipi_bergamot_translate(
                handle,
                rawPtr,
                bytes.count,
                &outPtr,
                &outLen,
                &errBuf,
                errBuf.count
            )
        }
        defer {
            if let outPtr {
                vipi_bergamot_free_string(outPtr)
            }
        }
        try checkStatus(status, errorBuffer: errBuf)
        guard let outPtr else {
            return ""
        }
        let data = Data(bytes: outPtr, count: outLen)
        return String(decoding: data, as: UTF8.self)
        #else
        throw BergamotNativeError.unsupported
        #endif
    }

    static func destroyModel(_ handle: UInt64) {
        #if !VIPI_NOTIFICATION_EXTENSION
        guard handle != 0 else { return }
        vipi_bergamot_destroy_model(handle)
        #endif
    }

    static func decompressZstd(
        from srcPath: String,
        to dstPath: String,
        maxOutputBytes: UInt64
    ) throws -> UInt64 {
        #if !VIPI_NOTIFICATION_EXTENSION
        var written: UInt64 = 0
        var errBuf = [CChar](repeating: 0, count: 512)
        let status: vipi_bergamot_status_t = srcPath.withCString { cSrc in
            dstPath.withCString { cDst in
                vipi_zstd_decompress_file(cSrc, cDst, maxOutputBytes, &written, &errBuf, errBuf.count)
            }
        }
        try checkStatus(status, errorBuffer: errBuf)
        return written
        #else
        throw BergamotNativeError.unsupported
        #endif
    }

    static func identifyCLD3(_ text: String, maxResults: Int = 5) -> [CLD3Hypothesis] {
        #if !VIPI_NOTIFICATION_EXTENSION
        let limit = max(1, min(maxResults, 10))
        let utf8 = Array(text.utf8)
        guard !utf8.isEmpty else { return [] }
        var results = [vipi_cld3_result_t](repeating: vipi_cld3_result_t(), count: limit)
        let count: Int32 = utf8.withUnsafeBufferPointer { buf in
            let rawPtr = UnsafeRawPointer(buf.baseAddress!).assumingMemoryBound(to: CChar.self)
            return results.withUnsafeMutableBufferPointer { outBuf in
                vipi_cld3_identify(rawPtr, utf8.count, Int32(limit), outBuf.baseAddress)
            }
        }
        guard count > 0 else { return [] }
        var mapped: [CLD3Hypothesis] = []
        mapped.reserveCapacity(Int(count))
        for i in 0..<Int(count) {
            let item = results[i]
            let tag = withUnsafeBytes(of: item.language) { raw -> String in
                let bytes = raw.prefix { $0 != 0 }
                return String(decoding: bytes, as: UTF8.self)
            }
            guard !tag.isEmpty, tag != "und" else { continue }
            mapped.append(
                CLD3Hypothesis(
                    language: tag,
                    probability: Double(item.probability),
                    proportion: Double(item.proportion),
                    isReliable: item.is_reliable
                ))
        }
        return mapped.sorted { $0.probability > $1.probability }
        #else
        return []
        #endif
    }

    #if !VIPI_NOTIFICATION_EXTENSION
    private static func checkStatus(_ status: vipi_bergamot_status_t, errorBuffer: [CChar]) throws {
        guard status != VIPI_BERGAMOT_OK else { return }
        let message = errorBuffer.withUnsafeBufferPointer { ptr -> String in
            let bytes = ptr.prefix { $0 != 0 }.map { UInt8(bitPattern: $0) }
            return String(decoding: bytes, as: UTF8.self)
        }
        switch status {
        case VIPI_BERGAMOT_ERR_INVALID_ARG:
            throw BergamotNativeError.invalidArgument(message)
        case VIPI_BERGAMOT_ERR_IO:
            throw BergamotNativeError.ioError(message)
        case VIPI_BERGAMOT_ERR_CORRUPT:
            throw BergamotNativeError.corruptData(message)
        case VIPI_BERGAMOT_ERR_LIMIT_EXCEEDED:
            throw BergamotNativeError.limitExceeded(message)
        case VIPI_BERGAMOT_ERR_NOT_FOUND:
            throw BergamotNativeError.notFound(message)
        default:
            throw BergamotNativeError.internalFailure(message)
        }
    }

    private static func withOptionalCString<R>(_ value: String?, _ body: (UnsafePointer<CChar>?) -> R) -> R {
        guard let value, !value.isEmpty else { return body(nil) }
        return value.withCString { body($0) }
    }

    private static func withCStringArray<R>(
        _ strings: [String],
        _ body: (UnsafePointer<UnsafePointer<CChar>?>) -> R
    ) -> R {
        let duplicated = strings.map { strdup($0) }
        defer { for ptr in duplicated { free(ptr) } }
        let constPtrs: [UnsafePointer<CChar>?] = duplicated.map { UnsafePointer($0) }
        return constPtrs.withUnsafeBufferPointer { buf in
            body(buf.baseAddress!)
        }
    }
    #endif
}
