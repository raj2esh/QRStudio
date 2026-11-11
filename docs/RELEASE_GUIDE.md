# Release guide
Signing: upload key at himtenduh `~/RJ/QRStudio_keys` (symlinked as `keystore.properties`), copy in `~/Secrets/qrstudio/`. Back it up off-machine. Release builds are signed automatically when `keystore.properties` exists.
Artifacts: `build-output/release/app-release.aab` (upload to Play) and `app-release.apk`.
Before publishing (manual): privacy-policy URL + contact email, store listing/screenshots/512 icon/feature graphic, content rating (Everyone), Data safety = no data collected, name/trademark check for "QR Studio", developer account (personal accounts need the 12-tester/14-day closed test), physical-camera scan test (see TEST_REPORT), decide on ads (needs AdMob IDs, UMP consent, INTERNET permission and a Data-safety change).
