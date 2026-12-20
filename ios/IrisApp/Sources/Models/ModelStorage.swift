import CryptoKit
import Foundation

struct InstalledModel: Sendable {
    let id: String
    let fileURL: URL
    let sizeBytes: Int64
    let sha256: String
}

enum ModelStorageError: LocalizedError {
    case missingFile
    case sizeMismatch
    case checksumMismatch
    case cannotFinalize

    var errorDescription: String? {
        switch self {
        case .missingFile: return "The model file is missing."
        case .sizeMismatch: return "The model size does not match the catalog."
        case .checksumMismatch: return "Model checksum verification failed."
        case .cannotFinalize: return "Could not finalize model installation."
        }
    }
}

/// Local-only model storage. It does not download files or contact a server.
struct ModelStorage: Sendable {
    private let directory: URL

    init(applicationSupportDirectory: URL? = nil) throws {
        let base = applicationSupportDirectory ??
            FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        directory = base.appendingPathComponent("Iris/Models", isDirectory: true)
        try FileManager.default.createDirectory(
            at: directory,
            withIntermediateDirectories: true
        )
    }

    func availableBytes() throws -> Int64 {
        let values = try directory.resourceValues(forKeys: [.volumeAvailableCapacityForImportantUsageKey])
        return Int64(values.volumeAvailableCapacityForImportantUsage ?? 0)
    }

    func partialFile(for model: ModelDescriptor) throws -> URL {
        guard model.fileName.range(of: "^[A-Za-z0-9._-]+$", options: .regularExpression) != nil else {
            throw ModelDownloadError.invalidMetadata
        }
        return directory.appendingPathComponent("\(model.fileName).part")
    }

    func findInstalled(_ model: ModelDescriptor) throws -> InstalledModel? {
        let url = directory.appendingPathComponent(model.fileName)
        guard FileManager.default.fileExists(atPath: url.path) else { return nil }
        let values = try url.resourceValues(forKeys: [.fileSizeKey])
        guard Int64(values.fileSize ?? 0) == model.sizeBytes else { return nil }
        let digest = try Self.sha256(url)
        guard digest.caseInsensitiveCompare(model.sha256) == .orderedSame else { return nil }
        return InstalledModel(id: model.id, fileURL: url, sizeBytes: model.sizeBytes, sha256: digest)
    }

    func verifyAndPromote(_ model: ModelDescriptor, temporaryFile: URL) throws -> InstalledModel {
        guard FileManager.default.fileExists(atPath: temporaryFile.path) else {
            throw ModelStorageError.missingFile
        }
        let values = try temporaryFile.resourceValues(forKeys: [.fileSizeKey])
        guard Int64(values.fileSize ?? 0) == model.sizeBytes else {
            throw ModelStorageError.sizeMismatch
        }
        let digest = try Self.sha256(temporaryFile)
        guard digest.caseInsensitiveCompare(model.sha256) == .orderedSame else {
            throw ModelStorageError.checksumMismatch
        }

        let destination = directory.appendingPathComponent(model.fileName)
        let staging = directory.appendingPathComponent("\(model.fileName).verified")
        try? FileManager.default.removeItem(at: staging)
        try FileManager.default.copyItem(at: temporaryFile, to: staging)
        do {
            if FileManager.default.fileExists(atPath: destination.path) {
                _ = try FileManager.default.replaceItemAt(destination, withItemAt: staging)
            } else {
                try FileManager.default.moveItem(at: staging, to: destination)
            }
        } catch {
            throw ModelStorageError.cannotFinalize
        }
        return InstalledModel(id: model.id, fileURL: destination, sizeBytes: model.sizeBytes, sha256: digest)
    }

    func delete(_ model: ModelDescriptor) throws {
        let url = directory.appendingPathComponent(model.fileName)
        if FileManager.default.fileExists(atPath: url.path) {
            try FileManager.default.removeItem(at: url)
        }
    }

    private static func sha256(_ url: URL) throws -> String {
        let handle = try FileHandle(forReadingFrom: url)
        defer { try? handle.close() }
        var hasher = SHA256()
        while autoreleasepool(invoking: {
            let data = handle.readData(ofLength: 1024 * 1024)
            if data.isEmpty { return false }
            hasher.update(data: data)
            return true
        }) {}
        return hasher.finalize().map { String(format: "%02x", $0) }.joined()
    }
}
