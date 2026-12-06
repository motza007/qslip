package com.pmdeveloper.qslip;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Local private financial ledger storing parsed slips and generating TableGrid for OOXML .xlsx export.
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
                r.categoryKey = o.optString("category", "Other");
                r.dateText = o.optString("date", "");
                r.refNo = o.optString("ref", "");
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

    public static void deleteById(Context ctx, String id) {
        List<SlipRecord> all = list(ctx);
        all.removeIf(x -> id != null && id.equals(x.id));
        save(ctx, all);
    }

    public static void clear(Context ctx) {
        save(ctx, new ArrayList<>());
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

    public static TableGrid toTableGrid(Context ctx, List<SlipRecord> items) {
        List<List<String>> rows = new ArrayList<>();
        rows.add(java.util.Arrays.asList(
                AppLang.t(ctx, "Date"),
                AppLang.t(ctx, "Merchant / Bank"),
                AppLang.t(ctx, "Category"),
                AppLang.isThai(ctx) ? "ประเภท" : "Type",
                AppLang.t(ctx, "Amount"),
                AppLang.isThai(ctx) ? "อ้างอิง" : "Ref"
        ));
        for (SlipRecord r : items) {
            rows.add(java.util.Arrays.asList(
                    r.dateText,
                    r.merchantOrBank,
                    AppLang.t(ctx, r.categoryKey),
                    AppLang.t(ctx, r.isIncome ? "Income" : "Expense"),
                    String.format(java.util.Locale.US, "%.2f", r.amount),
                    r.refNo != null ? r.refNo : ""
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
                o.put("category", r.categoryKey);
                o.put("date", r.dateText);
                o.put("ref", r.refNo);
                arr.put(o);
            }
        } catch (Exception ignored) {
        }
        ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_RECORDS, arr.toString()).apply();
    }
}
