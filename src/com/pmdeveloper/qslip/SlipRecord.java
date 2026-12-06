package com.pmdeveloper.qslip;

/**
 * Structured transaction parsed from an offline bank slip or paper receipt.
 */
public class SlipRecord {
    public String id;
    public String merchantOrBank;
    public double amount;
    public boolean isIncome;
    public String categoryKey; // Food, Transport, Utilities, Shopping, Transfer, Other
    public String dateText;
    public String refNo;
}
