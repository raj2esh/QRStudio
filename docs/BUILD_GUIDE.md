# Build guide
Local edit in `/home/raj/QRStudio`; build on himtenduh (`~/RJ/QRStudio`, DocuSmart toolchain via `env.sh`).
```
./sync.sh                      # rsync sources (excludes build dirs, keystore.properties)
./gw.sh :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest
./gw.sh :app:bundleRelease :app:assembleRelease
```
`gw.sh` uses the toolchain `gradle` (the wrapper cannot download Gradle from that server). Device tests: `adb install` both debug APKs, keep the app in the foreground, run each `am instrument -w -e class app.qrstudio.DeviceTests#<method> app.qrstudio.debug.test/androidx.test.runner.AndroidJUnitRunner` (the full class can stall on the vivo phone, see TEST_REPORT).
