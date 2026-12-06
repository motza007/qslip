package com.pmdeveloper.qslip;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure offline regex & Thai/EN bank-slip heuristic parser on top of QTensor OpenThai 2.2 OCR text.
 */
public final class SlipParser {
    private static final Pattern AMOUNT_PATTERN = Pattern.compile(
            "(?:THB|฿|USD|\\$|บาท|จำนวน|ยอดสุทธิ|รวม|TOTAL|AMOUNT)?\\s*([0-9]{1,3}(?:,[0-9]{3})*(?:\\.[0-9]{1,2})?|[0-9]+\\.[0-9]{2})",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DATE_PATTERN = Pattern.compile(
            "(\\d{1,2}[\\s/\\-](?:ม\\.ค\\.|ก\\.พ\\.|มี\\.ค\\.|เม\\.ย\\.|พ\\.ค\\.|มิ\\.ย\\.|ก\\.ค\\.|ส\\.ค\\.|ก\\.ย\\.|ต\\.ค\\.|พ\\.ย\\.|ธ\\.ค\\.|Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec|\\d{1,2})[\\s/\\-]\\d{2,4})",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern REF_PATTERN = Pattern.compile(
            "(?:Ref|รหัสอ้างอิง|เลขที่รายการ|Trace)[:\\s#]*([A-Z0-9\\-]{6,24})",
            Pattern.CASE_INSENSITIVE);

    private SlipParser() {}

    public static SlipRecord parse(String rawOcr) {
        SlipRecord r = new SlipRecord();
        r.id = String.valueOf(System.currentTimeMillis());
        r.dateText = new SimpleDateFormat("dd/MM/yyyy", Locale.US).format(new Date());
        r.merchantOrBank = detectBankOrMerchant(rawOcr);
        r.amount = extractBestAmount(rawOcr);
        r.isIncome = isLikelyIncome(rawOcr);
        r.categoryKey = inferCategory(rawOcr, r.merchantOrBank);
        r.refNo = extractRef(rawOcr);
        return r;
    }

    private static String detectBankOrMerchant(String text) {
        if (text == null || text.trim().isEmpty()) return "Slip / Receipt";
        String low = text.toLowerCase(Locale.US);
        if (low.contains("kbank") || text.contains("กสิกร") || low.contains("k+")) return "KBank / K+";
        if (low.contains("scb") || text.contains("ไทยพาณิชย์")) return "SCB Easy";
        if (low.contains("krungthai") || low.contains("ktb") || text.contains("กรุงไทย")) return "Krungthai NEXT";
        if (low.contains("bangkok bank") || low.contains("bbl") || text.contains("กรุงเทพ")) return "Bangkok Bank";
        if (low.contains("krungsri") || low.contains("bay") || text.contains("กรุงศรี")) return "Krungsri";
        if (low.contains("ttb") || text.contains("ทีทีบี")) return "ttb touch";
        if (low.contains("gsb") || text.contains("ออมสิน")) return "GSB MyMo";
        if (low.contains("promptpay") || text.contains("พร้อมเพย์")) return "PromptPay";
        if (low.contains("7-eleven") || text.contains("ซีพี ออลล์")) return "7-Eleven";
        if (low.contains("grab")) return "Grab";

        String[] lines = text.split("\\r?\\n");
        for (String line : lines) {
            String clean = line.replaceAll("[|#*`]", "").trim();
            if (clean.length() >= 3 && clean.length() <= 36 && !clean.matches("^[0-9.,:\\-/\\s]+$")) {
                return clean;
            }
        }
        return "Receipt";
    }

    private static double extractBestAmount(String text) {
        if (text == null) return 0.0;
        double best = 0.0;
        String[] lines = text.split("\\r?\\n");
        for (String line : lines) {
            boolean priority = line.toLowerCase(Locale.US).matches(".*(total|amount|thb|บาท|จำนวนเงิน|ยอดรวม|สุทธิ).*");
            Matcher m = AMOUNT_PATTERN.matcher(line);
            while (m.find()) {
                try {
                    String num = m.group(1).replace(",", "");
                    double val = Double.parseDouble(num);
                    if (val > 0 && val < 10_000_000.0) {
                        if (priority) return val;
                        if (line.contains(".") && val > best) best = val;
                        else if (best == 0.0 && val >= 5.0) best = val;
                    }
                } catch (Exception ignored) {
                }
            }
        }
        return best;
    }

    private static boolean isLikelyIncome(String text) {
        if (text == null) return false;
        String low = text.toLowerCase(Locale.US);
        return low.contains("received") || text.contains("รับเงิน") || text.contains("เงินเข้า");
    }

    private static String inferCategory(String text, String merchant) {
        String s = ((text != null ? text : "") + " " + merchant).toLowerCase(Locale.US);
        if (s.contains("7-eleven") || s.contains("cafe") || s.contains("coffee") || s.contains("food")
                || s.contains("อาหาร") || s.contains("กาแฟ")) return "Food";
        if (s.contains("grab") || s.contains("ptt") || s.contains("fuel") || s.contains("bts")
                || s.contains("น้ำมัน") || s.contains("เดินทาง")) return "Transport";
        if (s.contains("mea") || s.contains("pea") || s.contains("ais") || s.contains("true")
                || s.contains("ค่าไฟ") || s.contains("ค่าน้ำ")) return "Utilities";
        if (s.contains("shopee") || s.contains("lazada") || s.contains("central") || s.contains("lotus"))
            return "Shopping";
        if (s.contains("kbank") || s.contains("scb") || s.contains("promptpay") || s.contains("krungthai")
                || s.contains("bangkok bank") || s.contains("krungsri")) return "Transfer";
        return "Other";
    }

    private static String extractRef(String text) {
        if (text == null) return "";
        Matcher d = DATE_PATTERN.matcher(text);
        if (d.find()) {
            // Keep parser fast; return ref pattern below if matched
        }
        Matcher m = REF_PATTERN.matcher(text);
        return m.find() ? m.group(1) : "";
    }
}
