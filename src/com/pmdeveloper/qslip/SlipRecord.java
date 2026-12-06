package com.pmdeveloper.qslip;

/**
 * Structured transaction parsed from an offline bank slip or paper receipt,
 * including OCR detail text, cashflow direction analysis, and attached photo path.
 */
public class SlipRecord {
    public String id;
    public String merchantOrBank;
    public double amount;
    public boolean isIncome;
    public String flowType;     // TRANSFER_OUT, TRANSFER_IN, PURCHASE_EXPENSE, INCOME_OTHER
    public String flowReason;   // Matched keyword / NLP signal explanation
    public String categoryKey;  // Food, Transport, Utilities, Shopping, Transfer, Income, Other
    public String dateText;
    public String refNo;
    public String detailText;   // Clean multi-line OCR text from the slip/receipt
    public String nlpKeywords;  // Compact OpenThai NLP extracted entities
    public String imagePath;    // Persistent JPEG path in filesDir/slips/
}
