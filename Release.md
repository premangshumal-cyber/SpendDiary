# SpendDiary 2.2.0 for Android · unreleased

Keep version 2.1.0 installed. Only use the update procedure below after [the remaining release checks](TASKS.md) pass. The guest ledger remains in its existing database. After updating, open Guest first and compare the expense count, draft and monthly totals with the pre-update records. If signing in, check the account email before consenting to import. Wait for sync to finish and review conflicts. Keep the backup regardless of sync status.

![SpendDiary](branding/wordmark.webp)

## Keep the diary safe

1. Keep every installed copy. In the copy that contains your expenses, go to **Summary → Backup & restore → Back up all expenses**. Give the JSON a new name. Keep two private copies, including one off the phone. This file is readable without a password. Excel is a report, not a restore format.
2. Record the expense count and compare the oldest and newest entries, category totals and payment totals for several months. Check that the backup contains the expected records. Do not uninstall, clear storage or overwrite the only copy.
3. The owner-signed APK installs on Android 8 or later. For an existing original-package installation, open the verified APK and expect **Update**. Stop if Android reports an incompatible signature, a harmful app or another unexpected warning. Leave Play Protect enabled. An ordinary download outside a trusted store may require a source permission. Signing cannot remove that prompt.
4. Leave the app open during the checked transfer. If recovery appears, retry after checking storage and WebView. If necessary restore the verified JSON. Never confirm an empty ledger if records are expected. Keep the installed copy intact if recovery fails.
5. **SpendDiary 2** with ID `in.premangshu.spenddiary.nativeapp` is independent. This release will not overwrite it. To move its records or web entries into the original package, select **Restore from file** in this release and review the count before confirming. If both copies have been edited, export both before merging. IDs already present retain their local values. Conflicts require manual comparison. Different IDs remain separate even if their contents match. Restoring old files may bring deleted rows back.
6. Recheck the months, totals, dates, notes and categories. Close and reopen. Save another JSON with a different name. For a one-to-one migration compare both files offline with Python 3.10 or later using `python native/compare_backups.py before.json after.json` from the repository. An intentional merge of different diaries will not compare equal.

## Privacy and backup

Open **Summary → ⋯**. The lock uses Android credentials or strong biometrics. It locks on leaving or after two minutes idle. Configure screenshots and hidden amounts separately. Local erasure requires confirmation. Exported files and other installations remain.

For private copies choose **Create encrypted backup** and a new destination. Enter and repeat a strong unique passphrase of 12–256 characters. Save the passphrase separately. Cancelled or failed writes may leave empty or partial files. Use **Restore encrypted backup** to check a new file, then cancel at the count preview if you do not want to merge. Encrypted copies require the new Android reader. For web transfer use ordinary JSON. Keep plaintext exports private. Guest mode does not upload expenses. A linked signed-in diary syncs in the background. See [privacy and retention](Privacy.md).

## Owner signing

Use the original PKCS#12 entry with alias `spenddiary`. Store the owner's private keystore in two independent encrypted locations, one offline. Store the password separately in a password manager. Reopen a backup with keytool and check its public fingerprint before depending on it. No private keys or passwords belong in this repository, in public releases or in build logs.

- Application ID is `in.premangshu.spenddiary`, version 2.2.0, code 4, minimum API 26 and target API 37.
- The original certificate SHA-256 is `8bfe8110651ca6283cb982d4a5b15bc22accb1454ea498ef80e89ad2a0e2bd0b`.
- The historical standalone certificate is recorded as `c131428d5225138d987f522a4f3ff8b374f58db6e8b0c1ddc635accd95ccdbc0`. Never use this release to replace that installation.
- For future updates increase the code, preserve the original ID and use the same original key. No Play App Signing relationship has been verified. Before any store enrolment check certificate continuity. An AAB cannot be opened as an APK.

### Find the original key privately

On the Windows PC that built or downloaded the release, open PowerShell at the root of this branch. With Python 3.10 or later, run the first command to list possible signing files in Downloads, Documents, Desktop and SpendDiary ZIP archives there. Supply an additional folder as an argument to search it instead. The command lists names locally. Extract a selected archived key to a private location outside the project before checking it.

```powershell
py -3 tools/check_signer.py
$env:KEYSTORE = Read-Host "Full path of the original keystore"
py -3 tools/check_signer.py --check "$env:KEYSTORE"
```

The check uses JDK keytool locally. A matching certificate in a private key entry is required. The default alias is `spenddiary`. For another known alias add `--alias` with the alias name. Keep passwords out of command lines and chat. If no match is found, check the original build machine and independent encrypted backups. Stop the in-place release if the original signer cannot be used.

### Configure the private linked build

In the existing Firebase project, verify the package, Google provider and rules. The registered release certificate uses SHA-1 `CC:C1:BF:DA:2E:68:1D:51:F8:97:87:7D:8F:CD:4C:AF:18:61:5E:57` and the certificate SHA-256 above. Download a fresh Android client configuration to the ignored file `native/google-services.json`. Check its project ID against the console. Do not place production config in CI. Do not register the disposable CI signer on the original app.

On an authenticated signing computer, the helper can retrieve the config automatically via the official Firebase CLI if the file is absent. An existing config stays in place and must match the live project, app ID and OAuth clients. The script removes its temporary config after use. It leaves a newly signed APK only after checking the package, SDK levels, signer and alignment. It never publishes or installs the candidate.

Build with JDK 21, the included Gradle 9.8.2 wrapper, Android platform 37.0 and Build Tools 36.0.0 and 37.0.0. Set ANDROID_HOME, JAVA_HOME and put Build Tools 37.0.0 on PATH. Use Node 24 for the web project and Python 3.10+ with openpyxl for independent workbook verification.

Run the private build in PowerShell with the original APK path. The second command requires KEYSTORE from the earlier check. Enter the password only in local tool prompts.

```powershell
py -3 tools/build_linked_android.py --check-only .\SpendDiary-2.1.0.apk
py -3 tools/build_linked_android.py .\SpendDiary-2.1.0.apk
```

### Manual build and regression commands

```sh
android/gradlew -p native testDebugUnitTest lintRelease
android/gradlew -p native -Pcloud=true assembleRelease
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
apksigner sign --ks "$KEYSTORE" --ks-key-alias spenddiary --out SpendDiary-2.2.0.apk "$apk"
apksigner verify --verbose --print-certs SpendDiary-2.2.0.apk
zipalign -c -P 16 4 SpendDiary-2.2.0.apk
sha256sum SpendDiary-2.2.0.apk
python3 tools/verify_android_update.py SpendDiary-2.1.0.apk SpendDiary-2.2.0.apk
```

Test an update on disposable data before distribution. Use a fresh emulator for native instrumentation. The upgrade workflow uses disposable signing material. Do not run its cleanup on a personal phone.

## Recovery

Stop if the installer does not offer a normal update or any identity check fails. Do not uninstall or clear the original diary. If migration fails, keep both backups and retry recovery without confirming an empty ledger. A downgrade can fail or be unable to read the newer schema. Prefer a corrected build with a higher version code and the same signing key. Verify JSON recovery on an isolated installation before making any changes to the primary phone.
