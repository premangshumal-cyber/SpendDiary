# SpendDiary Android checks

The test data is artificial. No test used a personal phone, an owner's records or the private release key. The reference revision for version 1 is `d172a140ea27f7cf8fa1229c53c41599b2aa21e8`.

## Reproduced locally

| Check                                                        | Result                                                                                                                           |
| ------------------------------------------------------------ | -------------------------------------------------------------------------------------------------------------------------------- |
| Node 24 lockfile installation, lint and PWA production build | Passed                                                                                                                           |
| Vitest and Playwright                                        | 5/5 and 8/8 passed, including the real offline worker, consent and 10,000-entry restore                                          |
| Version 1 Capacitor sync and unsigned release build          | Passed with CLI telemetry disabled                                                                                               |
| Signed handover APK                                          | Verified package, certificate and SHA-256                                                                                        |
| Chromium with v1 APK assets                                  | Eight restored, eight skipped on retry, duplicate rejected, total remained ₹12,350                                               |
| Migration document in Chromium                               | Wrong origin and missing database detected. No database created on probe. All 201 records matched in each of IndexedDB 10 and 20 |
| Native release, Android test APK and Android lint            | Built successfully. Lint reported zero errors and five warnings on the final app source                                          |
| Local Kotlin and Robolectric tests                           | 19/19 passed, including real SQLite, schema upgrade, disk reopen and Compose UI                                                  |
| JSON interoperability                                        | The offline PWA restored 14 native-exported rows, skipped 14 on retry and re-exported identical JSON values                      |
| XLSX                                                         | openpyxl verified both sheets, numeric values and formats, Unicode and literal formula-like text for two exported months         |

The example December ledger contains ₹6,850 in Saving, ₹4,500 in Credit Card and ₹1,000 in Cash. Its top two entries are Food › Lunch ₹250 and Travel ₹120. Tests also exercised tie ordering, leap day, the 2025–26 boundary, one paisa, monotonic edits, stale writes, interrupted staging, rollback and preserving a draft on a simulated insert failure. Additional host tests checked custom type and skip, pausing and recreating a draft with a note, cancelled picker callbacks, two back-to-back save requests, a damaged 513-row restore, invalidated confirmations and retry. Simulated permission denial, disk-full writes, short files, extra bytes and altered output preserved the ledger and the backup reminder. A simulated failure does not establish physical low-storage behavior.

[Pages checks](https://github.com/premangshumal-cyber/SpendDiary/actions/runs/50848750211) passed on the pull request. HTML, main JavaScript, stylesheet, Excel worker, service worker and manifest on the public website matched the local web production build byte for byte. This was a read-only check. No deployment was requested.

A separate browser-to-Room check used a ₹42.05 Food › Lunch purchase entered in the offline PWA. The native repository merged the downloaded JSON with the eight test expenses. The resulting ₹12,392.05 total, ID, timestamps, Bengali note and other fields matched. A second restore skipped that record. This test used the real browser export with the host Room implementation. The emulator separately exercised Android document selection.

The optional local comparison script accepted a reordered copy and detected changed text, a missing record, a duplicate ID and an empty ledger. It does not transmit or edit either file.

### Large file round trip

ArchiveTest staged 100,000 synthetic expenses in batches of 96, reconciled the Room cutover, wrote both formats and compared every JSON row and field to the source. A second disk-backed Room database added 100,000 rows on first restore and skipped 100,000 identical records on retry. The openpyxl check streamed all 100,000 rows in order and verified the date, category, type, numeric rupee value, format, payment method and Bengali note. Category and payment totals both equalled 15,437,500,000 paise (₹15,43,75,000). A separate test rejected the byte immediately after the 100 MiB JSON output limit.

These host tests exercise data processing. The on-device v1 WebView transfer used nine records.

## Layout

The three paired images compare the frontend from the supplied APK in desktop Chromium against native Compose rendered through Robolectric with native graphics at 780 × 1688 pixels and density 2. Both used the 21 December 2026 fixture. The native capture is a host render. Fonts and line boxes show minor differences. At this size the category grid starts at 185 dp and Save at 706 dp. The action links and month controls from the actual v1 app remain. Additional host interaction checks exercised 320, 360 in night mode, and 430 dp widths. Physical insets, large accessibility fonts, IME behavior and high-refresh-rate motion still need phone checks.

## Local database measurements

Nine runs per cell on the Linux build host. Durations below are median / nearest-rank p95, in milliseconds. With nine observations the latter equals the maximum. This small sample cannot establish production tail latency. The raw observations are in the evidence package.

| Workload     | Records |        Summary |    First 50 | Insert transaction |
| ------------ | ------: | -------------: | ----------: | -----------------: |
| Single month |       0 |    1.05 / 1.26 | 0.26 / 0.44 |        1.86 / 2.11 |
| Single month |  10,000 |   5.48 / 14.67 | 0.71 / 0.91 |        1.76 / 2.58 |
| Single month | 100,000 | 58.53 / 141.63 | 0.69 / 1.54 |       1.76 / 14.14 |
| Ten years    |       0 |    0.79 / 2.21 | 0.16 / 0.36 |        1.29 / 1.45 |
| Ten years    |  10,000 |    0.77 / 1.00 | 0.30 / 0.45 |        1.14 / 1.50 |
| Ten years    | 100,000 |    1.13 / 1.32 | 0.32 / 0.48 |        1.03 / 1.48 |

`ScaleTest` uses a disk-backed Room database, Android API 35 simulation and native SQLite. It checks counts and exact totals before and after temporary purchases. Summary includes the aggregate and Recent queries. The first-page test directly queries 50 records. Input, layout, scrolling, display, system storage policy and picker latency are outside these timings.

A repeat of the nine-run Room test in a fresh workspace session measured 60.57 ms median and 69.60 ms maximum for the 100,000-record single-month summary. The ten-year case measured 1.00 ms median and 1.14 ms maximum. Both sets of raw timings are included.

In a separate Linux session, an isolated Chromium 158 diagnostic read the v1 compound index via getAll and summed paise in JavaScript. The median / maximum was 0 / 1 ms empty, 322 / 347 ms for 10,000 rows and 3,350 / 3,491 ms for 100,000 in one month. This isolates the all-rows read pattern. Chromium and Robolectric use different runtimes, so the figures cannot establish an Android speedup factor.

## Android 15 release checks

[Native Android run 3](https://github.com/premangshumal-cyber/SpendDiary/actions/runs/50797996289) passed for [the application revision](https://github.com/premangshumal-cyber/SpendDiary/commit/55d28092d41a241d63ab0ac46b0c35ad73cdcab7). Subsequent changes cover tests, measurement scripts and documentation. CI used an Android 15 x86-64 Pixel 6 emulator, 780 × 1840 pixels at 320 dpi, software graphics, disabled animations and a disposable test key. The workflow disabled Wi-Fi and mobile data.

- The release test restored eight fixture rows into v1, saved an extra ₹2 in Food and Cash, stopped the package and used an in-place APK update. It did not reset data between versions.
- The v2 JSON file contained all eight original rows with identical fields, nine total and ₹12,352 across all months. The screen also showed ₹12,352. The test opened the on-device Excel file with openpyxl, checked the sheet names and category grand total and relaunched the app.
- Fresh debug instrumentation passed 2/2. It covered the Room 1 to 2 schema upgrade, including Bengali text and paise, and a double-tap Food › Lunch purchase followed by activity recreation and a summary check.
- An earlier run reached recovery after a reader timeout. The corrected reader loads an intercepted local document and serializes each batch explicitly. The later release upgrade passed. A subsequent profiling attempt opened Android's preview instead of choosing a file. The test now prefers an exact filename.
- The supplied v2 TEST-ONLY APK was also installed and launched on a separate local, software-only Android 15 emulator. Android reported a 15,862 ms cold launch. System UI stopped responding and an earlier v1 WebView renderer failed there. This environment had no hardware virtualization. Its timings and upgrade attempt are excluded from the comparison. CI builds its own copies and signs them with a different ephemeral key.

## Release measurements

The profile uses five force-stopped launches per build and size on the same isolated emulator. Activity Manager TotalTime measures initial display. The script separately waits for the entry label, enters 1234567.89, exercises long press, Back, month navigation and history, then samples gfxinfo and memory. The 10,000-record case puts all purchases in one month. The 100,000-record case puts 90,000 there and spreads 10,000 across the preceding ten years. Room storage measurements above use different distributions.

[The first complete native profile](https://github.com/premangshumal-cyber/SpendDiary/actions/runs/50848750168) recorded the following. The overall workflow failed later when Android terminated the v1 UI inspector with exit 137. No paired speedup can be derived from this run. A follow-up increases emulator memory to 4096 MiB, stops Gradle before profiling and retries only that failed read. Consult the pull request for the paired results.

| v2 records | Initial display median / maximum (ms) | PSS (MiB) | Janky / total frames | Frame p95 (ms) |
| ---------: | ------------------------------------: | --------: | -------------------: | -------------: |
|          0 |                           898 / 2,008 |      32.1 |              39 / 41 |            300 |
|     10,000 |                           813 / 1,202 |      34.7 |              94 / 96 |            200 |
|    100,000 |                             753 / 888 |      39.1 |              93 / 97 |            200 |

With five starts the nearest-rank p95 equals the maximum. Later runs benefit from caches. These samples do not show that larger ledgers are faster. PSS is an end-of-sequence sample. Android gfxinfo covers several actions in the application process and can omit work performed by a separate WebView renderer. The reported frame times miss the 60 Hz budget by a wide margin. Software graphics and runner contention limit interpretation. Use a physical device trace to isolate slow frames before declaring the responsiveness goal met.

## Remaining checks

No physical phone or owner-signed upgrade has been tested. The one-second usable entry goal, 50 ms p95 key-to-display, 100 ms p95 end-to-end save and 200 ms p95 month switch require timed interaction tests on a physical mid-range phone. The host query and commit measurements cover only part of these paths. There is no measured peak memory, precise missed-frame count by refresh rate, or real-user crash rate.

Repeat the in-place trial with the original signer on a spare device. Check real keyboard and gesture navigation, large-font layout, activity and process interruptions during file selection, time-zone broadcasts, low free space, document provider denial and older WebView versions. The API 26 minimum is a build setting. The Android emulator trial used API 35. Personal data stays offline and there is no shared server to load-test.
