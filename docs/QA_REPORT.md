# QA Report — QSlip (v1.1.0, versionCode 2)
- **Device:** Samsung Galaxy S10 Lite (`SM-G770F`, `adb-RF8N30L7JBE-qFTOoF._adb-tls-connect._tcp`)
- **Build Tested:** Signed R8 `QSlip-release.apk` (`31,329,356 B`, `targetSdk 36`, `minSdk 26`, `arm64-v8a`, `zipalign -c -P 16 4` exit `0`)
- **VERDICT:** PASS (Static + Crypto + 16 KB + Live R8 Install + Dual Model Load `nativeLoadText rc=0 nativeLoadNlp rc=0` + Zero-Crash Launch Verified; foreground screenshot capture pending screen unlock)

## Verification Summary
- `aapt2 dump badging`: `com.pmdeveloper.qslip`, `versionCode='2'`, `versionName='1.1.0'`, `targetSdkVersion:'36'`, `arm64-v8a`, permissions limited to `CAMERA`, `INTERNET`, `ACCESS_NETWORK_STATE`, `BILLING` (zero `READ_MEDIA_IMAGES`).
- `jarsigner -verify`: `jar verified.` (`JARSIGNER_EXIT=0`) on `QSlip-release.aab` (`31,107,302 B`).
- `apksigner verify`: `CN=PM.Developer, OU=QSlip`, SHA-256 `2a519b5c8b3af773179472942dab39905ac6d262a92bc3961181c926fcf3dc64` (`APKSIGNER_EXIT=0`).
- `zipalign -c -P 16 4`: `ZIPALIGN_16KB_EXIT=0` (full 16 KB page alignment with bundled `libqtensor_ocr_jni.so`).
- Live S10 Lite R8 Launch: Installed cleanly, `am start -W` launched `com.pmdeveloper.qslip/.MainActivity` (`PID=3815`), `logcat` confirmed `QSlipAI : nativeLoadText rc=0 nativeLoadNlp rc=0`, `logcat -d -b crash` = **0 crashes**.
- Store Graphics: All 11 `playstore_assets/*` (`icon_512.png`, `feature_graphic_1024x500_en/th.png`, `en/01..04.png`, `th/01..04.png`) visually inspected via `read_file`.
