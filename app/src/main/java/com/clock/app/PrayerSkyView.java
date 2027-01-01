package com.clock.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

import java.util.Random;

final class PrayerSkyView extends View {
    private static final int[][] SKY = {
            {0xFF141A45, 0xFF4B3F8F, 0xFFC8788A},
            {0xFF2B4C8C, 0xFFE08A5B, 0xFFFFC978},
            {0xFF0E5FA8, 0xFF2C8FD0, 0xFF7CC4E8},
            {0xFF1B6C8C, 0xFF3F9A9A, 0xFFE0B66A},
            {0xFF2A1B4E, 0xFF9C3D63, 0xFFF08A4B},
            {0xFF050A1E, 0xFF101C45, 0xFF263B72}
    };

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int idx;
    private float progress;

    PrayerSkyView(Context c, int idx, float progress) {
        super(c);
        this.idx = Math.max(0, Math.min(5, idx));
        this.progress = progress;
    }

    void setProgress(float v) {
        progress = Math.max(0f, Math.min(1f, v));
        invalidate();
    }

    private static void dome(Path pa, float cx, float base, float r) {
        pa.moveTo(cx - r, base);
        pa.cubicTo(cx - r, base - r * 1.05f, cx - r * 0.4f, base - r * 1.3f, cx, base - r * 1.6f);
        pa.cubicTo(cx + r * 0.4f, base - r * 1.3f, cx + r, base - r * 1.05f, cx + r, base);
        pa.close();
    }

    private static void minaret(Path pa, float cx, float base, float top, float w) {
        pa.addRect(cx - w / 2, top + w * 2, cx + w / 2, base, Path.Direction.CW);
        pa.addRect(cx - w, top + w * 3, cx + w, top + w * 3.5f, Path.Direction.CW);
        pa.moveTo(cx - w * 0.75f, top + w * 2);
        pa.lineTo(cx, top);
        pa.lineTo(cx + w * 0.75f, top + w * 2);
        pa.close();
    }

    @Override
    protected void onDraw(Canvas cv) {
        float w = getWidth(), h = getHeight(), u = getResources().getDisplayMetrics().density;
        RectF all = new RectF(0, 0, w, h);
        Path clip = new Path();
        clip.addRoundRect(all, 28 * u, 28 * u, Path.Direction.CW);
        cv.save();
        cv.clipPath(clip);
        p.setShader(new LinearGradient(0, 0, 0, h, SKY[idx], null, Shader.TileMode.CLAMP));
        cv.drawRect(all, p);
        p.setShader(null);
        boolean night = idx == 0 || idx == 5;
        if (night) {
            Random r = new Random(5);
            for (int i = 0; i < 46; i++) {
                p.setColor(((0x40 + r.nextInt(0x80)) << 24) | 0xFFFFFF);
                cv.drawCircle(r.nextFloat() * w, r.nextFloat() * h * 0.55f, (0.5f + r.nextFloat()) * u, p);
            }
        }
        float m = 26 * u;
        RectF arc = new RectF(m, h - 118 * u, w - m, h + 42 * u);
        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(2 * u);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setColor(0x40FFFFFF);
        cv.drawArc(arc, 200, 140, false, line);
        line.setStrokeWidth(3 * u);
        line.setColor(0xFFFFE3A3);
        cv.drawArc(arc, 200, 140 * progress, false, line);
        double ang = Math.toRadians(200 + 140 * progress);
        float sx = arc.centerX() + (float) Math.cos(ang) * arc.width() / 2;
        float sy = arc.centerY() + (float) Math.sin(ang) * arc.height() / 2;
        p.setShader(new RadialGradient(sx, sy, 22 * u, 0x99FFE3A3, 0x00FFE3A3, Shader.TileMode.CLAMP));
        cv.drawCircle(sx, sy, 22 * u, p);
        p.setShader(null);
        p.setColor(night ? 0xFFF4F1E0 : 0xFFFFE08A);
        cv.drawCircle(sx, sy, 7 * u, p);
        Path city = new Path();
        float base = h - 10 * u;
        dome(city, w * 0.5f, base, 30 * u);
        dome(city, w * 0.34f, base, 16 * u);
        dome(city, w * 0.66f, base, 16 * u);
        minaret(city, w * 0.22f, base, h - 78 * u, 6 * u);
        minaret(city, w * 0.78f, base, h - 78 * u, 6 * u);
        city.addRect(0, base - u, w, h, Path.Direction.CW);
        p.setColor(0x59000000);
        cv.drawPath(city, p);
        cv.restore();
    }
}
