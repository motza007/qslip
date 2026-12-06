# QA Report — QSlip (v1.1.1, versionCode 3)
- **Device:** Samsung Galaxy S10 Lite (`SM-G770F`, `adb-RF8N30L7JBE-qFTOoF._adb-tls-connect._tcp`)
- **Build Tested:** Signed R8 `QSlip-release.apk` (`31,329,356 B`, SHA-256 `FDC6485A19A1301F4B78510E2B0E814E6A2350034483C1F3F7115175D19DF4AA`, `targetSdk 36`, `minSdk 26`, `arm64-v8a`, `zipalign -c -P 16 4` exit `0`)
- **VERDICT:** PASS (Static + Crypto + 16 KB + Live R8 Real-Slip Output Inspection `docs/qa_v111_detail.png` & `docs/qa_v111_ledger.png` + Dual Model Load `nativeLoadText rc=0 nativeLoadNlp rc=0` + 0 Crashes Verified)

## Verification Summary
- `aapt2 dump badging`: `com.pmdeveloper.qslip`, `versionCode='3'`, `versionName='1.1.1'`, `targetSdkVersion:'36'`, `arm64-v8a`, permissions limited to `CAMERA`, `INTERNET`, `ACCESS_NETWORK_STATE`, `BILLING` (zero `READ_MEDIA_IMAGES`).
- `jarsigner -verify`: `jar verified.` (`JARSIGNER_EXIT=0`) on `QSlip-release.aab` (`31,109,352 B`, SHA-256 `8DD1A5657CD1990167F285F05CE3C6857C2B3DD05650A3ACE4860EE9A2050275`).
- `apksigner verify`: `CN=PM.Developer, OU=QSlip`, SHA-256 `2a519b5c8b3af773179472942dab39905ac6d262a92bc3961181c926fcf3dc64` (`APKSIGNER_EXIT=0`).
- `zipalign -c -P 16 4`: `ZIPALIGN_16KB_EXIT=0`.
- Live S10 Lite R8 Launch & Real-Payload Detail Output QA: Cold start `627 ms`, `logcat` confirmed `QSlipAI : nativeLoadText rc=0 nativeLoadNlp rc=0`, **0 crashes**. Opened real KBank `-฿20,000.00` slip in Ledger (`docs/qa_v111_detail.png`) and verified clean plain Thai output (`โอนเงินสำเร็จ`, date/time, bank/recipient, `จำนวน: 20,000.00 บาท`, `ค่าธรรมเนียม: 0.00 บาท`, `เลขที่รายการ: 016339113320CPP07096`) in one glance with zero JSON, zero `<!-- BBOX -->`, zero Markdown, and zero `NLP:` tags.
