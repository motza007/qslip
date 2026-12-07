package com.pmdeveloper.qslip;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 1-tap EN/TH localization dictionary with system-locale auto-detect (KAIZEN-010).
 */
public final class AppLang {
    private static final String PREFS = "qslip_lang_prefs";
    private static final String KEY_LANG = "app_lang";
    public static final String EN = "en";
    public static final String TH = "th";

    private static volatile String cachedLang = null;
    private static final Map<String, String> EN_TO_TH;

    static {
        Map<String, String> m = new HashMap<>();
        m.put("Free today %d/5 · 100%% Offline", "ฟรีวันนี้ %d/5 · ออฟไลน์ 100%%");
        m.put("Pro Active · 100% Offline", "Pro พร้อมใช้งาน · ออฟไลน์ 100%");
        m.put("Scan", "สแกนสลิป");
        m.put("Summary", "สรุปยอด");
        m.put("Ledger", "รายการ");
        m.put("Ledger (%d)", "รายการ (%d)");
        m.put("AI Slip & Receipt Bookkeeper", "สแกนสลิป & บิลทำบัญชีออฟไลน์");
        m.put("Extract amount, bank/merchant & date from bank slips or receipts 100% offline. Export real Excel (.xlsx).",
                "ดึงยอดเงิน ธนาคาร/ร้านค้า และวันที่จากสลิปโอนเงินหรือบิลอัตโนมัติ ออฟไลน์ 100% ส่งออก Excel (.xlsx)");
        m.put("Select Slip / Receipt", "เลือกรูปสลิป หรือบิล");
        m.put("Take Receipt Photo", "ถ่ายรูปสลิป / บิล");
        m.put("Add Manual Entry", "จดรายการเอง");
        m.put("Reading slip with QTensor AI offline...", "กำลังอ่านข้อมูลสลิปด้วย AI ออฟไลน์...");
        m.put("Latest: %s · %s", "ล่าสุด: %s · %s");
        m.put("Monthly Overview", "สรุปยอดรายเดือน");
        m.put("Total Expense", "รายจ่ายรวม");
        m.put("Total Income", "รายรับรวม");
        m.put("Net Balance", "คงเหลือสุทธิ");
        m.put("Category Breakdown", "สัดส่วนตามหมวดหมู่");
        m.put("Export Excel (.xlsx)", "ส่งออก Excel (.xlsx)");
        m.put("CSV", "CSV");
        m.put("Share", "แชร์");
        m.put("Saved Slips (%d)", "รายการบันทึกทั้งหมด (%d)");
        m.put("No slips yet — scan a bank slip or receipt first", "ยังไม่มีรายการ — สแกนสลิปหรือจดรายการแรกได้เลย");
        m.put("Clear All", "ล้างทั้งหมด");
        m.put("Confirm Slip Details", "ตรวจสอบและบันทึกสลิป");
        m.put("Merchant / Bank", "ร้านค้า / ธนาคาร");
        m.put("Amount", "จำนวนเงิน");
        m.put("Category", "หมวดหมู่");
        m.put("Date", "วันที่");
        m.put("Expense", "รายจ่าย");
        m.put("Income", "รายรับ");
        m.put("Save to Ledger", "บันทึกลงบัญชี");
        m.put("Save Changes", "บันทึกการแก้ไข");
        m.put("More & Settings", "เมนูเพิ่มเติม & ตั้งค่า");
        m.put("Switch to Carbon Dark", "สลับเป็นธีม Carbon Dark");
        m.put("Switch to Ceramic Light", "สลับเป็นธีม Ceramic Light");
        m.put("Language: English -> ไทย", "Language: English -> ไทย");
        m.put("ภาษา: ไทย -> English", "ภาษา: ไทย -> English");
        m.put("Unlock QSlip Pro (%s Lifetime)", "ปลดล็อก QSlip Pro (%s ตลอดชีพ)");
        m.put("QSlip Pro Active (Unlimited)", "QSlip Pro ใช้งานอยู่ (ไม่จำกัด)");
        m.put("Restore Purchase", "กู้คืนสิทธิ์การซื้อ (Restore Purchase)");
        m.put("Offline Finance AI Engine", "สถานะเครื่องยนต์ AI การเงินออฟไลน์");
        m.put("Preparing lightweight QTensor Text + NLP AI...", "กำลังเตรียมระบบ AI อ่านข้อความ + NLP ออฟไลน์...");
        m.put("OpenThai 2.2 Text OCR + NLP Lite Ready 100%", "ระบบ AI อ่านข้อความ + วิเคราะห์คำสำคัญพร้อม 100%");
        m.put("Failed to load AI model: %s", "โหลดโมเดลไม่สำเร็จ: %s");
        m.put("All slips and amounts stay 100% on-device. Zero cloud uploads.", "ข้อมูลสลิป รูปภาพ และยอดเงินอยู่บนเครื่อง 100% ไม่อัปโหลดขึ้นคลาวด์");
        m.put("Exported Excel to Downloads/%s", "ส่งออก Excel ไปที่ Downloads/%s สำเร็จ");
        m.put("Exported CSV to Downloads/%s", "ส่งออก CSV ไปที่ Downloads/%s สำเร็จ");
        m.put("Export failed: %s", "ส่งออกไม่สำเร็จ: %s");
        m.put("Daily free limit (5/5) reached — Unlock Pro for unlimited scans", "ใช้ครบโควตาฟรีวันนี้ (5/5) — ปลดล็อก Pro เพื่อสแกนไม่จำกัด");
        m.put("No ledger entries to export yet", "ยังไม่มีรายการให้ส่งออก");
        m.put("Saved to ledger", "บันทึกลงบัญชีเรียบร้อยแล้ว");
        m.put("Unlock QSlip Pro (%s · One-Time)", "ปลดล็อก QSlip Pro (%s · จ่ายครั้งเดียว)");
        m.put("Own your personal slip bookkeeper forever — unlimited offline scans & Excel exports.", "เป็นเจ้าของระบบทำบัญชีสลิปตลอดชีพ — สแกนและส่งออก Excel ไม่จำกัด");
        m.put("Unlimited daily bank slip & receipt AI scans", "สแกนสลิปธนาคารและใบเสร็จได้ไม่จำกัดครั้งต่อวัน");
        m.put("One-tap styled Excel (.xlsx) & UTF-8 CSV tax summaries", "ส่งออกไฟล์ Excel (.xlsx) และ CSV จัดคอลัมน์สวยพร้อมใช้งาน");
        m.put("100% offline processing with zero financial data uploads", "ประมวลผลออฟไลน์ 100% ปลอดภัยต่อข้อมูลบัญชีและการเงิน");
        m.put("Unlock Forever (%s)", "ปลดล็อกถาวร (%s)");
        m.put("Checking Play Store...", "กำลังเชื่อมต่อ Google Play...");
        m.put("Purchase completed — QSlip Pro is active!", "ชำระเงินสำเร็จ — เปิดใช้งาน QSlip Pro แล้ว!");
        m.put("Purchase restored — QSlip Pro is active!", "กู้คืนสิทธิ์สำเร็จ — QSlip Pro พร้อมใช้งาน!");
        m.put("No previous QSlip Pro purchase found on this Google account", "ไม่พบประวัติการซื้อ QSlip Pro ในบัญชี Google นี้");
        m.put("Play Store unavailable offline — check connection to buy or restore", "ไม่สามารถเชื่อมต่อ Google Play — ตรวจสอบอินเทอร์เน็ตเมื่อซื้อหรือกู้คืนสิทธิ์");
        m.put("Cancel", "ยกเลิก");
        m.put("Close", "ปิด");
        m.put("Edit", "แก้ไข");
        m.put("Delete", "ลบรายการ");
        m.put("All", "ทั้งหมด");
        m.put("Transfer Out", "โอนออก");
        m.put("Transfer In", "รับโอนเข้า");
        m.put("Purchase Expense", "ซื้อสินค้า/จ่ายบิล");
        m.put("Salary / Income", "รายรับ/เงินเดือน");
        m.put("Direction", "ทิศทางเงิน");
        m.put("Signed", "ยอดสุทธิ (+/-)");
        m.put("Photo", "ไฟล์รูป");
        m.put("Ref", "อ้างอิง");
        m.put("Slip Details", "รายละเอียดรายการ");
        m.put("Attached Slip Photo", "รูปสลิป / บิลที่แนบ");
        m.put("Tap photo to zoom", "แตะที่รูปเพื่อขยายเต็มจอ");
        m.put("No photo attached", "ไม่มีรูปแนบในรายการนี้");
        m.put("View Full Photo", "ดูรูปสลิปเต็มจอ");
        m.put("Zoom 100%", "ซูม 100%");
        m.put("Fit Screen", "พอดีหน้าจอ");
        m.put("AI Analysis: %s", "ผลวิเคราะห์: %s");
        m.put("Matched: %s", "วิเคราะห์จากคำว่า: %s");
        m.put("No entries match this filter", "ไม่พบรายการในตัวกรองนี้");
        m.put("Food", "อาหาร");
        m.put("Transport", "เดินทาง");
        m.put("Utilities", "ค่าน้ำไฟ/เน็ต");
        m.put("Shopping", "ช้อปปิ้ง");
        m.put("Transfer", "โอนเงิน");
        m.put("Other", "อื่นๆ");
        m.put("Camera permission is required to capture a slip", "ต้องอนุญาตใช้กล้องก่อนถ่ายรูปสลิป");
        m.put("Could not read slip image", "ไม่สามารถอ่านรูปภาพได้");
        m.put("Watch Ad for +2 Free Credits", "ดูโฆษณาสั้น รับเพิ่ม +2 ครั้งฟรี");
        m.put("Earned +2 free credits!", "รับสิทธิ์เพิ่มฟรี +2 ครั้งแล้ว!");
        m.put("Ad loading... please try again in a moment", "กำลังโหลดโฆษณา กรุณาลองอีกครั้งสักครู่");
        EN_TO_TH = Collections.unmodifiableMap(m);
    }

    private AppLang() {}

    public static String getLang(Context ctx) {
        if (cachedLang != null) return cachedLang;
        if (ctx == null) return EN;
        String saved = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LANG, null);
        if (EN.equals(saved) || TH.equals(saved)) {
            cachedLang = saved;
            return saved;
        }
        cachedLang = "th".equalsIgnoreCase(Locale.getDefault().getLanguage()) ? TH : EN;
        return cachedLang;
    }

    public static boolean isThai(Context ctx) {
        return TH.equals(getLang(ctx));
    }

    public static void toggle(Context ctx) {
        String next = isThai(ctx) ? EN : TH;
        cachedLang = next;
        if (ctx != null) {
            ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putString(KEY_LANG, next).apply();
        }
    }

    public static String t(Context ctx, String enKey) {
        if (!isThai(ctx)) return enKey;
        String th = EN_TO_TH.get(enKey);
        return th != null ? th : enKey;
    }

    public static String tf(Context ctx, String enKey, Object... args) {
        return String.format(isThai(ctx) ? Locale.forLanguageTag("th") : Locale.US, t(ctx, enKey), args);
    }
}
