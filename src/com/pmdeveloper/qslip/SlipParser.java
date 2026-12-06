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
            "(\\d{1,2}[\\s/\\-](?:ม\\.ค\\.|ก\\.พ\\.|มี\\.ค\\.|เม\\.ย\\.|พ\\.ค\\.|มิ\\.ย\\.|ก\\.ค\\.|ส\\.ค\\.|ก\\.ย\\.|ต\\.ค\\.|พ\\.ย\\.|ธ\\.ค\\.|Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec|\\d{1,2})[\\s/\\-]\\d{2,4}(?:\\s+\\d{1,2}[:.]\\d{2}(?:\\s*น\\.)?)?)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern REF_PATTERN = Pattern.compile(
            "(?:Ref(?:erence)?|รหัสอ้างอิง|เลขที่รายการ|เลขที่อ้างอิง|Trace|Inv(?:oice)?\\s*No\\.?)[:\\s#\\r\\n]*([A-Z0-9\\-]{6,28})",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern BBOX_COMMENT_PATTERN = Pattern.compile("<!--[\\s\\S]*?-->");
    private static final Pattern JSON_TEXT_FALLBACK = Pattern.compile("\"text\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
    private static final Pattern NOISE_PREFIX_TITLE = Pattern.compile(
            "^[A-Za-z0-9]{1,6}\\s+(?=(?:นาย|นางสาว|นาง|น\\.ส\\.|ด\\.ช\\.|ด\\.ญ\\.|บริษัท|บจก\\.|หจก\\.|ร้าน))");
    private static final Pattern CURRENCY_TYPO = Pattern.compile("(\\d[0-9,]*\\.\\d{2})\\s*พท\\b");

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
        String cleanText = extractCleanOcrText(rawOcr);
        NlpSignals nlp = parseNlp(nlpJson);

        SlipRecord r = new SlipRecord();
        r.id = String.valueOf(System.currentTimeMillis());
        r.imagePath = imagePath != null ? imagePath : "";
        r.nlpKeywords = nlp.summary;
        r.dateText = extractDate(cleanText, nlp.dates);
        r.merchantOrBank = detectBankOrMerchant(cleanText, nlp);
        r.amount = extractBestAmount(cleanText, nlp.moneyValues);
        analyzeCashflow(cleanText, r);
        r.categoryKey = inferCategory(cleanText, r.merchantOrBank, r.isIncome, r.flowType);
        r.refNo = extractRef(cleanText);
        r.detailText = cleanDetailText(cleanText);
        return r;
    }

    /**
     * Converts raw nativeRunTextFile output (JSON {"ok":true,"text":...,"markdown":...},
     * HTML BBOX comments, or Markdown) into clean, readable plain text for everyday users.
     */
    public static String extractCleanOcrText(String rawOutput) {
        if (rawOutput == null) return "";
        String trimmed = rawOutput.trim();
        if (trimmed.isEmpty()) return "";

        String extracted = trimmed;
        if (trimmed.startsWith("{")) {
            boolean parsedOk = false;
            try {
                JSONObject obj = new JSONObject(trimmed);
                String t = obj.optString("text", "").trim();
                if (t.isEmpty()) t = obj.optString("markdown", "").trim();
                if (!t.isEmpty()) {
                    extracted = t;
                    parsedOk = true;
                }
            } catch (Exception ignored) {
            }
            if (!parsedOk) {
                Matcher jm = JSON_TEXT_FALLBACK.matcher(trimmed);
                if (jm.find()) {
                    extracted = unescapeJsonString(jm.group(1));
                }
            }
        }

        extracted = extracted.replace("\\r\\n", "\n").replace("\\n", "\n").replace("\\t", " ");
        extracted = BBOX_COMMENT_PATTERN.matcher(extracted).replaceAll(" ");
        extracted = extracted.replaceAll("(?m)^\\s*#{1,6}\\s*", "");
        extracted = extracted.replaceAll("(?m)^\\s*[-*_]{3,}\\s*$", "");
        extracted = extracted.replace("**", "").replace("__", "").replace("`", "").replace("|", " ");

        List<String> cleaned = new ArrayList<>();
        String[] lines = extracted.split("\\r?\\n");
        for (String line : lines) {
            String s = line.replaceAll("\\s+", " ").trim();
            if (s.isEmpty()) continue;
            s = NOISE_PREFIX_TITLE.matcher(s).replaceFirst("");
            s = CURRENCY_TYPO.matcher(s).replaceAll("$1 บาท");
            s = s.replaceAll("\\s*(?:สแกนตรวจสอบสลิป|ตรวจสอบสลิป)\\s*$", "").trim();
            if (s.isEmpty() || isUiNoiseLine(s)) continue;
            cleaned.add(s);
        }
        return String.join("\n", cleaned);
    }

    /**
     * Auto-cleans legacy saved detailText values that contained raw JSON, BBOX, or NLP tags.
     */
    public static String sanitizeStoredDetail(String stored) {
        if (stored == null) return "";
        String s = stored.trim();
        if (s.isEmpty()) return "";
        int nlpIdx = s.lastIndexOf("\n\nNLP:");
        if (nlpIdx >= 0) s = s.substring(0, nlpIdx).trim();
        if (s.startsWith("NLP:")) s = "";
        return cleanDetailText(extractCleanOcrText(s));
    }

    private static String unescapeJsonString(String s) {
        if (s == null) return "";
        return s.replace("\\\"", "\"")
                .replace("\\/", "/")
                .replace("\\r\\n", "\n")
                .replace("\\n", "\n")
                .replace("\\t", " ")
                .replace("\\\\", "\\");
    }

    private static boolean isUiNoiseLine(String s) {
        String low = s.toLowerCase(Locale.US);
        return low.equals("in+") || low.equals("in") || low.equals("qr")
                || s.equals("สแกน") || s.equals("ตรวจสอบสลิป")
                || s.equals("สแกนตรวจสอบสลิป") || s.equals("ตรวจสอบ")
                || low.equals("scan") || low.equals("verify slip");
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

    private static String cleanDetailText(String cleanOcr) {
        if (cleanOcr == null || cleanOcr.trim().isEmpty()) return "";
        String[] rawLines = cleanOcr.split("\\r?\\n");
        List<String> lines = new ArrayList<>();
        for (String line : rawLines) {
            String t = line.trim();
            if (!t.isEmpty()) lines.add(t);
        }

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            String cur = lines.get(i);
            String formatted = cur;
            if (isPairableLabel(cur) && i + 1 < lines.size()) {
                String next = lines.get(i + 1);
                if (!isPairableLabel(next)) {
                    String lbl = cur.endsWith(":") ? cur : cur + ":";
                    formatted = lbl + " " + next;
                    i++;
                }
            }
            if (sb.length() > 0) sb.append('\n');
            sb.append(formatted);
            if (sb.length() >= 780) break;
        }
        String res = sb.toString().trim();
        return res.length() > 800 ? res.substring(0, 800) : res;
    }

    private static boolean isPairableLabel(String s) {
        if (s == null || s.isEmpty()) return false;
        if (s.endsWith(":") && s.length() <= 28) return true;
        String low = s.toLowerCase(Locale.US);
        return s.equals("จำนวน") || s.equals("จำนวนเงิน") || s.equals("ยอดโอน")
                || s.equals("ค่าธรรมเนียม") || s.equals("เลขที่รายการ")
                || s.equals("รหัสอ้างอิง") || s.equals("รหัสพร้อมเพย์")
                || s.equals("ยอดสุทธิ") || s.equals("รวมทั้งสิ้น")
                || low.equals("amount") || low.equals("fee") || low.equals("total");
    }
}
