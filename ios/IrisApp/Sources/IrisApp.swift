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
    @State private var showingClearConfirmation = false
    @State private var runtimeStatus = "Checking local runtime…"
    @State private var storageStatus = "Checking app storage…"
    @State private var persistenceStatus = "Opening encrypted history…"
    @State private var conversationStore: LocalConversationStore?
    @State private var persistenceTask: Task<Void, Never>?
    private let catalog = EmptyModelCatalog()

    var body: some View {
        VStack(spacing: 16) {
            HStack {
                VStack(alignment: .leading, spacing: 4) {
                    Text("Iris").font(.largeTitle.weight(.semibold))
                    Text("Your personal assistant").foregroundStyle(.secondary)
                }
                Spacer()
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
        .task { await loadLocalState() }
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
