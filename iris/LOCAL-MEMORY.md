# Iris local conversation memory

## Encrypted persistence foundation

Both native apps now have an encrypted conversation-history store.

- Android: AES-256-GCM; the key is generated and retained by Android Keystore; ciphertext is stored under app-private internal storage.
- iOS: AES-GCM via CryptoKit; the symmetric key is stored in Keychain with a this-device-only accessibility class; ciphertext is written with complete file protection.
- Both stores authenticate a format/version header as additional authenticated data and atomically replace the encrypted file.
- Neither store uses a network service, Itunda identity or Itunda backend.
- The stores expose load, replace and clear operations. Conversation content is not logged.

Platform references: [Android Keystore](https://developer.android.com/privacy-and-security/keystore), [Apple CryptoKit](https://developer.apple.com/documentation/cryptokit), [Apple Keychain key storage](https://developer.apple.com/documentation/security/storing-keys-in-the-keychain).

## Limitations

- Chat screens are not yet wired to restore or persist messages.
- This is encrypted history, not semantic memory, embeddings, summarization or retrieval.
- No app-level lock or biometric reauthentication policy is implemented.
- Key rotation, migration, backup and recovery behavior need device tests and explicit design.
- Clearing history removes the encrypted conversation file; a user-facing history-management action is still pending.

## Next

Wire each chat screen to load and persist messages, add a clear-history action with confirmation, and test round-trip persistence, tamper detection, missing keys and interrupted writes.
