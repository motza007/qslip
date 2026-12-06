package com.pmdeveloper.qslip;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Local private financial ledger storing parsed slips, attached photos, and generating TableGrid for .xlsx/.csv export.
 */
public final class SlipLedgerStore {
    private static final String PREFS = "qslip_ledger_prefs";
    private static final String KEY_RECORDS = "records_json";

    private SlipLedgerStore() {}

    public static List<SlipRecord> list(Context ctx) {
        List<SlipRecord> out = new ArrayList<>();
        if (ctx == null) return out;
        String raw = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_RECORDS, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                SlipRecord r = new SlipRecord();
                r.id = o.optString("id", String.valueOf(i));
                r.merchantOrBank = o.optString("merchant", "Receipt");
                r.amount = o.optDouble("amount", 0.0);
                r.isIncome = o.optBoolean("income", false);
                r.flowType = o.optString("flowType", r.isIncome ? "TRANSFER_IN" : "PURCHASE_EXPENSE");
                r.flowReason = o.optString("flowReason", "");
                r.categoryKey = o.optString("category", "Other");
                r.dateText = o.optString("date", "");
                r.refNo = o.optString("ref", "");
                String storedDetail = o.optString("detailText", "");
                r.detailText = SlipParser.sanitizeStoredDetail(storedDetail);
                r.nlpKeywords = o.optString("nlpKeywords", "");
                r.imagePath = o.optString("imagePath", "");
                out.add(r);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    public static void add(Context ctx, SlipRecord r) {
        List<SlipRecord> all = list(ctx);
        all.add(0, r);
        save(ctx, all);
    }

    public static void update(Context ctx, SlipRecord updated) {
        if (ctx == null || updated == null || updated.id == null) return;
        List<SlipRecord> all = list(ctx);
        boolean found = false;
        for (int i = 0; i < all.size(); i++) {
            if (updated.id.equals(all.get(i).id)) {
                all.set(i, updated);
                found = true;
                break;
            }
        }
        if (!found) {
            all.add(0, updated);
        }
        save(ctx, all);
    }

    public static void deleteById(Context ctx, String id) {
        List<SlipRecord> all = list(ctx);
        for (SlipRecord r : all) {
            if (id != null && id.equals(r.id)) {
                deleteImageQuietly(r.imagePath);
            }
        }
        all.removeIf(x -> id != null && id.equals(x.id));
        save(ctx, all);
    }

    public static void clear(Context ctx) {
        List<SlipRecord> all = list(ctx);
        for (SlipRecord r : all) {
            deleteImageQuietly(r.imagePath);
        }
        save(ctx, new ArrayList<>());
    }

    /**
     * Downscales and persists an attached slip photo into app-private filesDir/slips/slip_<recordId>.jpg.
     */
    public static String saveSlipImage(Context ctx, File srcFile, String recordId) {
        if (ctx == null || srcFile == null || !srcFile.exists()) return "";
        String safeId = (recordId != null && !recordId.trim().isEmpty())
                ? recordId.trim().replaceAll("[^A-Za-z0-9_-]", "")
                : String.valueOf(System.currentTimeMillis());
        File slipsDir = new File(ctx.getApplicationContext().getFilesDir(), "slips");
        if (!slipsDir.exists()) slipsDir.mkdirs();
        File dst = new File(slipsDir, "slip_" + safeId + ".jpg");

        Bitmap bmp = null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(srcFile.getAbsolutePath(), bounds);
            int w = bounds.outWidth;
            int h = bounds.outHeight;
            if (w <= 0 || h <= 0) return "";

            int sample = 1;
            int maxDim = Math.max(w, h);
            while (maxDim / sample > 1440) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            bmp = BitmapFactory.decodeFile(srcFile.getAbsolutePath(), opts);
            if (bmp == null) return "";

            int rot = readExifRotation(srcFile.getAbsolutePath());
            if (rot != 0) {
                Matrix m = new Matrix();
                m.postRotate(rot);
                Bitmap rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
                if (rotated != bmp) {
                    bmp.recycle();
                    bmp = rotated;
                }
            }
            if (Math.max(bmp.getWidth(), bmp.getHeight()) > 1440) {
                float scale = 1440f / Math.max(bmp.getWidth(), bmp.getHeight());
                Bitmap scaled = Bitmap.createScaledBitmap(bmp,
                        Math.max(1, Math.round(bmp.getWidth() * scale)),
                        Math.max(1, Math.round(bmp.getHeight() * scale)), true);
                if (scaled != bmp) {
                    bmp.recycle();
                    bmp = scaled;
                }
            }
            try (FileOutputStream fos = new FileOutputStream(dst)) {
                bmp.compress(Bitmap.CompressFormat.JPEG, 82, fos);
                fos.flush();
            }
            return dst.getAbsolutePath();
        } catch (Throwable ignored) {
            return "";
        } finally {
            if (bmp != null && !bmp.isRecycled()) {
                bmp.recycle();
            }
        }
    }

    private static int readExifRotation(String path) {
        try {
            ExifInterface exif = new ExifInterface(path);
            int o = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            if (o == ExifInterface.ORIENTATION_ROTATE_90) return 90;
            if (o == ExifInterface.ORIENTATION_ROTATE_180) return 180;
            if (o == ExifInterface.ORIENTATION_ROTATE_270) return 270;
        } catch (Throwable ignored) {
        }
        return 0;
    }

    private static void deleteImageQuietly(String imagePath) {
        if (imagePath == null || imagePath.isEmpty()) return;
        try {
            File f = new File(imagePath);
            if (f.exists()) f.delete();
        } catch (Throwable ignored) {
        }
    }

    public static double totalExpense(List<SlipRecord> items) {
        double s = 0;
        for (SlipRecord r : items) if (!r.isIncome) s += r.amount;
        return s;
    }

    public static double totalIncome(List<SlipRecord> items) {
        double s = 0;
        for (SlipRecord r : items) if (r.isIncome) s += r.amount;
        return s;
    }

    public static Map<String, Double> expenseByCategory(List<SlipRecord> items) {
        Map<String, Double> map = new LinkedHashMap<>();
        for (SlipRecord r : items) {
            if (!r.isIncome) {
                map.put(r.categoryKey, map.getOrDefault(r.categoryKey, 0.0) + r.amount);
            }
        }
        return map;
    }

    public static String flowLabelKey(SlipRecord r) {
        if (r == null) return "Purchase Expense";
        if ("TRANSFER_IN".equals(r.flowType)) return "Transfer In";
        if ("INCOME_OTHER".equals(r.flowType)) return "Income";
        if ("TRANSFER_OUT".equals(r.flowType)) return "Transfer Out";
        return r.isIncome ? "Transfer In" : "Purchase Expense";
    }

    public static TableGrid toTableGrid(Context ctx, List<SlipRecord> items) {
        List<List<String>> rows = new ArrayList<>();
        rows.add(java.util.Arrays.asList(
                AppLang.t(ctx, "Date"),
                AppLang.t(ctx, "Merchant / Bank"),
                AppLang.t(ctx, "Direction"),
                AppLang.isThai(ctx) ? "ประเภท" : "Type",
                AppLang.t(ctx, "Category"),
                AppLang.t(ctx, "Amount"),
                AppLang.t(ctx, "Signed"),
                AppLang.t(ctx, "Slip Details"),
                AppLang.isThai(ctx) ? "อ้างอิง" : "Ref",
                AppLang.t(ctx, "Photo")
        ));
        for (SlipRecord r : items) {
            String signedAmt = (r.isIncome ? "+" : "-") + String.format(Locale.US, "%.2f", r.amount);
            String detailOneLine = r.detailText != null ? r.detailText.replace('\n', ' ').trim() : "";
            String photoName = (r.imagePath != null && !r.imagePath.isEmpty()) ? new File(r.imagePath).getName() : "";
            rows.add(java.util.Arrays.asList(
                    r.dateText,
                    r.merchantOrBank,
                    AppLang.t(ctx, flowLabelKey(r)),
                    AppLang.t(ctx, r.isIncome ? "Income" : "Expense"),
                    AppLang.t(ctx, r.categoryKey),
                    String.format(Locale.US, "%.2f", r.amount),
                    signedAmt,
                    detailOneLine,
                    r.refNo != null ? r.refNo : "",
                    photoName
            ));
        }
        return new TableGrid("qslip-ledger", "QSlip_Ledger", true, System.currentTimeMillis(), rows);
    }

    private static void save(Context ctx, List<SlipRecord> items) {
        if (ctx == null) return;
        JSONArray arr = new JSONArray();
        try {
            for (SlipRecord r : items) {
                JSONObject o = new JSONObject();
                o.put("id", r.id);
                o.put("merchant", r.merchantOrBank);
                o.put("amount", r.amount);
                o.put("income", r.isIncome);
                o.put("flowType", r.flowType != null ? r.flowType : "");
                o.put("flowReason", r.flowReason != null ? r.flowReason : "");
                o.put("category", r.categoryKey);
                o.put("date", r.dateText);
                o.put("ref", r.refNo);
                o.put("detailText", r.detailText != null ? r.detailText : "");
                o.put("nlpKeywords", r.nlpKeywords != null ? r.nlpKeywords : "");
                o.put("imagePath", r.imagePath != null ? r.imagePath : "");
                arr.put(o);
            }
        } catch (Exception ignored) {
        }
        ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_RECORDS, arr.toString()).apply();
    }
}
