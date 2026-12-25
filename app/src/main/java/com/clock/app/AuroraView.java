package com.clock.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

final class AuroraView extends View {
    private static final float[][] SPOTS = {
            {0.10f, 0.08f, 0.75f},
            {0.95f, 0.34f, 0.70f},
            {0.05f, 0.66f, 0.70f},
            {0.80f, 0.97f, 0.85f}
    };

    private final Paint[] paints = new Paint[SPOTS.length];
    private final int[] colors;

    AuroraView(Context c) {
        super(c);
        colors = Appearance.isNight(c)
                ? new int[]{0x803D5AFE, 0x70AF52DE, 0x6000B8A9, 0x605E5CE6}
                : new int[]{0x707AA2FF, 0x60D58CF0, 0x5550D8C8, 0x609FA8FF};
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        if (w <= 0 || h <= 0) return;
        for (int i = 0; i < SPOTS.length; i++) {
            Paint p = new Paint(Paint.DITHER_FLAG);
            p.setShader(new RadialGradient(SPOTS[i][0] * w, SPOTS[i][1] * h, SPOTS[i][2] * w,
                    colors[i], colors[i] & 0x00FFFFFF, Shader.TileMode.CLAMP));
            paints[i] = p;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        for (Paint p : paints) {
            if (p != null) canvas.drawRect(0, 0, getWidth(), getHeight(), p);
        }
    }
}
