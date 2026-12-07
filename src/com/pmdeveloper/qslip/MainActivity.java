package com.pmdeveloper.qslip;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.qtensor.ocr.QTensorOcrNative;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * QSlip MainActivity — Swiss Minimal FinTech Ceramic Light / Carbon Dark + Ocean Blue (#0284C7).
 * Reuses QTensor OpenThai 2.2 JNI + OcrExcelExporter (.xlsx) from Central Tech Vault (TECH-001/002/004).
 */
public class MainActivity extends Activity implements ProEntitlementManager.Listener {
    private static final String PREFS = "qslip_ui_prefs";
    private static final String KEY_LIGHT = "theme_light";
    private static final int REQ_PICK_IMAGE = 201;
    private static final int REQ_CAMERA = 202;
    private static final int REQ_CAMERA_PERM = 203;

    private static final int TAB_SCAN = 0;
    private static final int TAB_SUMMARY = 1;
    private static final int TAB_LEDGER = 2;

    private enum EngineState { LOADING, READY, ERROR }

    private boolean lightTheme = true;
    private int currentTab = TAB_SCAN;
    private int ledgerFilter = 0; // 0=All, 1=Expense, 2=Income
    private boolean scanning = false;
    private boolean nlpReady = false;
    private EngineState engineState = EngineState.LOADING;
    private String engineError = "";

    private long nativeHandle = 0L;
    private QSlipModelManager modelManager;
    private ProEntitlementManager proManager;
    private AdMobRewardedManager adMobManager;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private Uri pendingCameraUri;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        lightTheme = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_LIGHT, true);
        modelManager = new QSlipModelManager(this);
        proManager = new ProEntitlementManager(this, this);
        if (!ProEntitlementManager.isPro(this)) {
            adMobManager = new AdMobRewardedManager(this);
        }

        applySystemBars();
        rebuildUi();
        initEngineAsync();
        handleIncomingIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIncomingIntent(intent);
    }

    private void handleIncomingIntent(Intent intent) {
        if (intent != null && Intent.ACTION_SEND.equals(intent.getAction())) {
            Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (uri != null) processSlipUri(uri);
        }
    }

    private void initEngineAsync() {
        executor.execute(() -> {
            try {
                ensureEngineLoaded();
            } catch (Throwable t) {
                engineState = EngineState.ERROR;
                engineError = t.getMessage() != null ? t.getMessage() : "init error";
            }
        });
    }

    private void ensureEngineLoaded() throws Exception {
        if (nativeHandle != 0L) return;
        File textModel = modelManager.ensureTextModel();
        File nlpModel = modelManager.ensureNlpModel();
        long h = QTensorOcrNative.nativeCreate(4);
        if (h == 0L) throw new IllegalStateException("nativeCreate failed");
        int rc = QTensorOcrNative.nativeLoadText(h, textModel.getAbsolutePath());
        if (rc != 0) throw new IllegalStateException("nativeLoadText rc=" + rc);
        QTensorOcrNative.nativeSetQualityMode(h, false);
        int rcNlp = QTensorOcrNative.nativeLoadNlp(h, nlpModel.getAbsolutePath());
        nlpReady = (rcNlp == 0);
        android.util.Log.i("QSlipAI", "nativeLoadText rc=" + rc + " nativeLoadNlp rc=" + rcNlp);
        nativeHandle = h;
        engineState = EngineState.READY;
    }

    private void applySystemBars() {
        Window w = getWindow();
        w.setStatusBarColor(lightTheme ? Color.parseColor("#F5F5F7") : Color.parseColor("#09090B"));
        w.setNavigationBarColor(lightTheme ? Color.parseColor("#F5F5F7") : Color.parseColor("#09090B"));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            View dec = w.getDecorView();
            int flags = dec.getSystemUiVisibility();
            if (lightTheme) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            else flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            dec.setSystemUiVisibility(flags);
        }
    }

    private String t(String key) { return AppLang.t(this, key); }
    private String tf(String key, Object... args) { return AppLang.tf(this, key, args); }
    private int dp(int v) { return LiquidGlass.dp(this, v); }

    private void rebuildUi() {
        applySystemBars();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(LiquidGlass.canvasBackdrop(lightTheme));
        root.setPadding(dp(16), dp(12), dp(16), dp(14));
        root.setFitsSystemWindows(true);

        root.addView(buildHeader());
        root.addView(spaceV(10));
        root.addView(buildTabs());
        root.addView(spaceV(10));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        if (currentTab == TAB_SCAN) buildScanTab(content);
        else if (currentTab == TAB_SUMMARY) buildSummaryTab(content);
        else buildLedgerTab(content);

        root.addView(content);
        setContentView(root);
    }

    private View buildHeader() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout badge = new FrameLayout(this);
        badge.setBackground(LiquidGlass.iconBadge(this, 12, lightTheme, LiquidGlass.accent(lightTheme)));
        badge.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(42)));
        ImageView iv = new ImageView(this);
        iv.setImageResource(R.drawable.ic_mosaic);
        iv.setColorFilter(LiquidGlass.accent(lightTheme));
        badge.addView(iv, new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        row.addView(badge);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(12);
        titles.setLayoutParams(tlp);
        TextView title = new TextView(this);
        title.setText("QSlip");
        title.setTextSize(19f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(LiquidGlass.textPrimary(lightTheme));
        titles.addView(title);

        boolean pro = ProEntitlementManager.isPro(this);
        TextView sub = new TextView(this);
        sub.setText(pro ? t("Pro Active · 100% Offline")
                : tf("Free today %d/5 · 100%% Offline", DailyQuotaManager.getRemaining(this, false)));
        sub.setTextSize(12.5f);
        sub.setTextColor(LiquidGlass.textMuted(lightTheme));
        titles.addView(sub);
        row.addView(titles);

        FrameLayout menuBtn = new FrameLayout(this);
        menuBtn.setBackground(LiquidGlass.mutedPill(this, 12, lightTheme));
        menuBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(46), dp(46)));
        menuBtn.setClickable(true);
        ImageView menuIv = new ImageView(this);
        menuIv.setImageResource(R.drawable.ic_menu);
        menuIv.setColorFilter(LiquidGlass.textPrimary(lightTheme));
        menuBtn.addView(menuIv, new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        menuBtn.setOnClickListener(v -> showMenuSheet());
        row.addView(menuBtn);
        return row;
    }

    private View buildTabs() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackground(LiquidGlass.mutedPill(this, 14, lightTheme));
        bar.setPadding(dp(4), dp(4), dp(4), dp(4));
        int count = SlipLedgerStore.list(this).size();
        bar.addView(tabBtn(TAB_SCAN, R.drawable.ic_camera, t("Scan")));
        bar.addView(tabBtn(TAB_SUMMARY, R.drawable.ic_shield, t("Summary")));
        bar.addView(tabBtn(TAB_LEDGER, R.drawable.ic_history, count > 0 ? tf("Ledger (%d)", count) : t("Ledger")));
        return bar;
    }

    private View tabBtn(int idx, int iconRes, String label) {
        boolean sel = (currentTab == idx);
        LinearLayout tab = new LinearLayout(this);
        tab.setOrientation(LinearLayout.HORIZONTAL);
        tab.setGravity(Gravity.CENTER);
        tab.setLayoutParams(new LinearLayout.LayoutParams(0, dp(42), 1f));
        tab.setClickable(true);
        if (sel) tab.setBackground(LiquidGlass.surface(this, 10, lightTheme, 0, true));
        int col = sel ? LiquidGlass.accent(lightTheme) : LiquidGlass.textMuted(lightTheme);
        tab.addView(LiquidGlass.vectorIcon(this, iconRes, 17, col));
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(13f);
        tv.setSingleLine(true);
        tv.setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        tv.setTextColor(sel ? LiquidGlass.textPrimary(lightTheme) : LiquidGlass.textMuted(lightTheme));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(6);
        tab.addView(tv, lp);
        tab.setOnClickListener(v -> {
            if (currentTab != idx) { currentTab = idx; rebuildUi(); }
        });
        return tab;
    }

    private void buildScanTab(LinearLayout parent) {
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setBackground(LiquidGlass.surface(this, 18, lightTheme, 0, false));
        hero.setPadding(dp(18), dp(20), dp(18), dp(18));

        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout b = new FrameLayout(this);
        b.setBackground(LiquidGlass.iconBadge(this, 12, lightTheme, LiquidGlass.accent(lightTheme)));
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        ImageView iv = new ImageView(this);
        iv.setImageResource(R.drawable.ic_mosaic);
        iv.setColorFilter(LiquidGlass.accent(lightTheme));
        b.addView(iv, new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        hdr.addView(b);

        TextView ht = new TextView(this);
        ht.setText(t("AI Slip & Receipt Bookkeeper"));
        ht.setTextSize(17.5f);
        ht.setTypeface(Typeface.DEFAULT_BOLD);
        ht.setTextColor(LiquidGlass.textPrimary(lightTheme));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(12);
        hdr.addView(ht, tlp);
        hero.addView(hdr);

        hero.addView(spaceV(10));
        TextView desc = new TextView(this);
        desc.setText(scanning ? t("Reading slip with QTensor AI offline...")
                : t("Extract amount, bank/merchant & date from bank slips or receipts 100% offline. Export real Excel (.xlsx)."));
        desc.setTextSize(13.5f);
        desc.setLineSpacing(dp(3), 1f);
        desc.setTextColor(LiquidGlass.textMuted(lightTheme));
        hero.addView(desc);

        hero.addView(spaceV(16));
        hero.addView(actionButton(R.drawable.ic_photo, t("Select Slip / Receipt"), true, v -> openGalleryPicker()));
        hero.addView(spaceV(10));
        hero.addView(actionButton(R.drawable.ic_camera, t("Take Receipt Photo"), false, v -> openCameraCapture()));
        hero.addView(spaceV(10));
        hero.addView(actionButton(R.drawable.ic_text, t("Add Manual Entry"), false, v -> showEditSlipDialog(SlipParser.parse(""), false)));
        parent.addView(hero);

        List<SlipRecord> items = SlipLedgerStore.list(this);
        if (!items.isEmpty()) {
            parent.addView(spaceV(12));
            SlipRecord top = items.get(0);
            LinearLayout rec = new LinearLayout(this);
            rec.setOrientation(LinearLayout.HORIZONTAL);
            rec.setGravity(Gravity.CENTER_VERTICAL);
            rec.setMinimumHeight(dp(56));
            rec.setBackground(LiquidGlass.surface(this, 16, lightTheme, 0, true));
            rec.setPadding(dp(14), dp(12), dp(14), dp(12));
            TextView tv = new TextView(this);
            tv.setText(tf("Latest: %s · %s", top.merchantOrBank, formatAmount(top.amount, top.isIncome)));
            tv.setTextSize(14f);
            tv.setTypeface(Typeface.DEFAULT_BOLD);
            tv.setTextColor(LiquidGlass.textPrimary(lightTheme));
            rec.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            rec.setOnClickListener(v -> { currentTab = TAB_LEDGER; rebuildUi(); });
            parent.addView(rec);
        }
    }

    private void buildSummaryTab(LinearLayout parent) {
        List<SlipRecord> items = SlipLedgerStore.list(this);
        double exp = SlipLedgerStore.totalExpense(items);
        double inc = SlipLedgerStore.totalIncome(items);
        double net = inc - exp;

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(LiquidGlass.surface(this, 18, lightTheme, 0, false));
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView head = new TextView(this);
        head.setText(t("Monthly Overview"));
        head.setTextSize(16.5f);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        head.setTextColor(LiquidGlass.textPrimary(lightTheme));
        card.addView(head);
        card.addView(spaceV(12));

        LinearLayout kpis = new LinearLayout(this);
        kpis.setOrientation(LinearLayout.HORIZONTAL);
        kpis.addView(kpiBox(t("Total Expense"), formatMoney(exp), LiquidGlass.EXPENSE_RED));
        kpis.addView(spaceH(10));
        kpis.addView(kpiBox(t("Total Income"), formatMoney(inc), LiquidGlass.INCOME_GREEN));
        card.addView(kpis);
        card.addView(spaceV(10));

        LinearLayout netBox = new LinearLayout(this);
        netBox.setOrientation(LinearLayout.HORIZONTAL);
        netBox.setGravity(Gravity.CENTER_VERTICAL);
        netBox.setBackground(LiquidGlass.mutedPill(this, 12, lightTheme));
        netBox.setPadding(dp(14), dp(12), dp(14), dp(12));
        TextView nt = new TextView(this);
        nt.setText(t("Net Balance"));
        nt.setTextSize(13.5f);
        nt.setTextColor(LiquidGlass.textMuted(lightTheme));
        netBox.addView(nt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView nv = new TextView(this);
        nv.setText(formatMoney(net));
        nv.setTextSize(15.5f);
        nv.setTypeface(Typeface.DEFAULT_BOLD);
        nv.setTextColor(net >= 0 ? LiquidGlass.INCOME_GREEN : LiquidGlass.EXPENSE_RED);
        netBox.addView(nv);
        card.addView(netBox);
        card.addView(spaceV(14));

        TextView catHdr = new TextView(this);
        catHdr.setText(t("Category Breakdown"));
        catHdr.setTextSize(14f);
        catHdr.setTypeface(Typeface.DEFAULT_BOLD);
        catHdr.setTextColor(LiquidGlass.textPrimary(lightTheme));
        card.addView(catHdr);
        card.addView(spaceV(8));

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout catList = new LinearLayout(this);
        catList.setOrientation(LinearLayout.VERTICAL);
        Map<String, Double> cats = SlipLedgerStore.expenseByCategory(items);
        if (cats.isEmpty()) {
            TextView em = new TextView(this);
            em.setText(t("No slips yet — scan a bank slip or receipt first"));
            em.setTextSize(13f);
            em.setTextColor(LiquidGlass.textMuted(lightTheme));
            em.setPadding(0, dp(16), 0, dp(16));
            catList.addView(em);
        } else {
            for (Map.Entry<String, Double> e : cats.entrySet()) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(0, dp(4), 0, dp(8));
                LinearLayout lr = new LinearLayout(this);
                lr.setOrientation(LinearLayout.HORIZONTAL);
                TextView cn = new TextView(this);
                cn.setText(t(e.getKey()));
                cn.setTextSize(13f);
                cn.setTextColor(LiquidGlass.textPrimary(lightTheme));
                lr.addView(cn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                TextView cv = new TextView(this);
                cv.setText(formatMoney(e.getValue()));
                cv.setTextSize(13f);
                cv.setTypeface(Typeface.DEFAULT_BOLD);
                cv.setTextColor(LiquidGlass.textPrimary(lightTheme));
                lr.addView(cv);
                row.addView(lr);

                View barBg = new View(this);
                barBg.setBackgroundColor(LiquidGlass.hairline(lightTheme));
                barBg.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(6)));
                row.addView(spaceV(4));
                row.addView(barBg);
                catList.addView(row);
            }
        }
        sv.addView(catList);
        card.addView(sv);
        card.addView(spaceV(12));

        LinearLayout exRow = new LinearLayout(this);
        exRow.setOrientation(LinearLayout.HORIZONTAL);
        exRow.addView(compactActionBtn(R.drawable.ic_save, t("Export Excel (.xlsx)"), true, v -> exportLedger(false, false)),
                new LinearLayout.LayoutParams(0, dp(48), 1.8f));
        exRow.addView(spaceH(8));
        exRow.addView(compactActionBtn(R.drawable.ic_text, t("CSV"), false, v -> exportLedger(true, false)),
                new LinearLayout.LayoutParams(0, dp(48), 0.9f));
        exRow.addView(spaceH(8));
        exRow.addView(compactActionBtn(R.drawable.ic_share, t("Share"), false, v -> exportLedger(false, true)),
                new LinearLayout.LayoutParams(0, dp(48), 1f));
        card.addView(exRow);

        parent.addView(card);
    }

    private View kpiBox(String label, String val, int col) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setBackground(LiquidGlass.mutedPill(this, 14, lightTheme));
        b.setPadding(dp(12), dp(12), dp(12), dp(12));
        b.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView lt = new TextView(this);
        lt.setText(label);
        lt.setTextSize(12f);
        lt.setTextColor(LiquidGlass.textMuted(lightTheme));
        b.addView(lt);
        TextView vt = new TextView(this);
        vt.setText(val);
        vt.setTextSize(17.5f);
        vt.setTypeface(Typeface.DEFAULT_BOLD);
        vt.setTextColor(col);
        vt.setPadding(0, dp(4), 0, 0);
        b.addView(vt);
        return b;
    }

    private void buildLedgerTab(LinearLayout parent) {
        List<SlipRecord> items = SlipLedgerStore.list(this);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(LiquidGlass.surface(this, 18, lightTheme, 0, false));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout b = new FrameLayout(this);
        b.setBackground(LiquidGlass.iconBadge(this, 10, lightTheme, LiquidGlass.accent(lightTheme)));
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(34), dp(34)));
        ImageView hiv = new ImageView(this);
        hiv.setImageResource(R.drawable.ic_history);
        hiv.setColorFilter(LiquidGlass.accent(lightTheme));
        b.addView(hiv, new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER));
        hdr.addView(b);

        TextView ht = new TextView(this);
        ht.setText(tf("Saved Slips (%d)", items.size()));
        ht.setTextSize(15.5f);
        ht.setTypeface(Typeface.DEFAULT_BOLD);
        ht.setTextColor(LiquidGlass.textPrimary(lightTheme));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = dp(10);
        hdr.addView(ht, lp);

        if (!items.isEmpty()) {
            TextView clr = new TextView(this);
            clr.setText(t("Clear All"));
            clr.setTextSize(12.5f);
            clr.setTextColor(LiquidGlass.accent(lightTheme));
            clr.setPadding(dp(10), dp(8), dp(10), dp(8));
            clr.setOnClickListener(v -> { SlipLedgerStore.clear(this); rebuildUi(); });
            hdr.addView(clr);
        }
        card.addView(hdr);
        card.addView(spaceV(8));

        LinearLayout filterBar = new LinearLayout(this);
        filterBar.setOrientation(LinearLayout.HORIZONTAL);
        String[] fltLabels = { t("All"), t("Expense"), t("Income") };
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            if (i > 0) filterBar.addView(spaceH(6));
            TextView chip = chipToggle(fltLabels[i], ledgerFilter == i, v -> {
                if (ledgerFilter != idx) {
                    ledgerFilter = idx;
                    rebuildUi();
                }
            });
            chip.setTextSize(12f);
            filterBar.addView(chip, new LinearLayout.LayoutParams(0, dp(36), 1f));
        }
        card.addView(filterBar);
        card.addView(spaceV(10));

        List<SlipRecord> visible = new java.util.ArrayList<>();
        for (SlipRecord r : items) {
            if (ledgerFilter == 1 && r.isIncome) continue;
            if (ledgerFilter == 2 && !r.isIncome) continue;
            visible.add(r);
        }

        if (items.isEmpty()) {
            TextView em = new TextView(this);
            em.setText(t("No slips yet — scan a bank slip or receipt first"));
            em.setTextSize(13.5f);
            em.setTextColor(LiquidGlass.textMuted(lightTheme));
            em.setGravity(Gravity.CENTER);
            em.setPadding(dp(16), dp(32), dp(16), dp(32));
            card.addView(em);
        } else if (visible.isEmpty()) {
            TextView em = new TextView(this);
            em.setText(t("No entries match this filter"));
            em.setTextSize(13.5f);
            em.setTextColor(LiquidGlass.textMuted(lightTheme));
            em.setGravity(Gravity.CENTER);
            em.setPadding(dp(16), dp(32), dp(16), dp(32));
            card.addView(em);
        } else {
            ScrollView sv = new ScrollView(this);
            LinearLayout list = new LinearLayout(this);
            list.setOrientation(LinearLayout.VERTICAL);
            for (SlipRecord r : visible) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setMinimumHeight(dp(64));
                row.setBackground(LiquidGlass.mutedPill(this, 12, lightTheme));
                row.setPadding(dp(10), dp(10), dp(12), dp(10));
                row.setClickable(true);

                FrameLayout thumbFrame = new FrameLayout(this);
                thumbFrame.setBackground(LiquidGlass.iconBadge(this, 10, lightTheme,
                        r.isIncome ? LiquidGlass.INCOME_GREEN : LiquidGlass.accent(lightTheme)));
                thumbFrame.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(54)));
                Bitmap thumbBmp = decodeSampledBitmap(r.imagePath, dp(88), dp(108));
                if (thumbBmp != null) {
                    ImageView tiv = new ImageView(this);
                    tiv.setImageBitmap(thumbBmp);
                    tiv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    tiv.setClipToOutline(true);
                    GradientDrawable clip = new GradientDrawable();
                    clip.setCornerRadius(dp(8));
                    clip.setColor(Color.WHITE);
                    tiv.setBackground(clip);
                    thumbFrame.addView(tiv, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                } else {
                    ImageView ph = new ImageView(this);
                    ph.setImageResource(R.drawable.ic_photo);
                    ph.setColorFilter(r.isIncome ? LiquidGlass.INCOME_GREEN : LiquidGlass.accent(lightTheme));
                    thumbFrame.addView(ph, new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
                }
                row.addView(thumbFrame);
                row.addView(spaceH(10));

                LinearLayout col = new LinearLayout(this);
                col.setOrientation(LinearLayout.VERTICAL);
                col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                TextView m = new TextView(this);
                m.setText(r.merchantOrBank);
                m.setTextSize(14f);
                m.setSingleLine(true);
                m.setEllipsize(TextUtils.TruncateAt.END);
                m.setTypeface(Typeface.DEFAULT_BOLD);
                m.setTextColor(LiquidGlass.textPrimary(lightTheme));
                col.addView(m);

                String flowName = t(SlipLedgerStore.flowLabelKey(r));
                TextView sub = new TextView(this);
                sub.setText(flowName + " · " + t(r.categoryKey) + " · " + r.dateText);
                sub.setTextSize(11.5f);
                sub.setSingleLine(true);
                sub.setEllipsize(TextUtils.TruncateAt.END);
                sub.setTextColor(r.isIncome ? LiquidGlass.INCOME_GREEN : LiquidGlass.textMuted(lightTheme));
                col.addView(sub);

                if (r.detailText != null && !r.detailText.trim().isEmpty()) {
                    TextView snip = new TextView(this);
                    snip.setText(r.detailText.replace('\n', ' ').trim());
                    snip.setTextSize(11f);
                    snip.setSingleLine(true);
                    snip.setEllipsize(TextUtils.TruncateAt.END);
                    snip.setTextColor(LiquidGlass.textMuted(lightTheme));
                    col.addView(snip);
                }
                row.addView(col);

                TextView amt = new TextView(this);
                amt.setText(formatAmount(r.amount, r.isIncome));
                amt.setTextSize(14.5f);
                amt.setTypeface(Typeface.DEFAULT_BOLD);
                amt.setTextColor(r.isIncome ? LiquidGlass.INCOME_GREEN : LiquidGlass.EXPENSE_RED);
                amt.setPadding(dp(8), 0, dp(4), 0);
                row.addView(amt);

                row.setOnClickListener(v -> showSlipDetailDialog(r));
                row.setOnLongClickListener(v -> {
                    SlipLedgerStore.deleteById(this, r.id);
                    rebuildUi();
                    return true;
                });
                list.addView(row);
                list.addView(spaceV(8));
            }
            sv.addView(list);
            card.addView(sv);
        }
        parent.addView(card);
    }

    private Bitmap decodeSampledBitmap(String path, int reqW, int reqH) {
        if (path == null || path.isEmpty()) return null;
        File f = new File(path);
        if (!f.exists()) return null;
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, opts);
            int sample = 1;
            int w = opts.outWidth;
            int h = opts.outHeight;
            while ((w / sample) > reqW * 2 && (h / sample) > reqH * 2) {
                sample *= 2;
            }
            BitmapFactory.Options dec = new BitmapFactory.Options();
            dec.inSampleSize = sample;
            return BitmapFactory.decodeFile(path, dec);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void showSlipDetailDialog(SlipRecord rec) {
        Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackground(LiquidGlass.surface(this, 20, lightTheme, 0, false));
        outer.setPadding(dp(16), dp(16), dp(16), dp(16));

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText(rec.merchantOrBank);
        title.setTextSize(17f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(LiquidGlass.textPrimary(lightTheme));
        topRow.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView amtTv = new TextView(this);
        amtTv.setText(formatAmount(rec.amount, rec.isIncome));
        amtTv.setTextSize(17.5f);
        amtTv.setTypeface(Typeface.DEFAULT_BOLD);
        amtTv.setTextColor(rec.isIncome ? LiquidGlass.INCOME_GREEN : LiquidGlass.EXPENSE_RED);
        topRow.addView(amtTv);
        box.addView(topRow);
        box.addView(spaceV(6));

        int flowColor = rec.isIncome ? LiquidGlass.INCOME_GREEN : LiquidGlass.EXPENSE_RED;
        TextView flowBadge = new TextView(this);
        String flowLabel = t(SlipLedgerStore.flowLabelKey(rec)) + " · " + t(rec.isIncome ? "Income" : "Expense")
                + " · " + t(rec.categoryKey) + " · " + rec.dateText;
        flowBadge.setText(flowLabel);
        flowBadge.setTextSize(12.5f);
        flowBadge.setTypeface(Typeface.DEFAULT_BOLD);
        flowBadge.setTextColor(flowColor);
        flowBadge.setBackground(LiquidGlass.iconBadge(this, 10, lightTheme, flowColor));
        flowBadge.setPadding(dp(10), dp(6), dp(10), dp(6));
        box.addView(flowBadge);

        if (rec.flowReason != null && !rec.flowReason.isEmpty()) {
            TextView reasonTv = new TextView(this);
            reasonTv.setText(tf("Matched: %s", rec.flowReason));
            reasonTv.setTextSize(12f);
            reasonTv.setTextColor(LiquidGlass.textMuted(lightTheme));
            reasonTv.setPadding(dp(2), dp(5), 0, 0);
            box.addView(reasonTv);
        }

        Bitmap previewBmp = decodeSampledBitmap(rec.imagePath, 900, 900);
        if (previewBmp != null) {
            box.addView(spaceV(12));
            TextView imgLbl = new TextView(this);
            imgLbl.setText(t("Attached Slip Photo") + " (" + t("Tap photo to zoom") + ")");
            imgLbl.setTextSize(12f);
            imgLbl.setTypeface(Typeface.DEFAULT_BOLD);
            imgLbl.setTextColor(LiquidGlass.textMuted(lightTheme));
            box.addView(imgLbl);
            box.addView(spaceV(6));

            ImageView iv = new ImageView(this);
            iv.setImageBitmap(previewBmp);
            iv.setAdjustViewBounds(true);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setMaxHeight(dp(145));
            iv.setBackground(LiquidGlass.mutedPill(this, 12, lightTheme));
            iv.setPadding(dp(4), dp(4), dp(4), dp(4));
            iv.setOnClickListener(v -> showFullPhotoDialog(rec.imagePath));
            box.addView(iv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        box.addView(spaceV(12));
        TextView detLbl = new TextView(this);
        detLbl.setText(t("Slip Details"));
        detLbl.setTextSize(12.5f);
        detLbl.setTypeface(Typeface.DEFAULT_BOLD);
        detLbl.setTextColor(LiquidGlass.textPrimary(lightTheme));
        box.addView(detLbl);
        box.addView(spaceV(6));

        TextView detTv = new TextView(this);
        String bodyText = (rec.detailText != null && !rec.detailText.trim().isEmpty())
                ? SlipParser.sanitizeStoredDetail(rec.detailText)
                : (rec.refNo != null && !rec.refNo.isEmpty() ? t("Ref") + ": " + rec.refNo : "-");
        detTv.setText(bodyText);
        detTv.setTextSize(14f);
        detTv.setLineSpacing(dp(4), 1f);
        detTv.setTextColor(LiquidGlass.textPrimary(lightTheme));
        detTv.setBackground(LiquidGlass.mutedPill(this, 12, lightTheme));
        detTv.setPadding(dp(12), dp(10), dp(12), dp(10));
        detTv.setTextIsSelectable(true);
        box.addView(detTv);

        sv.addView(box);
        outer.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        outer.addView(spaceV(12));

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.addView(compactActionBtn(R.drawable.ic_text, t("Edit"), true, v -> {
            dlg.dismiss();
            showEditSlipDialog(rec, true);
        }), new LinearLayout.LayoutParams(0, dp(46), 1.2f));
        btns.addView(spaceH(8));
        btns.addView(compactActionBtn(R.drawable.ic_close, t("Delete"), false, v -> {
            SlipLedgerStore.deleteById(this, rec.id);
            dlg.dismiss();
            rebuildUi();
        }), new LinearLayout.LayoutParams(0, dp(46), 1f));
        btns.addView(spaceH(8));
        btns.addView(compactActionBtn(R.drawable.ic_close, t("Close"), false, v -> dlg.dismiss()),
                new LinearLayout.LayoutParams(0, dp(46), 0.9f));
        outer.addView(btns);

        dlg.setContentView(outer);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int maxW = Math.min(dp(400), getResources().getDisplayMetrics().widthPixels - dp(24));
            int maxH = Math.round(getResources().getDisplayMetrics().heightPixels * 0.86f);
            dlg.getWindow().setLayout(maxW, ViewGroup.LayoutParams.WRAP_CONTENT);
            outer.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            sv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    Math.min(maxH - dp(80), dp(620))));
        }
        dlg.show();
    }

    private void showFullPhotoDialog(String imagePath) {
        if (imagePath == null || imagePath.isEmpty()) return;
        Bitmap bmp = decodeSampledBitmap(imagePath, 1440, 1440);
        if (bmp == null) {
            Toast.makeText(this, t("No photo attached"), Toast.LENGTH_SHORT).show();
            return;
        }
        Dialog dlg = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#09090B"));
        root.setPadding(dp(12), dp(14), dp(12), dp(14));

        final boolean[] zoomed = { false };
        FrameLayout canvas = new FrameLayout(this);
        canvas.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        Runnable renderPhoto = () -> {
            canvas.removeAllViews();
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(bmp);
            if (!zoomed[0]) {
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                canvas.addView(iv, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            } else {
                ScrollView vScroll = new ScrollView(this);
                HorizontalScrollView hScroll = new HorizontalScrollView(this);
                iv.setScaleType(ImageView.ScaleType.MATRIX);
                int targetW = Math.max(bmp.getWidth(), getResources().getDisplayMetrics().widthPixels * 2);
                int targetH = Math.round((float) targetW * bmp.getHeight() / Math.max(1, bmp.getWidth()));
                iv.setScaleType(ImageView.ScaleType.FIT_XY);
                hScroll.addView(iv, new ViewGroup.LayoutParams(targetW, targetH));
                vScroll.addView(hScroll);
                canvas.addView(vScroll, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
        };
        renderPhoto.run();
        root.addView(canvas);
        root.addView(spaceV(10));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        TextView zoomBtn = chipToggle(t("Zoom 100%"), false, null);
        zoomBtn.setOnClickListener(v -> {
            zoomed[0] = !zoomed[0];
            zoomBtn.setText(zoomed[0] ? t("Fit Screen") : t("Zoom 100%"));
            renderPhoto.run();
        });
        bar.addView(zoomBtn, new LinearLayout.LayoutParams(0, dp(46), 1f));
        bar.addView(spaceH(10));
        bar.addView(actionButton(R.drawable.ic_close, t("Close"), true, v -> dlg.dismiss()),
                new LinearLayout.LayoutParams(0, dp(46), 1f));
        root.addView(bar);

        dlg.setContentView(root);
        dlg.show();
    }

    private void showEditSlipDialog(SlipRecord rec, boolean isUpdate) {
        Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackground(LiquidGlass.surface(this, 20, lightTheme, 0, false));
        outer.setPadding(dp(16), dp(16), dp(16), dp(16));

        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(this);
        title.setText(t("Confirm Slip Details"));
        title.setTextSize(16.5f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(LiquidGlass.textPrimary(lightTheme));
        box.addView(title);
        box.addView(spaceV(8));

        Bitmap thumb = decodeSampledBitmap(rec.imagePath, 720, 480);
        if (thumb != null) {
            ImageView pv = new ImageView(this);
            pv.setImageBitmap(thumb);
            pv.setAdjustViewBounds(true);
            pv.setMaxHeight(dp(135));
            pv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            pv.setBackground(LiquidGlass.mutedPill(this, 12, lightTheme));
            pv.setPadding(dp(4), dp(4), dp(4), dp(4));
            pv.setOnClickListener(v -> showFullPhotoDialog(rec.imagePath));
            box.addView(pv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            box.addView(spaceV(8));
        }

        String flowTxt = tf("AI Analysis: %s", t(SlipLedgerStore.flowLabelKey(rec)));
        if (rec.flowReason != null && !rec.flowReason.isEmpty()) {
            flowTxt += " (" + rec.flowReason + ")";
        }
        TextView aiBadge = new TextView(this);
        aiBadge.setText(flowTxt);
        aiBadge.setTextSize(12f);
        aiBadge.setTypeface(Typeface.DEFAULT_BOLD);
        int badgeCol = rec.isIncome ? LiquidGlass.INCOME_GREEN : LiquidGlass.accent(lightTheme);
        aiBadge.setTextColor(badgeCol);
        aiBadge.setBackground(LiquidGlass.iconBadge(this, 10, lightTheme, badgeCol));
        aiBadge.setPadding(dp(10), dp(6), dp(10), dp(6));
        box.addView(aiBadge);
        box.addView(spaceV(10));

        EditText mEt = inputField(t("Merchant / Bank"), rec.merchantOrBank);
        box.addView(mEt);
        box.addView(spaceV(8));

        LinearLayout amtDate = new LinearLayout(this);
        amtDate.setOrientation(LinearLayout.HORIZONTAL);
        EditText aEt = inputField(t("Amount"), rec.amount > 0 ? String.format(Locale.US, "%.2f", rec.amount) : "");
        aEt.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        amtDate.addView(aEt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f));
        amtDate.addView(spaceH(8));
        EditText dEt = inputField(t("Date"), rec.dateText != null ? rec.dateText : "");
        amtDate.addView(dEt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(amtDate);
        box.addView(spaceV(10));

        final boolean[] incFlag = { rec.isIncome };
        LinearLayout typeRow = new LinearLayout(this);
        typeRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView expBtn = chipToggle(t("Expense") + " / " + t("Transfer Out"), !incFlag[0], null);
        TextView incBtn = chipToggle(t("Income") + " / " + t("Transfer In"), incFlag[0], null);
        Runnable refreshTypePills = () -> {
            expBtn.setBackground(!incFlag[0]
                    ? LiquidGlass.solidPill(this, 10, LiquidGlass.EXPENSE_RED)
                    : LiquidGlass.mutedPill(this, 10, lightTheme));
            expBtn.setTextColor(!incFlag[0] ? Color.WHITE : LiquidGlass.textPrimary(lightTheme));
            incBtn.setBackground(incFlag[0]
                    ? LiquidGlass.solidPill(this, 10, LiquidGlass.INCOME_GREEN)
                    : LiquidGlass.mutedPill(this, 10, lightTheme));
            incBtn.setTextColor(incFlag[0] ? Color.WHITE : LiquidGlass.textPrimary(lightTheme));
        };
        refreshTypePills.run();
        expBtn.setOnClickListener(v -> { incFlag[0] = false; refreshTypePills.run(); });
        incBtn.setOnClickListener(v -> { incFlag[0] = true; refreshTypePills.run(); });
        typeRow.addView(expBtn, new LinearLayout.LayoutParams(0, dp(42), 1f));
        typeRow.addView(spaceH(8));
        typeRow.addView(incBtn, new LinearLayout.LayoutParams(0, dp(42), 1f));
        box.addView(typeRow);
        box.addView(spaceV(10));

        final String[] catKeys = { "Food", "Transport", "Utilities", "Shopping", "Transfer", "Income", "Other" };
        final String[] selCat = { rec.categoryKey != null && !rec.categoryKey.isEmpty() ? rec.categoryKey : "Other" };
        HorizontalScrollView catScroll = new HorizontalScrollView(this);
        catScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout catRow = new LinearLayout(this);
        catRow.setOrientation(LinearLayout.HORIZONTAL);
        final TextView[] catBtns = new TextView[catKeys.length];
        Runnable refreshCatPills = () -> {
            for (int i = 0; i < catKeys.length; i++) {
                boolean active = catKeys[i].equals(selCat[0]);
                catBtns[i].setBackground(active
                        ? LiquidGlass.solidPill(this, 10, LiquidGlass.accent(lightTheme))
                        : LiquidGlass.mutedPill(this, 10, lightTheme));
                catBtns[i].setTextColor(active ? Color.WHITE : LiquidGlass.textPrimary(lightTheme));
            }
        };
        for (int i = 0; i < catKeys.length; i++) {
            final String ck = catKeys[i];
            TextView cb = chipToggle(t(ck), ck.equals(selCat[0]), v -> {
                selCat[0] = ck;
                refreshCatPills.run();
            });
            cb.setTextSize(12f);
            cb.setPadding(dp(12), dp(8), dp(12), dp(8));
            catBtns[i] = cb;
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
            if (i > 0) clp.leftMargin = dp(6);
            catRow.addView(cb, clp);
        }
        refreshCatPills.run();
        catScroll.addView(catRow);
        box.addView(catScroll);
        box.addView(spaceV(10));

        TextView detLabel = new TextView(this);
        detLabel.setText(t("Slip Details"));
        detLabel.setTextSize(12f);
        detLabel.setTypeface(Typeface.DEFAULT_BOLD);
        detLabel.setTextColor(LiquidGlass.textMuted(lightTheme));
        box.addView(detLabel);
        box.addView(spaceV(4));

        EditText detEt = inputField(t("Slip Details"), rec.detailText != null ? SlipParser.sanitizeStoredDetail(rec.detailText) : "");
        detEt.setMinLines(3);
        detEt.setMaxLines(6);
        detEt.setTextSize(13.5f);
        detEt.setGravity(Gravity.TOP | Gravity.START);
        box.addView(detEt);

        sv.addView(box);
        outer.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        outer.addView(spaceV(12));

        outer.addView(actionButton(R.drawable.ic_save, t(isUpdate ? "Save Changes" : "Save to Ledger"), true, v -> {
            rec.merchantOrBank = mEt.getText().toString().trim();
            if (rec.merchantOrBank.isEmpty()) rec.merchantOrBank = "Slip / Receipt";
            try { rec.amount = Double.parseDouble(aEt.getText().toString().trim().replace(",", "")); }
            catch (Exception ignored) { rec.amount = 0.0; }
            String dt = dEt.getText().toString().trim();
            if (!dt.isEmpty()) rec.dateText = dt;
            boolean prevIncome = rec.isIncome;
            rec.isIncome = incFlag[0];
            if (prevIncome != rec.isIncome || rec.flowType == null || rec.flowType.isEmpty()) {
                rec.flowType = rec.isIncome ? "TRANSFER_IN"
                        : ("Transfer".equals(selCat[0]) ? "TRANSFER_OUT" : "PURCHASE_EXPENSE");
            }
            rec.categoryKey = selCat[0];
            rec.detailText = detEt.getText().toString().trim();
            if (isUpdate) SlipLedgerStore.update(this, rec);
            else SlipLedgerStore.add(this, rec);
            dlg.dismiss();
            currentTab = TAB_LEDGER;
            Toast.makeText(this, t("Saved to ledger"), Toast.LENGTH_SHORT).show();
            rebuildUi();
        }));
        outer.addView(spaceV(8));
        outer.addView(actionButton(R.drawable.ic_close, t("Cancel"), false, v -> dlg.dismiss()));

        dlg.setContentView(outer);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int maxW = Math.min(dp(390), getResources().getDisplayMetrics().widthPixels - dp(24));
            int maxH = Math.round(getResources().getDisplayMetrics().heightPixels * 0.86f);
            dlg.getWindow().setLayout(maxW, ViewGroup.LayoutParams.WRAP_CONTENT);
            sv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    Math.min(maxH - dp(140), dp(430))));
        }
        dlg.show();
    }

    private EditText inputField(String hint, String value) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setText(value);
        et.setTextColor(LiquidGlass.textPrimary(lightTheme));
        et.setHintTextColor(LiquidGlass.textMuted(lightTheme));
        et.setBackground(LiquidGlass.mutedPill(this, 12, lightTheme));
        et.setPadding(dp(12), dp(12), dp(12), dp(12));
        return et;
    }

    private TextView chipToggle(String txt, boolean sel, View.OnClickListener click) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setGravity(Gravity.CENTER);
        tv.setTextSize(13.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setBackground(sel ? LiquidGlass.solidPill(this, 10, LiquidGlass.accent(lightTheme))
                : LiquidGlass.mutedPill(this, 10, lightTheme));
        tv.setTextColor(sel ? Color.WHITE : LiquidGlass.textPrimary(lightTheme));
        if (click != null) tv.setOnClickListener(click);
        return tv;
    }

    private void showMenuSheet() {
        Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(LiquidGlass.surface(this, 20, lightTheme, 0, false));
        sheet.setPadding(dp(18), dp(16), dp(18), dp(18));

        TextView title = new TextView(this);
        title.setText(t("More & Settings"));
        title.setTextSize(16f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(LiquidGlass.textPrimary(lightTheme));
        sheet.addView(title);
        sheet.addView(spaceV(12));

        sheet.addView(actionButton(R.drawable.ic_theme_moon,
                lightTheme ? t("Switch to Carbon Dark") : t("Switch to Ceramic Light"), false, v -> {
                    lightTheme = !lightTheme;
                    getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_LIGHT, lightTheme).apply();
                    dlg.dismiss();
                    rebuildUi();
                }));
        sheet.addView(spaceV(8));

        sheet.addView(actionButton(R.drawable.ic_language,
                AppLang.isThai(this) ? t("ภาษา: ไทย -> English") : t("Language: English -> ไทย"), false, v -> {
                    AppLang.toggle(this);
                    dlg.dismiss();
                    rebuildUi();
                }));
        sheet.addView(spaceV(8));

        boolean isPro = ProEntitlementManager.isPro(this);
        String price = ProEntitlementManager.getDisplayPrice(this);
        if (!isPro) {
            sheet.addView(actionButton(R.drawable.ic_play, t("Watch Ad for +2 Free Credits"), false, v -> {
                dlg.dismiss();
                if (adMobManager == null) adMobManager = new AdMobRewardedManager(this);
                adMobManager.showRewardedAd(this, () -> {
                    DailyQuotaManager.grantBonus(this, 2);
                    rebuildUi();
                    Toast.makeText(this, t("Earned +2 free credits!"), Toast.LENGTH_LONG).show();
                }, msg -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show());
            }));
            sheet.addView(spaceV(8));
        }
        sheet.addView(actionButton(R.drawable.ic_crown,
                isPro ? t("QSlip Pro Active (Unlimited)") : tf("Unlock QSlip Pro (%s Lifetime)", price),
                !isPro, v -> { dlg.dismiss(); if (!isPro) showProPaywallDialog(); }));
        sheet.addView(spaceV(8));

        sheet.addView(actionButton(R.drawable.ic_crown, t("Restore Purchase"), false, v -> {
            dlg.dismiss();
            proManager.restorePurchases();
        }));
        sheet.addView(spaceV(12));

        LinearLayout engineCard = new LinearLayout(this);
        engineCard.setOrientation(LinearLayout.VERTICAL);
        engineCard.setBackground(LiquidGlass.mutedPill(this, 14, lightTheme));
        engineCard.setPadding(dp(12), dp(10), dp(12), dp(10));
        TextView eh = new TextView(this);
        eh.setText(t("Offline Finance AI Engine"));
        eh.setTextSize(13f);
        eh.setTypeface(Typeface.DEFAULT_BOLD);
        eh.setTextColor(LiquidGlass.textPrimary(lightTheme));
        engineCard.addView(eh);
        TextView eb = new TextView(this);
        String statusStr = engineState == EngineState.READY ? t("OpenThai 2.2 Text OCR + NLP Lite Ready 100%")
                : (engineState == EngineState.LOADING ? t("Preparing lightweight QTensor Text + NLP AI...")
                : tf("Failed to load AI model: %s", engineError));
        eb.setText(statusStr + "\n" + t("All slips and amounts stay 100% on-device. Zero cloud uploads."));
        eb.setTextSize(12f);
        eb.setTextColor(LiquidGlass.textMuted(lightTheme));
        engineCard.addView(eb);
        sheet.addView(engineCard);

        dlg.setContentView(sheet);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dlg.getWindow().setLayout(Math.min(dp(380), getResources().getDisplayMetrics().widthPixels - dp(28)),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        dlg.show();
    }

    private void showProPaywallDialog() {
        Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(LiquidGlass.modalSurface(this, 24, lightTheme));
        box.setElevation(dp(18));
        box.setPadding(dp(18), dp(18), dp(18), dp(18));

        String price = ProEntitlementManager.getDisplayPrice(this);
        TextView title = new TextView(this);
        title.setText(tf("Unlock QSlip Pro (%s · One-Time)", price));
        title.setTextSize(17f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(LiquidGlass.textPrimary(lightTheme));
        box.addView(title);
        box.addView(spaceV(6));
        TextView sub = new TextView(this);
        sub.setText(t("Own your personal slip bookkeeper forever — unlimited offline scans & Excel exports."));
        sub.setTextSize(13f);
        sub.setTextColor(LiquidGlass.textMuted(lightTheme));
        box.addView(sub);
        box.addView(spaceV(12));
        for (String pk : new String[]{
                t("Unlimited daily bank slip & receipt AI scans"),
                t("One-tap styled Excel (.xlsx) & UTF-8 CSV tax summaries"),
                t("100% offline processing with zero financial data uploads")
        }) {
            TextView pv = new TextView(this);
            pv.setText("• " + pk);
            pv.setTextSize(13f);
            pv.setTextColor(LiquidGlass.textPrimary(lightTheme));
            pv.setPadding(0, dp(3), 0, dp(3));
            box.addView(pv);
        }
        box.addView(spaceV(14));
        box.addView(actionButton(R.drawable.ic_play, t("Watch Ad for +2 Free Credits"), false, v -> {
            dlg.dismiss();
            if (adMobManager == null) adMobManager = new AdMobRewardedManager(this);
            adMobManager.showRewardedAd(this, () -> {
                DailyQuotaManager.grantBonus(this, 2);
                rebuildUi();
                Toast.makeText(this, t("Earned +2 free credits!"), Toast.LENGTH_LONG).show();
            }, msg -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show());
        }));
        box.addView(spaceV(8));
        box.addView(actionButton(R.drawable.ic_crown, tf("Unlock Forever (%s)", price), true, v -> {
            dlg.dismiss();
            proManager.launchPurchase();
        }));
        box.addView(spaceV(8));
        box.addView(actionButton(R.drawable.ic_close, t("Cancel"), false, v -> dlg.dismiss()));

        dlg.setContentView(box);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dlg.getWindow().setLayout(Math.min(dp(380), getResources().getDisplayMetrics().widthPixels - dp(28)),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        dlg.show();
    }

    private void openGalleryPicker() {
        Intent i = Build.VERSION.SDK_INT >= 33
                ? new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*")
                : new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i, REQ_PICK_IMAGE);
    }

    private void openCameraCapture() {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA_PERM);
            return;
        }
        File f = new File(SlipShareProvider.getSharedDir(this), "slip_" + System.currentTimeMillis() + ".jpg");
        pendingCameraUri = SlipShareProvider.getUriForFile(f);
        Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, pendingCameraUri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        startActivityForResult(i, REQ_CAMERA);
    }

    @Override
    public void onRequestPermissionsResult(int rc, String[] perms, int[] res) {
        if (rc == REQ_CAMERA_PERM) {
            if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) openCameraCapture();
            else Toast.makeText(this, t("Camera permission is required to capture a slip"), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int rc, int resCode, Intent data) {
        if (resCode != RESULT_OK) return;
        if (rc == REQ_PICK_IMAGE && data != null && data.getData() != null) processSlipUri(data.getData());
        else if (rc == REQ_CAMERA && pendingCameraUri != null) processSlipUri(pendingCameraUri);
    }

    private void processSlipUri(Uri uri) {
        boolean pro = ProEntitlementManager.isPro(this);
        if (!DailyQuotaManager.canScan(this, pro)) {
            Toast.makeText(this, t("Daily free limit (5/5) reached — Unlock Pro for unlimited scans"), Toast.LENGTH_LONG).show();
            showProPaywallDialog();
            return;
        }
        scanning = true;
        rebuildUi();
        executor.execute(() -> {
            try {
                final String recordId = String.valueOf(System.currentTimeMillis());
                File tmp = new File(getCacheDir(), "scan_slip.jpg");
                try (InputStream is = getContentResolver().openInputStream(uri);
                     FileOutputStream fos = new FileOutputStream(tmp)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while (is != null && (n = is.read(buf)) > 0) fos.write(buf, 0, n);
                }
                ensureEngineLoaded();
                String rawJsonOrText = nativeHandle != 0L ? QTensorOcrNative.nativeRunTextFile(nativeHandle, tmp.getAbsolutePath()) : "";
                String cleanText = SlipParser.extractCleanOcrText(rawJsonOrText);
                String nlpJson = (nativeHandle != 0L && nlpReady && !cleanText.isEmpty())
                        ? QTensorOcrNative.nativeAnalyzeNlpJson(nativeHandle, cleanText)
                        : "";
                String savedImagePath = SlipLedgerStore.saveSlipImage(this, tmp, recordId);
                SlipRecord parsed = SlipParser.parse(cleanText, nlpJson, savedImagePath);
                parsed.id = recordId;
                DailyQuotaManager.consumeOne(this, pro);
                runOnUiThread(() -> {
                    scanning = false;
                    rebuildUi();
                    showEditSlipDialog(parsed, false);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    scanning = false;
                    Toast.makeText(this, t("Could not read slip image"), Toast.LENGTH_SHORT).show();
                    rebuildUi();
                });
            }
        });
    }

    private void exportLedger(boolean asCsv, boolean shareAfter) {
        List<SlipRecord> items = SlipLedgerStore.list(this);
        if (items.isEmpty()) {
            Toast.makeText(this, t("No ledger entries to export yet"), Toast.LENGTH_SHORT).show();
            return;
        }
        TableGrid grid = SlipLedgerStore.toTableGrid(this, items);
        String ts = new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(new Date());
        String name = "QSlip_" + ts + (asCsv ? ".csv" : ".xlsx");
        String mime = asCsv ? "text/csv" : "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

        executor.execute(() -> {
            try {
                if (shareAfter) {
                    File f = new File(SlipShareProvider.getSharedDir(this), name);
                    try (FileOutputStream fos = new FileOutputStream(f)) {
                        writeExportStream(fos, grid, asCsv);
                    }
                    Uri u = SlipShareProvider.getUriForFile(f);
                    runOnUiThread(() -> {
                        Intent s = new Intent(Intent.ACTION_SEND).setType(mime)
                                .putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        startActivity(Intent.createChooser(s, t("Share")));
                    });
                } else {
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.Downloads.DISPLAY_NAME, name);
                    cv.put(MediaStore.Downloads.MIME_TYPE, mime);
                    cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                    Uri u = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                    if (u == null) throw new IllegalStateException("Downloads insert failed");
                    try (OutputStream os = getContentResolver().openOutputStream(u)) {
                        writeExportStream(os, grid, asCsv);
                    }
                    runOnUiThread(() -> Toast.makeText(this,
                            tf(asCsv ? "Exported CSV to Downloads/%s" : "Exported Excel to Downloads/%s", name),
                            Toast.LENGTH_LONG).show());
                }
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, tf("Export failed: %s", e.getMessage()), Toast.LENGTH_LONG).show());
            }
        });
    }

    private void writeExportStream(OutputStream os, TableGrid grid, boolean asCsv) throws Exception {
        if (asCsv) {
            os.write(grid.toCsvUtf8Bom().getBytes(StandardCharsets.UTF_8));
        } else {
            OcrExcelExporter.writeXlsxFromGrid(os, grid, "QSlip");
        }
        os.flush();
    }

    private String formatAmount(double val, boolean isIncome) {
        return (isIncome ? "+" : "-") + formatMoney(val);
    }

    private String formatMoney(double val) {
        return (AppLang.isThai(this) ? "฿" : "$") + String.format(Locale.US, "%,.2f", val);
    }

    private View actionButton(int iconRes, String label, boolean primary, View.OnClickListener click) {
        LinearLayout btn = new LinearLayout(this);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER);
        btn.setMinimumHeight(dp(48));
        btn.setPadding(dp(14), dp(12), dp(14), dp(12));
        btn.setBackground(primary ? LiquidGlass.solidPill(this, 22, LiquidGlass.accent(lightTheme))
                : LiquidGlass.mutedPill(this, 22, lightTheme));
        LiquidGlass.applyButtonDepth(btn, primary, lightTheme);
        LiquidGlass.attachPressScale(btn);
        btn.setClickable(true);
        int fg = primary ? Color.WHITE : LiquidGlass.textPrimary(lightTheme);
        btn.addView(LiquidGlass.vectorIcon(this, iconRes, 18, fg));
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(14f);
        tv.setTypeface(primary ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        tv.setTextColor(fg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(8);
        btn.addView(tv, lp);
        btn.setOnClickListener(click);
        return btn;
    }

    private View compactActionBtn(int iconRes, String label, boolean primary, View.OnClickListener click) {
        LinearLayout btn = new LinearLayout(this);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER);
        btn.setMinimumHeight(dp(44));
        btn.setPadding(dp(10), dp(8), dp(10), dp(8));
        btn.setBackground(primary ? LiquidGlass.solidPill(this, 18, LiquidGlass.accent(lightTheme))
                : LiquidGlass.mutedPill(this, 18, lightTheme));
        LiquidGlass.applyButtonDepth(btn, primary, lightTheme);
        LiquidGlass.attachPressScale(btn);
        btn.setClickable(true);
        int fg = primary ? Color.WHITE : LiquidGlass.textPrimary(lightTheme);
        btn.addView(LiquidGlass.vectorIcon(this, iconRes, 17, fg));
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(12.5f);
        tv.setSingleLine(true);
        tv.setTypeface(primary ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        tv.setTextColor(fg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(5);
        btn.addView(tv, lp);
        btn.setOnClickListener(click);
        return btn;
    }

    private View spaceV(int h) { View v = new View(this); v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(h))); return v; }
    private View spaceH(int w) { View v = new View(this); v.setLayoutParams(new LinearLayout.LayoutParams(dp(w), 1)); return v; }

    @Override public void onProStateChanged(boolean isPro) { rebuildUi(); }
    @Override public void onBillingMessage(String msg) { Toast.makeText(this, msg, Toast.LENGTH_LONG).show(); }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (proManager != null) proManager.destroy();
        if (nativeHandle != 0L) {
            long h = nativeHandle; nativeHandle = 0L;
            executor.execute(() -> QTensorOcrNative.nativeDestroy(h));
        }
        executor.shutdown();
    }
}
