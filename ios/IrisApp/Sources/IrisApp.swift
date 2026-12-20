import SwiftUI

@main
struct IrisApp: App {
    var body: some Scene {
        WindowGroup {
            IrisWelcomeView()
        }
    }
}

private struct IrisWelcomeView: View {
    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Spacer()
            Text("Iris")
                .font(.largeTitle.weight(.semibold))
            Text("Your personal assistant.")
                .font(.title2.weight(.medium))
            Text("Designed to run privately on your device.")
                .font(.body)
                .foregroundStyle(.secondary)
            Text("Local AI engine is not connected yet.")
                .font(.footnote)
                .foregroundStyle(.tertiary)
                .padding(.top, 16)
            Spacer()
        }
        .padding(28)
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}
