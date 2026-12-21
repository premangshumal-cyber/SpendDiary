# SpendDiary 2.2.0 candidate for Android

![SpendDiary](branding/wordmark.webp)

Draft dated 22 December 2026 • Application ID `in.premangshu.spenddiary`

## What the app keeps

You enter an amount, expense date, category, payment method and optional type and note. The app records an entry ID and creation and edit times for sorting, editing and restoring entries. It saves unfinished entries, backup reminder settings and privacy preferences. The information is used to maintain your expense history and calculate summaries. The app does not connect to bank accounts or initiate payments.

The Android app requests internet and network status permissions for optional cloud features. Guest mode works offline. The app does not include advertising or Firebase Analytics. It does not request contacts, location, messages or a device identifier. It stores the ledger in your app's private Android storage. The database has no separate password or database encryption layer. Protect the phone with a strong screen lock and keep Android updated.

## Optional Google account and cloud storage

The account button opens a choice between signing in and continuing as a guest. Signing in uses Google and Firebase Authentication. The app uses your account ID to keep a separate local diary and to restrict your Firestore records. The account view may display your email, name and a profile photo downloaded from Google. Authentication state can persist across app restarts.

Your signed-in diary syncs amounts, dates, categories, types, payment methods, notes, record IDs, timestamps and revision information to Cloud Firestore. These records do not have end-to-end encryption. The app retains deletion markers with IDs and sync metadata to prevent deleted records from reappearing. Guest expenses stay separate unless you approve an import into the displayed account. Import copies expenses and leaves originals on the device. Drafts and privacy preferences are local.

Only changes confirmed by the server can be restored on another device. Pending changes remain in local storage when offline or signed out. Signing out stops background sync for that account and keeps its local diary. Signing back into the same account allows it to resume. Review conflicts before choosing which version to keep.

**Delete SpendDiary account** asks you to verify the same Google account. It removes that account's cloud expenses, its local diary on this installation and its Firebase Authentication account. A permanent marker containing the UID in its path and a closed flag blocks stale uploads. If interrupted, return with the same account to finish deletion. Other devices may retain local copies. The Google account, guest diary and separate backups remain. **Erase local data** clears this app's local data for all accounts, including pending changes, without deleting cloud records.

## Your controls

Open **Summary → Privacy and security** using the three dots, or go through **Backup & restore → Privacy & security**.

- App lock uses system authentication on supported phones. Android checks a strong biometric or the device PIN, pattern or password. SpendDiary does not receive a biometric template or your device credential. Other users enrolled on the device may also unlock the diary. Leaving the app or two minutes of inactivity locks it. Removing a device credential may require setting one up again.
- Screen protection asks Android to block screenshots and recording, including recent previews. Support varies by device. Android 13 and newer also receive a request to omit recent snapshots by default. This does not prevent someone from photographing your display.
- Hide amounts masks numeric amounts in Summary and History. Charts, notes and the entry and export screens can still reveal information.

## Backups, files and migration

Android's document picker lets you select a file or destination. A chosen cloud provider may upload or retain the file under its own policies. Ordinary JSON contains all expenses and notes, while Excel contains the selected month. Both are readable without a password. Use the encrypted backup option for a private Android copy. Keep the passphrase separately. There is no reset service. Temporary private export files are removed after use and leftover files are checked at startup.

The original app's private WebView data is retained after migration for recovery. Automatic system cloud backup is disabled and transfer exclusions are configured. Device manufacturers may implement transfer differently. Keep an independent backup when changing phones, especially for guest or unsynced records. The web app and separately installed SpendDiary 2 each have separate storage. Browser use also involves your browser and website host.

## Retention and removal

The app keeps data until you remove it. Deleting a single entry removes it from the live ledger. Older exports or retained migration data can still contain it. Guest restore can bring deleted expenses back. Signed-in restore skips known deletion markers. To erase this installation, choose **Erase local data**, review the warning and confirm twice. Android clears local settings, drafts, migration data and the ledger. This does not erase external files, other installations or browser data. Delete those copies separately.

## Updates and support

Changes will be dated here and reflected in the app. For public technical questions use [SpendDiary issues](https://github.com/premangshumal-cyber/SpendDiary/issues). Never post personal data, backups, passwords or keys. A private support email has not been supplied for this release.
