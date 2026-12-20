import Foundation
import UserNotifications

/// Schedules local notifications only after explicit native-UI confirmation.
protocol ReminderSchedulerBackend: Sendable {
    func authorizationGranted() async -> Bool
    func requestAuthorization() async throws -> Bool
    func add(_ reminder: PreparedReminder, id: UUID) async throws
    func removePending(_ id: UUID) async
    func removeDelivered(_ id: UUID) async
}

protocol ReminderRecordStore: Sendable {
    func load() throws -> [ReminderRecord]
    func save(_ records: [ReminderRecord]) throws
}

actor LocalReminderScheduler {
    private let backend: any ReminderSchedulerBackend
    private let store: any ReminderRecordStore

    init() {
        self.backend = IOSReminderSchedulerBackend(center: .current())
        self.store = FileReminderRecordStore(fileName: "iris-local-reminders-v1.json", legacyStorageKey: "iris.local.reminders.v1")
    }

    init(backend: any ReminderSchedulerBackend, store: any ReminderRecordStore) {
        self.backend = backend
        self.store = store
    }

    func schedule(_ reminder: PreparedReminder, userConfirmed: Bool) async throws -> UUID {
        try ReminderScheduleRules.validate(reminder, userConfirmed: userConfirmed, now: Date())
        var saved = try store.load()
        if !(await backend.authorizationGranted()) {
            guard try await backend.requestAuthorization() else {
                throw ReminderSchedulingError.permissionDenied
            }
        }
        let id = UUID()
        try await backend.add(reminder, id: id)
        saved.append(ReminderRecord(id: id, title: reminder.title, dueAt: reminder.dueAt))
        do {
            try store.save(saved)
        } catch {
            await backend.removePending(id)
            throw error
        }
        return id
    }

    func reschedule(_ id: UUID, with reminder: PreparedReminder, userConfirmed: Bool) async throws -> UUID {
        try ReminderScheduleRules.validate(reminder, userConfirmed: userConfirmed, now: Date())
        var saved = try store.load()
        guard saved.contains(where: { $0.id == id }) else {
            throw ReminderSchedulingError.reminderNotFound
        }
        if !(await backend.authorizationGranted()) {
            guard try await backend.requestAuthorization() else {
                throw ReminderSchedulingError.permissionDenied
            }
        }
        let replacementID = UUID()
        try await backend.add(reminder, id: replacementID)
        saved.removeAll { $0.id == id }
        saved.append(ReminderRecord(id: replacementID, title: reminder.title, dueAt: reminder.dueAt))
        do {
            try store.save(saved)
        } catch {
            await backend.removePending(replacementID)
            throw error
        }
        await backend.removePending(id)
        await backend.removeDelivered(id)
        return replacementID
    }

    func cancel(_ id: UUID) async throws {
        try store.save(try store.load().filter { $0.id != id })
        await backend.removePending(id)
        await backend.removeDelivered(id)
    }

    func reminders() throws -> [ReminderRecord] { try store.load() }
}

private struct IOSReminderSchedulerBackend: ReminderSchedulerBackend, @unchecked Sendable {
    let center: UNUserNotificationCenter

    func authorizationGranted() async -> Bool {
        let settings = await center.notificationSettings()
        return settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional
    }

    func requestAuthorization() async throws -> Bool {
        try await center.requestAuthorization(options: [.alert, .sound, .badge])
    }

    func add(_ reminder: PreparedReminder, id: UUID) async throws {
        let interval = reminder.dueAt.timeIntervalSinceNow
        guard interval > 1 else { throw ReminderSchedulingError.invalidDate }
        let content = UNMutableNotificationContent()
        content.title = "Iris reminder"
        content.body = String(reminder.title.prefix(120))
        content.sound = .default
        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: interval, repeats: false)
        try await center.add(UNNotificationRequest(identifier: id.uuidString, content: content, trigger: trigger))
    }

    func removePending(_ id: UUID) async {
        center.removePendingNotificationRequests(withIdentifiers: [id.uuidString])
    }

    func removeDelivered(_ id: UUID) async {
        center.removeDeliveredNotifications(withIdentifiers: [id.uuidString])
    }
}

/// Stores reminders in Application Support using atomic file replacement.
/// Existing UserDefaults records are migrated on first read and removed only
/// after the file write succeeds.
private struct FileReminderRecordStore: ReminderRecordStore {
    let fileName: String
    let legacyStorageKey: String

    func load() throws -> [ReminderRecord] {
        let url = try fileURL()
        if FileManager.default.fileExists(atPath: url.path) {
            return try JSONDecoder().decode([ReminderRecord].self, from: Data(contentsOf: url))
        }

        guard let legacyData = UserDefaults.standard.data(forKey: legacyStorageKey) else {
            return []
        }
        let legacyRecords = try JSONDecoder().decode([ReminderRecord].self, from: legacyData)
        try save(legacyRecords)
        UserDefaults.standard.removeObject(forKey: legacyStorageKey)
        return legacyRecords
    }

    func save(_ records: [ReminderRecord]) throws {
        let url = try fileURL()
        let directory = url.deletingLastPathComponent()
        try FileManager.default.createDirectory(
            at: directory,
            withIntermediateDirectories: true,
            attributes: [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication]
        )
        let data = try JSONEncoder().encode(records)
        try data.write(to: url, options: [.atomic])
    }

    private func fileURL() throws -> URL {
        guard let directory = FileManager.default.urls(
            for: .applicationSupportDirectory,
            in: .userDomainMask
        ).first else {
            throw CocoaError(.fileNoSuchFile)
        }
        return directory.appendingPathComponent(fileName, isDirectory: false)
    }
}

enum ReminderScheduleRules {
    static func validate(_ reminder: PreparedReminder, userConfirmed: Bool, now: Date) throws {
        guard userConfirmed else { throw ReminderSchedulingError.confirmationRequired }
        let title = reminder.title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !title.isEmpty, title.count <= 120 else {
            throw ReminderSchedulingError.invalidTitle
        }
        guard reminder.dueAt > now else { throw ReminderSchedulingError.invalidDate }
    }
}

struct ReminderRecord: Codable, Identifiable, Sendable {
    let id: UUID
    let title: String
    let dueAt: Date
}

enum ReminderSchedulingError: LocalizedError, Equatable {
    case confirmationRequired
    case invalidDate
    case invalidTitle
    case permissionDenied
    case reminderNotFound

    var errorDescription: String? {
        switch self {
        case .confirmationRequired: return "Confirm this reminder before scheduling it."
        case .invalidDate: return "Reminder time must be in the future."
        case .invalidTitle: return "A reminder title must contain 1–120 characters."
        case .permissionDenied: return "Notification permission was not granted."
        case .reminderNotFound: return "The reminder no longer exists."
        }
    }
}
