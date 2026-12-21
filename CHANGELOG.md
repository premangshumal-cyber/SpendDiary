# Release history

## 2.1.0 · Android code 3

- Restores the original application ID for the owner-signed update. Retains the Room schema and the checked migration reader from the 2.0 branch.
- Adds the supplied icon, round and adaptive launcher support, the full logo on loading, app lock and privacy screens, and refreshed web icons and backup branding.
- Adds optional system authentication, a two-minute idle lock, screen protection, masked report amounts and confirmed local erasure.
- Adds password-protected Android backups alongside version 1 JSON and monthly Excel export. Rejects non-document file URIs. Keeps financial operations off the main thread.
- Pins the Gradle download checksum and resolves development tool advisories in the web build.

## 2.0.0 · Android code 2

Native Compose candidate with Room, staged migration and streaming exports. An independently signed variant uses the package suffix `.nativeapp`.

## 1.0.0 · Android code 1

Original offline Capacitor application and browser PWA with IndexedDB storage.
