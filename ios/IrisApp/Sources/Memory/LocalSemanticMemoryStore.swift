import CryptoKit
import Foundation
import Security

struct SavedMemory: Codable, Identifiable, Sendable, Equatable {
    let id: UUID
    let category: String
    let content: String
    let createdAt: Date
    let updatedAt: Date
    let useForPersonalization: Bool

    init(
        id: UUID = UUID(),
        category: String,
        content: String,
        createdAt: Date = Date(),
        updatedAt: Date = Date(),
        useForPersonalization: Bool = true
    ) {
        self.id = id
        self.category = category
        self.content = content
        self.createdAt = createdAt
        self.updatedAt = updatedAt
        self.useForPersonalization = useForPersonalization
    }

    private enum CodingKeys: String, CodingKey {
        case id, category, content, createdAt, updatedAt, useForPersonalization
    }

    init(from decoder: Decoder) throws {
        let values = try decoder.container(keyedBy: CodingKeys.self)
        id = try values.decode(UUID.self, forKey: .id)
        category = try values.decode(String.self, forKey: .category)
        content = try values.decode(String.self, forKey: .content)
        createdAt = try values.decode(Date.self, forKey: .createdAt)
        updatedAt = try values.decode(Date.self, forKey: .updatedAt)
        useForPersonalization = try values.decodeIfPresent(Bool.self, forKey: .useForPersonalization) ?? true
    }
}

enum SemanticMemoryRules {
    static let categories: Set<String> = ["profile", "preference", "goal", "relationship", "other"]

    static func validate(_ memory: SavedMemory) throws {
        guard categories.contains(memory.category) else {
            throw SemanticMemoryError.invalidCategory
        }
        let trimmed = memory.content.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, memory.content.count <= 500 else {
            throw SemanticMemoryError.invalidContent
        }
        guard memory.updatedAt >= memory.createdAt else {
            throw SemanticMemoryError.invalidTimestamp
        }
    }
}

enum SemanticMemoryError: LocalizedError, Equatable {
    case invalidCategory
    case invalidContent
    case invalidTimestamp
    case invalidEncryptedFile
    case keychain(OSStatus)

    var errorDescription: String? {
        switch self {
        case .invalidCategory: return "Choose a supported memory category."
        case .invalidContent: return "Memory must contain 1–500 characters."
        case .invalidTimestamp: return "Invalid memory timestamps."
        case .invalidEncryptedFile: return "The encrypted semantic memory file is invalid."
        case .keychain(let status): return "Could not access the semantic memory key (\(status))."
        }
    }
}

/** Separate encrypted file and Keychain key; only explicit user save/edit/delete actions call this store. */
actor LocalSemanticMemoryStore {
    private let fileURL: URL
    private let keyTag: String
    private let fileWriter: @Sendable (Data, URL) throws -> Void

    init(
        applicationSupportDirectory: URL? = nil,
        keyTag: String = "rw.itunda.iris.semantic-memories.v1",
        fileWriter: @escaping @Sendable (Data, URL) throws -> Void = { data, url in
            try data.write(to: url, options: [.atomic, .completeFileProtection])
        }
    ) throws {
        let base = applicationSupportDirectory ?? FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        let directory = base.appendingPathComponent("Iris/Private", isDirectory: true)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        fileURL = directory.appendingPathComponent("semantic-memories.enc")
        self.keyTag = keyTag
        self.fileWriter = fileWriter
    }

    func list() throws -> [SavedMemory] {
        guard FileManager.default.fileExists(atPath: fileURL.path) else { return [] }
        let data = try Data(contentsOf: fileURL)
        let magic = Data([0x49, 0x52, 0x4D, 0x45, 0x01])
        guard data.count > magic.count, data.prefix(magic.count) == magic else {
            throw SemanticMemoryError.invalidEncryptedFile
        }
        let box = try AES.GCM.SealedBox(combined: Data(data.dropFirst(magic.count)))
        let plaintext = try AES.GCM.open(box, using: key(createIfMissing: false), authenticating: magic)
        let memories = try JSONDecoder().decode([SavedMemory].self, from: plaintext)
        for memory in memories {
            try SemanticMemoryRules.validate(memory)
        }
        return memories.sorted { $0.updatedAt > $1.updatedAt }
    }

    func save(_ memory: SavedMemory) throws -> [SavedMemory] {
        try SemanticMemoryRules.validate(memory)
        let current = try list()
        let updated = (current.filter { $0.id != memory.id } + [memory])
            .sorted { $0.updatedAt > $1.updatedAt }
        try write(updated)
        return updated
    }

    func delete(_ id: UUID) throws -> [SavedMemory] {
        let current = try list()
        let updated = current.filter { $0.id != id }
        try write(updated)
        return updated
    }

    func clear() throws {
        if FileManager.default.fileExists(atPath: fileURL.path) {
            try FileManager.default.removeItem(at: fileURL)
        }
    }

    private func write(_ memories: [SavedMemory]) throws {
        let magic = Data([0x49, 0x52, 0x4D, 0x45, 0x01])
        let plaintext = try JSONEncoder().encode(memories)
        let box = try AES.GCM.seal(plaintext, using: key(createIfMissing: true), authenticating: magic)
        guard let combined = box.combined else { throw SemanticMemoryError.invalidEncryptedFile }
        var output = magic
        output.append(combined)
        try fileWriter(output, fileURL)
    }

    private func key(createIfMissing: Bool) throws -> SymmetricKey {
        let baseQuery: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: "rw.itunda.iris",
            kSecAttrAccount as String: keyTag,
        ]
        var readQuery = baseQuery
        readQuery[kSecReturnData as String] = true
        readQuery[kSecMatchLimit as String] = kSecMatchLimitOne
        var result: CFTypeRef?
        let status = SecItemCopyMatching(readQuery as CFDictionary, &result)
        if status == errSecSuccess, let data = result as? Data { return SymmetricKey(data: data) }
        guard status == errSecItemNotFound else { throw SemanticMemoryError.keychain(status) }
        guard createIfMissing else { throw SemanticMemoryError.keychain(errSecItemNotFound) }

        let newKey = SymmetricKey(size: .bits256)
        let keyData = newKey.withUnsafeBytes { Data($0) }
        var addQuery = baseQuery
        addQuery[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        addQuery[kSecValueData as String] = keyData
        let addStatus = SecItemAdd(addQuery as CFDictionary, nil)
        if addStatus == errSecSuccess { return newKey }
        if addStatus == errSecDuplicateItem {
            var existing: CFTypeRef?
            let retryStatus = SecItemCopyMatching(readQuery as CFDictionary, &existing)
            guard retryStatus == errSecSuccess, let data = existing as? Data else {
                throw SemanticMemoryError.keychain(retryStatus)
            }
            return SymmetricKey(data: data)
        }
        throw SemanticMemoryError.keychain(addStatus)
    }
}
