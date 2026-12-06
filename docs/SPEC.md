# QSlip — Architecture Spec (`com.pmdeveloper.qslip`)

- **Engine Reuse (`TECH-001` & `TECH-002`):** Bundled `libqtensor_ocr_jni.so` + 27.5 MB 3-model offline pipeline (`openthai22_text.qocr` + `pp_doclayout_m.qlayout` + `slanet_plus.qtable` with `layoutMaxSide = 0` per `KAIZEN-007`). `QTensorOcrNative` stays strictly in `com.qtensor.ocr`.
- **Domain Features:**
  1. Scan Thai bank slips (KBank, SCB, BBL, Krungthai, Krungsri, TTB, GSB, PromptPay) & paper receipts/invoices offline.
  2. `SlipParser`: Extracts **Amount (`THB / $`)**, **Bank / Merchant**, **Date & Time**, **Reference ID**, **Expense vs Income**, and **Auto Category** (`Food`, `Transport`, `Utilities`, `Shopping`, `Inventory`, `Transfer`, `Other`).
  3. **Overview Summary Tab (`KAIZEN-008`):** 1-viewport monthly Expense vs Income totals, category distribution bars, and 1-tap **Export Excel (`.xlsx`)** / **UTF-8 CSV** using pure-Java `OcrExcelExporter`.
  4. **Ledger Tab:** Clean `>= 56dp` rows with tap-to-edit amount/category/merchant and instant delete.
- **Monetization:** Free 5 slip scans/day (`DailyQuotaManager` + Rewarded Ad slot ready for v1.1) + One-Time Pro `qslip_pro_lifetime` (`฿149` / `$4.99`, Play Billing 8.0.0 localized `getFormattedPrice()`).
- **Design System (`KAIZEN-009` + `KAIZEN-010`):** Swiss Minimal FinTech Ceramic Light (`#F5F5F7`) / Carbon Dark (`#09090B`) + Single Ocean Blue `#0284C7`, 24dp monochrome vectors, ZERO emojis, 3-line Menu + EN/TH switcher.
