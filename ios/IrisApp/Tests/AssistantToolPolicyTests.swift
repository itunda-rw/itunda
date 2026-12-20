import XCTest
import Security
@testable import IrisApp

final class AssistantToolPolicyTests: XCTestCase {
    private let now = Date(timeIntervalSince1970: 1_700_000_000)

    func testRejectsUnknownTools() {
        let result = AssistantToolPolicy.evaluate(
            AssistantToolRequest(name: "payment.transfer", arguments: [:]),
            now: now
        )
        if case .denied = result { } else { XCTFail("Unknown tools must be denied.") }
    }

    func testRejectsMissingOrExtraArguments() {
        let missing = AssistantToolPolicy.evaluate(
            AssistantToolRequest(name: AssistantToolPolicy.createReminder, arguments: ["title": "Call"]),
            now: now
        )
        let extra = AssistantToolPolicy.evaluate(
            AssistantToolRequest(name: AssistantToolPolicy.createReminder, arguments: [
                "title": "Call", "dueAt": "2099-01-01T00:00:00Z", "amount": "10"
            ]),
            now: now
        )
        if case .denied = missing { } else { XCTFail("Missing fields must be denied.") }
        if case .denied = extra { } else { XCTFail("Extra fields must be denied.") }
    }

    func testRejectsBlankAndOversizedTitles() {
        for title in ["  ", String(repeating: "x", count: 121)] {
            let result = AssistantToolPolicy.evaluate(
                AssistantToolRequest(name: AssistantToolPolicy.createReminder, arguments: [
                    "title": title, "dueAt": "2099-01-01T00:00:00Z"
                ]),
                now: now
            )
            if case .denied = result { } else { XCTFail("Invalid title must be denied.") }
        }
    }

    func testRejectsInvalidAndPastTimes() {
        for date in ["tomorrow", "2000-01-01T00:00:00Z"] {
            let result = AssistantToolPolicy.evaluate(
                AssistantToolRequest(name: AssistantToolPolicy.createReminder, arguments: [
                    "title": "Call", "dueAt": date
                ]),
                now: now
            )
            if case .denied = result { } else { XCTFail("Invalid or past time must be denied.") }
        }
    }

    func testValidReminderRequiresConfirmation() {
        let result = AssistantToolPolicy.evaluate(
            AssistantToolRequest(name: AssistantToolPolicy.createReminder, arguments: [
                "title": "  Call home  ", "dueAt": "2099-01-01T00:00:00Z"
            ]),
            now: now
        )
        if case .requiresConfirmation(let action) = result {
            XCTAssertEqual(action.title, "Call home")
        } else {
            XCTFail("A valid reminder should be prepared, not executed.")
        }
    }
}

final class ReminderScheduleRulesTests: XCTestCase {
    private let now = Date(timeIntervalSince1970: 1_700_000_000)

    func testRequiresExplicitConfirmation() {
        XCTAssertThrowsError(
            try ReminderScheduleRules.validate(
                PreparedReminder(title: "Call home", dueAt: Date(timeIntervalSince1970: 4_070_908_800)),
                userConfirmed: false,
                now: now
            )
        ) { error in
            XCTAssertEqual(error as? ReminderSchedulingError, .confirmationRequired)
        }
    }

    func testRejectsBlankAndOversizedTitles() {
        for title in ["  ", String(repeating: "x", count: 121)] {
            XCTAssertThrowsError(
                try ReminderScheduleRules.validate(
                    PreparedReminder(title: title, dueAt: Date(timeIntervalSince1970: 4_070_908_800)),
                    userConfirmed: true,
                    now: now
                )
            ) { error in
                XCTAssertEqual(error as? ReminderSchedulingError, .invalidTitle)
            }
        }
    }

    func testRejectsPastAndAcceptsFutureTimes() {
        XCTAssertThrowsError(
            try ReminderScheduleRules.validate(
                PreparedReminder(title: "Call", dueAt: Date(timeIntervalSince1970: 1_600_000_000)),
                userConfirmed: true,
                now: now
            )
        ) { error in
            XCTAssertEqual(error as? ReminderSchedulingError, .invalidDate)
        }

        XCTAssertNoThrow(
            try ReminderScheduleRules.validate(
                PreparedReminder(title: "Call", dueAt: Date(timeIntervalSince1970: 4_070_908_800)),
                userConfirmed: true,
                now: now
            )
        )
    }
}


final class LocalReminderSchedulerTests: XCTestCase {
    func testPermissionDenialDoesNotCreateNotification() async {
        let backend = FakeReminderNotificationBackend()
        backend.allowed = false
        backend.requestResult = false
        let store = FakeReminderRecordStore()
        let scheduler = LocalReminderScheduler(backend: backend, store: store)

        do {
            _ = try await scheduler.schedule(futureReminder(), userConfirmed: true)
            XCTFail("Expected permission denial.")
        } catch {
            XCTAssertEqual(error as? ReminderSchedulingError, .permissionDenied)
        }
        XCTAssertTrue(backend.added.isEmpty)
        XCTAssertTrue(store.records.isEmpty)
    }

    func testStoreFailureRollsBackNewNotification() async {
        let backend = FakeReminderNotificationBackend()
        let store = FakeReminderRecordStore()
        store.failSave = true
        let scheduler = LocalReminderScheduler(backend: backend, store: store)

        do {
            _ = try await scheduler.schedule(futureReminder(), userConfirmed: true)
            XCTFail("Expected persistence failure.")
        } catch { }
        XCTAssertEqual(backend.added.count, 1)
        XCTAssertEqual(backend.removedPending, backend.added)
    }

    func testRescheduleKeepsOldReminderWhenReplacementPersistenceFails() async {
        let oldID = UUID()
        let backend = FakeReminderNotificationBackend()
        let store = FakeReminderRecordStore()
        store.records = [ReminderRecord(id: oldID, title: "Old", dueAt: Date(timeIntervalSince1970: 4_000_000_000))]
        store.failSave = true
        let scheduler = LocalReminderScheduler(backend: backend, store: store)

        do {
            _ = try await scheduler.reschedule(oldID, with: futureReminder(), userConfirmed: true)
            XCTFail("Expected persistence failure.")
        } catch { }
        XCTAssertEqual(store.records.map(\.id), [oldID])
        XCTAssertEqual(backend.added.count, 1)
        XCTAssertEqual(backend.removedPending, backend.added)
    }

    func testFailedReplacementNotificationLeavesOldReminderIntact() async {
        let oldID = UUID()
        let backend = FakeReminderNotificationBackend()
        backend.failAdd = true
        let store = FakeReminderRecordStore()
        store.records = [ReminderRecord(id: oldID, title: "Old", dueAt: Date(timeIntervalSince1970: 4_000_000_000))]
        let scheduler = LocalReminderScheduler(backend: backend, store: store)

        do {
            _ = try await scheduler.reschedule(oldID, with: futureReminder(), userConfirmed: true)
            XCTFail("Expected notification registration failure.")
        } catch { }
        XCTAssertEqual(store.records.map(\.id), [oldID])
        XCTAssertTrue(backend.removedPending.isEmpty)
    }

    func testCancelPersistsRemovalBeforeRemovingNotification() async throws {
        let id = UUID()
        let backend = FakeReminderNotificationBackend()
        let store = FakeReminderRecordStore()
        store.records = [ReminderRecord(id: id, title: "Old", dueAt: Date(timeIntervalSince1970: 4_000_000_000))]
        let scheduler = LocalReminderScheduler(backend: backend, store: store)

        try await scheduler.cancel(id)
        XCTAssertTrue(store.records.isEmpty)
        XCTAssertEqual(backend.removedPending, [id])
        XCTAssertEqual(backend.removedDelivered, [id])
    }

    func testCancelPersistenceFailureKeepsNotificationIntact() async {
        let id = UUID()
        let backend = FakeReminderNotificationBackend()
        let store = FakeReminderRecordStore()
        store.records = [ReminderRecord(id: id, title: "Old", dueAt: Date(timeIntervalSince1970: 4_000_000_000))]
        store.failSave = true
        let scheduler = LocalReminderScheduler(backend: backend, store: store)

        do {
            try await scheduler.cancel(id)
            XCTFail("Expected persistence failure.")
        } catch { }
        XCTAssertEqual(store.records.map(\.id), [id])
        XCTAssertTrue(backend.removedPending.isEmpty)
        XCTAssertTrue(backend.removedDelivered.isEmpty)
    }

    private func futureReminder() -> PreparedReminder {
        PreparedReminder(title: "Call home", dueAt: Date(timeIntervalSinceNow: 86_400))
    }

    private final class FakeReminderRecordStore: ReminderRecordStore, @unchecked Sendable {
        var records: [ReminderRecord] = []
        var failSave = false
        func load() throws -> [ReminderRecord] { records }
        func save(_ records: [ReminderRecord]) throws {
            if failSave { throw ReminderSchedulingError.invalidDate }
            self.records = records
        }
    }

    private final class FakeReminderNotificationBackend: ReminderSchedulerBackend, @unchecked Sendable {
        var allowed = true
        var requestResult = true
        var failAdd = false
        var added: [UUID] = []
        var removedPending: [UUID] = []
        var removedDelivered: [UUID] = []
        func authorizationGranted() async -> Bool { allowed }
        func requestAuthorization() async throws -> Bool { requestResult }
        func add(_ reminder: PreparedReminder, id: UUID) async throws {
            if failAdd { throw ReminderSchedulingError.invalidDate }
            added.append(id)
        }
        func removePending(_ id: UUID) async { removedPending.append(id) }
        func removeDelivered(_ id: UUID) async { removedDelivered.append(id) }
    }
}


final class LocalConversationStoreTests: XCTestCase {
    func testEncryptedHistoryRoundTripsAndAppends() async throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        let keyTag = "rw.itunda.iris.tests.\(UUID().uuidString)"
        defer {
            try? FileManager.default.removeItem(at: directory)
            deleteKey(keyTag)
        }
        let store = try LocalConversationStore(applicationSupportDirectory: directory, keyTag: keyTag)
        let first = StoredConversationMessage(role: "user", content: "Hello", createdAt: Date(timeIntervalSince1970: 100))
        let second = StoredConversationMessage(role: "assistant", content: "Hi", createdAt: Date(timeIntervalSince1970: 200))

        try await store.replace([first])
        let appended = try await store.append(second)
        XCTAssertEqual(appended, [first, second])
        let restored = try await store.load()
        XCTAssertEqual(restored, [first, second])
        let file = directory.appendingPathComponent("Iris/Private/conversations.enc")
        XCTAssertTrue(FileManager.default.fileExists(atPath: file.path))
    }

    func testTamperedCiphertextIsRejected() async throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        let keyTag = "rw.itunda.iris.tests.\(UUID().uuidString)"
        defer {
            try? FileManager.default.removeItem(at: directory)
            deleteKey(keyTag)
        }
        let store = try LocalConversationStore(applicationSupportDirectory: directory, keyTag: keyTag)
        try await store.replace([StoredConversationMessage(role: "user", content: "Secret")])
        let file = directory.appendingPathComponent("Iris/Private/conversations.enc")
        var bytes = try Data(contentsOf: file)
        bytes[bytes.index(before: bytes.endIndex)] ^= 0x01
        try bytes.write(to: file, options: [.atomic])

        do {
            _ = try await store.load()
            XCTFail("Tampered ciphertext must not be accepted.")
        } catch { }
    }

    func testMissingKeyFailsClosedAndPreservesCiphertext() async throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        let keyTag = "rw.itunda.iris.tests.\(UUID().uuidString)"
        defer { try? FileManager.default.removeItem(at: directory) }
        let store = try LocalConversationStore(applicationSupportDirectory: directory, keyTag: keyTag)
        try await store.replace([StoredConversationMessage(role: "user", content: "Keep me")])
        let file = directory.appendingPathComponent("Iris/Private/conversations.enc")
        let original = try Data(contentsOf: file)
        deleteKey(keyTag)

        do {
            _ = try await store.load()
            XCTFail("A missing encryption key must not be recreated for existing ciphertext.")
        } catch { }
        XCTAssertEqual(try Data(contentsOf: file), original)
    }


    func testConcurrentAppendsPreserveEveryMessage() async throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        let keyTag = "rw.itunda.iris.tests.\(UUID().uuidString)"
        defer {
            try? FileManager.default.removeItem(at: directory)
            deleteKey(keyTag)
        }
        let store = try LocalConversationStore(applicationSupportDirectory: directory, keyTag: keyTag)
        let messages = (1...40).map { index in
            StoredConversationMessage(role: "user", content: "Message \(index)", createdAt: Date(timeIntervalSince1970: TimeInterval(index)))
        }

        try await withThrowingTaskGroup(of: Void.self) { group in
            for message in messages {
                group.addTask {
                    _ = try await store.append(message)
                }
            }
            try await group.waitForAll()
        }

        let restored = try await store.load()
        XCTAssertEqual(restored.count, messages.count)
        XCTAssertEqual(Set(restored.map(\.id)), Set(messages.map(\.id)))
    }


    func testFailedAtomicWritePreservesPreviousEncryptedHistory() async throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        let keyTag = "rw.itunda.iris.tests.\(UUID().uuidString)"
        defer {
            try? FileManager.default.removeItem(at: directory)
            deleteKey(keyTag)
        }
        let originalStore = try LocalConversationStore(applicationSupportDirectory: directory, keyTag: keyTag)
        let original = StoredConversationMessage(role: "user", content: "Original", createdAt: Date(timeIntervalSince1970: 100))
        try await originalStore.replace([original])
        let file = directory.appendingPathComponent("Iris/Private/conversations.enc")
        let before = try Data(contentsOf: file)

        let failingStore = try LocalConversationStore(
            applicationSupportDirectory: directory,
            keyTag: keyTag,
            fileWriter: { _, _ in throw CocoaError(.fileWriteUnknown) }
        )
        do {
            try await failingStore.replace([StoredConversationMessage(role: "user", content: "Replacement")])
            XCTFail("A failed atomic write must be surfaced.")
        } catch { }

        XCTAssertEqual(try Data(contentsOf: file), before)
        let restored = try await originalStore.load()
        XCTAssertEqual(restored, [original])
    }

    private func deleteKey(_ tag: String) {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: "rw.itunda.iris",
            kSecAttrAccount as String: tag,
        ]
        SecItemDelete(query as CFDictionary)
    }
}


final class LocalSemanticMemoryStoreTests: XCTestCase {
    func testSavesEditsListsAndDeletesSelectedMemory() async throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        let keyTag = "rw.itunda.iris.tests.semantic.\(UUID().uuidString)"
        defer {
            try? FileManager.default.removeItem(at: directory)
            deleteKey(keyTag)
        }
        let store = try LocalSemanticMemoryStore(applicationSupportDirectory: directory, keyTag: keyTag)
        let profile = SavedMemory(category: "profile", content: "Lives in Korea", createdAt: Date(timeIntervalSince1970: 100), updatedAt: Date(timeIntervalSince1970: 100))
        let preference = SavedMemory(category: "preference", content: "Prefers concise answers", createdAt: Date(timeIntervalSince1970: 110), updatedAt: Date(timeIntervalSince1970: 110))

        _ = try await store.save(profile)
        let afterPreference = try await store.save(preference)
        XCTAssertEqual(afterPreference.count, 2)
        let edited = SavedMemory(id: profile.id, category: profile.category, content: "Lives in Suwon", createdAt: profile.createdAt, updatedAt: Date(timeIntervalSince1970: 120))
        let afterEdit = try await store.save(edited)
        XCTAssertEqual(afterEdit.count, 2)
        let listed = try await store.list()
        XCTAssertEqual(listed.first(where: { $0.id == profile.id })?.content, "Lives in Suwon")
        let afterDelete = try await store.delete(profile.id)
        XCTAssertEqual(afterDelete, [preference])
        let finalList = try await store.list()
        XCTAssertEqual(finalList, [preference])
    }

    func testRejectsUnsupportedCategoryAndInvalidContent() {
        let invalid = [
            SavedMemory(category: "medical", content: "Sensitive"),
            SavedMemory(category: "profile", content: "  "),
            SavedMemory(category: "profile", content: String(repeating: "x", count: 501))
        ]
        for memory in invalid {
            XCTAssertThrowsError(try SemanticMemoryRules.validate(memory))
        }
    }

    func testMissingKeyFailsClosedAndPreservesEncryptedMemories() async throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        let keyTag = "rw.itunda.iris.tests.semantic.\(UUID().uuidString)"
        defer { try? FileManager.default.removeItem(at: directory) }
        let store = try LocalSemanticMemoryStore(applicationSupportDirectory: directory, keyTag: keyTag)
        try await store.save(SavedMemory(category: "goal", content: "Learn Japanese"))
        let file = directory.appendingPathComponent("Iris/Private/semantic-memories.enc")
        let before = try Data(contentsOf: file)
        deleteKey(keyTag)

        do {
            _ = try await store.list()
            XCTFail("A missing memory key must not be recreated when reading.")
        } catch { }
        XCTAssertEqual(try Data(contentsOf: file), before)
    }
    
    private func deleteKey(_ tag: String) {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: "rw.itunda.iris",
            kSecAttrAccount as String: tag,
        ]
        SecItemDelete(query as CFDictionary)
    }

}


final class LocalMemoryContextBuilderTests: XCTestCase {
    private func memory(_ content: String, category: String = "preference", updated: TimeInterval = 100) -> SavedMemory {
        let date = Date(timeIntervalSince1970: 50)
        return SavedMemory(
            category: category,
            content: content,
            createdAt: date,
            updatedAt: Date(timeIntervalSince1970: updated)
        )
    }

    func testReturnsOnlyRelevantApprovedMemoriesInRankOrder() {
        let memories = [
            memory("Prefers concise English explanations"),
            memory("Learning Japanese speaking", category: "goal"),
            memory("Lives in Korea", category: "profile")
        ]
        let context = LocalMemoryContextBuilder.build(query: "Help me practice Japanese speaking", memories: memories)
        XCTAssertNotNil(context)
        XCTAssertTrue(context?.contains("Learning Japanese speaking") == true)
        XCTAssertFalse(context?.contains("Prefers concise") == true)
        XCTAssertFalse(context?.contains("Lives in Korea") == true)
    }

    func testExcludesMemoriesTheUserOptedOutOf() {
        let memories = [
            SavedMemory(category: "goal", content: "Learn Japanese", useForPersonalization: false),
            SavedMemory(category: "goal", content: "Practice Japanese speaking")
        ]
        let context = LocalMemoryContextBuilder.build(query: "Japanese speaking", memories: memories)
        XCTAssertTrue(context?.contains("Practice Japanese speaking") == true)
        XCTAssertFalse(context?.contains("Learn Japanese") == true)
    }

    func testReturnsNilForUnmatchedOrEmptyQueries() {
        let memories = [memory("Learn Japanese", category: "goal")]
        XCTAssertNil(LocalMemoryContextBuilder.build(query: "weather tomorrow", memories: memories))
        XCTAssertNil(LocalMemoryContextBuilder.build(query: "   ", memories: memories))
    }

    func testEnforcesMemoryCountAndCharacterLimits() {
        let memories = (1...8).map { memory("Japanese speaking practice \\($0)", updated: Double($0)) }
        let context = LocalMemoryContextBuilder.build(
            query: "Japanese speaking practice",
            memories: memories,
            maxMemories: 2,
            maxCharacters: 180
        )
        XCTAssertNotNil(context)
        XCTAssertLessThanOrEqual(context!.components(separatedBy: "\n").count, 3)
        XCTAssertLessThanOrEqual(context!.count, 180)
        XCTAssertNil(LocalMemoryContextBuilder.build(query: "Japanese", memories: memories, maxMemories: 11))
    }
}


final class LocalMemoryGenerationRequestBuilderTests: XCTestCase {
    func testAddsRelevantMemoryToSystemMessageWithoutChangingConversationMessages() {
        let conversation = [
            ConversationMessage(role: .user, content: "Help me practice Japanese speaking")
        ]
        let memories = [
            SavedMemory(category: "goal", content: "Learning Japanese speaking"),
            SavedMemory(category: "profile", content: "Lives in Korea")
        ]
        let request = LocalMemoryGenerationRequestBuilder.build(conversation: conversation, savedMemories: memories)
        XCTAssertEqual(request.messages.count, 2)
        XCTAssertEqual(request.messages.first?.role, .system)
        XCTAssertTrue(request.messages.first?.content.contains("Learning Japanese speaking") == true)
        XCTAssertEqual(Array(request.messages.dropFirst()).map(\.content), conversation.map(\.content))
    }

    func testPreservesExistingSystemMessageAndOmitsIrrelevantMemories() {
        let conversation = [
            ConversationMessage(role: .system, content: "Be concise."),
            ConversationMessage(role: .user, content: "Weather tomorrow")
        ]
        let memories = [SavedMemory(category: "goal", content: "Learn Japanese")]
        let request = LocalMemoryGenerationRequestBuilder.build(conversation: conversation, savedMemories: memories)
        XCTAssertEqual(request.messages.map(\.content), conversation.map(\.content))
    }
}


final class GenerationRequestValidatorTests: XCTestCase {
    func testAcceptsBoundedRequest() throws {
        let request = GenerationRequest(messages: [ConversationMessage(role: .user, content: "Hello Iris")])
        XCTAssertNoThrow(try GenerationRequestValidator.validate(request))
    }

    func testRejectsEmptyBlankAndOversizedRequests() {
        XCTAssertThrowsError(try GenerationRequestValidator.validate(GenerationRequest(messages: [])))
        XCTAssertThrowsError(try GenerationRequestValidator.validate(
            GenerationRequest(messages: [ConversationMessage(role: .user, content: "  ")])
        ))
        XCTAssertThrowsError(try GenerationRequestValidator.validate(
            GenerationRequest(messages: [ConversationMessage(role: .user, content: String(repeating: "x", count: 16_001))])
        ))
    }

    func testRejectsUnsafeGenerationOptions() {
        let message = [ConversationMessage(role: .user, content: "Hello")]
        XCTAssertThrowsError(try GenerationRequestValidator.validate(
            GenerationRequest(messages: message, options: GenerationOptions(temperature: .nan))
        ))
        XCTAssertThrowsError(try GenerationRequestValidator.validate(
            GenerationRequest(messages: message, options: GenerationOptions(topP: 1.1))
        ))
        XCTAssertThrowsError(try GenerationRequestValidator.validate(
            GenerationRequest(messages: message, options: GenerationOptions(maxOutputTokens: 2_049))
        ))
    }
}


final class ModelContentRangeTests: XCTestCase {
    func testAcceptsExactResumeRange() {
        XCTAssertTrue(isValidModelContentRange("bytes 100-999/1000", offset: 100, total: 1000))
    }

    func testRejectsWrongStartEndOrTotal() {
        let invalid = [
            "bytes 99-999/1000",
            "bytes 100-998/1000",
            "bytes 100-999/1001",
            "bytes 100-999/*"
        ]
        for value in invalid {
            XCTAssertFalse(isValidModelContentRange(value, offset: 100, total: 1000), value)
        }
    }

    func testRejectsMalformedAndOverflowingValues() {
        let invalid = [
            "100-999/1000",
            "bytes 100-999/1000 extra",
            "bytes -1-999/1000",
            "bytes 100-999/9223372036854775808",
            "bytes 100-999/1000, bytes 1000-1999/2000"
        ]
        for value in invalid {
            XCTAssertFalse(isValidModelContentRange(value, offset: 100, total: 1000), value)
        }
    }

    func testRejectsInvalidBounds() {
        XCTAssertFalse(isValidModelContentRange("bytes 0-999/1000", offset: -1, total: 1000))
        XCTAssertFalse(isValidModelContentRange("bytes 0-999/1000", offset: 1000, total: 1000))
        XCTAssertFalse(isValidModelContentRange("bytes 0-0/0", offset: 0, total: 0))
    }
}
