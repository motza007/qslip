# QSlip Production Release Checklist (`com.pmdeveloper.qslip`)

- **Developer:** `PM.Developer` (`4674917186032183887`) | **GitHub:** `https://github.com/motza007/qslip`
- **Website:** `https://motza007.github.io` | **Privacy Policy:** `https://gist.github.com/motza007/73cc9c6b4ef1409c74acff0114b6eb4a`

## Verified Green (Ready for Lane B Play Console Queue)
- [x] **Release AAB:** `QSlip-release.aab` (`27,893,385 B`, SHA-256 `F32EF6C7B971BB373E4491D3A365831CFAE28AEA9B9FD533F5E222842FBDE5F5`, `jarsigner -verify` passed).
- [x] **Release APK:** `QSlip-release.apk` (`28,134,156 B`, SHA-256 `BF9E11E71835435576A4F769822C7EAF6D2A6F84FAB973903041BA1375BFF80B`).
- [x] **Upload Signing Cert:** `release-keystore/qslip-release-upload.jks` (`CN=PM.Developer, OU=QSlip`, SHA-256 `2a519b5c8b3af773179472942dab39905ac6d262a92bc3961181c926fcf3dc64`).
- [x] **16 KB Alignment:** `useLegacyPackaging = false`, `zipalign -c -P 16 4` exited `0`.
- [x] **Billing SKU:** `qslip_pro_lifetime` (`pro-lifetime`, `฿149` / `$4.99`, Play Billing `8.0.0`).
- [x] **Play Store Graphics (`playstore_assets/`):** `icon_512.png`, `feature_graphic_1024x500_en/th.png`, `en/01..04.png`, `th/01..04.png`.
