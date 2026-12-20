import SwiftUI

private struct ChatLine: Identifiable {
    let id = UUID()
    let text: String
    let fromUser: Bool
}

@main
struct IrisApp: App {
    var body: some Scene {
        WindowGroup {
            IrisChatView()
        }
    }
}

private struct IrisChatView: View {
    @State private var input = ""
    @State private var messages: [ChatLine] = []
    @State private var showingModels = false
    @State private var runtimeStatus = "Checking local runtime…"
    @State private var storageStatus = "Checking app storage…"
    private let catalog = EmptyModelCatalog()

    var body: some View {
        VStack(spacing: 16) {
            HStack {
                VStack(alignment: .leading, spacing: 4) {
                    Text("Iris").font(.largeTitle.weight(.semibold))
                    Text("Your personal assistant").foregroundStyle(.secondary)
                }
                Spacer()
                Button(showingModels ? "Chat" : "Models") {
                    showingModels.toggle()
                }
                .buttonStyle(.bordered)
            }

            VStack(alignment: .leading, spacing: 6) {
                Text(showingModels ? "On-device model manager" : "Private on-device AI")
                    .font(.headline)
                Text(showingModels
                     ? "\(catalog.availableModels().count) approved models available. A model is offered only after its artifact, license, compatibility and checksum have been verified."
                     : runtimeStatus)
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding()
            .background(.quaternary, in: RoundedRectangle(cornerRadius: 16))

            if showingModels {
                VStack(alignment: .leading, spacing: 12) {
                    Text("Approved model catalogue: \(catalog.availableModels().count)")
                    Text(storageStatus)
                    Text("The native downloader and checksum verifier are implemented, but the catalogue is intentionally empty. No unverified model will be offered.")
                    Text("Once a model is approved, Iris will ask you to review its license before downloading it.")
                    Spacer()
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.top, 8)
            } else {
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 10) {
                        if messages.isEmpty {
                            Text("Ask Iris to help plan your day, find information, or organize tasks. Your conversations will stay on this device.")
                                .foregroundStyle(.secondary)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(.top, 8)
                        }
                        ForEach(messages) { message in
                            HStack {
                                if message.fromUser { Spacer(minLength: 40) }
                                Text(message.text)
                                    .padding(12)
                                    .background(
                                        message.fromUser ? Color.accentColor.opacity(0.16) : Color.secondary.opacity(0.12),
                                        in: RoundedRectangle(cornerRadius: 14)
                                    )
                                if !message.fromUser { Spacer(minLength: 40) }
                            }
                        }
                    }
                }
                HStack(alignment: .bottom, spacing: 8) {
                    TextField("Message Iris…", text: $input, axis: .vertical)
                        .textFieldStyle(.roundedBorder)
                        .lineLimit(1...4)
                    Button("Send", action: send)
                        .buttonStyle(.borderedProminent)
                        .disabled(input.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
        }
        .padding(20)
        .task { refreshLocalStatus() }
    }

    private func refreshLocalStatus() {
        let status = UnavailableLocalInferenceEngine()
        Task {
            let current = await status.status()
            runtimeStatus = current.detail ?? current.state.rawValue
        }
        do {
            let storage = try ModelStorage()
            let bytes = try storage.availableBytes()
            storageStatus = "Available device storage: \(bytes / (1024 * 1024 * 1024)) GB"
        } catch {
            storageStatus = "Storage information is currently unavailable."
        }
    }

    private func send() {
        let prompt = input.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !prompt.isEmpty else { return }
        messages.append(ChatLine(text: prompt, fromUser: true))
        input = ""
    }
}
