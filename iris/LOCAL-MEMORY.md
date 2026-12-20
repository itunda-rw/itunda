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

## Limitations

- This is encrypted conversation history, not semantic memory, embeddings, summarization or retrieval.
- No app-level lock or biometric reauthentication policy is implemented.
- Key rotation, migration, backup and recovery behavior need device tests and explicit design.
- There are no automated platform tests for round trips, tamper detection, missing keys, interrupted writes, concurrent appends or migration yet.
- History is currently a single encrypted file; large histories will need pagination or a transactional encrypted database.

## Next

Add automated round-trip and tamper tests, then design the user-controlled memory layer separately from raw conversation history. Memory extraction should be explicit, reviewable and deletable, with no cloud sync.
