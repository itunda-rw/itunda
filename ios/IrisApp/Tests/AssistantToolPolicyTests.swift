import XCTest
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
        XCTAssertEqual(store.records.map(\\.id), [id])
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
