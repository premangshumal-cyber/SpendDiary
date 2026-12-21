# SpendDiary

## Android 2.2.0 candidate · code 4

This draft adds optional Google sign-in and offline sync. The previous installation is 2.1.0, code 3. See [release checks and open requirements](TASKS.md) before building or installing. The CI trial uses a separate package and does not sign in to production.

The native candidate is built from `native/`. The original React web app remains in `src/` and the legacy Capacitor build in `android/` supports migration testing. Do not sign or distribute the legacy project as an update. Use [installation and key management](Release.md), [the privacy policy](Privacy.md) and [release history](CHANGELOG.md). Earlier 2.0 documents describe historical builds only.

The default native target updates `in.premangshu.spenddiary` with its original signing certificate. Keep the original app installed. Back up all months before updating. A separate **SpendDiary 2** installation needs an explicit JSON transfer.

[Open SpendDiary](https://premangshumal-cyber.github.io/SpendDiary/) · [Build and deployment](https://github.com/premangshumal-cyber/SpendDiary/actions/workflows/pages.yml)

The web app is an installable personal expense diary for a phone. It starts empty. It uses Indian rupees, stores integer paise and uses your device's local calendar. There is no login, analytics or application server.

## Publish on GitHub Pages

1. In [Settings → Pages](https://github.com/premangshumal-cyber/SpendDiary/settings/pages), set **Build and deployment → Source → GitHub Actions**.
2. In [Actions → SpendDiary Pages](https://github.com/premangshumal-cyber/SpendDiary/actions/workflows/pages.yml), choose **Run workflow**, select **main**, then **Run workflow**. You can also re-run a failed deployment after enabling Pages.
3. Wait for both build and deploy to succeed, then open the app link above. Each push to main tests the app and publishes only the built dist folder. Pull requests only run the checks.

## Install on your phone

Open the link online once. On Android, open the Chrome menu and choose **Install and create shortcut → Install** or **Add to Home screen → Install**, depending on your version. In Safari on iPhone use **Share → Add to Home Screen**, enable **Open as Web App** if offered, then tap **Add**.

Launch the app from the new icon while connected. Allow the offline files to finish downloading, then close and reopen in aeroplane mode to check. Use the installed app consistently. Some phones keep browser and installed app storage separate.

## Daily use

- Enter an amount using the keypad. Tap a category once to select it. Tap twice within 300 ms, hold for 500 ms, or tap the hint below the tiles to pick a type. A custom type can contain up to 60 characters.
- Tap the date to backdate an entry. Choose Saving, Credit Card or Cash. Add an optional note, then tap Save. Each entry supports up to nine rupee digits and two paise digits.
- Record a card purchase once under Credit Card. **Do not record the later card bill payment as a second expense.**
- Use Summary to switch months. Recent shows the last two entries by expense date and creation time. See all loads 50 at a time. Edit an entry or confirm its deletion there.
- Export to Excel writes the selected month to `SpendDiary_YYYY-MM.xlsx`. The first sheet has the transactions and the second has category and payment totals. Export runs in a separate worker. The offline cache includes the worker so the first export also works offline. SheetJS only executes when you choose export.
- When prompted about an update, choose Later to finish your entry. Save it before choosing Reload. The app checks for updates on launch and periodically when active.

## Protect your records

**Summary → Backup & restore → Back up all expenses** saves a JSON file for every month. Keep the downloaded file private and copy it to safe storage off your phone. Check the file was saved. The monthly reminder appears in the app from the next month. It cannot verify that a download was retained.

Use **Restore from file** and select a SpendDiary JSON backup (up to 100 MiB). Review the count and confirm. Restore checks the format, version, unique IDs, dates, amounts and fields before a single database transaction. It adds only missing IDs, keeps existing versions and can bring back entries deleted since that backup. Excel files cannot restore your diary.

Records live in this browser's IndexedDB. Persistent storage is requested but the browser decides whether to grant it. Clearing site data, private browsing, uninstalling, changing browser or losing a phone can lose access. Back up before moving devices or clearing anything. There is no cloud copy or password recovery. The backup and spreadsheet are unencrypted. Never commit them or share them publicly.

GitHub Pages projects on the same hostname share an origin. Only host trusted code under this account's Pages hostname. The service worker is scoped to /SpendDiary/.

## Development

Use Node.js 24 with npm. The lockfile pins dependencies including the official SheetJS 0.20.3 tarball from cdn.sheetjs.com.

```sh
npm ci
npm run dev
```

For a production check, run the following from the repository root.

```sh
npm run lint
npm test
npm run build
npx playwright install --with-deps chromium --only-shell
npm run test:e2e
```

Use `npm run preview` to try the built app under /SpendDiary/. Offline registration is enabled in the production build. Set CHROMIUM_PATH to use an existing compatible Chromium executable. The update test temporarily modifies the built worker and restores it before deployment. Run the browser tests serially with the supplied configuration.

- src/ledger.ts holds the money, calendar, totals and backup rules.
- src/storage.ts owns Dexie transactions, migration and indexed monthly reads. For future releases, append a schema version with a migration, retain older versions and test with existing records. Keep the database name and origin stable.
- src/Entry.tsx, src/Sheet.tsx, src/Summary.tsx and src/ui.module.css implement the phone screens.
- src/pwa.ts handles update consent. src/excel.worker.ts constructs the workbook. The app bundles IBM Plex Sans in three weights and uses the matching Devanagari font for the rupee glyph.
- src/ledger.test.ts and tests/phone.spec.ts use synthetic records in isolated test contexts. No fixtures are loaded into the app.

## Native Android 2.0 candidate

**SpendDiary 2** is the independent edition for a new signing identity. Build it with `android/gradlew -p native -Pstandalone=true assembleRelease`. It installs beside the old app. To transfer records, export the original diary as JSON and restore that file in SpendDiary 2. Follow the [standalone installation instructions](Android-Upgrade.md#standalone-installation).

[Upgrade, recovery and signing](Android-Upgrade.md) · [Test results and performance measurements](Android-Checks.md)

The Kotlin and Compose Android project lives in `native/`. It uses Room for expenses, drafts and settings and keeps file operations offline. With JDK 21 and the Android SDK set up, run `android/gradlew -p native assembleRelease` from the repository root. This produces an unsigned candidate. A disposable test signature cannot update an owner's installed app. Keep the original app and an off-device JSON backup.

The web application above and its Pages deployment stay independent.

## Legacy Android 1.0 for migration testing

The version 1 Android edition uses Capacitor with the same React interface, IndexedDB schema and offline Excel worker. Its application ID is `in.premangshu.spenddiary`. Use Android 8 or later with an up-to-date Android System WebView. The APK contains the app files, has no internet permission, and does not fetch updates from the website.

The APK and browser keep separate databases. To move records, first use **Summary → Backup & restore → Back up all expenses** in the original app. Select that JSON file under **Restore from file** in the new app. Confirm the count and check your totals. Keep the original installation intact. Keep a separate backup off the phone. Android exports use the system document picker.

Install updates over the existing app. Each update needs a higher versionCode and the same release signing key. Keep signing material outside the repository. Never commit the key, password, backups or generated APK.

To reproduce an unsigned Android release, install JDK 21, Android SDK platform 37.0 and Build Tools 37.0.0, then set ANDROID_HOME and JAVA_HOME. From the repository root run the following commands.

```sh
npm ci
CAP_TELEMETRY_DISABLED=1 npm run android:sync
cd android
./gradlew :app:assembleRelease
```

Sign the unsigned package in app/build/outputs/apk/release with Android Studio or apksigner. The Android checks workflow uses a disposable test certificate on a fresh emulator. It cannot sign or publish personal updates.

### Reference palette

The dominant colours sampled from the supplied WebP screenshots are blue `#1D40BB`, dark button `#14171F`, tile `#F3F5F7`, white page `#FFFFFF` and backdrop `#6A6F79`. Small regions such as text and thin bars use representative colours because the WebP files contain compression variations.
