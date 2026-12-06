# QSlip Production Release Checklist (`com.pmdeveloper.qslip`)

- **Developer:** `PM.Developer` (`4674917186032183887`) | **GitHub:** `https://github.com/motza007/qslip`
- **Website:** `https://motza007.github.io` | **Privacy Policy:** `https://gist.github.com/motza007/73cc9c6b4ef1409c74acff0114b6eb4a`

## Verified Green — v1.1.0, versionCode 2 (Ready for Lane B Play Console Queue)
- [x] **Release AAB:** `QSlip-release.aab` (`31,107,302 B`, SHA-256 `67F2340AD013C0D0D0589BFEDF9E2CE125B32DCAB3A90F68CD1E3D100C36C7B7`, `jarsigner -verify` passed).
- [x] **Release APK:** `QSlip-release.apk` (`31,329,356 B`, SHA-256 `DBFEE531E4547A066C31230CC945C8E398F5AE77B8AFB440C8E091B08EF12690`).
- [x] **Upload Signing Cert:** `release-keystore/qslip-release-upload.jks` (`CN=PM.Developer, OU=QSlip`, SHA-256 `2a519b5c8b3af773179472942dab39905ac6d262a92bc3961181c926fcf3dc64`).
- [x] **16 KB Alignment:** `useLegacyPackaging = false`, `zipalign -c -P 16 4` exited `0`.
- [x] **Billing SKU:** `qslip_pro_lifetime` (`pro-lifetime`, `฿149` / `$4.99`, Play Billing `8.0.0`).
- [x] **Play Store Graphics (`playstore_assets/`):** `icon_512.png`, `feature_graphic_1024x500_en/th.png`, `en/01..04.png`, `th/01..04.png`.
