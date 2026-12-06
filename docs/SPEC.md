# QSlip — Architecture Spec (`com.pmdeveloper.qslip`, v1.1.0)

- **Engine Reuse (`TECH-001` & `TECH-002`):** Bundled `libqtensor_ocr_jni.so` + lightweight offline Text OCR + OpenThai NLP Lite pipeline (`openthai22_text.qocr` 8.2 MB + `openthai20_nlp_lite.qnlp` 30.4 MB, fast quality mode). Heavy layout/table models removed. `QTensorOcrNative` stays strictly in `com.qtensor.ocr`.
- **Domain Features (v1.1.0):**
  1. Scan Thai bank slips (KBank, SCB, BBL, Krungthai, Krungsri, TTB, GSB, PromptPay, TrueMoney) & paper receipts/invoices 100% offline with lightweight text OCR (`nativeRunTextFile`).
  2. **Hybrid NLP + Keyword Analyzer (`SlipParser`):** Combines `nativeAnalyzeNlpJson` entities (`MONEY`, `ORGANIZATION`, `PERSON`, `DATE`) with Thai/EN financial keyword rules to extract **Amount (`THB / $`, skipping fee/balance lines)**, **Cashflow Direction (`Transfer Out`, `Transfer In`, `Purchase Expense`, `Salary / Income`)**, **Expense vs Income**, **Full OCR Detail Text**, and **Auto Category** (`Food`, `Transport`, `Utilities`, `Shopping`, `Transfer`, `Income`, `Other`).
  3. **Persistent Attached Slip Photos (`SlipLedgerStore`):** Stores downscaled upright JPEGs (`maxSide <= 1440`, Q82) under `filesDir/slips/slip_<id>.jpg`, shows thumbnails in Ledger rows, and opens a full-screen Fit/Zoom 100% viewer on tap (`KAIZEN-008`).
  4. **Overview Summary & Rich Export:** 1-viewport monthly Expense vs Income totals, category distribution bars, Ledger `All / Expense / Income` filter chips, and 10-column `.xlsx` / UTF-8 CSV export via `OcrExcelExporter`.
- **Monetization:** Free 5 slip scans/day (`DailyQuotaManager`) + One-Time Pro `qslip_pro_lifetime` (`฿149` / `$4.99`, Play Billing 8.0.0 localized `getFormattedPrice()`).
- **Design System (`KAIZEN-009` + `KAIZEN-010`):** Swiss Minimal FinTech Ceramic Light (`#F5F5F7`) / Carbon Dark (`#09090B`) + Single Ocean Blue `#0284C7`, 24dp monochrome vectors, ZERO emojis, 3-line Menu + EN/TH switcher.
