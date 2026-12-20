import Foundation
import UserNotifications

/// Schedules local notifications only after explicit native-UI confirmation.
actor LocalReminderScheduler {
    private let center = UNUserNotificationCenter.current()
    private let storageKey = "iris.local.reminders.v1"

    func schedule(_ reminder: PreparedReminder, userConfirmed: Bool) async throws -> UUID {
        guard userConfirmed else { throw ReminderSchedulingError.confirmationRequired }
        guard reminder.dueAt > Date() else { throw ReminderSchedulingError.invalidDate }

        let settings = await center.notificationSettings()
        var authorized = settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional
        if !authorized {
            authorized = try await center.requestAuthorization(options: [.alert, .sound, .badge])
        }
        guard authorized else { throw ReminderSchedulingError.permissionDenied }

        let id = UUID()
        let content = UNMutableNotificationContent()
        content.title = "Iris reminder"
        content.body = String(reminder.title.prefix(120))
        content.sound = .default
        let interval = reminder.dueAt.timeIntervalSinceNow
        guard interval > 1 else { throw ReminderSchedulingError.invalidDate }
        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: interval, repeats: false)
        let request = UNNotificationRequest(identifier: id.uuidString, content: content, trigger: trigger)
        try await center.add(request)

        var saved = loadRecords()
        saved.append(ReminderRecord(id: id, title: reminder.title, dueAt: reminder.dueAt))
        do {
            try saveRecords(saved)
        } catch {
            center.removePendingNotificationRequests(withIdentifiers: [id.uuidString])
            throw error
        }
        return id
    }

    func reschedule(_ id: UUID, with reminder: PreparedReminder, userConfirmed: Bool) async throws -> UUID {
        guard userConfirmed else { throw ReminderSchedulingError.confirmationRequired }
        guard reminder.dueAt > Date() else { throw ReminderSchedulingError.invalidDate }
        var saved = loadRecords()
        guard saved.contains(where: { $0.id == id }) else {
            throw ReminderSchedulingError.reminderNotFound
        }

        let settings = await center.notificationSettings()
        let authorized = settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional
        guard authorized else { throw ReminderSchedulingError.permissionDenied }

        let replacementID = UUID()
        let content = UNMutableNotificationContent()
        content.title = "Iris reminder"
        content.body = String(reminder.title.prefix(120))
        content.sound = .default
        let interval = reminder.dueAt.timeIntervalSinceNow
        guard interval > 1 else { throw ReminderSchedulingError.invalidDate }
        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: interval, repeats: false)
        let request = UNNotificationRequest(identifier: replacementID.uuidString, content: content, trigger: trigger)
        try await center.add(request)

        saved.removeAll { $0.id == id }
        saved.append(ReminderRecord(id: replacementID, title: reminder.title, dueAt: reminder.dueAt))
        do {
            try saveRecords(saved)
        } catch {
            center.removePendingNotificationRequests(withIdentifiers: [replacementID.uuidString])
            throw error
        }
        center.removePendingNotificationRequests(withIdentifiers: [id.uuidString])
        return replacementID
    }

    func cancel(_ id: UUID) async throws {
        try saveRecords(loadRecords().filter { $0.id != id })
        center.removePendingNotificationRequests(withIdentifiers: [id.uuidString])
    }

    func reminders() -> [ReminderRecord] { loadRecords() }

    private func loadRecords() -> [ReminderRecord] {
        guard let data = UserDefaults.standard.data(forKey: storageKey),
              let records = try? JSONDecoder().decode([ReminderRecord].self, from: data) else { return [] }
        return records
    }

    private func saveRecords(_ records: [ReminderRecord]) throws {
        UserDefaults.standard.set(try JSONEncoder().encode(records), forKey: storageKey)
    }
}

struct ReminderRecord: Codable, Identifiable, Sendable {
    let id: UUID
    let title: String
    let dueAt: Date
}

enum ReminderSchedulingError: LocalizedError {
    case confirmationRequired
    case invalidDate
    case permissionDenied
    case reminderNotFound

    var errorDescription: String? {
        switch self {
        case .confirmationRequired: return "Confirm this reminder before scheduling it."
        case .invalidDate: return "Reminder time must be in the future."
        case .permissionDenied: return "Notification permission was not granted."
        case .reminderNotFound: return "The reminder no longer exists."
        }
    }
}
