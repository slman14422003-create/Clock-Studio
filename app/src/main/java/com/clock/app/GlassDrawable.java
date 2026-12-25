package com.clock.app;

import android.content.Context;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.clock.app.glass.GlassView;

final class GlassDrawable extends Drawable {
    private final Paint fillP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lensP = stroke();
    private final Paint shadeP = stroke();
    private final Paint hairP = stroke();
    private final Paint rimP = stroke();
    private final Paint noiseP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Rect cached = new Rect();
    private final float radius;
    private final float density;
    private final float strength;
    private final boolean night;
    private int fill;
    private int alpha = 255;

    GlassDrawable(Context c, float radiusPx, int fillColor, float rimStrength) {
        radius = radiusPx;
        fill = fillColor;
        strength = rimStrength;
        density = c.getResources().getDisplayMetrics().density;
        night = Appearance.isNight(c);
        hairP.setColor(night ? white(0.10f) : black(0.07f));
        noiseP.setShader(new BitmapShader(GlassView.noise(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
    }

    private static Paint stroke() {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        return p;
    }

    private static int white(float a) {
        return Math.round(Math.min(1f, a) * 255f) << 24 | 0x00FFFFFF;
    }

    private static int black(float a) {
        return Math.round(Math.min(1f, a) * 255f) << 24;
    }

    void setFill(int color) {
        fill = color;
        invalidateSelf();
    }

    private void build(Rect b) {
        float l = b.left, t = b.top, r = b.right, bt = b.bottom;
        float hi = (night ? 0.46f : 0.95f) * strength;
        float lo = (night ? 0.05f : 0.12f) * strength;
        sheenP.setShader(new LinearGradient(0, t, 0, t + b.height() * 0.6f,
                white((night ? 0.10f : 0.26f) * strength), 0x00FFFFFF, Shader.TileMode.CLAMP));
        lensP.setShader(new LinearGradient(l, t, r, bt,
                new int[]{white((night ? 0.20f : 0.42f) * strength), white((night ? 0.03f : 0.06f) * strength),
                        0x00FFFFFF, white((night ? 0.12f : 0.26f) * strength)},
                new float[]{0f, 0.38f, 0.62f, 1f}, Shader.TileMode.CLAMP));
        int shade = night ? white(0.07f * strength) : black(0.05f * strength);
        shadeP.setShader(new LinearGradient(l, t, r, bt,
                new int[]{shade & 0x00FFFFFF, shade & 0x00FFFFFF, shade},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        rimP.setShader(new LinearGradient(l, t, r, bt,
                new int[]{white(hi), white(lo), white(lo), white(hi * 0.72f)},
                new float[]{0f, 0.32f, 0.68f, 1f}, Shader.TileMode.CLAMP));
    }

    private void ring(Canvas cv, Rect b, float corner, float width, Paint p) {
        float half = width / 2f;
        rf.set(b.left + half, b.top + half, b.right - half, b.bottom - half);
        float r = Math.max(0f, corner - half);
        p.setStrokeWidth(width);
        cv.drawRoundRect(rf, r, r, p);
    }

    @Override
    public void draw(@NonNull Canvas cv) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        float rr = Math.min(radius, Math.min(b.width(), b.height()) / 2f);
        rf.set(b);
        fillP.setColor(alpha >= 255 ? fill : Glass.dim(fill, alpha / 255f));
        cv.drawRoundRect(rf, rr, rr, fillP);
        if (strength <= 0f) return;
        if (!cached.equals(b)) {
            cached.set(b);
            build(b);
        }
        sheenP.setAlpha(alpha);
        lensP.setAlpha(alpha);
        shadeP.setAlpha(alpha);
        rimP.setAlpha(alpha);
        hairP.setColor(Glass.dim(night ? white(0.10f) : black(0.07f), alpha / 255f));
        noiseP.setAlpha(Math.round(10 * alpha / 255f));
        cv.drawRoundRect(rf, rr, rr, noiseP);
        cv.drawRoundRect(rf, rr, rr, sheenP);
        ring(cv, b, rr, 3f * density, lensP);
        ring(cv, b, rr, 1.5f * density, shadeP);
        ring(cv, b, rr, 0.25f * density, hairP);
        ring(cv, b, rr, 0.55f * density, rimP);
    }

    @Override
    public void getOutline(@NonNull Outline outline) {
        Rect b = getBounds();
        outline.setRoundRect(b, Math.min(radius, Math.min(b.width(), b.height()) / 2f));
        outline.setAlpha(0.4f);
    }

    @Override
    public void setAlpha(int a) {
        alpha = Math.max(0, Math.min(255, a));
        invalidateSelf();
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter cf) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
