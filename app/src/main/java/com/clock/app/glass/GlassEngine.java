package com.clock.app.glass;

import android.content.Context;
import android.os.PowerManager;
import android.provider.Settings;

public final class GlassEngine {
    public static final int QUALITY_FULL = 0;
    public static final int QUALITY_LIGHT = 1;
    public static final int QUALITY_FLAT = 2;

    private static volatile int quality = QUALITY_LIGHT;
    private static volatile int epoch;
    private static volatile boolean powerSave;
    private static volatile boolean highContrast;

    private GlassEngine() {
    }

    public static void init(Context context) {
        PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        boolean save = pm != null && pm.isPowerSaveMode();
        boolean contrast = Settings.Secure.getInt(context.getContentResolver(), "high_text_contrast_enabled", 0) == 1;
        if (save != powerSave || contrast != highContrast) {
            powerSave = save;
            highContrast = contrast;
            epoch++;
        }
    }

    public static void setQuality(int value) {
        if (quality != value) {
            quality = value;
            epoch++;
        }
    }

    static int quality() {
        return quality;
    }

    static int epoch() {
        return epoch;
    }

    static boolean liveBlur() {
        return quality != QUALITY_FLAT && !powerSave && !highContrast;
    }
}
