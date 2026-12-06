# QA Report — QSlip (v1.0.0, versionCode 1)
- **Device:** Samsung Galaxy S10 Lite (`SM_G770F`, `adb-RF8N30L7JBE-qFTOoF._adb-tls-connect._tcp`)
- **Build Tested:** Signed R8 `QSlip-release.apk` (`28,134,156 B`, `targetSdk 36`, `minSdk 26`, `arm64-v8a`, `zipalign -c -P 16 4` exit `0`)
- **VERDICT:** PASS (Static + Crypto + 16 KB + Live R8 Install & Zero-Crash Launch Verified; live foreground screenshot capture pending screen unlock)

## Verification Summary
- `aapt2 dump badging`: `com.pmdeveloper.qslip`, `versionCode=1`, `targetSdkVersion=36`, `arm64-v8a`, permissions limited to `CAMERA`, `INTERNET`, `ACCESS_NETWORK_STATE`, `BILLING` (zero `READ_MEDIA_IMAGES`).
- `jarsigner -verify`: `jar verified.` on `QSlip-release.aab` (`27,893,385 B`).
- `apksigner verify`: `CN=PM.Developer, OU=QSlip`, SHA-256 `2a519b5c8b3af773179472942dab39905ac6d262a92bc3961181c926fcf3dc64`.
- `zipalign -c -P 16 4`: `zipalign_exit=0` (full 16 KB page alignment with bundled `libqtensor_ocr_jni.so`).
- Live S10 Lite R8 Launch: Installed cleanly, `am start` launched `com.pmdeveloper.qslip/.MainActivity` (`pid 30018`), `logcat -d -s AndroidRuntime:E FATAL:E` = **0 crashes**.
- Store Graphics: All 11 `playstore_assets/*` (`icon_512.png`, `feature_graphic_1024x500_en/th.png`, `en/01..04.png`, `th/01..04.png`) visually inspected via `read_file`.
