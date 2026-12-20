import SwiftUI

struct SemanticMemoryManagerView: View {
    @Environment(\.dismiss) private var dismiss
    @State private var store: LocalSemanticMemoryStore?
    @State private var memories: [SavedMemory] = []
    @State private var status = "Loading saved memories…"
    @State private var showingEditor = false
    @State private var editingMemory: SavedMemory?
    @State private var content = ""
    @State private var category = "preference"
    @State private var useForPersonalization = true
    @State private var deleteTarget: SavedMemory?
    @State private var showingDeleteConfirmation = false

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Text("Only memories you explicitly save appear here. They are encrypted and stored on this device.")
                        .font(.footnote)
                    Text(status)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                Section("Saved memories") {
                    if memories.isEmpty {
                        Text("No saved memories yet.")
                            .foregroundStyle(.secondary)
                    }
                    ForEach(memories) { memory in
                        VStack(alignment: .leading, spacing: 7) {
                            Text(memory.category.capitalized)
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(.secondary)
                            Text(memory.content)
                            Text(memory.useForPersonalization ? "Used for relevant AI context" : "Saved, but excluded from AI context")
                                .font(.caption2).foregroundStyle(.secondary)
                            HStack {
                                Button("Edit") {
                                    editingMemory = memory
                                    content = memory.content
                                    category = memory.category
                                    useForPersonalization = memory.useForPersonalization
                                    showingEditor = true
                                }
                                Button("Delete", role: .destructive) {
                                    deleteTarget = memory
                                    showingDeleteConfirmation = true
                                }
                            }
                            .font(.subheadline)
                        }
                        .padding(.vertical, 4)
                    }
                }
            }
            .navigationTitle("Saved memories")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Done") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Add") {
                        editingMemory = nil
                        content = ""
                        category = "preference"
                        useForPersonalization = true
                        showingEditor = true
                    }
                }
            }
            .task { await loadMemories() }
            .sheet(isPresented: $showingEditor) {
                NavigationStack {
                    Form {
                        Section("Category") {
                            Picker("Category", selection: $category) {
                                ForEach(SemanticMemoryRules.categories.sorted(), id: \.self) { value in
                                    Text(value.capitalized).tag(value)
                                }
                            }
                        }
                        Section("AI personalization") {
                            Toggle("Use this memory in Iris responses", isOn: $useForPersonalization)
                            Text("Turn this off to keep the memory saved while excluding it from AI context.")
                                .font(.footnote).foregroundStyle(.secondary)
                        }
                        Section("Memory") {
                            TextField("Write the exact memory to save", text: $content, axis: .vertical)
                                .lineLimit(3...6)
                                .onChange(of: content) { value in
                                    if value.count > 500 { content = String(value.prefix(500)) }
                                }
                            Text("\(content.count)/500 characters")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                        Section {
                            Text("Iris will save only the text shown here. It will not infer or add details.")
                                .font(.footnote)
                                .foregroundStyle(.secondary)
                        }
                    }
                    .navigationTitle(editingMemory == nil ? "Save a memory" : "Edit memory")
                    .navigationBarTitleDisplayMode(.inline)
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button("Cancel") { showingEditor = false }
                        }
                        ToolbarItem(placement: .confirmationAction) {
                            Button("Save") { Task { await saveMemory() } }
                                .disabled(content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                        }
                    }
                }
                .presentationDetents([.medium, .large])
            }
            .confirmationDialog(
                "Delete this saved memory?",
                isPresented: $showingDeleteConfirmation,
                titleVisibility: .visible
            ) {
                Button("Delete memory", role: .destructive) {
                    if let target = deleteTarget { Task { await deleteMemory(target) } }
                }
                Button("Cancel", role: .cancel) { deleteTarget = nil }
            } message: {
                Text(deleteTarget?.content ?? "This memory will be removed from this device.")
            }
        }
    }

    @MainActor
    private func loadMemories() async {
        do {
            if store == nil { store = try LocalSemanticMemoryStore() }
            guard let store else { throw SemanticMemoryError.invalidEncryptedFile }
            memories = try await store.list()
            status = "Stored only on this device."
        } catch {
            status = error.localizedDescription
        }
    }

    @MainActor
    private func saveMemory() async {
        do {
            if store == nil { store = try LocalSemanticMemoryStore() }
            guard let store else { throw SemanticMemoryError.invalidEncryptedFile }
            let previous = editingMemory
            let now = Date()
            let memory = SavedMemory(
                id: previous?.id ?? UUID(),
                category: category,
                content: content.trimmingCharacters(in: .whitespacesAndNewlines),
                createdAt: previous?.createdAt ?? now,
                updatedAt: now,
                useForPersonalization: useForPersonalization
            )
            memories = try await store.save(memory)
            status = "Memory saved on this device."
            showingEditor = false
        } catch {
            status = error.localizedDescription
        }
    }

    @MainActor
    private func deleteMemory(_ memory: SavedMemory) async {
        do {
            guard let store else { throw SemanticMemoryError.invalidEncryptedFile }
            memories = try await store.delete(memory.id)
            status = "Memory deleted."
            deleteTarget = nil
        } catch {
            status = error.localizedDescription
            deleteTarget = nil
        }
    }
}
