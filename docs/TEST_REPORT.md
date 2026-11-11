# Test report (2026-11-09)
Levels: IMPLEMENTED < UNIT TESTED < DEVICE VERIFIED < RELEASE VERIFIED.

## Results
- JVM unit tests: **63 run, 0 failed**. Payloads for all 9 types (valid, invalid, escaping, ranges), barcode validation + check digits (EAN-13/8, UPC-A/E incl. a published UPC-E vector), generate-then-decode of all 7 symbologies, QR render + ZXing decode for every EC level, all 18 dot/eye/gradient combinations, every payload type, logo (cap, EC rule, finder clearance), quiet-zone clamp, blank/invisible/mismatch detection, SVG well-formedness and rasterise-then-decode of the square SVG, stores (save/rename/favourite/delete/dedupe, corrupt entries/file, encryption on disk, undecryptable entries preserved, history cap/dedupe), export naming, scan classification/risk warnings (incl. 100k-char and malformed input), ad policy.
- Lint (debug): 0 errors after fixing 2 real findings (ML Kit ExperimentalGetImage opt-in, IntentReset in contact insert); remaining warnings are version-update notices.
- Device (vivo V2312, Android 15), instrumented: **11/11 pass** (each run individually). Production ML Kit scanner decodes every style combination, logo codes, all payload types and all 7 barcode symbologies from rendered images; real Keystore encryption round trip (no plaintext password on disk); PNG saved to MediaStore decodes back; FileProvider share URI readable; SVG parses; oversized image handled; DataStore round trip.
- Compose UI tests on device: **8/8 pass** (home + 5 tabs, 9 types + barcode hub, website validation then verified design, Wi-Fi warning + validation, save then appears in My Codes, EAN-13 check-digit flow, settings -> privacy, Scan tab with camera permission starts the real CameraX preview + analyzer with no error).
- Release (R8) signed APK/AAB: installed on the phone, launches, onboarding shown, camera permission requested only when Scan opens, denial screen verified, no crash. aapt2: only CAMERA permission (INTERNET removed from ML Kit's merge).

## Bugs found and fixed by testing
Splash keep-on-screen released from composition could deadlock under test; UPC-E barcodes undecodable (ZXing margin too small, +8 module quiet zone added); Wi-Fi hex quoting incompatible with readers (removed); two lint errors; ML Kit silently adding INTERNET.

## NOT verified (do not assume)
- Scanning a real physical code with the live camera (pipeline starts and runs; no real code was shown to it). Needs a human holding a code in front of the phone.
- Other Android versions/devices, tablets, landscape, dark mode visuals, TalkBack, low-end performance.
- Photo-picker UI, share sheet UI, "Save as…" dialogs, gallery visual check (logic and file output tested).
- Opening link/dialer/email/contact/calendar/UPI intents (code paths exist; each needs an app that handles them).
- Camera switching and torch on hardware; Play pre-launch report; any ad integration (not implemented).
- Whole DeviceTests class in one run stalls intermittently on this vivo phone (process suspension); tests pass individually.
Not production-ready until a physical-camera scan test and the manual store steps are done.
