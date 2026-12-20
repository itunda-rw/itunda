# Iris local conversation memory

## Encrypted persistence foundation

Both native apps now have an encrypted conversation-history store, wired into their chat screens.

- Android: AES-256-GCM; the key is generated and retained by Android Keystore; ciphertext is stored under app-private internal storage.
- iOS: AES-GCM via CryptoKit; the symmetric key is stored in Keychain with a this-device-only accessibility class; ciphertext is written with complete file protection.
- Both stores authenticate a format/version header as additional authenticated data and atomically replace the encrypted file.
- Appends are now read-modify-write operations inside the storage boundary, rather than replacing the file with a UI-captured snapshot.
- Each chat screen also queues append and clear operations in order, so a later clear cannot be overwritten by an earlier in-flight save.
- Both chat screens restore history when opened, persist user messages locally, and expose a confirmation-gated clear-history action.
- Sending stays disabled until encrypted history has been opened successfully. If the store cannot be opened, Iris does not overwrite potentially recoverable existing data.
- Neither store uses a network service, Itunda identity or Itunda backend. Conversation content is not logged.

Platform references: [Android Keystore](https://developer.android.com/privacy-and-security/keystore), [Apple CryptoKit](https://developer.apple.com/documentation/cryptokit), [Apple Keychain key storage](https://developer.apple.com/documentation/security/storing-keys-in-the-keychain).

## User-controlled semantic memory foundation

Semantic memories are stored separately from raw conversation history in a second encrypted, app-private file.

- Android uses a dedicated AES-256-GCM key in Android Keystore; iOS uses a dedicated AES-GCM key in Keychain with this-device-only accessibility.
- Records have a stable ID, a constrained category (profile, preference, goal, relationship, or other), a short text value, creation/update timestamps, and a per-record `useForPersonalization` consent flag. Older records default to enabled when decoded; users can switch individual memories off without deleting them.
- The store supports list, save/upsert (the edit path), delete-by-ID, and clear. The app must call save only after a user explicitly approves the exact memory.
- Empty content, unsupported categories, and content longer than 500 characters are rejected. Reads fail closed if the encryption key is missing; they do not silently generate a replacement key.
- Both native chat screens now expose a saved-memory manager. Users can add the exact text, choose a category, edit an existing record, confirm deletion, and decide whether each memory may be included in AI context. Turning this off retains the memory but excludes it from retrieval. Conversation text is not automatically promoted into semantic memory.
- Both platforms now have a bounded lexical retrieval helper: it selects up to five approved, enabled memories that share meaningful terms with the latest user message, ranks them by overlap and recency, and caps the context block at 1,500 characters by default. No network or embedding service is involved.
- A request builder on each platform inserts that context into a system message for the on-device inference interface. Existing system instructions are preserved, unrelated memories are omitted, and the memory block is explicitly labelled as context rather than instructions.
- The request builder is ready for the local runtime adapter, but it is not yet called by the chat send flow because the current runtime is still the unavailable placeholder. No model is installed and no inference is occurring.
- There is still no model-driven extraction, background learning, embedding index, or cloud sync.
- Android and iOS tests cover save/edit/list/delete, validation, missing-key preservation, relevant-memory ranking, irrelevant-memory exclusion, per-memory opt-out, context-size limits, and generation-request assembly. The manager UI and retrieval behavior have not yet been device-tested. Tests are committed but have not been executed.

## Limitations

- Semantic memory is integrated into the chat UI for manual management. Local lexical retrieval and inference-request assembly are implemented, but the current chat flow cannot use them until a real on-device inference runtime is integrated. There are no embeddings, summarization or automatic extraction.
- No app-level lock or biometric reauthentication policy is implemented.
- Key rotation, migration, backup and recovery behavior need device tests and explicit design.
- Fake-key Android tests and isolated-Keychain iOS tests cover encrypted round trips/appends, AES-GCM tamper rejection, and missing-key fail-closed behavior that preserves existing ciphertext. Both platforms have concurrent-append tests that issue 40 overlapping appends and assert that no message is lost.
- Both platforms now inject the atomic file-writing boundary in tests. A simulated write/promotion failure verifies that the previous encrypted file remains byte-for-byte intact and can still be decrypted. Android also cleans up a partial temporary file when its writer fails. These tests are committed but have not been executed.
- Key rotation and migration still need coverage for both encrypted stores.
- History is currently a single encrypted file; large histories will need pagination or a transactional encrypted database.

## Next

Run the native tests on Android and iOS, test the manager and retrieval on physical devices, then wire the request builder into the selected local inference adapter. Any future memory suggestions must show the exact proposed text and require user approval before saving.
