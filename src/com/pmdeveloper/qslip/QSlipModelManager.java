package com.pmdeveloper.qslip;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Unpacks and validates the 3 bundled offline QTensor Table AI models (~27.5 MB):
 * openthai22_text.qocr, pp_doclayout_m.qlayout, slanet_plus.qtable.
 */
public final class QSlipModelManager {

    public static final String ASSET_TEXT = "models/openthai22_text.qocr";
    public static final String FILE_TEXT = "openthai22_text.qocr";
    public static final String ASSET_LAYOUT = "models/pp_doclayout_m.qlayout";
    public static final String FILE_LAYOUT = "pp_doclayout_m.qlayout";
    public static final String ASSET_TABLE = "models/slanet_plus.qtable";
    public static final String FILE_TABLE = "slanet_plus.qtable";

    private final Context ctx;
    private final File modelsDir;

    public QSlipModelManager(Context context) {
        this.ctx = context.getApplicationContext();
        this.modelsDir = new File(this.ctx.getFilesDir(), "models");
        if (!this.modelsDir.exists()) {
            this.modelsDir.mkdirs();
        }
    }

    public File ensureTextModel() throws IOException {
        return ensureAsset(ASSET_TEXT, FILE_TEXT, 1024L * 1024L);
    }

    public File ensureLayoutModel() throws IOException {
        return ensureAsset(ASSET_LAYOUT, FILE_LAYOUT, 1024L * 1024L);
    }

    public File ensureTableModel() throws IOException {
        return ensureAsset(ASSET_TABLE, FILE_TABLE, 1024L * 1024L);
    }

    private File ensureAsset(String assetPath, String fileName, long minBytes) throws IOException {
        if (!modelsDir.exists()) {
            modelsDir.mkdirs();
        }
        File dst = new File(modelsDir, fileName);
        if (dst.exists() && dst.length() >= minBytes) {
            return dst;
        }
        File tmp = new File(modelsDir, fileName + ".tmp");
        try (InputStream in = ctx.getAssets().open(assetPath);
             FileOutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            out.flush();
        }
        if (dst.exists()) {
            dst.delete();
        }
        if (!tmp.renameTo(dst)) {
            throw new IOException("Cannot finalize model file: " + dst.getAbsolutePath());
        }
        return dst;
    }
}
