import CryptoKit
import Foundation
import Security

struct StoredConversationMessage: Codable, Identifiable, Sendable, Equatable {
    let id: UUID
    let role: String
    let content: String
    let createdAt: Date

    init(id: UUID = UUID(), role: String, content: String, createdAt: Date = Date()) {
        self.id = id
        self.role = role
        self.content = content
        self.createdAt = createdAt
    }
}

enum LocalConversationStoreError: LocalizedError {
    case keychain(OSStatus)
    case invalidEncryptedFile

    var errorDescription: String? {
        switch self {
        case .keychain(let status): return "Could not access the local encryption key (\(status))."
        case .invalidEncryptedFile: return "The encrypted conversation file is invalid."
        }
    }
}

actor LocalConversationStore {
    private let fileURL: URL
    private let keyTag: String
    private let fileWriter: @Sendable (Data, URL) throws -> Void

    init(
        applicationSupportDirectory: URL? = nil,
        keyTag: String = "rw.itunda.iris.local-conversations.v1",
        fileWriter: @escaping @Sendable (Data, URL) throws -> Void = { data, url in
            try data.write(to: url, options: [.atomic, .completeFileProtection])
        }
    ) throws {
        let base = applicationSupportDirectory ?? FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        let directory = base.appendingPathComponent("Iris/Private", isDirectory: true)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        fileURL = directory.appendingPathComponent("conversations.enc")
        self.keyTag = keyTag
        self.fileWriter = fileWriter
    }

    func load() throws -> [StoredConversationMessage] {
        guard FileManager.default.fileExists(atPath: fileURL.path) else { return [] }
        let data = try Data(contentsOf: fileURL)
        let magic = Data([0x49, 0x52, 0x49, 0x53, 0x01])
        guard data.count > magic.count, data.prefix(magic.count) == magic else { throw LocalConversationStoreError.invalidEncryptedFile }
        let box = try AES.GCM.SealedBox(combined: Data(data.dropFirst(magic.count)))
        let plaintext = try AES.GCM.open(box, using: key(createIfMissing: false), authenticating: magic)
        return try JSONDecoder().decode([StoredConversationMessage].self, from: plaintext)
    }

    func append(_ message: StoredConversationMessage) throws -> [StoredConversationMessage] {
        let updated = try load() + [message]
        try replace(updated)
        return updated
    }

    func replace(_ messages: [StoredConversationMessage]) throws {
        let magic = Data([0x49, 0x52, 0x49, 0x53, 0x01])
        let plaintext = try JSONEncoder().encode(messages)
        let box = try AES.GCM.seal(plaintext, using: key(createIfMissing: true), authenticating: magic)
        guard let combined = box.combined else { throw LocalConversationStoreError.invalidEncryptedFile }
        var output = magic
        output.append(combined)
        try fileWriter(output, fileURL)
    }

    func clear() throws {
        if FileManager.default.fileExists(atPath: fileURL.path) { try FileManager.default.removeItem(at: fileURL) }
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
        guard status == errSecItemNotFound else { throw LocalConversationStoreError.keychain(status) }
        guard createIfMissing else { throw LocalConversationStoreError.keychain(errSecItemNotFound) }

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
            guard retryStatus == errSecSuccess, let data = existing as? Data else { throw LocalConversationStoreError.keychain(retryStatus) }
            return SymmetricKey(data: data)
        }
        throw LocalConversationStoreError.keychain(addStatus)
    }
}
