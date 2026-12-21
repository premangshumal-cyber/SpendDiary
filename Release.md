# SpendDiary 2.1.0 for Android

![SpendDiary](branding/wordmark.webp)

## Keep the diary safe

1. Keep every installed copy. In the copy that contains your expenses, go to **Summary → Backup & restore → Back up all expenses**. Give the JSON a new name. Keep two private copies, including one off the phone. This file is readable without a password. Excel is a report, not a restore format.
2. Record the expense count and compare the oldest and newest entries, category totals and payment totals for several months. Check that the backup contains the expected records. Do not uninstall, clear storage or overwrite the only copy.
3. The owner-signed APK installs on Android 8 or later. For the original SpendDiary 1.0, open the verified APK and expect **Update**. Stop if Android reports an incompatible signature, a harmful app or another unexpected warning. Leave Play Protect enabled. An ordinary download outside a trusted store may require a source permission. Signing cannot remove that prompt.
4. Leave the app open during the checked transfer. If recovery appears, retry after checking storage and WebView. If necessary restore the verified JSON. Never confirm an empty ledger if records are expected. Keep the installed copy intact if recovery fails.
5. **SpendDiary 2** with ID `in.premangshu.spenddiary.nativeapp` is independent. This release will not overwrite it. To move its records or web entries into the original package, select **Restore from file** in this release and review the count before confirming. If both copies have been edited, export both before merging. IDs already present retain their local values. Conflicts require manual comparison. Different IDs remain separate even if their contents match. Restoring old files may bring deleted rows back.
6. Recheck the months, totals, dates, notes and categories. Close and reopen. Save another JSON with a different name. For a one-to-one migration compare both files offline with Python 3.10 or later using `python compare_backups.py before.json after.json` from the installation ZIP. An intentional merge of different diaries will not compare equal.

## Privacy and backup

Open **Summary → ⋯**. The lock uses Android credentials or strong biometrics. It locks on leaving or after two minutes idle. Configure screenshots and hidden amounts separately. Local erasure requires confirmation. Exported files and other installations remain.

For private copies choose **Create encrypted backup** and a new destination. Enter and repeat a strong unique passphrase of 12–256 characters. Save the passphrase separately. Cancelled or failed writes may leave empty or partial files. Use **Restore encrypted backup** to check a new file, then cancel at the count preview if you do not want to merge. Encrypted copies require the new Android reader. For web transfer use ordinary JSON. Keep plaintext exports private. No automatic sign-in or sync is included.

## Owner signing

Use the original PKCS#12 entry with alias `spenddiary`. Store the owner's private keystore in two independent encrypted locations, one offline. Store the password separately in a password manager. Reopen a backup with keytool and check its public fingerprint before depending on it. No private keys or passwords belong in this repository, in public releases or in build logs.

- Application ID is `in.premangshu.spenddiary`, version 2.1.0, code 3, minimum API 26 and target API 37.
- The original certificate SHA-256 is `8bfe8110651ca6283cb982d4a5b15bc22accb1454ea498ef80e89ad2a0e2bd0b`.
- The historical standalone certificate is recorded as `c131428d5225138d987f522a4f3ff8b374f58db6e8b0c1ddc635accd95ccdbc0`. Never use this release to replace that installation.
- For future updates increase the code, preserve the original ID and use the same original key. No Play App Signing relationship has been verified. Before any store enrolment check certificate continuity. An AAB cannot be opened as an APK.

Build with JDK 21, the included Gradle 9.8.2 wrapper, Android platform 37.0 and Build Tools 36.0.0 and 37.0.0. Set ANDROID_HOME, JAVA_HOME and put Build Tools 37.0.0 on PATH. Use Node 24 for the web project and Python 3.10+ with openpyxl for independent workbook verification.

```sh
android/gradlew -p native testDebugUnitTest lintRelease assembleRelease bundleRelease
python3 native/verify.py
npm ci
npm run lint && npm test && npm run build
npx playwright install chromium --only-shell
npm run test:e2e && node native/check-reader.cjs
```

Run these commands in a private signing environment. Set KEYSTORE to the path only. Enter passwords at the prompts. Check the package and fingerprint before signing. Use fresh output names.

```sh
keytool -list -v -keystore "$KEYSTORE" -alias spenddiary
apk=native/build/outputs/apk/release/SpendDiary-release-unsigned.apk
aapt dump badging "$apk"
zipalign -c -P 16 4 "$apk"
apksigner sign --ks "$KEYSTORE" --ks-key-alias spenddiary --out SpendDiary-2.1.0.apk "$apk"
apksigner verify --verbose --print-certs SpendDiary-2.1.0.apk
zipalign -c -P 16 4 SpendDiary-2.1.0.apk
sha256sum SpendDiary-2.1.0.apk
```

Test an update on disposable data before distribution. Use a fresh emulator for native instrumentation. The upgrade workflow uses disposable signing material. Do not run its cleanup on a personal phone.
