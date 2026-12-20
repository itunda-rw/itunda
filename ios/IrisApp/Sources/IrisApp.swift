import SwiftUI

@main
struct IrisApp: App {
    var body: some Scene {
        WindowGroup { IrisChatView() }
    }
}

private struct IrisChatView: View {
    @State private var input = ""
    @State private var messages: [StoredConversationMessage] = []
    @State private var showingModels = false
    @State private var showingMemoryManager = false
    @State private var showingClearConfirmation = false
    @State private var runtimeStatus = "Checking local runtime…"
    @State private var storageStatus = "Checking app storage…"
    @State private var persistenceStatus = "Opening encrypted history…"
    @State private var conversationStore: LocalConversationStore?
    @State private var persistenceTask: Task<Void, Never>?
    @State private var showingReminderEditor = false
    @State private var showingReminderManager = false
    @State private var reminderRecords: [ReminderRecord] = []
    @State private var showingReminderReview = false
    @State private var reminderTitle = ""
    @State private var reminderDueAt = Date().addingTimeInterval(300)
    @State private var preparedReminder: PreparedReminder?
    @State private var editingReminderID: UUID?
    @State private var reminderStatus = ""
    private let reminderScheduler = LocalReminderScheduler()
    private let catalog = EmptyModelCatalog()

    var body: some View {
        VStack(spacing: 16) {
            HStack {
                VStack(alignment: .leading, spacing: 4) {
                    Text("Iris").font(.largeTitle.weight(.semibold))
                    Text("Your personal assistant").foregroundStyle(.secondary)
                }
                Spacer()
                if !showingModels {
                    Button("Memories") { showingMemoryManager = true }
                        .buttonStyle(.bordered)
                    Button("My reminders") { refreshReminders(); showingReminderManager = true }
                        .buttonStyle(.bordered)
                    Button("Reminder") {
                        editingReminderID = nil
                        reminderTitle = ""
                        reminderDueAt = Date().addingTimeInterval(300)
                        showingReminderEditor = true
                    }
                    .buttonStyle(.bordered)
                }
                if !showingModels && !messages.isEmpty {
                    Button("Clear") { showingClearConfirmation = true }
                        .buttonStyle(.bordered)
                }
                Button(showingModels ? "Chat" : "Models") { showingModels.toggle() }
                    .buttonStyle(.bordered)
            }

            VStack(alignment: .leading, spacing: 6) {
                Text(showingModels ? "On-device model manager" : "Private on-device AI").font(.headline)
                Text(showingModels
                     ? "\(catalog.availableModels().count) approved models available. No unverified model can be installed."
                     : runtimeStatus)
                    .font(.subheadline).foregroundStyle(.secondary)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding()
            .background(.quaternary, in: RoundedRectangle(cornerRadius: 16))

            if showingModels {
                VStack(alignment: .leading, spacing: 12) {
                    Text("Approved model catalogue: \(catalog.availableModels().count)")
                    Text(storageStatus)
                    Text("The catalogue is intentionally empty until a specific model artifact, license, compatibility and checksum are verified.")
                    Spacer()
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.top, 8)
            } else {
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 10) {
                        if messages.isEmpty {
                            Text("Ask Iris to help plan your day, find information, or organize tasks. Your encrypted conversation history stays on this device.")
                                .foregroundStyle(.secondary)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(.top, 8)
                        }
                        ForEach(messages) { message in
                            HStack {
                                if message.role == "user" { Spacer(minLength: 40) }
                                Text(message.content)
                                    .padding(12)
                                    .background(
                                        message.role == "user" ? Color.accentColor.opacity(0.16) : Color.secondary.opacity(0.12),
                                        in: RoundedRectangle(cornerRadius: 14)
                                    )
                                if message.role != "user" { Spacer(minLength: 40) }
                            }
                        }
                    }
                }
                Text(persistenceStatus)
                    .font(.caption2).foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
                HStack(alignment: .bottom, spacing: 8) {
                    TextField("Message Iris…", text: $input, axis: .vertical)
                        .textFieldStyle(.roundedBorder).lineLimit(1...4)
                    Button("Send", action: send)
                        .buttonStyle(.borderedProminent)
                        .disabled(input.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || conversationStore == nil)
                }
            }
        }
        .padding(20)
        .task { await loadLocalState(); refreshReminders() }
        .sheet(isPresented: $showingMemoryManager) {
            SemanticMemoryManagerView()
        }
        .sheet(isPresented: $showingReminderManager) {
            NavigationStack {
                List {
                    if reminderRecords.isEmpty {
                        Text("No upcoming reminders are saved on this device.")
                            .foregroundStyle(.secondary)
                    }
                    ForEach(reminderRecords) { reminder in
                        VStack(alignment: .leading, spacing: 5) {
                            Text(reminder.title).font(.headline)
                            Text(reminder.dueAt.formatted(date: .complete, time: .shortened))
                                .font(.subheadline).foregroundStyle(.secondary)
                            HStack {
                                Button("Reschedule") {
                                    editingReminderID = reminder.id
                                    reminderTitle = reminder.title
                                    reminderDueAt = reminder.dueAt
                                    showingReminderManager = false
                                    showingReminderEditor = true
                                }
                                Button("Cancel reminder", role: .destructive) {
                                Task {
                                    do {
                                        try await reminderScheduler.cancel(reminder.id)
                                        refreshReminders()
                                        persistenceStatus = "Reminder cancelled."
                                    } catch {
                                        persistenceStatus = error.localizedDescription
                                    }
                                }
                            }
                            }
                        }.padding(.vertical, 4)
                    }
                }
                .navigationTitle("Your reminders")
                .toolbar {
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Done") { showingReminderManager = false }
                    }
                }
            }
        }
        .sheet(isPresented: $showingReminderEditor) {
            NavigationStack {
                Form {
                    Section("Reminder") {
                        TextField("What should Iris remind you about?", text: $reminderTitle)
                            .onChange(of: reminderTitle) { value in
                                if value.count > 120 { reminderTitle = String(value.prefix(120)) }
                            }
                        DatePicker("Date and time", selection: $reminderDueAt, in: Date()..., displayedComponents: [.date, .hourAndMinute])
                    }
                    Section {
                        Text("Iris will create a notification on this device. You will review the exact details before it is scheduled.")
                            .font(.footnote).foregroundStyle(.secondary)
                        Button("Review reminder") {
                            let title = reminderTitle.trimmingCharacters(in: .whitespacesAndNewlines)
                            guard !title.isEmpty, reminderDueAt > Date() else { return }
                            preparedReminder = PreparedReminder(title: title, dueAt: reminderDueAt)
                            showingReminderEditor = false
                            showingReminderReview = true
                        }
                        .disabled(reminderTitle.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || reminderDueAt <= Date())
                    }
                }
                .navigationTitle(editingReminderID == nil ? "New reminder" : "Reschedule reminder")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("Cancel") { showingReminderEditor = false; editingReminderID = nil }
                    }
                }
            }
            .presentationDetents([.medium, .large])
        }
        .alert("Schedule this reminder?", isPresented: $showingReminderReview) {
            Button(editingReminderID == nil ? "Confirm & schedule" : "Confirm new time") { schedulePreparedReminder() }
            Button("Cancel", role: .cancel) { preparedReminder = nil; editingReminderID = nil }
        } message: {
            if let reminder = preparedReminder {
                Text("\(reminder.title)\n\(reminder.dueAt.formatted(date: .complete, time: .shortened))")
            } else {
                Text("No reminder selected.")
            }
        }
        .confirmationDialog(
            "Clear conversation history?",
            isPresented: $showingClearConfirmation,
            titleVisibility: .visible
        ) {
            Button("Clear history", role: .destructive) { clearHistory() }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("This permanently deletes the encrypted conversation history stored on this device.")
        }
    }

    @MainActor
    private func loadLocalState() async {
        let status = UnavailableLocalInferenceEngine()
        let current = await status.status()
        runtimeStatus = current.detail ?? current.state.rawValue
        do {
            let storage = try ModelStorage()
            let bytes = try storage.availableBytes()
            storageStatus = "Available device storage: \(bytes / (1024 * 1024 * 1024)) GB"
        } catch {
            storageStatus = "Storage information is currently unavailable."
        }
        do {
            let store = try LocalConversationStore()
            conversationStore = store
            messages = try await store.load()
            persistenceStatus = "Encrypted on-device history"
        } catch {
            persistenceStatus = "Could not open encrypted history. Existing data was not overwritten."
        }
    }

    @MainActor
    private func refreshReminders() {
        Task {
            do {
                let records = try await reminderScheduler.reminders()
                reminderRecords = records.filter { $0.dueAt > Date() }.sorted { $0.dueAt < $1.dueAt }
            } catch {
                persistenceStatus = "Saved reminders could not be read. Existing reminder data was left untouched."
            }
        }
    }

    @MainActor
    private func schedulePreparedReminder() {
        guard let reminder = preparedReminder else { return }
        preparedReminder = nil
        Task {
            do {
                if let editingID = editingReminderID {
                    _ = try await reminderScheduler.reschedule(editingID, with: reminder, userConfirmed: true)
                    editingReminderID = nil
                    reminderStatus = "Reminder updated."
                } else {
                    _ = try await reminderScheduler.schedule(reminder, userConfirmed: true)
                    reminderStatus = "Reminder scheduled on this device."
                }
                persistenceStatus = reminderStatus
                refreshReminders()
            } catch {
                reminderStatus = error.localizedDescription
                persistenceStatus = reminderStatus
            }
        }
    }

    @MainActor
    private func send() {
        let prompt = input.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !prompt.isEmpty else { return }
        let message = StoredConversationMessage(role: "user", content: prompt)
        messages.append(message)
        input = ""
        guard let store = conversationStore else {
            persistenceStatus = "Message is visible, but encrypted storage is unavailable."
            return
        }
        let previous = persistenceTask
        persistenceTask = Task {
            await previous?.value
            do {
                let persisted = try await store.append(message)
                messages = persisted
                persistenceStatus = "Encrypted on-device history"
            } catch {
                persistenceStatus = "Message is visible, but could not be saved securely."
            }
        }
    }

    @MainActor
    private func clearHistory() {
        guard let store = conversationStore else { return }
        let previous = persistenceTask
        persistenceTask = Task {
            await previous?.value
            do {
                try await store.clear()
                messages = []
                persistenceStatus = "Encrypted history cleared"
            } catch {
                persistenceStatus = "Could not clear encrypted history."
            }
        }
    }
}
