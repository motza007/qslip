package com.pmdeveloper.qslip;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure offline hybrid analyzer combining QTensor OpenThai 2.2 lightweight text OCR,
 * OpenThai 2.0 NLP Lite entities, and Thai/EN financial keyword rules.
 */
public final class SlipParser {
    private static final Pattern AMOUNT_PATTERN = Pattern.compile(
            "(?:THB|฿|USD|\\$|บาท|จำนวนเงิน|จำนวน|ยอดโอน|ยอดชำระ|ยอดสุทธิ|รวมทั้งสิ้น|รวม|TOTAL|AMOUNT|NET)?\\s*([0-9]{1,3}(?:,[0-9]{3})*(?:\\.[0-9]{1,2})?|[0-9]+\\.[0-9]{2})",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DATE_PATTERN = Pattern.compile(
            "(\\d{1,2}[\\s/\\-](?:ม\\.ค\\.|ก\\.พ\\.|มี\\.ค\\.|เม\\.ย\\.|พ\\.ค\\.|มิ\\.ย\\.|ก\\.ค\\.|ส\\.ค\\.|ก\\.ย\\.|ต\\.ค\\.|พ\\.ย\\.|ธ\\.ค\\.|Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec|\\d{1,2})[\\s/\\-]\\d{2,4})",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern REF_PATTERN = Pattern.compile(
            "(?:Ref(?:erence)?|รหัสอ้างอิง|เลขที่รายการ|เลขที่อ้างอิง|Trace|Inv(?:oice)?\\s*No\\.?)[:\\s#]*([A-Z0-9\\-]{6,26})",
            Pattern.CASE_INSENSITIVE);

    private static final String[] INCOME_KEYWORDS = {
            "เงินเข้า", "โอนเข้า", "รับโอน", "ได้รับเงิน", "ยอดเข้า", "รับชำระ",
            "คืนเงิน", "เงินเดือน", "โบนัส", "รายรับ", "transfer in", "received",
            "incoming", "credit", "deposit", "refund", "cashback", "salary", "income"
    };
    private static final String[] TRANSFER_OUT_KEYWORDS = {
            "โอนเงินสำเร็จ", "โอนออก", "โอนไปยัง", "โอนให้", "โอนเงิน", "หักบัญชี",
            "ถอนเงิน", "จ่ายบิล", "สแกนจ่าย", "promptpay transfer", "transfer out",
            "transfer successful", "debit", "bill payment", "top up", "เติมเงิน"
    };
    private static final String[] PURCHASE_KEYWORDS = {
            "ใบเสร็จรับเงิน", "ใบกำกับภาษี", "ชำระเงิน", "ชำระค่า", "รวมทั้งสิ้น",
            "ยอดสุทธิ", "ยอดชำระ", "tax invoice", "receipt", "payment", "paid",
            "grand total", "subtotal", "cashier", "vat"
    };

    private SlipParser() {}

    public static SlipRecord parse(String rawOcr) {
        return parse(rawOcr, "", "");
    }

    public static SlipRecord parse(String rawOcr, String nlpJson, String imagePath) {
        String safeOcr = rawOcr != null ? rawOcr : "";
        NlpSignals nlp = parseNlp(nlpJson);

        SlipRecord r = new SlipRecord();
        r.id = String.valueOf(System.currentTimeMillis());
        r.imagePath = imagePath != null ? imagePath : "";
        r.detailText = cleanDetailText(safeOcr);
        r.nlpKeywords = nlp.summary;
        r.dateText = extractDate(safeOcr, nlp.dates);
        r.merchantOrBank = detectBankOrMerchant(safeOcr, nlp);
        r.amount = extractBestAmount(safeOcr, nlp.moneyValues);
        analyzeCashflow(safeOcr, r);
        r.categoryKey = inferCategory(safeOcr, r.merchantOrBank, r.isIncome, r.flowType);
        r.refNo = extractRef(safeOcr);
        return r;
    }

    private static final class NlpSignals {
        final List<String> orgs = new ArrayList<>();
        final List<String> persons = new ArrayList<>();
        final List<String> dates = new ArrayList<>();
        final List<Double> moneyValues = new ArrayList<>();
        String summary = "";
    }

    private static NlpSignals parseNlp(String nlpJson) {
        NlpSignals sig = new NlpSignals();
        if (nlpJson == null || nlpJson.trim().isEmpty()) return sig;
        try {
            JSONObject root = new JSONObject(nlpJson);
            if (!root.optBoolean("ok", false)) return sig;
            JSONArray arr = root.optJSONArray("entities");
            if (arr == null) return sig;
            Set<String> chips = new LinkedHashSet<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject eo = arr.optJSONObject(i);
                if (eo == null) continue;
                String lbl = eo.optString("label", "").trim().toUpperCase(Locale.US);
                String txt = eo.optString("text", "").trim();
                if (lbl.isEmpty() || txt.isEmpty()) continue;
                if ("ORGANIZATION".equals(lbl)) {
                    sig.orgs.add(txt);
                    if (chips.size() < 6) chips.add(txt);
                } else if ("PERSON".equals(lbl)) {
                    sig.persons.add(txt);
                    if (chips.size() < 6) chips.add(txt);
                } else if ("DATE".equals(lbl)) {
                    sig.dates.add(txt);
                } else if ("MONEY".equals(lbl)) {
                    double v = parseFirstNumber(txt);
                    if (v > 0 && v < 10_000_000.0) {
                        sig.moneyValues.add(v);
                    }
                    if (chips.size() < 6) chips.add(txt);
                }
            }
            if (!chips.isEmpty()) {
                sig.summary = String.join(" · ", chips);
            }
        } catch (Exception ignored) {
        }
        return sig;
    }

    private static String detectBankOrMerchant(String text, NlpSignals nlp) {
        String low = text.toLowerCase(Locale.US);
        if (low.contains("kbank") || text.contains("กสิกร") || low.contains("k+") || low.contains("k plus")) return "KBank / K+";
        if (low.contains("scb") || text.contains("ไทยพาณิชย์")) return "SCB Easy";
        if (low.contains("krungthai") || low.contains("ktb") || text.contains("กรุงไทย")) return "Krungthai NEXT";
        if (low.contains("bangkok bank") || low.contains("bbl") || text.contains("กรุงเทพ")) return "Bangkok Bank";
        if (low.contains("krungsri") || low.contains("bay") || text.contains("กรุงศรี")) return "Krungsri";
        if (low.contains("ttb") || text.contains("ทีทีบี")) return "ttb touch";
        if (low.contains("gsb") || text.contains("ออมสิน")) return "GSB MyMo";
        if (low.contains("truemoney") || text.contains("ทรูมันนี่")) return "TrueMoney";
        if (low.contains("promptpay") || text.contains("พร้อมเพย์")) return "PromptPay";
        if (low.contains("7-eleven") || text.contains("ซีพี ออลล์")) return "7-Eleven";
        if (low.contains("lotus") || text.contains("โลตัส")) return "Lotus's";
        if (low.contains("big c") || text.contains("บิ๊กซี")) return "Big C";
        if (low.contains("grab")) return "Grab";

        if (!nlp.orgs.isEmpty()) {
            String org = cleanLabel(nlp.orgs.get(0));
            if (org.length() >= 2 && org.length() <= 40) return org;
        }
        if (!nlp.persons.isEmpty()) {
            String person = cleanLabel(nlp.persons.get(0));
            if (person.length() >= 2 && person.length() <= 40) return person;
        }

        String[] lines = text.split("\\r?\\n");
        for (String line : lines) {
            String clean = cleanLabel(line);
            if (clean.length() >= 3 && clean.length() <= 38 && !clean.matches("^[0-9.,:\\-/\\s]+$")) {
                return clean;
            }
        }
        return "Slip / Receipt";
    }

    private static String cleanLabel(String s) {
        return s == null ? "" : s.replaceAll("[|#*`]", "").replaceAll("\\s+", " ").trim();
    }

    private static double extractBestAmount(String text, List<Double> nlpMoney) {
        String[] lines = text.split("\\r?\\n");
        double bestPriority = 0.0;
        double bestDecimal = 0.0;
        double bestAny = 0.0;

        for (String line : lines) {
            String low = line.toLowerCase(Locale.US);
            if (low.contains("ค่าธรรมเนียม") || low.contains("fee")
                    || low.contains("คงเหลือ") || low.contains("balance")
                    || low.contains("เงินทอน") || low.contains("change")) {
                continue;
            }
            boolean priority = low.matches(".*(จำนวนเงิน|จำนวน|ยอดโอน|ยอดชำระ|รวมทั้งสิ้น|ยอดสุทธิ|grand total|total|amount|net|thb|บาท|฿).*");
            Matcher m = AMOUNT_PATTERN.matcher(line);
            while (m.find()) {
                double val = parseNumToken(m.group(1));
                if (val > 0 && val < 10_000_000.0) {
                    if (priority) {
                        if (line.contains(".") || bestPriority == 0.0) {
                            bestPriority = Math.max(bestPriority, val);
                        }
                    } else if (line.contains(".") && val > bestDecimal) {
                        bestDecimal = val;
                    } else if (bestAny == 0.0 && val >= 5.0) {
                        bestAny = val;
                    }
                }
            }
        }
        if (bestPriority > 0.0) return bestPriority;
        if (!nlpMoney.isEmpty()) {
            double maxNlp = 0.0;
            for (double v : nlpMoney) {
                if (v > maxNlp) maxNlp = v;
            }
            if (maxNlp > 0.0) return maxNlp;
        }
        if (bestDecimal > 0.0) return bestDecimal;
        return bestAny;
    }

    private static double parseFirstNumber(String s) {
        if (s == null) return 0.0;
        Matcher m = AMOUNT_PATTERN.matcher(s);
        while (m.find()) {
            double v = parseNumToken(m.group(1));
            if (v > 0) return v;
        }
        return 0.0;
    }

    private static double parseNumToken(String token) {
        if (token == null) return 0.0;
        try {
            return Double.parseDouble(token.replace(",", "").trim());
        } catch (Exception ignored) {
            return 0.0;
        }
    }

    private static void analyzeCashflow(String text, SlipRecord r) {
        String scrubbed = text.replace("ใบเสร็จรับเงิน", " ");
        String low = scrubbed.toLowerCase(Locale.US);
        String fullLow = text.toLowerCase(Locale.US);

        int incomeScore = 0;
        String matchedIncome = "";
        for (String kw : INCOME_KEYWORDS) {
            if (low.contains(kw)) {
                incomeScore += (kw.contains("เงินเข้า") || kw.contains("โอนเข้า") || kw.contains("รับโอน")
                        || kw.contains("received") || kw.contains("transfer in") || kw.contains("เงินเดือน")) ? 3 : 2;
                if (matchedIncome.isEmpty()) matchedIncome = kw;
            }
        }

        int transferOutScore = 0;
        String matchedOut = "";
        for (String kw : TRANSFER_OUT_KEYWORDS) {
            if (fullLow.contains(kw)) {
                transferOutScore += (kw.contains("โอนเงินสำเร็จ") || kw.contains("โอนออก") || kw.contains("transfer out")) ? 3 : 2;
                if (matchedOut.isEmpty()) matchedOut = kw;
            }
        }

        int purchaseScore = 0;
        String matchedPurchase = "";
        for (String kw : PURCHASE_KEYWORDS) {
            if (fullLow.contains(kw)) {
                purchaseScore += (kw.contains("ใบเสร็จรับเงิน") || kw.contains("ใบกำกับภาษี")
                        || kw.contains("รวมทั้งสิ้น") || kw.contains("receipt") || kw.contains("tax invoice")) ? 3 : 1;
                if (matchedPurchase.isEmpty()) matchedPurchase = kw;
            }
        }

        if (incomeScore > transferOutScore && incomeScore >= purchaseScore && incomeScore > 0) {
            r.isIncome = true;
            boolean salary = low.contains("เงินเดือน") || low.contains("salary") || low.contains("โบนัส") || low.contains("คืนเงิน");
            r.flowType = salary ? "INCOME_OTHER" : "TRANSFER_IN";
            r.flowReason = matchedIncome;
        } else if (transferOutScore >= purchaseScore && transferOutScore > 0) {
            r.isIncome = false;
            r.flowType = "TRANSFER_OUT";
            r.flowReason = matchedOut;
        } else if (purchaseScore > 0) {
            r.isIncome = false;
            r.flowType = "PURCHASE_EXPENSE";
            r.flowReason = matchedPurchase;
        } else {
            r.isIncome = false;
            r.flowType = "PURCHASE_EXPENSE";
            r.flowReason = "";
        }
    }

    private static String inferCategory(String text, String merchant, boolean isIncome, String flowType) {
        if (isIncome) return "Income";
        String s = (text + " " + merchant).toLowerCase(Locale.US);
        if (s.contains("7-eleven") || s.contains("cafe") || s.contains("coffee") || s.contains("food")
                || s.contains("อาหาร") || s.contains("กาแฟ") || s.contains("เครื่องดื่ม") || s.contains("restaurant")) {
            return "Food";
        }
        if (s.contains("grab") || s.contains("ptt") || s.contains("fuel") || s.contains("bts") || s.contains("mrt")
                || s.contains("น้ำมัน") || s.contains("เดินทาง") || s.contains("ทางด่วน")) {
            return "Transport";
        }
        if (s.contains("mea") || s.contains("pea") || s.contains("ais") || s.contains("true")
                || s.contains("ค่าไฟ") || s.contains("ค่าน้ำ") || s.contains("ค่าเน็ต") || s.contains("จ่ายบิล")) {
            return "Utilities";
        }
        if (s.contains("shopee") || s.contains("lazada") || s.contains("central") || s.contains("lotus") || s.contains("big c")) {
            return "Shopping";
        }
        if ("TRANSFER_OUT".equals(flowType)
                || s.contains("kbank") || s.contains("scb") || s.contains("promptpay")
                || s.contains("krungthai") || s.contains("bangkok bank") || s.contains("krungsri") || s.contains("ttb")) {
            return "Transfer";
        }
        return "Other";
    }

    private static String extractDate(String text, List<String> nlpDates) {
        if (nlpDates != null && !nlpDates.isEmpty()) {
            String nd = cleanLabel(nlpDates.get(0));
            if (nd.length() >= 4 && nd.length() <= 24) return nd;
        }
        Matcher d = DATE_PATTERN.matcher(text);
        if (d.find()) {
            return cleanLabel(d.group(1));
        }
        return new SimpleDateFormat("dd/MM/yyyy", Locale.US).format(new Date());
    }

    private static String extractRef(String text) {
        Matcher m = REF_PATTERN.matcher(text);
        return m.find() ? m.group(1).trim() : "";
    }

    private static String cleanDetailText(String rawOcr) {
        if (rawOcr == null || rawOcr.trim().isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        String[] lines = rawOcr.split("\\r?\\n");
        for (String line : lines) {
            String clean = line.replaceAll("[#*`]", "").trim();
            if (clean.isEmpty()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(clean);
            if (sb.length() >= 780) break;
        }
        String res = sb.toString().trim();
        return res.length() > 800 ? res.substring(0, 800) : res;
    }
}
