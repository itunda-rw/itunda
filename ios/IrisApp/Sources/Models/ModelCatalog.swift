import Foundation

struct ModelDescriptor: Identifiable, Sendable {
    let id: String
    let displayName: String
    let description: String
    let fileName: String
    let sizeBytes: Int64
    let sha256: String
    let minimumRAMBytes: Int64
    let supportedLanguages: Set<String>
    let sourceURL: String
    let sourceHost: String
    let licenseURL: String
    let licenseName: String
}

/// No downloadable model is advertised until its source and checksum are reviewed.
protocol ModelCatalog: Sendable {
    func availableModels() -> [ModelDescriptor]
}

struct EmptyModelCatalog: ModelCatalog {
    func availableModels() -> [ModelDescriptor] { [] }
}
