# SpendDiary 2.0 Android upgrade

## Installation status

This is a release candidate. The public site and installed phone diary are independent. The website remains at [SpendDiary](https://premangshumal-cyber.github.io/SpendDiary/). The Android app uses its own private storage. There is no account, server or automatic sync.

**Do not uninstall version 1 or clear its data.** An unsigned APK cannot install. A test APK uses a disposable certificate and belongs only on an isolated test phone or emulator. It cannot replace the owner's app. A wrong-certificate error is a reason to stop.

## Standalone installation

Use this path for **SpendDiary 2** if the original v1 signing key is unavailable. It installs separately with the application ID `in.premangshu.spenddiary.nativeapp`. Its own database starts empty. It never accesses the old app's WebView or the browser's data. There is no automatic sync.

1. Keep the old installation. In the original app or website that holds your expenses, open **Summary → Backup & restore → Back up all expenses**. Save a new JSON file and keep a second private copy off the phone. Excel cannot be used for restore.
2. Open the signed standalone file `SpendDiary-2.0.0.apk` on Android 8 or later and choose **Install**. At the first standalone install, stop if Android asks to replace your original SpendDiary. The two apps should have separate icons. The new label is **SpendDiary 2**.
3. In **SpendDiary 2**, open **Summary → Backup & restore → Restore from file**, choose the JSON and check the expense count. Confirm **Restore missing entries**. Compare monthly totals, payment totals, oldest and newest entries. Close and reopen. Export another JSON to a new filename before making changes.
4. If anything is missing, preserve both installations and both backups. Reimporting identical IDs skips them. Existing local edits with the same ID remain local. An old backup may bring back previously deleted entries. Avoid maintaining two active copies of the same diary.

Standalone release 2.0.0 has version code 2. Its APK SHA-256 is `85000c263fb88af113fd3779f8d25c3284e96fe8bd2eb4ffdc7982a286148954`. The standalone certificate SHA-256 is `c131428d5225138d987f522a4f3ff8b374f58db6e8b0c1ddc635accd95ccdbc0`. These are public fingerprints. To make a later update, retain the standalone signing key privately, keep the same application ID and increment the version code.

Build from the repository root using JDK 21 with `android/gradlew -p native -Pstandalone=true testDebugUnitTest lintRelease assembleRelease`. Gradle writes the unsigned standalone APK to the same release output directory as the default build. Verify the application ID before signing. The earlier original-key signing tool is only for the original application ID.

## Original package upgrade

The following in-place instructions apply only to the original package, `in.premangshu.spenddiary`, using its original key. Skip this section for a standalone install.

### Protect the diary first

1. In version 1 open **Summary → Backup & restore → Back up all expenses**. Save to a new file. Copy it to a second private location off the phone. JSON and Excel exports are unencrypted. Keep older copies too.
2. Check that the JSON opens, has the correct count and contains both the oldest and newest expenses. Compare several month totals and all three payment totals. Keep a note of these privately. Excel cannot restore a diary.
3. Verify that the update has the same package, a higher version code and the **original** release certificate using the procedure below. Use only a release that passed the migration checks. Open the signed APK on the original phone and choose **Update**. Leave the phone unlocked until the transfer finishes. Do not start entering new records during recovery.
4. Check the same months, payments, types, notes and dates in version 2. Back up again to a different file. Recheck after closing and reopening. Keep the original backup even after successful migration.

### Optional offline comparison

On your private computer, compare the two JSON exports before editing any expense in version 2. Use the included `compare_backups.py` with Python 3.10 or newer. The script only reads the two local files. It keeps both ledgers in memory and reports counts without printing transaction details.

```powershell
py -3 .\compare_backups.py ".\before.json" ".\after.json"
```

Use the actual paths to the original and new exports. A match checks IDs and every field, ignores row order and verifies totals overall, by month, category and payment. A difference, invalid file or unexpectedly empty export is a reason to keep both copies and investigate. Never send private exports to the repository. The comparison does not verify reminder settings or prove that the original export included every expense on the phone.

## Recovery and website transfers

If **Recover previous diary** appears, the reader could not prove the transfer. The old WebView data remains in the package. Free device space if necessary and use **Retry**. If the read still fails, choose **Restore from file** and select the verified v1 JSON. Check the count before confirming. Never confirm an empty diary if previous records are expected. Without a verified backup, stop and keep the installed app intact for a corrective, higher-code build signed with the original key. Do not attempt to downgrade.

For browser records, explicitly back up on the website and restore the JSON from the phone's **Summary → Backup & restore**. The reverse also uses JSON. The current limit is 100 MiB. Existing IDs keep the local version. The result separates records added, identical records skipped and conflicting records preserved locally. Deleted entries from older backups can return. A JSON restore does not carry the monthly reminder setting. Matching amounts with different IDs are distinct expenses.

## Owner signing on Windows

Only use the existing private signing environment. Never send the key or password to a collaborator or a workflow. Use Android SDK Build Tools 37.0.0 and JDK 21. Place the verified unsigned APK in an empty private directory outside the repository. In PowerShell in that directory, run the following. Input the full path to the existing PKCS#12 file when prompted. The signing tools prompt for its password without placing it in shell history.

```powershell
$ErrorActionPreference = 'Stop'
$tools = Join-Path $env:ANDROID_HOME 'build-tools\37.0.0'
$unsigned = 'SpendDiary-2.0.0-UNSIGNED.apk'
$release = 'SpendDiary-2.0.0.apk'
$expected = '8bfe8110651ca6283cb982d4a5b15bc22accb1454ea498ef80e89ad2a0e2bd0b'
$hash = (Get-FileHash -Algorithm SHA256 $unsigned).Hash
if ($hash -ne '3f2195dd9f4af11f0d2536bf59c00794ad0c9465bbe282511e532dd5e2a30d07') {
    throw 'This is not the verified 2.0.0 handover binary. Stop before signing.'
}
& "$tools\zipalign.exe" -c -P 16 4 $unsigned
if ($LASTEXITCODE) { throw 'Alignment check failed' }
& "$tools\aapt.exe" dump badging $unsigned | Select-String 'package:|sdkVersion|targetSdkVersion|permission'
if ($LASTEXITCODE) { throw 'Cannot read manifest' }
```

The hash above applies only to the supplied unsigned binary. Check the displayed package `in.premangshu.spenddiary`, code `2`, name `2.0.0`, minimum SDK `26` and target SDK `37`. For a new local build the hash can differ. Verify the exact binary you plan to sign. Check the key fingerprint first.

```powershell
$key = Read-Host 'Full local path to SpendDiary-release.p12'
& keytool -list -v -keystore $key -storetype PKCS12 -alias spenddiary
if ($LASTEXITCODE) { throw 'Key check failed' }
```

The SHA-256 certificate fingerprint must equal the expected value above after removing colons. Stop on a mismatch. Never generate a replacement key. Once verified, sign a new output file.

```powershell
if (Test-Path $release) { throw 'Choose a clean output directory' }
& "$tools\apksigner.bat" sign --ks $key --ks-type PKCS12 --ks-key-alias spenddiary --out $release $unsigned
if ($LASTEXITCODE) { throw 'Signing failed' }
$cert = & "$tools\apksigner.bat" verify --verbose --print-certs $release
if ($LASTEXITCODE) { throw 'APK verification failed' }
$cert
if (-not ($cert -match "certificate SHA-256 digest: $expected$")) { throw 'Wrong certificate. Do not install.' }
& "$tools\zipalign.exe" -c -P 16 4 $release
if ($LASTEXITCODE) { throw 'Alignment check failed' }
Get-FileHash -Algorithm SHA256 $release
```

The signed APK has its own file hash. Record it privately. Before personal use, repeat the in-place test on a disposable installation of the original signed APK with synthetic records. For ADB use `adb install -r SpendDiary-2.0.0.apk` with just the intended device connected. Check the destination with `adb devices -l` first. Never use a data wipe or an uninstall to resolve an update error.

## Test without touching your diary

Use an empty Android 15 emulator or a spare test device. Use the two TEST-ONLY builds together. The version 1 test APK and the synthetic data are in the evidence package. The test certificate differs from the owner certificate.

1. Install version 1 TEST-ONLY. Transfer the synthetic file `summary-v1.json` to the test device. Restore it through **Summary → Backup & restore**. Select December 2026. Expect eight expenses and ₹12,350.
2. Enter a new ₹2 Food expense paid in Cash. Back up the nine expenses and check the total across all months. If today's date falls outside December 2026, the new purchase appears in its own month.
3. With networking disabled, install version 2 TEST-ONLY as an update. Check that exactly nine expenses remain. Close and reopen, then repeat the check. Back up the result under a new name and compare IDs and values. The all-month total should be ₹12,352.
4. Restore the eight-row file a second time. Expect zero new expenses. Try `invalid-duplicate-v1.json`. The app should reject it and leave all nine records unchanged. Reopen a monthly Excel export to check the amount columns and both totals.
5. Repeat on a separate clean test installation using the signed original v1 from the handover and an owner-signed v2 before considering a personal update. Never mix owner and test builds on the same installation.

The disposable builds are for evaluation only. Do not put personal data in them. All example JSON inputs are synthetic. Use the private backup made from your own installed app for any real recovery.

## Development and verification

The PWA uses the existing Node 24 lockfile and Pages workflow. Version 1 remains reproducible under `android/`. The native directory is a separate Gradle project sharing only the existing wrapper. Capacitor sync writes into the old project. The native release requires no npm step.

Run from the repository root with JDK 21, Android platform 37.0, Build Tools 36.0.0 and 37.0.0 and ANDROID_HOME set. On Windows use `android\gradlew.bat`.

```sh
android/gradlew -p native testDebugUnitTest lintRelease assembleRelease assembleDebugAndroidTest
python3 -m pip install openpyxl==3.1.5
python3 native/verify.py
```

The unsigned APK is `native/build/outputs/apk/release/SpendDiary-release-unsigned.apk`. Use Python 3.10 or later. The verification script opens two monthly fixture workbooks, a 100,000-row workbook and the all-month JSON under `native/build/evidence`. The tests also generate the three reference renders and a CSV with individual timings. Never use production records for these tests.

To reproduce the separate browser-side reader check, install npm dependencies, install the Playwright Chromium shell and run `node native/check-reader.cjs`. Set CHROMIUM_PATH to an existing compatible Chromium executable if preferred. For the legacy build set `CAP_TELEMETRY_DISABLED=1` before `npm run android:sync`.

The Native Android workflow uses a disposable emulator and a fresh test-only certificate for both release builds. It seeds v1 through the restore picker, saves one extra purchase, replaces the APK in place, verifies the JSON and spreadsheet, then uses a fresh test installation for independent instrumentation. Its cleanup applies only to the generated emulator. Never run that workflow's setup or cleanup against an owner's phone. The workflow has read-only repository access and does not publish APKs.

## Architecture and maintenance

- `Domain.kt` stores integer paise and stable ISO local dates. Sorting is date, creation time and ID descending. Category ties use the original order. A purchase charged to Credit Card is entered once. A later card repayment is not a new expense.
- `Ledger.kt` defines the Room entities, indexed month range, totals query, two-row Recent and paged history. Exported schemas 1 and 2 refer to Room only. Schema 2 adds drafts. Keep old schemas and use explicit or generated migrations. Never enable destructive fallback.
- `DiaryModel.kt` owns immutable UI state and serializes draft writes with ledger commits. An edit has its own slot and revision. A commit clears its draft in the same transaction. The app acknowledges a save only after commit. A sudden kill can still lose a final input event before a pending draft write completes.
- `Legacy.kt` loads only a bundled document in the app's default WebView profile at the Capacitor HTTPS origin on first upgrade. Normal screens never load it. The reader enumerates the database before opening it, rejects unexpected versions and reads up to 96 rows per request. Dexie schema numbers 1 and 2 correspond to IndexedDB versions 10 and 20. A valid empty source differs from an absent database. Retry clears only temporary staging. The ledger, reminder and completion marker commit together after comparing fields, IDs, counts and grouped integer totals. The legacy source is retained. A later launch cannot silently reimport deleted rows.
- `Repository.kt`, `Backup.kt` and `Excel.kt` handle validated staging, checked merges and streaming output. JSON is format 1, capped at 100 MiB. A private temporary file holds a single transactional snapshot. After the document provider closes, output is read back and compared before the reminder advances. A provider that cannot reopen a file reports a verification failure. Interrupted exports may leave a partial destination. Always retry with a new name.
- The UI uses the original icon paths, fixed light palette and IBM Plex Sans 400, 500 and 600. The bundled TrueType subsets use the matching Plex Devanagari rupee glyph. Both font licences are in the APK.
- One hundred independent users mean one hundred isolated phone databases. There are no accounts, remote logs, servers, shared ledgers or background sync jobs. No shared-service capacity claim is made.
