# Architecture
Single-module app, clean layering with manual DI (`AppContainer`), MVVM with StateFlow.

- `domain/` pure Kotlin, JVM-testable: `Payloads` (9 content builders + validation), `Barcodes` (check digits, per-symbology rules), `ScanAnalysis` (classify untrusted scans + risk warnings), `Models`, `AdPolicy`.
- `core/` engine, no Android types: `QrEngine` (ZXing `Encoder` -> module matrix -> own rasteriser: dot/eye styles, gradient, logo plate, quiet zone; decode-verify), `QrSvg`, `BarcodeEngine`, `Scanning` (ML Kit analyzer + image scan).
- `data/` `CodeLibrary` + `HistoryStore` (atomic JSON files), `SecretCodec` (Android Keystore AES-GCM for Wi-Fi payloads), `SettingsStore` (DataStore), `Images` (PNG, MediaStore, FileProvider share, SAF write), `LogoStore`.
- `ui/` Compose screens, `ViewModels.kt`, navigation in `AppRoot`.

Key decisions
- Rendering is a pure-pixel rasteriser (not Canvas) so exactly the same code runs in JVM tests and decodes with ZXing; modules are pixel-aligned (integer cell size).
- Saved codes store payload + style, not images: no image files can go missing; exports re-render at full size.
- Logo size is capped per error-correction level and aligned to whole modules; every export is decoded again and the user is warned if it fails.
- Wi-Fi payloads (secrets) are encrypted at rest in the library and history; other payloads are stored plain.
- Ads: no SDK bundled (needs AdMob credentials + consent and INTERNET). `AdPolicy` encodes where ads may never appear and is unit tested.
- Manifest removes the INTERNET/ACCESS_NETWORK_STATE permissions that ML Kit declares transitively.
