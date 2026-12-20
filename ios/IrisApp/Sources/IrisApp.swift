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
                Text(showingModels ? "On-device models" : "Private on-device AI")
                    .font(.headline)
                Text(showingModels
                     ? "No model has been approved for installation yet. Iris will only offer models with verified sources, compatibility details and SHA-256 checksums."
                     : "The local AI runtime is not installed yet. No cloud service will be used as a fallback.")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding()
            .background(.quaternary, in: RoundedRectangle(cornerRadius: 16))

            if showingModels {
                Spacer()
                Text("Model downloads are not enabled yet. Model files will be verified locally before Iris can load them.")
                    .foregroundStyle(.secondary)
                Spacer()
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
    }

    private func send() {
        let prompt = input.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !prompt.isEmpty else { return }
        messages.append(ChatLine(text: prompt, fromUser: true))
        input = ""
        messages.append(ChatLine(
            text: "I can't answer yet because the on-device AI model is not installed. No cloud service was contacted.",
            fromUser: false
        ))
    }
}
