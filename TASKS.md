# SpendDiary 2.2.0 release checks

22 December 2026 · Draft. Keep 2.1.0 installed and preserve an independent backup.

## Source and package

- The Capacitor app remains on main at `d172a140ea27f7cf8fa1229c53c41599b2aa21e8` at inspection. [PR 1](https://github.com/premangshumal-cyber/SpendDiary/pull/1) adds native 2.1.0 at `d731fd856868b8509335d9a5c03367fd7ba12b20`.
- [PR 2](https://github.com/premangshumal-cyber/SpendDiary/pull/2) started this review at `dbcecaded22face5a2de690e494b02d8e1df9be2`. The implementation under test is `5d718c11d7c935141c359e82fa6a4ecad2d97e0d`. See [the code changes](https://github.com/premangshumal-cyber/SpendDiary/commit/5d718c11d7c935141c359e82fa6a4ecad2d97e0d).
- The original 2.1.0 APK has one signer, valid v2 and v3 signatures, code 3, minimum API 26 and target API 37, package `in.premangshu.spenddiary`, and the original SHA-256 in [Release.md](Release.md). Its DEX contains the exported Room schema 2 identity and `diary.db`. No source SHA was embedded. The supplied APK remains outside the repository.
- The 2.2.0 candidate keeps the package, minimum and target SDK, increments the code to 4 and uses a Room 2 → 3 automatic migration. The CI trial ends in `.trial`. The historical separate edition ends in `.nativeapp`. Neither replaces the original.

## Functional coverage

| Area                                                                | Web and Capacitor                   | Native 2.1                                | Native 2.2 candidate                                 |
| ------------------------------------------------------------------- | ----------------------------------- | ----------------------------------------- | ---------------------------------------------------- |
| Entry, dates, integer paise, edit, delete, month and payment totals | IndexedDB                           | Room                                      | Room with guest and account separation               |
| Backup, restore and reports                                         | JSON and Excel export, JSON restore | Also encrypted backup and restore         | Also skips deleted cloud IDs during signed-in import |
| Lock and masked totals                                              | No native controls                  | Android credentials and screen protection | Retained                                             |
| Google account and cloud restore                                    | None                                | None                                      | Optional linked build, real device sign-in pending   |
| Guest records                                                       | Local                               | Local                                     | Import by explicit consent only, original retained   |

This comparison uses the repository documentation, source and tests. A separate original feature specification was unavailable. Physical device performance, app lock around account switching and accessibility still require checks.

## Firebase verification

The existing SpendDiary console showed project `spenddiary-eb774` on Spark, Android package `in.premangshu.spenddiary`, the approved support email and Google sign-in enabled. Both release fingerprints were added and confirmed after reopening settings. The default database showed `asia-south1`. The visible deployed rules matched `cloud/firestore.rules` on review. Manual indexes were empty. The last 24 hours showed no data for reads, writes and deletes. Storage, egress, Analytics and Gemini status were not independently established. No plan, rules or production records were changed.

## Verification

- Web checks ran with Node 24. `npm ci`, `npm run lint`, `npm test`, `npm run build`, `npm run test:e2e`, `node native/check-reader.cjs` and `npm audit` passed. Five unit and eight browser tests passed. The reader checked 201 synthetic records for each of two IndexedDB versions.
- [Cloud and Android tests](https://github.com/premangshumal-cyber/SpendDiary/actions/runs/50884195579). Against the local Firestore emulator 1.19.8 with the repository rules, `python3 cloud/check.py` checked owner isolation, malformed writes, mixed-batch rollback, timestamps and closure. 100 concurrent identities wrote and listed 500 records. The 10,000-record query returned 50,005,000 paise, with distinct IDs, matching expense values and valid operation IDs. This is a server pagination test, separate from the phone restore.
- [Android 8 rehearsal](https://github.com/premangshumal-cyber/SpendDiary/actions/runs/50884195665) uses Java 25 for the Firebase CLI and Java 21 for Gradle. Synthetic Google credentials run against localhost. Both seed and reinstall tests passed. The trial restored confirmed entries, excluded one unsynced entry, isolated a second account, reauthenticated and completed synthetic account deletion.
- [Android 15 checks](https://github.com/premangshumal-cyber/SpendDiary/actions/runs/50884205595) passed the Capacitor upgrade using a disposable common signer and separate native instrumentation. The local Android SDK installation lacked license acceptance, so rely on the CI runner for Android execution.
- Android CI passed 29 unit tests, including the new schema 2 → 3 guest ledger and draft test. The release lint artifact contained zero errors and five warnings. Three concern Compose modifier conventions, one an unnecessary API 26 icon qualifier and one an unused rupee vector. OSV returned no matches across 188 Android runtime coordinates.
- Six offline Gradle configuration checks used synthetic JSON. The expected release and demo trial passed. Wrong package, wrong certificate, absent web client and demo release failed as expected. The APK checker accepted the original and rejected reusing code 3 as an update. `python -B tools/test_release.py` passed with synthetic configurations and simulated keytool output. Original-key signing and Windows execution are still pending.

## Capacity and outstanding work

[Firestore free quotas](https://firebase.google.com/docs/firestore/pricing) include 50,000 reads, 20,000 writes and 20,000 deletes per day. A 10,000-record first restore uses roughly 10,000 document reads plus up to 128 warm-up records, rule checks, index charges and retries. With 100 active accounts recording five expenses each, the base cost is 500 writes plus transaction reads, catch-up and other sync traffic. These are estimates. Verify actual project usage. Keep Spark and avoid production load tests.

1. Use the [private signing checks](Release.md#find-the-original-key-privately) to locate the original signer and validate a fresh Android config. The browser did not return a usable config download and the Google Cloud OAuth console returned HTTP 403. Production OAuth client verification remains pending. No credentials belong in CI.
2. Verify a linked original-key release with the private signing environment. Run the two-APK checker and record the signed artifact hash. Rehearse a clean install and an in-place 2.1.0 update on a separate device with synthetic records and drafts before any personal installation.
3. Exercise Google login, cancellation, loss of network, expiry, account switching, sign-out, interrupted import and deletion recovery. Compare backup fields and totals after reopening. Verify restored rows on a second device. Preserve guest data independently.
4. Keep both PRs in draft until the remaining checks pass and release is authorized. Use [the recovery procedure](Release.md#recovery) if an update fails.
