import Foundation

/// Reject redirects before URLSession follows them. Checking only the final response
/// would be too late because the redirected server may already have supplied the bytes.
private final class ModelDownloadRedirectBlocker: NSObject, URLSessionTaskDelegate, @unchecked Sendable {
    func urlSession(
        _ session: URLSession,
        task: URLSessionTask,
        willPerformHTTPRedirection response: HTTPURLResponse,
        newRequest request: URLRequest,
        completionHandler: @escaping (URLRequest?) -> Void
    ) {
        completionHandler(nil)
    }
}

struct ModelDownloadProgress: Sendable {
    let receivedBytes: Int64
    let totalBytes: Int64
    var fraction: Double {
        guard totalBytes > 0 else { return 0 }
        return min(1, max(0, Double(receivedBytes) / Double(totalBytes)))
    }
}

enum ModelDownloadError: LocalizedError {
    case invalidSource
    case invalidMetadata
    case insufficientStorage
    case invalidResponse
    case unexpectedLength
    case incomplete
    case tooLarge

    var errorDescription: String? {
        switch self {
        case .invalidSource: return "The model source is not approved."
        case .invalidMetadata: return "Model metadata is invalid."
        case .insufficientStorage: return "Not enough free storage for this model."
        case .invalidResponse: return "The model server returned an invalid response."
        case .unexpectedLength: return "The model server returned an unexpected content length."
        case .incomplete: return "The model download is incomplete."
        case .tooLarge: return "The downloaded model exceeds its expected size."
        }
    }
}

/// Resumable HTTPS range downloader. It stores partial bytes in app-private model storage.
struct ModelDownloader: Sendable {
    let storage: ModelStorage

    func downloadAndInstall(
        _ model: ModelDescriptor,
        licenseAccepted: Bool,
        progress: @escaping @Sendable (ModelDownloadProgress) -> Void = { _ in }
    ) async throws -> InstalledModel {
        guard licenseAccepted else { throw ModelDownloadError.invalidSource }
        guard let source = URL(string: model.sourceURL),
              source.scheme == "https",
              source.host?.lowercased() == model.sourceHost.lowercased(),
              model.licenseURL.hasPrefix("https://") else {
            throw ModelDownloadError.invalidSource
        }
        guard model.fileName.range(of: "^[A-Za-z0-9._-]+$", options: .regularExpression) != nil,
              model.sizeBytes > 0,
              model.sha256.range(of: "^[A-Fa-f0-9]{64}$", options: .regularExpression) != nil else {
            throw ModelDownloadError.invalidMetadata
        }
        guard try storage.availableBytes() >= model.sizeBytes + 64 * 1024 * 1024 else {
            throw ModelDownloadError.insufficientStorage
        }

        let partial = try storage.partialFile(for: model)
        var offset = Int64((try? partial.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0)
        guard offset <= model.sizeBytes else {
            try? FileManager.default.removeItem(at: partial)
            offset = 0
        }

        var request = URLRequest(url: source)
        request.timeoutInterval = 60
        request.setValue("identity", forHTTPHeaderField: "Accept-Encoding")
        if offset > 0 { request.setValue("bytes=\(offset)-", forHTTPHeaderField: "Range") }

        let session = URLSession(
            configuration: .ephemeral,
            delegate: ModelDownloadRedirectBlocker(),
            delegateQueue: nil
        )
        defer { session.invalidateAndCancel() }

        var (bytes, response) = try await session.bytes(for: request)
        guard let http = response as? HTTPURLResponse else { throw ModelDownloadError.invalidResponse }
        if offset > 0 && http.statusCode != 206 {
            try? FileManager.default.removeItem(at: partial)
            offset = 0
            request.setValue(nil, forHTTPHeaderField: "Range")
            (bytes, response) = try await session.bytes(for: request)
        }
        guard let finalHTTP = response as? HTTPURLResponse,
              finalHTTP.url?.host?.lowercased() == model.sourceHost.lowercased(),
              finalHTTP.statusCode == (offset > 0 ? 206 : 200) else {
            throw ModelDownloadError.invalidResponse
        }
        if offset > 0 {
            guard let range = finalHTTP.value(forHTTPHeaderField: "Content-Range"),
                  isValidModelContentRange(range, offset: offset, total: model.sizeBytes) else {
                throw ModelDownloadError.invalidResponse
            }
        }
        if let contentLength = finalHTTP.value(forHTTPHeaderField: "Content-Length"),
           let declared = Int64(contentLength),
           declared != model.sizeBytes - offset {
            throw ModelDownloadError.unexpectedLength
        }

        if !FileManager.default.fileExists(atPath: partial.path) {
            FileManager.default.createFile(atPath: partial.path, contents: nil)
        }
        let handle = try FileHandle(forWritingTo: partial)
        defer { try? handle.close() }
        try handle.seekToEnd()
        var received = offset
        var buffer = Data()
        buffer.reserveCapacity(64 * 1024)

        for try await byte in bytes {
            try Task.checkCancellation()
            received += 1
            guard received <= model.sizeBytes else { throw ModelDownloadError.tooLarge }
            buffer.append(byte)
            if buffer.count >= 64 * 1024 {
                try handle.write(contentsOf: buffer)
                buffer.removeAll(keepingCapacity: true)
                progress(ModelDownloadProgress(receivedBytes: received, totalBytes: model.sizeBytes))
            }
        }
        if !buffer.isEmpty { try handle.write(contentsOf: buffer) }
        try handle.synchronize()
        guard received == model.sizeBytes else { throw ModelDownloadError.incomplete }

        let installed = try storage.verifyAndPromote(model, temporaryFile: partial)
        try? FileManager.default.removeItem(at: partial)
        progress(ModelDownloadProgress(receivedBytes: model.sizeBytes, totalBytes: model.sizeBytes))
        return installed
    }

}

func isValidModelContentRange(_ value: String, offset: Int64, total: Int64) -> Bool {
    guard offset >= 0, total > 0, offset < total else { return false }
    let fields = value.trimmingCharacters(in: .whitespacesAndNewlines).components(separatedBy: " ")
    guard fields.count == 2, fields[0] == "bytes" else { return false }
    let rangeAndTotal = fields[1].components(separatedBy: "/")
    guard rangeAndTotal.count == 2, let declaredTotal = Int64(rangeAndTotal[1]) else { return false }
    let bounds = rangeAndTotal[0].components(separatedBy: "-")
    guard bounds.count == 2, let start = Int64(bounds[0]), let end = Int64(bounds[1]) else { return false }
    return start == offset && end == total - 1 && declaredTotal == total
}}
